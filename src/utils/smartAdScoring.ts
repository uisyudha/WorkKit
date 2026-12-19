import type {
  AdBlockDiagnosticEvent,
  AdBlockEngineSettings,
  RedirectProtectionLevel,
} from '../types';
import {
  getRegistrableDomain,
  isAdOrTrackerUrl,
  isCloudflareChallengeResource,
  isOAuthOrAuthUrl,
} from './adShield';
import { isHostAllowlisted, type NetworkEvaluationResult } from './filterListManager';
import { sanitizeDiagnosticMessage, sanitizeUrlForLog } from './websiteCompatibilityDiagnostics';

export interface SmartScoringWeights {
  knownAdDomain: 50;
  filterListMatch: 50;
  thirdPartyIframe: 15;
  fixedOrStickyPosition: 10;
  highZIndex: 10;
  adCssSelector: 20;
  trackerOrPixelUrl: 40;
  suspiciousPopupBehavior: 30;
  normalFirstPartyContent: -30;
}

export const SMART_SCORING_WEIGHTS: SmartScoringWeights = {
  knownAdDomain: 50,
  filterListMatch: 50,
  thirdPartyIframe: 15,
  fixedOrStickyPosition: 10,
  highZIndex: 10,
  adCssSelector: 20,
  trackerOrPixelUrl: 40,
  suspiciousPopupBehavior: 30,
  normalFirstPartyContent: -30,
};

export interface SmartScoreResult {
  score: number;
  confidence: 'allow' | 'low' | 'medium' | 'high';
  shouldBlockOrHide: boolean;
  requiresMultiSignalCorroboration: boolean;
  signals: string[];
}

export interface NetworkScoreInput {
  url: string;
  pageUrl?: string;
  resourceType?: string;
  filterResult?: NetworkEvaluationResult;
  suspiciousPopupBehavior?: boolean;
  settings: AdBlockEngineSettings;
}

export function scoreNetworkRequest(input: NetworkScoreInput): SmartScoreResult {
  const { url, pageUrl = '', resourceType = 'other', filterResult, suspiciousPopupBehavior, settings } = input;
  let hostname = '';
  let pageHost = '';
  try {
    hostname = new URL(url).hostname.toLowerCase();
  } catch {
    hostname = '';
  }
  try {
    pageHost = pageUrl ? new URL(pageUrl).hostname.toLowerCase() : '';
  } catch {
    pageHost = '';
  }

  if (pageHost && isHostAllowlisted(pageHost, settings.perSiteExceptions)) {
    return {
      score: 0,
      confidence: 'allow',
      shouldBlockOrHide: false,
      requiresMultiSignalCorroboration: false,
      signals: ['per-site-allowlist'],
    };
  }

  if (isCloudflareChallengeResource(url)) {
    return {
      score: 0,
      confidence: 'allow',
      shouldBlockOrHide: false,
      requiresMultiSignalCorroboration: false,
      signals: ['cloudflare-challenge-exception'],
    };
  }

  if (filterResult?.allowedByException) {
    return {
      score: 0,
      confidence: 'allow',
      shouldBlockOrHide: false,
      requiresMultiSignalCorroboration: false,
      signals: ['filter-exception'],
    };
  }

  let score = 0;
  const signals: string[] = [];

  if (filterResult?.blocked) {
    if (filterResult.category === 'tracker') {
      score += SMART_SCORING_WEIGHTS.trackerOrPixelUrl + 20;
      signals.push('tracker-filter-match');
    } else {
      score += SMART_SCORING_WEIGHTS.filterListMatch;
      signals.push('ad-filter-match');
    }
  } else if (isAdOrTrackerUrl(url)) {
    score += SMART_SCORING_WEIGHTS.knownAdDomain;
    signals.push('known-ad-domain');
  }

  const isSameOrigin = pageUrl && getRegistrableDomain(pageUrl) === getRegistrableDomain(url);
  if ((resourceType === 'sub_frame' || resourceType === 'subFrame' || resourceType === 'subdocument') && !isSameOrigin && pageUrl) {
    score += SMART_SCORING_WEIGHTS.thirdPartyIframe;
    signals.push('third-party-iframe');
  } else if (isSameOrigin && !filterResult?.blocked) {
    score += SMART_SCORING_WEIGHTS.normalFirstPartyContent;
    signals.push('first-party-content');
  }

  if (suspiciousPopupBehavior) {
    score += SMART_SCORING_WEIGHTS.suspiciousPopupBehavior;
    signals.push('suspicious-popup-behavior');
  }

  if (!settings.smartScoringEnabled) {
    const basicBlocked = Boolean(filterResult?.blocked);
    return {
      score: basicBlocked ? 50 : 0,
      confidence: basicBlocked ? 'medium' : 'low',
      shouldBlockOrHide: basicBlocked,
      requiresMultiSignalCorroboration: false,
      signals,
    };
  }

  const confidence: SmartScoreResult['confidence'] =
    score >= 75 ? 'high' : score >= 50 ? 'medium' : 'low';

  return {
    score,
    confidence,
    shouldBlockOrHide: score >= 50,
    requiresMultiSignalCorroboration: false,
    signals,
  };
}

export interface DomElementSignals {
  matchesAdSelector?: boolean;
  hasThirdPartyAdIframe?: boolean;
  hasKnownAdDomainInUrl?: boolean;
  isFixedOrSticky?: boolean;
  hasHighZIndex?: boolean;
  hasSuspiciousPopupOrClickTrap?: boolean;
  isLegitimateModalOrPlayerControl?: boolean;
  isFirstPartyContent?: boolean;
}

export function scoreDomCandidateSignals(signals: DomElementSignals): SmartScoreResult {
  if (signals.isLegitimateModalOrPlayerControl) {
    return {
      score: -30,
      confidence: 'allow',
      shouldBlockOrHide: false,
      requiresMultiSignalCorroboration: false,
      signals: ['legitimate-ui-or-player'],
    };
  }

  let score = 0;
  const activeSignals: string[] = [];

  if (signals.hasKnownAdDomainInUrl) {
    score += SMART_SCORING_WEIGHTS.knownAdDomain;
    activeSignals.push('known-ad-domain');
  }
  if (signals.matchesAdSelector) {
    score += SMART_SCORING_WEIGHTS.adCssSelector;
    activeSignals.push('ad-css-selector');
  }
  if (signals.hasThirdPartyAdIframe) {
    score += SMART_SCORING_WEIGHTS.thirdPartyIframe;
    activeSignals.push('third-party-iframe');
  }
  if (signals.isFixedOrSticky) {
    score += SMART_SCORING_WEIGHTS.fixedOrStickyPosition;
    activeSignals.push('fixed-or-sticky');
  }
  if (signals.hasHighZIndex) {
    score += SMART_SCORING_WEIGHTS.highZIndex;
    activeSignals.push('high-z-index');
  }
  if (signals.hasSuspiciousPopupOrClickTrap) {
    score += SMART_SCORING_WEIGHTS.suspiciousPopupBehavior;
    activeSignals.push('popup-or-trap-behavior');
  }
  if (signals.isFirstPartyContent) {
    score += SMART_SCORING_WEIGHTS.normalFirstPartyContent;
    activeSignals.push('first-party-content');
  }

  // Strictly prevent hiding generic fixed/high-z overlays without ad/trap corroboration
  const onlyLayoutSignals =
    activeSignals.length > 0 &&
    activeSignals.every((s) => s === 'fixed-or-sticky' || s === 'high-z-index');

  const confidence: SmartScoreResult['confidence'] =
    score >= 75 ? 'high' : score >= 50 ? 'medium' : 'low';

  return {
    score,
    confidence,
    shouldBlockOrHide: !onlyLayoutSignals && score >= 50,
    requiresMultiSignalCorroboration: onlyLayoutSignals,
    signals: activeSignals,
  };
}

export interface RedirectEvaluationInput {
  tabId: string;
  previousUrl: string;
  destinationUrl: string;
  initiator?: 'http-auto' | 'js-location' | 'meta-refresh' | 'click' | 'link';
  userGesture: boolean;
  level: RedirectProtectionLevel;
  perSiteExceptions: string[];
  nowMs?: number;
}

export interface RedirectContextRecord {
  previousUrl: string;
  destinationUrl: string;
  initiator: string;
  userGesture: boolean;
  redirectCount: number;
  timestamp: number;
}

export interface RedirectEvaluationResult {
  blocked: boolean;
  reason: string;
  rule: string;
  context: RedirectContextRecord;
}

const PAYMENT_OR_AUTH_HOST_KEYWORDS = [
  'accounts.google.',
  'appleid.apple.',
  'login.microsoftonline.',
  'login.live.',
  'auth0.',
  'okta.',
  'stripe.com',
  'paypal.com',
  'midtrans.com',
  'xendit.co',
  'doku.com',
  'gopay',
  'ovo.id',
  'dana.id',
  'shopeepay',
  'challenges.cloudflare.com',
  'bpjs-kesehatan.go.id',
];

const AD_REDIRECTOR_PATH_PATTERNS = [
  /\/afu\.php/i,
  /\/apu\.php/i,
  /\/popunder/i,
  /\/click\.php\?.*zone/i,
  /[?&](?:zoneid|ad_id|clickid)=/i,
];

export function isProtectedAuthOrPaymentFlow(rawUrl: string): boolean {
  if (!rawUrl) return false;
  if (isOAuthOrAuthUrl(rawUrl) || isCloudflareChallengeResource(rawUrl)) return true;
  try {
    const u = new URL(rawUrl);
    const host = u.hostname.toLowerCase();
    const path = u.pathname.toLowerCase();
    if (PAYMENT_OR_AUTH_HOST_KEYWORDS.some((kw) => host.includes(kw))) return true;
    if (/(\/checkout|\/payment|\/pay\/|\/3ds|\/verify|\/callback|\/sso)/i.test(path)) return true;
    return false;
  } catch {
    return false;
  }
}

function isSearchEngineUrl(rawUrl: string): boolean {
  if (!rawUrl) return false;
  try {
    const u = new URL(rawUrl);
    const h = u.hostname.toLowerCase().replace(/^www\./, '');
    if (h === 'google.com' || h.startsWith('google.') || h.includes('.google.')) {
      return (
        !h.startsWith('adservice.') &&
        !h.startsWith('pagead') &&
        !h.startsWith('googlesyndication') &&
        !h.startsWith('googletagmanager') &&
        !h.startsWith('googleadservices')
      );
    }
    return (
      h === 'bing.com' ||
      h.endsWith('.bing.com') ||
      h === 'duckduckgo.com' ||
      h.endsWith('.duckduckgo.com') ||
      h === 'search.yahoo.com' ||
      h.endsWith('.search.yahoo.com') ||
      h === 'yandex.com' ||
      h === 'yandex.ru' ||
      h === 'ecosia.org' ||
      h === 'startpage.com' ||
      h === 'search.brave.com'
    );
  } catch {
    return false;
  }
}

export class RedirectGuard {
  private readonly contextByTab = new Map<string, RedirectContextRecord>();

  clearTab(tabId: string): void {
    this.contextByTab.delete(tabId);
  }

  clearAll(): void {
    this.contextByTab.clear();
  }

  getTabContext(tabId: string): RedirectContextRecord | null {
    return this.contextByTab.get(tabId) ?? null;
  }

  evaluateRedirect(input: RedirectEvaluationInput): RedirectEvaluationResult {
    const now = input.nowMs ?? Date.now();
    const prev = this.contextByTab.get(input.tabId);
    const sameBurstWindow = prev && now - prev.timestamp <= 4000;
    const redirectCount = sameBurstWindow ? prev.redirectCount + 1 : 1;

    const context: RedirectContextRecord = {
      previousUrl: input.previousUrl,
      destinationUrl: input.destinationUrl,
      initiator: input.initiator ?? 'http-auto',
      userGesture: input.userGesture,
      redirectCount,
      timestamp: now,
    };
    this.contextByTab.set(input.tabId, context);

    if (input.level === 'off') {
      return {
        blocked: false,
        reason: 'Redirect protection is turned off.',
        rule: 'redirect-off',
        context,
      };
    }

    // Never interfere with login, SSO, payment, or Cloudflare challenges
    if (isProtectedAuthOrPaymentFlow(input.destinationUrl) || isProtectedAuthOrPaymentFlow(input.previousUrl)) {
      return {
        blocked: false,
        reason: 'Protected login, payment, or Cloudflare challenge redirect preserved.',
        rule: 'auth-or-payment-exception',
        context,
      };
    }

    try {
      const sourceHost = input.previousUrl ? new URL(input.previousUrl).hostname : '';
      if (sourceHost && isHostAllowlisted(sourceHost, input.perSiteExceptions)) {
        return {
          blocked: false,
          reason: `Source host ${sourceHost} is in site exceptions.`,
          rule: 'site-exception',
          context,
        };
      }
    } catch {
      // ignore
    }

    // Always block redirects directly into known ad/tracker networks or AdSpyglass redirector endpoints
    if (
      !isSearchEngineUrl(input.destinationUrl) &&
      (isAdOrTrackerUrl(input.destinationUrl, true) ||
        AD_REDIRECTOR_PATH_PATTERNS.some((re) => re.test(input.destinationUrl)))
    ) {
      return {
        blocked: true,
        reason: 'Redirect targets a known advertising or redirector endpoint.',
        rule: 'ad-redirector-blocked',
        context,
      };
    }

    // Allow legitimate non-ad outbound redirects originating from search engines (e.g. google.com/url)
    if (isSearchEngineUrl(input.previousUrl) && redirectCount <= 5) {
      return {
        blocked: false,
        reason: 'Search engine outbound redirect preserved.',
        rule: 'search-engine-outbound-allowed',
        context,
      };
    }

    const srcDomain = getRegistrableDomain(input.previousUrl);
    const dstDomain = getRegistrableDomain(input.destinationUrl);
    const isCrossDomain = Boolean(srcDomain && dstDomain && srcDomain !== dstDomain);

    if (isCrossDomain && !input.userGesture && (input.initiator === 'js-location' || input.initiator === 'meta-refresh')) {
      return {
        blocked: true,
        reason: `Automatic cross-domain ${input.initiator} redirect blocked without user gesture.`,
        rule: `auto-${input.initiator}-blocked`,
        context,
      };
    }

    if (isCrossDomain && !input.userGesture && redirectCount >= 3) {
      return {
        blocked: true,
        reason: 'Rapid automatic cross-domain redirect chain blocked.',
        rule: 'auto-redirect-chain-blocked',
        context,
      };
    }

    if (input.level === 'strict' && isCrossDomain && input.initiator !== 'link' && !input.userGesture) {
      return {
        blocked: true,
        reason: 'Strict redirect protection blocked cross-domain non-gestured navigation.',
        rule: 'strict-cross-domain-blocked',
        context,
      };
    }

    return {
      blocked: false,
      reason: 'Redirect allowed.',
      rule: 'allowed',
      context,
    };
  }
}

export class AdBlockDiagnosticsStore {
  private events: AdBlockDiagnosticEvent[] = [];
  private readonly maxEvents = 120;

  record(
    event: Omit<AdBlockDiagnosticEvent, 'id' | 'timestamp' | 'redactedUrl' | 'domain'> & {
      rawUrl: string;
      enabled: boolean;
    }
  ): AdBlockDiagnosticEvent | null {
    if (!event.enabled) return null;

    let domain = '';
    try {
      domain = new URL(event.rawUrl).hostname.toLowerCase();
    } catch {
      domain = 'page';
    }

    const isPrivate = Boolean(event.isPrivateSession);
    const entry: AdBlockDiagnosticEvent = {
      id: `ab_diag_${Date.now()}_${Math.random().toString(36).slice(2, 6)}`,
      kind: event.kind,
      category: event.category,
      domain: isPrivate ? '[private-host]' : domain,
      redactedUrl: isPrivate ? '[private-session-url]' : sanitizeUrlForLog(event.rawUrl),
      resourceType: event.resourceType || 'other',
      matchedRule: sanitizeDiagnosticMessage(event.matchedRule || 'heuristic'),
      reason: sanitizeDiagnosticMessage(event.reason || ''),
      confidenceScore: event.confidenceScore,
      selector: event.selector,
      isPrivateSession: isPrivate,
      timestamp: new Date().toLocaleTimeString('en-US', { hour12: false }),
    };

    this.events.unshift(entry);
    if (this.events.length > this.maxEvents) {
      this.events.length = this.maxEvents;
    }
    return entry;
  }

  getEvents(): AdBlockDiagnosticEvent[] {
    return [...this.events];
  }

  clear(): void {
    this.events = [];
  }
}

export const sharedRedirectGuard = new RedirectGuard();
export const sharedAdBlockDiagnostics = new AdBlockDiagnosticsStore();
