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

async function writeListToIdb(key: string, value: string): Promise<void> {
  if (!canUseIndexedDb()) return;
  try {
    const db = await openFilterDb();
    await new Promise<void>((resolve) => {
      const tx = db.transaction(FILTER_IDB_STORE, 'readwrite');
      const store = tx.objectStore(FILTER_IDB_STORE);
      store.put(value, key);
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
    // Ignore storage quota or private storage restrictions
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
  private lastAutoUpdateAttemptAt = 0;

  constructor() {
    this.loadMetadataFromStorage();
    for (const id of Object.keys(BUNDLED_FILTER_RULES_BY_LIST) as FilterListId[]) {
      this.listTextCache.set(id, BUNDLED_FILTER_RULES_BY_LIST[id]);
    }
    this.rebuildEnginesSync();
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
          status:
            saved.status === 'cached' || saved.status === 'bundled' || saved.status === 'error'
              ? saved.status
              : base.status,
          lastError: saved.lastError ?? null,
        };
      });
    } catch {
      // Ignore malformed stored metadata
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
    let restoredCached = false;
    for (const entry of this.entries) {
      const cached = await readListFromIdb(`list_${entry.id}`);
      if (cached) {
        const validation = validateDownloadedFilterText(cached);
        if (validation.valid) {
          this.listTextCache.set(entry.id, cached);
          entry.ruleCount = validation.ruleCount;
          entry.status = 'cached';
          restoredCached = true;
        }
      }
    }
    if (restoredCached) {
      this.rebuildEnginesSync();
    }
    this.initialized = true;
    return this.getEntries();
  }

  getEntries(): FilterListEntry[] {
    return this.entries.map((e) => ({ ...e }));
  }

  setListEnabled(id: FilterListId, enabled: boolean): FilterListEntry[] {
    this.entries = this.entries.map((entry) =>
      entry.id === id ? { ...entry, enabled } : entry
    );
    this.saveMetadataToStorage();
    this.rebuildEnginesSync();
    return this.getEntries();
  }

  async resetToBundledDefaults(): Promise<FilterListEntry[]> {
    this.entries = createInitialEntries();
    for (const id of Object.keys(BUNDLED_FILTER_RULES_BY_LIST) as FilterListId[]) {
      this.listTextCache.set(id, BUNDLED_FILTER_RULES_BY_LIST[id]);
      await deleteListFromIdb(`list_${id}`);
    }
    this.saveMetadataToStorage();
    this.rebuildEnginesSync();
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

  private rebuildEnginesSync(): void {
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
      this.combinedEngine = FiltersEngine.parse(Object.values(BUNDLED_FILTER_RULES_BY_LIST).join('\n'), parseConfig);
    }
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
  }> {
    const now = Date.now();
    if (!force && now - this.lastAutoUpdateAttemptAt < AUTO_UPDATE_COOLDOWN_MS) {
      return { updatedIds: [], failedIds: [], entries: this.getEntries() };
    }
    this.lastAutoUpdateAttemptAt = now;

    const updatedIds: FilterListId[] = [];
    const failedIds: Array<{ id: FilterListId; error: string }> = [];

    for (const entry of this.entries) {
      if (!entry.enabled) continue;
      entry.status = 'updating';
      entry.lastError = null;
      try {
        const rawText = await this.fetchFilterText(entry.id, entry.sourceUrl);
        const validation = validateDownloadedFilterText(rawText);
        if (!validation.valid) {
          throw new Error(validation.reason || 'Validation failed');
        }
        // Append critical bundled core safeguards so AdSpyglass/Cloudflare protections stay intact
        const mergedText = `${rawText}\n${BUNDLED_FILTER_RULES_BY_LIST[entry.id]}`;
        this.listTextCache.set(entry.id, mergedText);
        await writeListToIdb(`list_${entry.id}`, rawText);
        entry.version = validation.version || `updated-${new Date().toISOString().slice(0, 10)}`;
        entry.lastUpdated = Date.now();
        entry.ruleCount = validation.ruleCount;
        entry.status = 'cached';
        entry.lastError = null;
        updatedIds.push(entry.id);
      } catch (err) {
        const msg = err instanceof Error ? err.message : 'Download failed';
        entry.status = this.listTextCache.get(entry.id) ? 'cached' : 'bundled';
        entry.lastError = msg;
        failedIds.push({ id: entry.id, error: msg });
      }
    }

    this.saveMetadataToStorage();
    if (updatedIds.length > 0) {
      this.rebuildEnginesSync();
    }
    return {
      updatedIds,
      failedIds,
      entries: this.getEntries(),
    };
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
}

export const sharedFilterListManager = new FilterListManager();
