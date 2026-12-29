import { FiltersEngine, Request, type RequestType } from '@ghostery/adblocker';
import type {
  AdBlockEngineSettings,
  FilterListEntry,
  FilterListId,
} from '../types';
import {
  BUNDLED_FILTER_RULES_BY_LIST,
  TRUSTED_FILTER_LIST_DEFINITIONS,
  TRUSTED_FILTER_LIST_HOSTS,
} from './builtinFilterRules';
import { isNativeBridgeAvailable, nativeHttpRequest } from './nativeBridge';
import { isCloudflareChallengeResource } from './adShield';

const FILTER_META_STORAGE_KEY = 'workkit_adblock_filter_meta_v1';
const FILTER_IDB_NAME = 'workkit_adblock_db_v1';
const FILTER_IDB_STORE = 'filter_lists';
const FILTER_TMP_PREFIX = 'tmp_list_';
const FILTER_ACTIVE_PREFIX = 'list_';
const MAX_FILTER_LIST_BYTES = 32 * 1024 * 1024; // 32 MB safety ceiling (AdGuard Tracking Protection is ~18-20 MB)
const AUTO_UPDATE_COOLDOWN_MS = 12 * 60 * 60 * 1000; // 12h cooldown

export interface ExtractedNativeRulePack {
  blockedDomains: string[];
  trackerDomains: string[];
  exceptionDomains: string[];
  urlPatterns: string[];
  importantPatterns: string[];
  genericCosmeticSelectors: string[];
  domainCosmeticRules: Record<string, string[]>;
  cosmeticExceptionRules: Record<string, string[]>;
  perSiteExceptions: string[];
}

export interface NetworkEvaluationResult {
  blocked: boolean;
  allowedByException: boolean;
  category: 'ad' | 'tracker' | 'allow' | 'clean';
  matchedRule: string;
  listSource: string;
  isImportant: boolean;
}

export const DEFAULT_ADBLOCK_ENGINE_SETTINGS: AdBlockEngineSettings = {
  adBlockingEnabled: true,
  trackerBlockingEnabled: true,
  strictTrackingProtection: false,
  cosmeticFilteringEnabled: true,
  smartScoringEnabled: true,
  adSpyglassProtectionEnabled: true,
  notificationPromptGuardEnabled: true,
  redirectProtectionLevel: 'balanced',
  adBlockDiagnosticMode: false,
  perSiteExceptions: [],
};

const STRICT_TRACKING_PARAM_NAMES = new Set([
  'fbclid',
  'gclid',
  'dclid',
  'msclkid',
  'yclid',
  'mc_cid',
  'mc_eid',
  'igshid',
  '_hsenc',
  '_hsmi',
  'mkt_tok',
  'vero_conv',
  'vero_id',
  'wickedid',
  'twclid',
]);

function canUseIndexedDb(): boolean {
  return typeof indexedDB !== 'undefined';
}

function openFilterDb(): Promise<IDBDatabase> {
  return new Promise((resolve, reject) => {
    const req = indexedDB.open(FILTER_IDB_NAME, 1);
    req.onupgradeneeded = () => {
      const db = req.result;
      if (!db.objectStoreNames.contains(FILTER_IDB_STORE)) {
        db.createObjectStore(FILTER_IDB_STORE);
      }
    };
    req.onsuccess = () => resolve(req.result);
    req.onerror = () => reject(req.error || new Error('IndexedDB open failed'));
  });
}

async function readListFromIdb(key: string): Promise<string | null> {
  if (!canUseIndexedDb()) return null;
  try {
    const db = await openFilterDb();
    return await new Promise<string | null>((resolve) => {
      const tx = db.transaction(FILTER_IDB_STORE, 'readonly');
      const store = tx.objectStore(FILTER_IDB_STORE);
      const getReq = store.get(key);
      getReq.onsuccess = () => {
        resolve(typeof getReq.result === 'string' ? getReq.result : null);
      };
      getReq.onerror = () => resolve(null);
      tx.oncomplete = () => db.close();
    });
  } catch {
    return null;
  }
}

async function writeListToIdb(key: string, value: string): Promise<boolean> {
  if (!canUseIndexedDb()) return false;
  try {
    const db = await openFilterDb();
    return await new Promise<boolean>((resolve) => {
      const tx = db.transaction(FILTER_IDB_STORE, 'readwrite');
      const store = tx.objectStore(FILTER_IDB_STORE);
      store.put(value, key);
      tx.oncomplete = () => {
        db.close();
        resolve(true);
      };
      tx.onerror = () => {
        db.close();
        resolve(false);
      };
      tx.onabort = () => {
        db.close();
        resolve(false);
      };
    });
  } catch {
    // Ignore storage quota or private storage restrictions
    return false;
  }
}

/**
 * Atomic commit inside a single IndexedDB readwrite transaction:
 * promotes validated staging payload to the active key and removes the temp key together.
 */
async function atomicCommitListInIdb(id: FilterListId, validatedText: string): Promise<boolean> {
  if (!canUseIndexedDb()) return false;
  try {
    const db = await openFilterDb();
    return await new Promise<boolean>((resolve) => {
      const tx = db.transaction(FILTER_IDB_STORE, 'readwrite');
      const store = tx.objectStore(FILTER_IDB_STORE);
      store.put(validatedText, `${FILTER_ACTIVE_PREFIX}${id}`);
      store.delete(`${FILTER_TMP_PREFIX}${id}`);
      tx.oncomplete = () => {
        db.close();
        resolve(true);
      };
      tx.onerror = () => {
        db.close();
        resolve(false);
      };
      tx.onabort = () => {
        db.close();
        resolve(false);
      };
    });
  } catch {
    return false;
  }
}

async function deleteListFromIdb(key: string): Promise<void> {
  if (!canUseIndexedDb()) return;
  try {
    const db = await openFilterDb();
    await new Promise<void>((resolve) => {
      const tx = db.transaction(FILTER_IDB_STORE, 'readwrite');
      tx.objectStore(FILTER_IDB_STORE).delete(key);
      tx.oncomplete = () => {
        db.close();
        resolve();
      };
      tx.onerror = () => {
        db.close();
        resolve();
      };
    });
  } catch {
    // Ignore
  }
}

async function cleanupOrphanedTmpKeysInIdb(): Promise<number> {
  if (!canUseIndexedDb()) return 0;
  try {
    const db = await openFilterDb();
    return await new Promise<number>((resolve) => {
      let deletedCount = 0;
      const tx = db.transaction(FILTER_IDB_STORE, 'readwrite');
      const store = tx.objectStore(FILTER_IDB_STORE);
      const keyReq = store.getAllKeys();
      keyReq.onsuccess = () => {
        const keys = Array.isArray(keyReq.result) ? keyReq.result : [];
        for (const k of keys) {
          if (typeof k === 'string' && k.startsWith(FILTER_TMP_PREFIX)) {
            store.delete(k);
            deletedCount++;
          }
        }
      };
      tx.oncomplete = () => {
        db.close();
        resolve(deletedCount);
      };
      tx.onerror = () => {
        db.close();
        resolve(deletedCount);
      };
    });
  } catch {
    return 0;
  }
}

function yieldToEventLoop(): Promise<void> {
  return new Promise((resolve) => setTimeout(resolve, 0));
}

export function isTrustedFilterListUrl(rawUrl: string): boolean {
  try {
    const u = new URL(rawUrl);
    if (u.protocol !== 'https:') return false;
    return TRUSTED_FILTER_LIST_HOSTS.has(u.hostname.toLowerCase());
  } catch {
    return false;
  }
}

export function validateDownloadedFilterText(rawText: string): {
  valid: boolean;
  reason?: string;
  ruleCount: number;
  version: string;
} {
  if (!rawText || typeof rawText !== 'string') {
    return { valid: false, reason: 'Filter response is empty', ruleCount: 0, version: '' };
  }
  const byteLength =
    rawText.length > MAX_FILTER_LIST_BYTES
      ? rawText.length
      : new TextEncoder().encode(rawText).byteLength;
  if (byteLength > MAX_FILTER_LIST_BYTES) {
    const limitMb = Math.round(MAX_FILTER_LIST_BYTES / (1024 * 1024));
    return { valid: false, reason: `Filter payload exceeds ${limitMb} MB limit`, ruleCount: 0, version: '' };
  }

  const head = rawText.slice(0, 600).trim().toLowerCase();
  if (
    head.startsWith('<!doctype html') ||
    head.startsWith('<html') ||
    head.includes('<script') ||
    head.includes('<body')
  ) {
    return { valid: false, reason: 'Rejected HTML or script payload instead of plain-text filter list', ruleCount: 0, version: '' };
  }

  let ruleCount = 0;
  let version = '';
  const lines = rawText.split(/\r?\n/);
  for (let i = 0; i < lines.length; i++) {
    const line = lines[i].trim();
    if (!line) continue;
    if (line.startsWith('!') || line.startsWith('[')) {
      if (!version && /^!\s*Version\s*:\s*(.+)$/i.test(line)) {
        version = line.replace(/^!\s*Version\s*:\s*/i, '').trim().slice(0, 48);
      }
      continue;
    }
    if (!line.startsWith('#')) {
      // Network or hosts line check
      ruleCount++;
    } else if (line.includes('##') || line.includes('#@#') || line.includes('#?#')) {
      ruleCount++;
    }
  }

  if (ruleCount < 10) {
    return { valid: false, reason: 'Filter list contains too few valid filter rules', ruleCount, version };
  }

  return {
    valid: true,
    ruleCount,
    version: version || new Date().toISOString().slice(0, 10),
  };
}

export function normalizeSiteExceptionDomain(input: string): string {
  const cleaned = input.trim().toLowerCase();
  if (!cleaned) return '';
  try {
    const url = cleaned.includes('://') ? new URL(cleaned) : new URL(`https://${cleaned}`);
    return url.hostname.replace(/^www\./, '');
  } catch {
    return cleaned.replace(/^https?:\/\//i, '').replace(/^www\./, '').split('/')[0] || '';
  }
}

export function isHostAllowlisted(hostname: string, perSiteExceptions: string[]): boolean {
  const cleanHost = hostname.toLowerCase().replace(/^www\./, '');
  if (!cleanHost || perSiteExceptions.length === 0) return false;
  return perSiteExceptions.some((entry) => {
    const target = normalizeSiteExceptionDomain(entry);
    if (!target) return false;
    return cleanHost === target || cleanHost.endsWith(`.${target}`);
  });
}

export function stripStrictTrackingParams(rawUrl: string): {
  cleanedUrl: string;
  removedCount: number;
} {
  try {
    const u = new URL(rawUrl);
    let removedCount = 0;
    const keys = Array.from(u.searchParams.keys());
    for (const k of keys) {
      if (STRICT_TRACKING_PARAM_NAMES.has(k.toLowerCase())) {
        u.searchParams.delete(k);
        removedCount++;
      }
    }
    return {
      cleanedUrl: removedCount > 0 ? u.toString() : rawUrl,
      removedCount,
    };
  } catch {
    return { cleanedUrl: rawUrl, removedCount: 0 };
  }
}

function createInitialEntries(): FilterListEntry[] {
  const ids: FilterListId[] = [
    'easylist',
    'easyprivacy',
    'adguard-base',
    'adguard-tracking',
    'peter-lowe',
  ];
  return ids.map((id) => {
    const def = TRUSTED_FILTER_LIST_DEFINITIONS[id];
    const validation = validateDownloadedFilterText(BUNDLED_FILTER_RULES_BY_LIST[id]);
    return {
      ...def,
      enabled: true,
      lastUpdated: null,
      ruleCount: validation.ruleCount,
      status: 'bundled',
      lastError: null,
    };
  });
}

function countNonCommentRules(rawText: string): number {
  let count = 0;
  const lines = rawText.split(/\r?\n/);
  for (let i = 0; i < lines.length; i++) {
    const line = lines[i].trim();
    if (!line || line.startsWith('!') || line.startsWith('[')) continue;
    count++;
  }
  return count;
}

export class FilterListManager {
  private entries: FilterListEntry[] = createInitialEntries();
  private listTextCache = new Map<FilterListId, string>();
  private adsEngine: FiltersEngine | null = null;
  private trackersEngine: FiltersEngine | null = null;
  private combinedEngine: FiltersEngine | null = null;
  private initialized = false;
  private initializingPromise: Promise<FilterListEntry[]> | null = null;
  private lastAutoUpdateAttemptAt = 0;
  private isUpdatingFlag = false;
  private activeUpdatePromise: Promise<{
    updatedIds: FilterListId[];
    failedIds: Array<{ id: FilterListId; error: string }>;
    entries: FilterListEntry[];
    skippedBecauseBusy?: boolean;
  }> | null = null;
  private worker: Worker | null = null;
  private workerReqSeq = 1;
  private recoveryNotice: string | null = null;

  constructor() {
    this.loadMetadataFromStorage();
    for (const id of Object.keys(BUNDLED_FILTER_RULES_BY_LIST) as FilterListId[]) {
      this.listTextCache.set(id, BUNDLED_FILTER_RULES_BY_LIST[id]);
    }
    this.rebuildEnginesSync();
  }

  private getOrCreateWorker(): Worker | null {
    if (typeof Worker === 'undefined') return null;
    if (this.worker) return this.worker;
    try {
      this.worker = new Worker(new URL('./filterWorker.ts', import.meta.url), {
        type: 'module',
      });
      return this.worker;
    } catch {
      this.worker = null;
      return null;
    }
  }

  private runWorkerTask<TResponse>(payload: Record<string, unknown>, timeoutMs = 45000): Promise<TResponse | null> {
    const worker = this.getOrCreateWorker();
    if (!worker) return Promise.resolve(null);
    const reqId = this.workerReqSeq++;
    return new Promise((resolve) => {
      let settled = false;
      const timer = setTimeout(() => {
        if (settled) return;
        settled = true;
        worker.removeEventListener('message', onMessage);
        resolve(null);
      }, timeoutMs);

      const onMessage = (event: MessageEvent<{ id?: number; type?: string } & Record<string, unknown>>) => {
        const data = event.data;
        if (!data || data.id !== reqId) return;
        if (settled) return;
        settled = true;
        clearTimeout(timer);
        worker.removeEventListener('message', onMessage);
        if (data.type === 'error') {
          resolve(null);
        } else {
          resolve(data as unknown as TResponse);
        }
      };

      worker.addEventListener('message', onMessage);
      try {
        worker.postMessage({ ...payload, id: reqId });
      } catch {
        clearTimeout(timer);
        worker.removeEventListener('message', onMessage);
        resolve(null);
      }
    });
  }

  private async validateFilterTextOffMainThread(rawText: string): Promise<{
    valid: boolean;
    reason?: string;
    ruleCount: number;
    version: string;
  }> {
    const workerResult = await this.runWorkerTask<{
      valid: boolean;
      reason?: string;
      ruleCount: number;
      version: string;
    }>({
      type: 'validate_and_verify',
      rawText,
      maxBytes: MAX_FILTER_LIST_BYTES,
    });
    if (workerResult) {
      return {
        valid: workerResult.valid,
        reason: workerResult.reason,
        ruleCount: workerResult.ruleCount,
        version: workerResult.version,
      };
    }
    // Fallback when Worker is unavailable (Node tests / restricted WebView)
    await yieldToEventLoop();
    const basic = validateDownloadedFilterText(rawText);
    if (!basic.valid) return basic;
    try {
      FiltersEngine.parse(rawText, {
        loadCosmeticFilters: true,
        loadNetworkFilters: true,
        loadExtendedSelectors: false,
        enableCompression: false,
      });
    } catch {
      return {
        valid: false,
        reason: 'Filter list failed parser integrity verification',
        ruleCount: 0,
        version: '',
      };
    }
    return basic;
  }

  consumeRecoveryNotice(): string | null {
    const msg = this.recoveryNotice;
    this.recoveryNotice = null;
    return msg;
  }

  isUpdating(): boolean {
    return this.isUpdatingFlag;
  }

  private loadMetadataFromStorage(): void {
    if (typeof localStorage === 'undefined') return;
    try {
      const raw = localStorage.getItem(FILTER_META_STORAGE_KEY);
      if (!raw) return;
      const parsed = JSON.parse(raw) as Partial<FilterListEntry>[];
      if (!Array.isArray(parsed)) return;
      this.entries = this.entries.map((base) => {
        const saved = parsed.find((item) => item.id === base.id);
        if (!saved) return base;
        return {
          ...base,
          enabled: typeof saved.enabled === 'boolean' ? saved.enabled : base.enabled,
          version: typeof saved.version === 'string' && saved.version ? saved.version : base.version,
          lastUpdated: typeof saved.lastUpdated === 'number' ? saved.lastUpdated : null,
          ruleCount:
            typeof saved.ruleCount === 'number' && saved.ruleCount > 0 ? saved.ruleCount : base.ruleCount,
          // Never leave a list stuck in 'updating' after an interrupted app restart
          status:
            saved.status === 'cached' || saved.status === 'bundled' || saved.status === 'error'
              ? saved.status
              : 'bundled',
          lastError: saved.status === 'updating' ? null : (saved.lastError ?? null),
        };
      });
    } catch {
      // Malformed metadata: reset safely to defaults
      try {
        localStorage.removeItem(FILTER_META_STORAGE_KEY);
      } catch {
        // ignore
      }
      this.recoveryNotice = 'Metadata filter rusak telah dipulihkan ke bawaan.';
    }
  }

  private saveMetadataToStorage(): void {
    if (typeof localStorage === 'undefined') return;
    try {
      localStorage.setItem(FILTER_META_STORAGE_KEY, JSON.stringify(this.entries));
    } catch {
      // Ignore storage write errors
    }
  }

  async initialize(): Promise<FilterListEntry[]> {
    if (this.initialized) return this.getEntries();
    if (this.initializingPromise) return this.initializingPromise;

    this.initializingPromise = (async () => {
      // 1. Discard any leftover partial staging (.tmp) files from interrupted updates
      const orphanTmpCount = await cleanupOrphanedTmpKeysInIdb();
      let restoredCached = false;
      const recoveredLists: string[] = [];

      for (const entry of this.entries) {
        const activeKey = `${FILTER_ACTIVE_PREFIX}${entry.id}`;
        try {
          const cached = await readListFromIdb(activeKey);
          if (!cached) {
            if (entry.status === 'cached' || entry.status === 'updating') {
              entry.status = 'bundled';
              entry.ruleCount = validateDownloadedFilterText(
                BUNDLED_FILTER_RULES_BY_LIST[entry.id]
              ).ruleCount;
            }
            continue;
          }

          const validation = await this.validateFilterTextOffMainThread(cached);
          if (!validation.valid) {
            await deleteListFromIdb(activeKey);
            this.listTextCache.set(entry.id, BUNDLED_FILTER_RULES_BY_LIST[entry.id]);
            entry.status = 'bundled';
            entry.lastError = null;
            entry.ruleCount = validateDownloadedFilterText(
              BUNDLED_FILTER_RULES_BY_LIST[entry.id]
            ).ruleCount;
            recoveredLists.push(entry.name);
            continue;
          }

          const merged = `${cached}\n${BUNDLED_FILTER_RULES_BY_LIST[entry.id]}`;
          this.listTextCache.set(entry.id, merged);
          entry.ruleCount = validation.ruleCount;
          entry.version = validation.version || entry.version;
          entry.status = 'cached';
          restoredCached = true;
        } catch {
          await deleteListFromIdb(activeKey);
          this.listTextCache.set(entry.id, BUNDLED_FILTER_RULES_BY_LIST[entry.id]);
          entry.status = 'bundled';
          entry.lastError = null;
          recoveredLists.push(entry.name);
        }
      }

      if (recoveredLists.length > 0) {
        this.saveMetadataToStorage();
        this.recoveryNotice = `Filter rusak (${recoveredLists.join(', ')}) dihapus & dipulihkan ke daftar bawaan aman.`;
      } else if (orphanTmpCount > 0) {
        this.recoveryNotice = 'Sisa file pembaruan filter sebelumnya dibersihkan; daftar aktif tetap aman.';
      }

      if (restoredCached) {
        await this.rebuildEnginesAsync();
      }
      this.initialized = true;
      return this.getEntries();
    })().finally(() => {
      this.initializingPromise = null;
    });

    return this.initializingPromise;
  }

  getEntries(): FilterListEntry[] {
    return this.entries.map((e) => ({ ...e }));
  }

  setListEnabled(id: FilterListId, enabled: boolean): FilterListEntry[] {
    this.entries = this.entries.map((entry) =>
      entry.id === id ? { ...entry, enabled } : entry
    );
    this.saveMetadataToStorage();
    void this.rebuildEnginesAsync();
    return this.getEntries();
  }

  async resetToBundledDefaults(): Promise<FilterListEntry[]> {
    this.entries = createInitialEntries();
    for (const id of Object.keys(BUNDLED_FILTER_RULES_BY_LIST) as FilterListId[]) {
      this.listTextCache.set(id, BUNDLED_FILTER_RULES_BY_LIST[id]);
      await deleteListFromIdb(`${FILTER_ACTIVE_PREFIX}${id}`);
      await deleteListFromIdb(`${FILTER_TMP_PREFIX}${id}`);
    }
    this.saveMetadataToStorage();
    await this.rebuildEnginesAsync();
    return this.getEntries();
  }

  loadCustomRulesForTesting(id: FilterListId, rawRules: string): void {
    this.listTextCache.set(id, rawRules);
    const validation = validateDownloadedFilterText(rawRules);
    this.entries = this.entries.map((entry) =>
      entry.id === id
        ? {
            ...entry,
            enabled: true,
            ruleCount: validation.ruleCount || countNonCommentRules(rawRules),
            status: 'cached',
            lastUpdated: Date.now(),
          }
        : entry
    );
    this.rebuildEnginesSync();
  }

  private collectEngineChunks(): { adChunks: string[]; trackerChunks: string[] } {
    const adChunks: string[] = [];
    const trackerChunks: string[] = [];
    for (const entry of this.entries) {
      if (!entry.enabled) continue;
      const text = this.listTextCache.get(entry.id) || BUNDLED_FILTER_RULES_BY_LIST[entry.id];
      if (!text) continue;
      if (entry.category === 'ads') {
        adChunks.push(text);
      } else {
        trackerChunks.push(text);
      }
    }
    return { adChunks, trackerChunks };
  }

  private rebuildEnginesSync(): void {
    const { adChunks, trackerChunks } = this.collectEngineChunks();
    const parseConfig = {
      loadCosmeticFilters: true,
      loadNetworkFilters: true,
      loadExtendedSelectors: false,
      enableCompression: false,
    };

    try {
      this.adsEngine = FiltersEngine.parse(adChunks.join('\n'), parseConfig);
    } catch {
      this.adsEngine = FiltersEngine.parse(
        `${BUNDLED_FILTER_RULES_BY_LIST.easylist}\n${BUNDLED_FILTER_RULES_BY_LIST['adguard-base']}`,
        parseConfig
      );
    }

    try {
      this.trackersEngine = FiltersEngine.parse(trackerChunks.join('\n'), parseConfig);
    } catch {
      this.trackersEngine = FiltersEngine.parse(
        `${BUNDLED_FILTER_RULES_BY_LIST.easyprivacy}\n${BUNDLED_FILTER_RULES_BY_LIST['adguard-tracking']}`,
        parseConfig
      );
    }

    const allChunks = [...adChunks, ...trackerChunks];
    try {
      this.combinedEngine = FiltersEngine.parse(allChunks.join('\n'), parseConfig);
    } catch {
      this.combinedEngine = FiltersEngine.parse(
        Object.values(BUNDLED_FILTER_RULES_BY_LIST).join('\n'),
        parseConfig
      );
    }
  }

  /**
   * Non-blocking rebuild that yields to the browser/WebView event loop between engine builds
   * and swaps references atomically only after each engine parses cleanly.
   */
  private async rebuildEnginesAsync(): Promise<void> {
    const { adChunks, trackerChunks } = this.collectEngineChunks();
    const parseConfig = {
      loadCosmeticFilters: true,
      loadNetworkFilters: true,
      loadExtendedSelectors: false,
      enableCompression: false,
    };

    await yieldToEventLoop();
    let nextAds = this.adsEngine;
    try {
      nextAds = FiltersEngine.parse(adChunks.join('\n'), parseConfig);
    } catch {
      nextAds = FiltersEngine.parse(
        `${BUNDLED_FILTER_RULES_BY_LIST.easylist}\n${BUNDLED_FILTER_RULES_BY_LIST['adguard-base']}`,
        parseConfig
      );
    }
    this.adsEngine = nextAds;

    await yieldToEventLoop();
    let nextTrackers = this.trackersEngine;
    try {
      nextTrackers = FiltersEngine.parse(trackerChunks.join('\n'), parseConfig);
    } catch {
      nextTrackers = FiltersEngine.parse(
        `${BUNDLED_FILTER_RULES_BY_LIST.easyprivacy}\n${BUNDLED_FILTER_RULES_BY_LIST['adguard-tracking']}`,
        parseConfig
      );
    }
    this.trackersEngine = nextTrackers;

    await yieldToEventLoop();
    let nextCombined = this.combinedEngine;
    try {
      nextCombined = FiltersEngine.parse([...adChunks, ...trackerChunks].join('\n'), parseConfig);
    } catch {
      nextCombined = FiltersEngine.parse(
        Object.values(BUNDLED_FILTER_RULES_BY_LIST).join('\n'),
        parseConfig
      );
    }
    this.combinedEngine = nextCombined;
  }

  private async fetchFilterText(id: FilterListId, sourceUrl: string): Promise<string> {
    if (!isTrustedFilterListUrl(sourceUrl)) {
      throw new Error(`Untrusted filter source URL rejected: ${sourceUrl}`);
    }

    if (isNativeBridgeAvailable()) {
      const resp = await nativeHttpRequest({
        url: sourceUrl,
        method: 'GET',
        headers: {
          Accept: 'text/plain,text/*;q=0.9',
          'User-Agent': 'WorkKit-SmartBrowser-FilterUpdater/1.0',
        },
      });
      if (!resp || resp.status < 200 || resp.status >= 300 || !resp.body) {
        throw new Error(resp?.error || `HTTP ${resp?.status || 502} downloading ${id}`);
      }
      return resp.body;
    }

    const proxyResp = await fetch(`/api/browser/filter-list?id=${encodeURIComponent(id)}`, {
      method: 'GET',
      cache: 'no-store',
    });
    if (!proxyResp.ok) {
      const errText = await proxyResp.text().catch(() => '');
      throw new Error(errText || `HTTP ${proxyResp.status} fetching ${id}`);
    }
    return await proxyResp.text();
  }

  async updateAllEnabledLists(force = false): Promise<{
    updatedIds: FilterListId[];
    failedIds: Array<{ id: FilterListId; error: string }>;
    entries: FilterListEntry[];
    skippedBecauseBusy?: boolean;
  }> {
    // Mutex guard: never run overlapping filter list downloads or parses
    if (this.isUpdatingFlag || this.activeUpdatePromise) {
      return {
        updatedIds: [],
        failedIds: [],
        entries: this.getEntries(),
        skippedBecauseBusy: true,
      };
    }

    const now = Date.now();
    if (!force && now - this.lastAutoUpdateAttemptAt < AUTO_UPDATE_COOLDOWN_MS) {
      return { updatedIds: [], failedIds: [], entries: this.getEntries() };
    }

    this.isUpdatingFlag = true;
    this.lastAutoUpdateAttemptAt = now;

    this.activeUpdatePromise = (async () => {
      const updatedIds: FilterListId[] = [];
      const failedIds: Array<{ id: FilterListId; error: string }> = [];

      for (const entry of this.entries) {
        if (!entry.enabled) continue;
        const previousStatus = entry.status === 'cached' ? 'cached' : 'bundled';
        const tmpKey = `${FILTER_TMP_PREFIX}${entry.id}`;
        entry.status = 'updating';
        entry.lastError = null;
        try {
          // 1. Download raw filter text
          const rawText = await this.fetchFilterText(entry.id, entry.sourceUrl);
          // 2. Stage to temporary entry first (never overwrite active list directly)
          await writeListToIdb(tmpKey, rawText);
          // 3. Validate format & dry-parse integrity off the main UI thread
          const validation = await this.validateFilterTextOffMainThread(rawText);
          if (!validation.valid) {
            await deleteListFromIdb(tmpKey);
            throw new Error(validation.reason || 'Validation failed');
          }
          // 4. Atomically promote validated temp entry -> active key & delete temp key
          const committed = await atomicCommitListInIdb(entry.id, rawText);
          if (canUseIndexedDb() && !committed) {
            await deleteListFromIdb(tmpKey);
            throw new Error('Atomic storage commit failed — retaining previous working filter');
          }
          // 5. Swap in-memory cache only after atomic validation + commit succeed
          const mergedText = `${rawText}\n${BUNDLED_FILTER_RULES_BY_LIST[entry.id]}`;
          this.listTextCache.set(entry.id, mergedText);
          entry.version = validation.version || `updated-${new Date().toISOString().slice(0, 10)}`;
          entry.lastUpdated = Date.now();
          entry.ruleCount = validation.ruleCount;
          entry.status = 'cached';
          entry.lastError = null;
          updatedIds.push(entry.id);
        } catch (err) {
          await deleteListFromIdb(tmpKey);
          const msg = err instanceof Error ? err.message : 'Download failed';
          entry.status = previousStatus;
          entry.lastError = msg;
          failedIds.push({ id: entry.id, error: msg });
        }
      }

      this.saveMetadataToStorage();
      if (updatedIds.length > 0) {
        await this.rebuildEnginesAsync();
      }
      return {
        updatedIds,
        failedIds,
        entries: this.getEntries(),
      };
    })().finally(() => {
      this.isUpdatingFlag = false;
      this.activeUpdatePromise = null;
    });

    return this.activeUpdatePromise;
  }

  evaluateNetworkRequest(params: {
    url: string;
    sourceUrl?: string;
    type?: RequestType;
    settings: AdBlockEngineSettings;
    cloudflareChallengeExceptionEnabled?: boolean;
  }): NetworkEvaluationResult {
    const { url, sourceUrl = '', type = 'other', settings, cloudflareChallengeExceptionEnabled = true } = params;
    if (!url) {
      return { blocked: false, allowedByException: false, category: 'clean', matchedRule: '', listSource: '', isImportant: false };
    }

    if (cloudflareChallengeExceptionEnabled && isCloudflareChallengeResource(url)) {
      return {
        blocked: false,
        allowedByException: true,
        category: 'allow',
        matchedRule: 'cloudflare-challenge-exception',
        listSource: 'core-safety',
        isImportant: true,
      };
    }

    try {
      const pageHost = sourceUrl ? new URL(sourceUrl).hostname : '';
      if (pageHost && isHostAllowlisted(pageHost, settings.perSiteExceptions)) {
        return {
          blocked: false,
          allowedByException: true,
          category: 'allow',
          matchedRule: `@@||${pageHost}^$document`,
          listSource: 'per-site-allowlist',
          isImportant: true,
        };
      }
    } catch {
      // ignore invalid sourceUrl
    }

    const req = Request.fromRawDetails({
      url,
      sourceUrl: sourceUrl || url,
      type,
    });

    if (settings.adBlockingEnabled && this.adsEngine) {
      const res = this.adsEngine.match(req);
      if (res.exception) {
        return {
          blocked: false,
          allowedByException: true,
          category: 'allow',
          matchedRule: res.exception.rawLine || res.exception.toString(),
          listSource: 'easylist/adguard-base',
          isImportant: res.exception.isImportant(),
        };
      }
      if (res.match && res.filter) {
        return {
          blocked: true,
          allowedByException: false,
          category: 'ad',
          matchedRule: res.filter.rawLine || res.filter.toString(),
          listSource: 'easylist/adguard-base',
          isImportant: res.filter.isImportant(),
        };
      }
    }

    if ((settings.trackerBlockingEnabled || settings.strictTrackingProtection) && this.trackersEngine) {
      const res = this.trackersEngine.match(req);
      if (res.exception) {
        return {
          blocked: false,
          allowedByException: true,
          category: 'allow',
          matchedRule: res.exception.rawLine || res.exception.toString(),
          listSource: 'easyprivacy/adguard-tracking',
          isImportant: res.exception.isImportant(),
        };
      }
      if (res.match && res.filter) {
        return {
          blocked: true,
          allowedByException: false,
          category: 'tracker',
          matchedRule: res.filter.rawLine || res.filter.toString(),
          listSource: 'easyprivacy/adguard-tracking',
          isImportant: res.filter.isImportant(),
        };
      }
    }

    return {
      blocked: false,
      allowedByException: false,
      category: 'clean',
      matchedRule: '',
      listSource: '',
      isImportant: false,
    };
  }

  getCosmeticRulesForPage(pageUrl: string, perSiteExceptions: string[]): {
    styles: string;
    allowed: boolean;
  } {
    if (!this.combinedEngine || !pageUrl) {
      return { styles: '', allowed: false };
    }
    try {
      const u = new URL(pageUrl);
      const hostname = u.hostname.toLowerCase();
      if (isHostAllowlisted(hostname, perSiteExceptions)) {
        return { styles: '', allowed: true };
      }
      const res = this.combinedEngine.getCosmeticsFilters({
        url: pageUrl,
        hostname,
        domain: hostname.replace(/^www\./, ''),
        getBaseRules: true,
        getRulesFromHostname: true,
        getRulesFromDOM: false,
        getInjectionRules: false,
        getExtendedRules: false,
      });
      return {
        styles: res.styles || '',
        allowed: false,
      };
    } catch {
      return { styles: '', allowed: false };
    }
  }

  extractNativeRulePack(settings: AdBlockEngineSettings): ExtractedNativeRulePack {
    const blockedDomains = new Set<string>();
    const trackerDomains = new Set<string>();
    const exceptionDomains = new Set<string>([
      'challenges.cloudflare.com',
      'accounts.google.com',
      'checkout.stripe.com',
      'js.stripe.com',
      'app.midtrans.com',
      'app.sandbox.midtrans.com',
    ]);
    const urlPatterns = new Set<string>();
    const importantPatterns = new Set<string>();
    const genericCosmeticSelectors = new Set<string>();
    const domainCosmeticRules: Record<string, Set<string>> = {};
    const cosmeticExceptionRules: Record<string, Set<string>> = {};

    const parseRawTextIntoSets = (text: string, isTrackerList: boolean) => {
      const lines = text.split(/\r?\n/);
      for (let i = 0; i < lines.length; i++) {
        const line = lines[i].trim();
        if (!line || line.startsWith('!') || line.startsWith('[')) continue;

        // Cosmetic exception rule: domain#@#selector
        const excCosmeticIdx = line.indexOf('#@#');
        if (excCosmeticIdx !== -1) {
          const domPart = line.slice(0, excCosmeticIdx).trim();
          const selector = line.slice(excCosmeticIdx + 3).trim();
          if (domPart && selector) {
            for (const d of domPart.split(',')) {
              const clean = d.trim().toLowerCase().replace(/^www\./, '');
              if (clean && !clean.startsWith('~')) {
                if (!cosmeticExceptionRules[clean]) cosmeticExceptionRules[clean] = new Set();
                if (cosmeticExceptionRules[clean].size < 60) {
                  cosmeticExceptionRules[clean].add(selector);
                }
              }
            }
          }
          continue;
        }

        // Cosmetic hiding rule: [domains]##selector
        const cosmeticIdx = line.indexOf('##');
        if (cosmeticIdx !== -1 && !line.includes('#?#') && !line.includes('##+js')) {
          const domPart = line.slice(0, cosmeticIdx).trim();
          const selector = line.slice(cosmeticIdx + 2).trim();
          if (!selector || selector.length > 140) continue;
          if (!domPart) {
            if (genericCosmeticSelectors.size < 350) {
              genericCosmeticSelectors.add(selector);
            }
          } else {
            for (const d of domPart.split(',')) {
              const clean = d.trim().toLowerCase().replace(/^www\./, '');
              if (clean && !clean.startsWith('~')) {
                if (!domainCosmeticRules[clean]) domainCosmeticRules[clean] = new Set();
                if (domainCosmeticRules[clean].size < 80) {
                  domainCosmeticRules[clean].add(selector);
                }
              }
            }
          }
          continue;
        }

        // Network rule extraction for native fast-path HashSet/pattern matchers
        const isException = line.startsWith('@@');
        const body = isException ? line.slice(2) : line;
        const optIdx = body.indexOf('$');
        const patternPart = (optIdx >= 0 ? body.slice(0, optIdx) : body).trim();
        const optionsPart = (optIdx >= 0 ? body.slice(optIdx + 1) : '').toLowerCase();
        const isImportant = optionsPart.includes('important');

        if (patternPart.startsWith('||')) {
          const rest = patternPart.slice(2);
          const sepIdx = rest.search(/[\/^*]/);
          const host = (sepIdx >= 0 ? rest.slice(0, sepIdx) : rest).toLowerCase().replace(/^www\./, '');
          const afterHost = sepIdx >= 0 ? rest.slice(sepIdx) : '';

          if (host && host.includes('.') && !host.includes('*') && (!afterHost || afterHost === '^')) {
            if (isException) {
              if (exceptionDomains.size < 500) exceptionDomains.add(host);
            } else if (isTrackerList) {
              if (trackerDomains.size < 5000) trackerDomains.add(host);
            } else {
              if (blockedDomains.size < 8000) blockedDomains.add(host);
            }
            if (isImportant && importantPatterns.size < 250) {
              importantPatterns.add(host);
            }
            continue;
          }
        }

        if (!isException && patternPart.startsWith('/') && !patternPart.endsWith('/') && patternPart.length >= 6) {
          const cleanPattern = patternPart.replace(/[\^*]+$/g, '').replace(/[*^]/g, '');
          if (cleanPattern.length >= 5) {
            if (isImportant && importantPatterns.size < 250) {
              importantPatterns.add(cleanPattern);
            } else if (urlPatterns.size < 400) {
              urlPatterns.add(cleanPattern);
            }
          }
        }
      }
    };

    for (const entry of this.entries) {
      if (!entry.enabled) continue;
      const isTracker = entry.category === 'tracking';
      if (!isTracker && !settings.adBlockingEnabled) continue;
      if (isTracker && !settings.trackerBlockingEnabled && !settings.strictTrackingProtection) continue;

      const text = this.listTextCache.get(entry.id) || BUNDLED_FILTER_RULES_BY_LIST[entry.id];
      if (text) {
        parseRawTextIntoSets(text, isTracker);
      }
    }

    const domainCosmeticObj: Record<string, string[]> = {};
    for (const [k, v] of Object.entries(domainCosmeticRules)) {
      domainCosmeticObj[k] = Array.from(v);
    }
    const cosmeticExceptionObj: Record<string, string[]> = {};
    for (const [k, v] of Object.entries(cosmeticExceptionRules)) {
      cosmeticExceptionObj[k] = Array.from(v);
    }

    return {
      blockedDomains: Array.from(blockedDomains),
      trackerDomains: Array.from(trackerDomains),
      exceptionDomains: Array.from(exceptionDomains),
      urlPatterns: Array.from(urlPatterns),
      importantPatterns: Array.from(importantPatterns),
      genericCosmeticSelectors: Array.from(genericCosmeticSelectors),
      domainCosmeticRules: domainCosmeticObj,
      cosmeticExceptionRules: cosmeticExceptionObj,
      perSiteExceptions: settings.perSiteExceptions.map(normalizeSiteExceptionDomain).filter(Boolean),
    };
  }

  async extractNativeRulePackAsync(settings: AdBlockEngineSettings): Promise<ExtractedNativeRulePack> {
    const lists: Array<{ text: string; isTracker: boolean }> = [];
    for (const entry of this.entries) {
      if (!entry.enabled) continue;
      const isTracker = entry.category === 'tracking';
      const text = this.listTextCache.get(entry.id) || BUNDLED_FILTER_RULES_BY_LIST[entry.id];
      if (text) {
        lists.push({ text, isTracker });
      }
    }

    const workerPack = await this.runWorkerTask<ExtractedNativeRulePack>({
      type: 'extract_native_pack',
      lists,
      adBlockingEnabled: settings.adBlockingEnabled,
      trackerEnabled: settings.trackerBlockingEnabled || settings.strictTrackingProtection,
      perSiteExceptions: settings.perSiteExceptions,
    });
    if (workerPack && Array.isArray(workerPack.blockedDomains)) {
      return {
        blockedDomains: workerPack.blockedDomains,
        trackerDomains: workerPack.trackerDomains,
        exceptionDomains: workerPack.exceptionDomains,
        urlPatterns: workerPack.urlPatterns,
        importantPatterns: workerPack.importantPatterns,
        genericCosmeticSelectors: workerPack.genericCosmeticSelectors,
        domainCosmeticRules: workerPack.domainCosmeticRules,
        cosmeticExceptionRules: workerPack.cosmeticExceptionRules,
        perSiteExceptions: workerPack.perSiteExceptions,
      };
    }

    await yieldToEventLoop();
    return this.extractNativeRulePack(settings);
  }
}

export const sharedFilterListManager = new FilterListManager();
