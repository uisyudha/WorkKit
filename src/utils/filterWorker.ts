import { FiltersEngine } from '@ghostery/adblocker';

export type FilterWorkerRequest =
  | {
      id: number;
      type: 'validate_and_verify';
      rawText: string;
      maxBytes: number;
    }
  | {
      id: number;
      type: 'extract_native_pack';
      lists: Array<{ text: string; isTracker: boolean }>;
      adBlockingEnabled: boolean;
      trackerEnabled: boolean;
      perSiteExceptions: string[];
    };

export type FilterWorkerResponse =
  | {
      id: number;
      type: 'validate_and_verify';
      valid: boolean;
      reason?: string;
      ruleCount: number;
      version: string;
    }
  | {
      id: number;
      type: 'extract_native_pack';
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
  | {
      id: number;
      type: 'error';
      error: string;
    };

function normalizeSiteDomain(input: string): string {
  const cleaned = input.trim().toLowerCase();
  if (!cleaned) return '';
  try {
    const url = cleaned.includes('://') ? new URL(cleaned) : new URL(`https://${cleaned}`);
    return url.hostname.replace(/^www\./, '');
  } catch {
    return cleaned.replace(/^https?:\/\//i, '').replace(/^www\./, '').split('/')[0] || '';
  }
}

function validateAndVerify(rawText: string, maxBytes: number): {
  valid: boolean;
  reason?: string;
  ruleCount: number;
  version: string;
} {
  if (!rawText || typeof rawText !== 'string') {
    return { valid: false, reason: 'Filter response is empty', ruleCount: 0, version: '' };
  }
  const byteLength =
    rawText.length > maxBytes
      ? rawText.length
      : new TextEncoder().encode(rawText).byteLength;
  if (byteLength > maxBytes) {
    const limitMb = Math.round(maxBytes / (1024 * 1024));
    return {
      valid: false,
      reason: `Filter payload exceeds ${limitMb} MB limit`,
      ruleCount: 0,
      version: '',
    };
  }

  const head = rawText.slice(0, 600).trim().toLowerCase();
  if (
    head.startsWith('<!doctype html') ||
    head.startsWith('<html') ||
    head.includes('<script') ||
    head.includes('<body')
  ) {
    return {
      valid: false,
      reason: 'Rejected HTML or script payload instead of plain-text filter list',
      ruleCount: 0,
      version: '',
    };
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
      ruleCount++;
    } else if (line.includes('##') || line.includes('#@#') || line.includes('#?#')) {
      ruleCount++;
    }
  }

  if (ruleCount < 10) {
    return {
      valid: false,
      reason: 'Filter list contains too few valid filter rules',
      ruleCount,
      version,
    };
  }

  // Dry-parse integrity check off the main UI thread so corrupted rules cannot freeze WebView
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

  return {
    valid: true,
    ruleCount,
    version: version || new Date().toISOString().slice(0, 10),
  };
}

function extractNativeRulePackInWorker(
  lists: Array<{ text: string; isTracker: boolean }>,
  adBlockingEnabled: boolean,
  trackerEnabled: boolean,
  perSiteExceptions: string[]
) {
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

  for (const item of lists) {
    if (!item.isTracker && !adBlockingEnabled) continue;
    if (item.isTracker && !trackerEnabled) continue;
    const lines = item.text.split(/\r?\n/);
    for (let i = 0; i < lines.length; i++) {
      const line = lines[i].trim();
      if (!line || line.startsWith('!') || line.startsWith('[')) continue;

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

      const isException = line.startsWith('@@');
      const body = isException ? line.slice(2) : line;
      const optIdx = body.indexOf('$');
      const patternPart = (optIdx >= 0 ? body.slice(0, optIdx) : body).trim();
      const optionsPart = (optIdx >= 0 ? body.slice(optIdx + 1) : '').toLowerCase();
      const isImportant = optionsPart.includes('important');

      if (patternPart.startsWith('||')) {
        const rest = patternPart.slice(2);
        const sepIdx = rest.search(/[\/^*]/);
        const host = (sepIdx >= 0 ? rest.slice(0, sepIdx) : rest)
          .toLowerCase()
          .replace(/^www\./, '');
        const afterHost = sepIdx >= 0 ? rest.slice(sepIdx) : '';

        if (host && host.includes('.') && !host.includes('*') && (!afterHost || afterHost === '^')) {
          if (isException) {
            if (exceptionDomains.size < 500) exceptionDomains.add(host);
          } else if (item.isTracker) {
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

      if (
        !isException &&
        patternPart.startsWith('/') &&
        !patternPart.endsWith('/') &&
        patternPart.length >= 6
      ) {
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
    perSiteExceptions: perSiteExceptions.map(normalizeSiteDomain).filter(Boolean),
  };
}

self.addEventListener('message', (event: MessageEvent<FilterWorkerRequest>) => {
  const msg = event.data;
  if (!msg) return;
  try {
    if (msg.type === 'validate_and_verify') {
      const result = validateAndVerify(msg.rawText, msg.maxBytes);
      const response: FilterWorkerResponse = {
        id: msg.id,
        type: 'validate_and_verify',
        ...result,
      };
      self.postMessage(response);
    } else if (msg.type === 'extract_native_pack') {
      const pack = extractNativeRulePackInWorker(
        msg.lists,
        msg.adBlockingEnabled,
        msg.trackerEnabled,
        msg.perSiteExceptions
      );
      const response: FilterWorkerResponse = {
        id: msg.id,
        type: 'extract_native_pack',
        ...pack,
      };
      self.postMessage(response);
    }
  } catch (err) {
    const response: FilterWorkerResponse = {
      id: msg.id,
      type: 'error',
      error: err instanceof Error ? err.message : 'Filter worker error',
    };
    self.postMessage(response);
  }
});
