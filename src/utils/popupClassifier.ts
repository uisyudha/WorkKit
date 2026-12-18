import type { BrowserTabItem, PopupHandlingMode } from '../types';
import {
  evaluateUrlShield,
  getRegistrableDomain,
  isCloudflareChallengeResource,
  isOAuthOrAuthUrl,
  isSameSiteOrTrusted,
} from './adShield';

export type PopupDecision = 'BLOCK' | 'IGNORE' | 'ALLOW';

export interface PopupClassificationInput {
  sourceTabId: string;
  sourceUrl: string;
  destinationUrl: string;
  userGesture: boolean;
  popupOrigin?: string;
  redirectChain?: string[];
  openTabs: Pick<BrowserTabItem, 'id' | 'url' | 'openerTabId'>[];
  manualNewTab?: boolean;
  nowMs?: number;
  adShieldEnabled?: boolean;
  popupProtectionEnabled?: boolean;
  popupHandlingMode?: PopupHandlingMode;
  duplicateTabProtectionEnabled?: boolean;
  cloudflareChallengeExceptionEnabled?: boolean;
}

export interface PopupClassificationResult {
  decision: PopupDecision;
  rule:
    | 'manual-new-tab'
    | 'protection-disabled'
    | 'invalid-destination'
    | 'no-user-gesture'
    | 'external-intent'
    | 'ad-domain'
    | 'same-page-popup'
    | 'duplicate-tab'
    | 'rate-limited'
    | 'redirect-chain-blocked'
    | 'cross-domain-popup'
    | 'trusted-auth-popup'
    | 'same-site-navigation';
  reason: string;
  normalizedSourceUrl: string;
  normalizedDestinationUrl: string;
  urlSimilarity: number;
  targetDomain: string;
  canUserOverride: boolean;
  suppressToast: boolean;
}

const NOISE_QUERY_PARAMS = new Set([
  'utm_source',
  'utm_medium',
  'utm_campaign',
  'utm_term',
  'utm_content',
  'fbclid',
  'gclid',
  'mc_cid',
  'mc_eid',
  '_ga',
]);

/**
 * Normalizes a URL for same-page and duplicate-tab comparisons while
 * preserving meaningful routing/video query params (e.g. ?v=, ?ep=, ?id=).
 */
export function normalizeUrl(rawUrl: string): string {
  const trimmed = (rawUrl || '').trim();
  if (!trimmed) return '';
  try {
    const parsed = new URL(trimmed);
    const protocol = parsed.protocol.toLowerCase();
    const hostname = parsed.hostname.toLowerCase();
    const port =
      (protocol === 'http:' && parsed.port === '80') ||
      (protocol === 'https:' && parsed.port === '443')
        ? ''
        : parsed.port;

    let pathname = parsed.pathname || '/';
    if (pathname.length > 1 && pathname.endsWith('/')) {
      pathname = pathname.replace(/\/+$/, '') || '/';
    }

    const retainedEntries: Array<[string, string]> = [];
    parsed.searchParams.forEach((value, key) => {
      if (!NOISE_QUERY_PARAMS.has(key.toLowerCase())) {
        retainedEntries.push([key, value]);
      }
    });
    retainedEntries.sort((a, b) => a[0].localeCompare(b[0]) || a[1].localeCompare(b[1]));
    const search = retainedEntries.length
      ? `?${retainedEntries.map(([k, v]) => `${encodeURIComponent(k)}=${encodeURIComponent(v)}`).join('&')}`
      : '';

    const hostWithPort = port ? `${hostname}:${port}` : hostname;
    return `${protocol}//${hostWithPort}${pathname}${search}`;
  } catch {
    return trimmed.replace(/#.*$/, '').replace(/\/+$/, '').toLowerCase();
  }
}

export function computeUrlSimilarity(urlA: string, urlB: string): number {
  const normA = normalizeUrl(urlA);
  const normB = normalizeUrl(urlB);
  if (!normA || !normB) return 0;
  if (normA === normB) return 1;

  try {
    const a = new URL(normA);
    const b = new URL(normB);
    let score = 0;
    if (getRegistrableDomain(normA) === getRegistrableDomain(normB)) {
      score += 0.45;
    }
    if (a.hostname === b.hostname) {
      score += 0.15;
    }
    if (a.pathname === b.pathname) {
      score += 0.3;
    } else if (
      a.pathname !== '/' &&
      b.pathname !== '/' &&
      (a.pathname.startsWith(b.pathname) || b.pathname.startsWith(a.pathname))
    ) {
      score += 0.15;
    }
    return Math.min(0.99, Number(score.toFixed(2)));
  } catch {
    return 0;
  }
}

export function isDuplicateTab(
  candidateUrl: string,
  openTabs: Pick<BrowserTabItem, 'id' | 'url' | 'openerTabId'>[],
  sourceTabId?: string,
  allowManualNewTab = false
): boolean {
  if (allowManualNewTab) return false;
  const normalizedCandidate = normalizeUrl(candidateUrl);
  if (!normalizedCandidate) return false;

  return openTabs.some((tab) => {
    const normalizedTabUrl = normalizeUrl(tab.url);
    if (!normalizedTabUrl) return false;
    if (normalizedTabUrl !== normalizedCandidate) return false;
    if (sourceTabId && tab.id === sourceTabId) return true;
    return tab.openerTabId === sourceTabId || Boolean(normalizedTabUrl);
  });
}

export class PopupClassifier {
  private readonly popupTimestampsByTab = new Map<string, number[]>();
  private readonly lastAllowedNavByTab = new Map<string, { url: string; at: number }>();

  resetTab(tabId: string): void {
    this.popupTimestampsByTab.delete(tabId);
    this.lastAllowedNavByTab.delete(tabId);
  }

  private recordAndCheckRateLimit(tabId: string, nowMs: number): { limited: boolean; recentCount: number } {
    const history = this.popupTimestampsByTab.get(tabId) ?? [];
    const recent = history.filter((ts) => nowMs - ts <= 8000);
    const burst = recent.filter((ts) => nowMs - ts <= 2500);
    recent.push(nowMs);
    this.popupTimestampsByTab.set(tabId, recent.slice(-12));

    if (burst.length >= 2 || recent.length >= 4) {
      return { limited: true, recentCount: recent.length };
    }
    return { limited: false, recentCount: recent.length };
  }

  classify(input: PopupClassificationInput): PopupClassificationResult {
    const nowMs = input.nowMs ?? Date.now();
    const normalizedSource = normalizeUrl(input.sourceUrl);
    const rawDest = (input.destinationUrl || '').trim();
    const normalizedDest = normalizeUrl(rawDest);
    const targetDomain = getRegistrableDomain(rawDest);
    const similarity = computeUrlSimilarity(input.sourceUrl, rawDest);

    const adShieldEnabled = input.adShieldEnabled ?? true;
    const popupProtectionEnabled = input.popupProtectionEnabled ?? true;
    const popupHandlingMode = input.popupHandlingMode ?? 'block-suspicious';
    const duplicateTabProtectionEnabled = input.duplicateTabProtectionEnabled ?? true;
    const cfException = input.cloudflareChallengeExceptionEnabled ?? true;

    if (input.manualNewTab) {
      return {
        decision: 'ALLOW',
        rule: 'manual-new-tab',
        reason: 'Manual user new-tab action is always allowed.',
        normalizedSourceUrl: normalizedSource,
        normalizedDestinationUrl: normalizedDest,
        urlSimilarity: similarity,
        targetDomain,
        canUserOverride: false,
        suppressToast: true,
      };
    }

    if (!rawDest || rawDest === 'about:blank') {
      return {
        decision: 'IGNORE',
        rule: 'invalid-destination',
        reason: 'Empty or about:blank popup destination ignored.',
        normalizedSourceUrl: normalizedSource,
        normalizedDestinationUrl: normalizedDest,
        urlSimilarity: similarity,
        targetDomain,
        canUserOverride: false,
        suppressToast: true,
      };
    }

    // Evaluate redirect chain if supplied (max depth 5)
    const chain = (input.redirectChain ?? []).slice(0, 5);
    for (const hopUrl of chain) {
      const hopShield = evaluateUrlShield(hopUrl, {
        adShieldEnabled,
        cloudflareChallengeExceptionEnabled: cfException,
      });
      if (hopShield.blocked) {
        return {
          decision: 'BLOCK',
          rule: 'redirect-chain-blocked',
          reason: `Popup redirect chain contains blocked destination (${hopShield.reason}).`,
          normalizedSourceUrl: normalizedSource,
          normalizedDestinationUrl: normalizedDest,
          urlSimilarity: similarity,
          targetDomain,
          canUserOverride: false,
          suppressToast: false,
        };
      }
    }

    // Rule B: Ad-domain & external intent protection runs even when popup rules are relaxed
    const destShield = evaluateUrlShield(rawDest, {
      adShieldEnabled,
      cloudflareChallengeExceptionEnabled: cfException,
    });
    if (destShield.blocked) {
      const rule = destShield.reason === 'external-intent' ? 'external-intent' : 'ad-domain';
      return {
        decision: 'BLOCK',
        rule,
        reason: `Destination blocked by shield (${destShield.reason}).`,
        normalizedSourceUrl: normalizedSource,
        normalizedDestinationUrl: normalizedDest,
        urlSimilarity: similarity,
        targetDomain,
        canUserOverride: false,
        suppressToast: false,
      };
    }

    if (!popupProtectionEnabled) {
      return {
        decision: 'ALLOW',
        rule: 'protection-disabled',
        reason: 'Popup protection setting is disabled.',
        normalizedSourceUrl: normalizedSource,
        normalizedDestinationUrl: normalizedDest,
        urlSimilarity: similarity,
        targetDomain,
        canUserOverride: false,
        suppressToast: true,
      };
    }

    // Rate-limit rapid popup bursts from the same source tab first
    const rate = this.recordAndCheckRateLimit(input.sourceTabId || 'default', nowMs);
    if (rate.limited) {
      return {
        decision: 'BLOCK',
        rule: 'rate-limited',
        reason: 'Multiple rapid popups triggered in a short interval.',
        normalizedSourceUrl: normalizedSource,
        normalizedDestinationUrl: normalizedDest,
        urlSimilarity: similarity,
        targetDomain,
        canUserOverride: false,
        suppressToast: true,
      };
    }

    // Rule C: Same-page normalized URL popup (common click-play overlay hijack like javgg.net -> javgg.net)
    if (normalizedSource && normalizedDest && normalizedSource === normalizedDest) {
      return {
        decision: 'BLOCK',
        rule: 'same-page-popup',
        reason: 'Popup targets the exact same normalized page as the active tab.',
        normalizedSourceUrl: normalizedSource,
        normalizedDestinationUrl: normalizedDest,
        urlSimilarity: 1,
        targetDomain,
        canUserOverride: false,
        suppressToast: false,
      };
    }

    // Rule D: Duplicate open tab protection
    if (
      duplicateTabProtectionEnabled &&
      isDuplicateTab(rawDest, input.openTabs, input.sourceTabId, false)
    ) {
      return {
        decision: 'IGNORE',
        rule: 'duplicate-tab',
        reason: 'Destination URL is already open in an existing tab.',
        normalizedSourceUrl: normalizedSource,
        normalizedDestinationUrl: normalizedDest,
        urlSimilarity: similarity,
        targetDomain,
        canUserOverride: false,
        suppressToast: true,
      };
    }

    // Rule A: No user gesture -> block by default (do not block verified Cloudflare challenge frames)
    if (!input.userGesture && !(cfException && isCloudflareChallengeResource(rawDest))) {
      return {
        decision: 'BLOCK',
        rule: 'no-user-gesture',
        reason: 'Unsolicited popup attempted without direct user gesture.',
        normalizedSourceUrl: normalizedSource,
        normalizedDestinationUrl: normalizedDest,
        urlSimilarity: similarity,
        targetDomain,
        canUserOverride: false,
        suppressToast: false,
      };
    }

    // Legitimate OAuth / SSO login popup
    if (isOAuthOrAuthUrl(rawDest)) {
      this.lastAllowedNavByTab.set(input.sourceTabId, { url: normalizedDest, at: nowMs });
      return {
        decision: 'ALLOW',
        rule: 'trusted-auth-popup',
        reason: 'User-initiated authentication or challenge popup allowed.',
        normalizedSourceUrl: normalizedSource,
        normalizedDestinationUrl: normalizedDest,
        urlSimilarity: similarity,
        targetDomain,
        canUserOverride: false,
        suppressToast: true,
      };
    }

    // Same-site navigation to a DIFFERENT path with user gesture (with debounce against double-fire)
    if (isSameSiteOrTrusted(input.sourceUrl, rawDest)) {
      const last = this.lastAllowedNavByTab.get(input.sourceTabId);
      if (last && last.url === normalizedDest && nowMs - last.at < 1500) {
        return {
          decision: 'IGNORE',
          rule: 'duplicate-tab',
          reason: 'Duplicate popup request debounced within 1.5s.',
          normalizedSourceUrl: normalizedSource,
          normalizedDestinationUrl: normalizedDest,
          urlSimilarity: similarity,
          targetDomain,
          canUserOverride: false,
          suppressToast: true,
        };
      }
      this.lastAllowedNavByTab.set(input.sourceTabId, { url: normalizedDest, at: nowMs });
      return {
        decision: 'ALLOW',
        rule: 'same-site-navigation',
        reason: 'User-initiated same-site link to a distinct page.',
        normalizedSourceUrl: normalizedSource,
        normalizedDestinationUrl: normalizedDest,
        urlSimilarity: similarity,
        targetDomain,
        canUserOverride: false,
        suppressToast: true,
      };
    }

    // Cross-domain non-ad popup: block by default with user override unless mode allows trusted
    if (popupHandlingMode === 'allow-trusted') {
      return {
        decision: 'ALLOW',
        rule: 'cross-domain-popup',
        reason: 'Cross-domain user-gestured popup allowed by handling mode.',
        normalizedSourceUrl: normalizedSource,
        normalizedDestinationUrl: normalizedDest,
        urlSimilarity: similarity,
        targetDomain,
        canUserOverride: false,
        suppressToast: true,
      };
    }

    return {
      decision: 'BLOCK',
      rule: 'cross-domain-popup',
      reason: 'Cross-domain popup blocked by default; user may open manually.',
      normalizedSourceUrl: normalizedSource,
      normalizedDestinationUrl: normalizedDest,
      urlSimilarity: similarity,
      targetDomain,
      canUserOverride: true,
      suppressToast: false,
    };
  }
}

export const sharedPopupClassifier = new PopupClassifier();
