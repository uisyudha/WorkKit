import assert from 'node:assert/strict';
import {
  DEFAULT_ADBLOCK_ENGINE_SETTINGS,
  FilterListManager,
  isTrustedFilterListUrl,
  stripStrictTrackingParams,
  validateDownloadedFilterText,
} from '../src/utils/filterListManager';
import {
  AdBlockDiagnosticsStore,
  RedirectGuard,
  scoreDomCandidateSignals,
  scoreNetworkRequest,
} from '../src/utils/smartAdScoring';
import { buildUnifiedDomShieldScript } from '../src/utils/domShieldScriptBuilder';
import {
  evaluateUrlShield,
  getDefaultHomeUrl,
  normalizeBrowserInput,
} from '../src/utils/adShield';
import {
  DEFAULT_DOH_SETTINGS,
  DOH_PROVIDER_PRESETS,
  resolveActiveDohEndpoint,
  validateCustomDohUrl,
} from '../src/utils/dohSettings';
import { PopupClassifier } from '../src/utils/popupClassifier';

interface TestCase {
  name: string;
  fn: () => void | Promise<void>;
}

const tests: TestCase[] = [];
function test(name: string, fn: () => void | Promise<void>) {
  tests.push({ name, fn });
}

// 1. Traditional banner ad blocked at network level
test('Scenario 1: Traditional banner ad request blocked by network engine', () => {
  const manager = new FilterListManager();
  const res = manager.evaluateNetworkRequest({
    url: 'https://pagead2.googlesyndication.com/pagead/js/adsbygoogle.js',
    sourceUrl: 'https://example-news.com/article',
    type: 'script',
    settings: DEFAULT_ADBLOCK_ENGINE_SETTINGS,
  });
  assert.equal(res.blocked, true);
  assert.equal(res.category, 'ad');

  const score = scoreNetworkRequest({
    url: 'https://pagead2.googlesyndication.com/pagead/js/adsbygoogle.js',
    pageUrl: 'https://example-news.com/article',
    resourceType: 'script',
    filterResult: res,
    settings: DEFAULT_ADBLOCK_ENGINE_SETTINGS,
  });
  assert.equal(score.shouldBlockOrHide, true);
  assert.ok(score.score >= 50);
});

// 2. AdSpyglass-style banner / script blocked
test('Scenario 2: AdSpyglass banner, script & dynamic attribute rules blocked', () => {
  const manager = new FilterListManager();
  const net = manager.evaluateNetworkRequest({
    url: 'https://cdn.adspyglass.com/asg-banner.js?zone=123',
    sourceUrl: 'https://streaming-site.test/watch',
    type: 'script',
    settings: DEFAULT_ADBLOCK_ENGINE_SETTINGS,
  });
  assert.equal(net.blocked, true);

  const pack = manager.extractNativeRulePack(DEFAULT_ADBLOCK_ENGINE_SETTINGS);
  assert.ok(pack.genericCosmeticSelectors.some((sel) => sel.includes('adspyglass')));

  const domScore = scoreDomCandidateSignals({
    matchesAdSelector: true,
    hasKnownAdDomainInUrl: true,
    isFixedOrSticky: true,
  });
  assert.equal(domScore.shouldBlockOrHide, true);
  assert.ok(domScore.score >= 75);
});

// 3. Third-party ad iframe blocked
test('Scenario 3: Third-party ad iframe blocked via network + scoring', () => {
  const manager = new FilterListManager();
  const res = manager.evaluateNetworkRequest({
    url: 'https://ads.exoclick.com/iframe.php?idzone=9876',
    sourceUrl: 'https://video-portal.example/view/1',
    type: 'sub_frame',
    settings: DEFAULT_ADBLOCK_ENGINE_SETTINGS,
  });
  assert.equal(res.blocked, true);

  const score = scoreNetworkRequest({
    url: 'https://ads.exoclick.com/iframe.php?idzone=9876',
    pageUrl: 'https://video-portal.example/view/1',
    resourceType: 'sub_frame',
    filterResult: res,
    settings: DEFAULT_ADBLOCK_ENGINE_SETTINGS,
  });
  assert.equal(score.shouldBlockOrHide, true);
  assert.ok(score.signals.includes('third-party-iframe'));
});

// 4. Delayed dynamically injected ad caught by MutationObserver DOM shield
test('Scenario 4: Delayed MutationObserver DOM shield & #@# cosmetic exception', () => {
  const manager = new FilterListManager();
  manager.loadCustomRulesForTesting(
    'adguard-base',
    [
      '##.sponsored-banner-card',
      'example-blog.test##.promo-strip',
      'example-blog.test#@#.promo-strip',
      '||adsterra.com^$important',
    ].join('\n')
  );

  const pack = manager.extractNativeRulePack(DEFAULT_ADBLOCK_ENGINE_SETTINGS);
  assert.ok(pack.genericCosmeticSelectors.includes('.sponsored-banner-card'));
  assert.ok(pack.cosmeticExceptionRules['example-blog.test']?.includes('.promo-strip'));
  assert.ok(pack.importantPatterns.includes('adsterra.com'));

  const script = buildUnifiedDomShieldScript({
    pageUrl: 'https://example-blog.test/post/1',
    genericSelectors: pack.genericCosmeticSelectors,
    domainCosmeticRules: pack.domainCosmeticRules,
    cosmeticExceptionRules: pack.cosmeticExceptionRules,
    dynamicBlockedDomains: pack.blockedDomains,
    transport: 'webview',
  });
  assert.ok(script.includes('MutationObserver'));
  assert.ok(script.includes('shadowRoot'));
  assert.ok(script.includes('pagehide'));
  assert.ok(script.includes('Notification'));
});

// 5. JavaScript window.open popup blocked
test('Scenario 5: Unsolicited JS window.open popup without gesture is blocked', () => {
  const classifier = new PopupClassifier();
  const res = classifier.classify({
    sourceTabId: 'tab_1',
    sourceUrl: 'https://news-portal.test/read',
    destinationUrl: 'https://external-offer.test/landing',
    userGesture: false,
    openTabs: [{ id: 'tab_1', url: 'https://news-portal.test/read' }],
  });
  assert.equal(res.decision, 'BLOCK');
  assert.equal(res.rule, 'no-user-gesture');
});

// 6. Pop-under / rate-limited / same-page trap blocked
test('Scenario 6: Pop-under same-page trap & rapid popup burst blocked', () => {
  const classifier = new PopupClassifier();
  const samePage = classifier.classify({
    sourceTabId: 'tab_1',
    sourceUrl: 'https://anime-stream.test/ep-1?utm_source=feed',
    destinationUrl: 'https://anime-stream.test/ep-1',
    userGesture: true,
    openTabs: [{ id: 'tab_1', url: 'https://anime-stream.test/ep-1' }],
    nowMs: 1000,
  });
  assert.equal(samePage.decision, 'BLOCK');
  assert.equal(samePage.rule, 'same-page-popup');

  classifier.classify({
    sourceTabId: 'tab_1',
    sourceUrl: 'https://anime-stream.test/ep-1',
    destinationUrl: 'https://anime-stream.test/ep-2',
    userGesture: true,
    openTabs: [{ id: 'tab_1', url: 'https://anime-stream.test/ep-1' }],
    nowMs: 1200,
  });
  const third = classifier.classify({
    sourceTabId: 'tab_1',
    sourceUrl: 'https://anime-stream.test/ep-1',
    destinationUrl: 'https://anime-stream.test/ep-3',
    userGesture: true,
    openTabs: [{ id: 'tab_1', url: 'https://anime-stream.test/ep-1' }],
    nowMs: 1400,
  });
  assert.equal(third.decision, 'BLOCK');
  assert.equal(third.rule, 'rate-limited');
});

// 7. Automatic HTTP/JS redirect to ad domain blocked
test('Scenario 7: Automatic redirect without gesture or targeting ad redirector is blocked', () => {
  const guard = new RedirectGuard();
  const jsAuto = guard.evaluateRedirect({
    tabId: 'tab_1',
    previousUrl: 'https://movie-site.test/player',
    destinationUrl: 'https://other-site.test/spin-wheel',
    initiator: 'js-location',
    userGesture: false,
    level: 'balanced',
    perSiteExceptions: [],
    nowMs: 1000,
  });
  assert.equal(jsAuto.blocked, true);

  const adRedirector = guard.evaluateRedirect({
    tabId: 'tab_1',
    previousUrl: 'https://movie-site.test/player',
    destinationUrl: 'https://go.ad2up.com/afu.php?zoneid=999',
    initiator: 'http-auto',
    userGesture: true,
    level: 'balanced',
    perSiteExceptions: [],
    nowMs: 2000,
  });
  assert.equal(adRedirector.blocked, true);
  assert.equal(adRedirector.rule, 'ad-redirector-blocked');
});

// 8. Click-triggered external app intent / hijack blocked
test('Scenario 8: Click-triggered external app intent and ad URL blocked', () => {
  const intent = evaluateUrlShield('shopee://open?item=123', { adShieldEnabled: true });
  assert.equal(intent.blocked, true);
  assert.equal(intent.reason, 'external-intent');

  const adUrl = evaluateUrlShield('https://popads.net/pop.js', { adShieldEnabled: true });
  assert.equal(adUrl.blocked, true);
  assert.equal(adUrl.reason, 'ad-domain');
});

// 9. Floating / full-screen ad overlay hidden while legitimate site modal preserved
test('Scenario 9: Smart scoring hides floating ad overlay while preserving fixed+high-z website modal', () => {
  // Legitimate modal with fixed + high z-index MUST NOT be blocked
  const legitModal = scoreDomCandidateSignals({
    isFixedOrSticky: true,
    hasHighZIndex: true,
    isLegitimateModalOrPlayerControl: false,
  });
  assert.equal(legitModal.shouldBlockOrHide, false);
  assert.equal(legitModal.requiresMultiSignalCorroboration, true);

  // Explicit role=dialog modal MUST always pass
  const explicitDialog = scoreDomCandidateSignals({
    isFixedOrSticky: true,
    hasHighZIndex: true,
    matchesAdSelector: true,
    isLegitimateModalOrPlayerControl: true,
  });
  assert.equal(explicitDialog.shouldBlockOrHide, false);

  // Fullscreen transparent/ad overlay MUST be hidden
  const adOverlay = scoreDomCandidateSignals({
    isFixedOrSticky: true,
    hasHighZIndex: true,
    matchesAdSelector: true,
    hasSuspiciousPopupOrClickTrap: true,
  });
  assert.equal(adOverlay.shouldBlockOrHide, true);
  assert.ok(adOverlay.score >= 70);
});

// 10. Tracking script and tracking pixel blocked + strict param stripping
test('Scenario 10: Tracker & pixel requests blocked; strict tracking params stripped safely', () => {
  const manager = new FilterListManager();
  const tracker = manager.evaluateNetworkRequest({
    url: 'https://www.google-analytics.com/collect?v=1&tid=UA-123',
    sourceUrl: 'https://shop-example.com/',
    type: 'ping',
    settings: DEFAULT_ADBLOCK_ENGINE_SETTINGS,
  });
  assert.equal(tracker.blocked, true);
  assert.equal(tracker.category, 'tracker');

  const stripped = stripStrictTrackingParams(
    'https://shop-example.com/product?id=42&fbclid=IwAR12345&gclid=abc'
  );
  assert.equal(stripped.removedCount, 2);
  assert.equal(stripped.cleanedUrl, 'https://shop-example.com/product?id=42');
});

// 11. Legitimate login, OAuth, payment & Cloudflare flows preserved
test('Scenario 11: Login, OAuth, Payment, and Cloudflare challenge redirects/requests preserved', () => {
  const guard = new RedirectGuard();
  const oauth = guard.evaluateRedirect({
    tabId: 'tab_auth',
    previousUrl: 'https://app.example.com/login',
    destinationUrl: 'https://accounts.google.com/o/oauth2/v2/auth?client_id=123',
    initiator: 'http-auto',
    userGesture: false,
    level: 'strict',
    perSiteExceptions: [],
  });
  assert.equal(oauth.blocked, false);
  assert.equal(oauth.rule, 'auth-or-payment-exception');

  const payment = guard.evaluateRedirect({
    tabId: 'tab_pay',
    previousUrl: 'https://shop.example.com/cart',
    destinationUrl: 'https://app.midtrans.com/snap/v2/vtweb/token123',
    initiator: 'http-auto',
    userGesture: false,
    level: 'strict',
    perSiteExceptions: [],
  });
  assert.equal(payment.blocked, false);

  const cf = new FilterListManager().evaluateNetworkRequest({
    url: 'https://challenges.cloudflare.com/turnstile/v0/api.js',
    sourceUrl: 'https://protected-site.test/',
    type: 'script',
    settings: DEFAULT_ADBLOCK_ENGINE_SETTINGS,
    cloudflareChallengeExceptionEnabled: true,
  });
  assert.equal(cf.blocked, false);
  assert.equal(cf.allowedByException, true);
});

// 12. YouTube / HTML5 video playback & streaming segments preserved
test('Scenario 12: YouTube watch/videoplayback & legitimate streams allowed while YT ad breaks blocked', () => {
  const manager = new FilterListManager();
  const ytSegment = manager.evaluateNetworkRequest({
    url: 'https://rr2---sn-4g5ednsz.googlevideo.com/videoplayback?itag=22&mime=video/mp4',
    sourceUrl: 'https://m.youtube.com/watch?v=dQw4w9WgXcQ',
    type: 'media',
    settings: DEFAULT_ADBLOCK_ENGINE_SETTINGS,
  });
  assert.equal(ytSegment.blocked, false);

  const ytAdBreak = manager.evaluateNetworkRequest({
    url: 'https://www.youtube.com/youtubei/v1/player/ad_break',
    sourceUrl: 'https://m.youtube.com/watch?v=dQw4w9WgXcQ',
    type: 'xhr',
    settings: DEFAULT_ADBLOCK_ENGINE_SETTINGS,
  });
  assert.equal(ytAdBreak.blocked, true);

  const googVideoAd = evaluateUrlShield(
    'https://rr2---sn-4g5ednsz.googlevideo.com/videoplayback?oad=1&adformat=trueview',
    { adShieldEnabled: true }
  );
  assert.equal(googVideoAd.blocked, true);
});

// 13. Per-site allowlisting and domain-specific $domain= rules honored
test('Scenario 13: Per-site exceptions disable blocking on allowlisted host & Filter validator rejects HTML', () => {
  const manager = new FilterListManager();
  const allowedSiteSettings = {
    ...DEFAULT_ADBLOCK_ENGINE_SETTINGS,
    perSiteExceptions: ['partner-site.org'],
  };
  const onAllowedSite = manager.evaluateNetworkRequest({
    url: 'https://pagead2.googlesyndication.com/pagead/js/adsbygoogle.js',
    sourceUrl: 'https://www.partner-site.org/dashboard',
    type: 'script',
    settings: allowedSiteSettings,
  });
  assert.equal(onAllowedSite.blocked, false);
  assert.equal(onAllowedSite.allowedByException, true);

  assert.equal(isTrustedFilterListUrl('https://easylist.to/easylist/easylist.txt'), true);
  assert.equal(isTrustedFilterListUrl('http://easylist.to/easylist/easylist.txt'), false);
  assert.equal(isTrustedFilterListUrl('https://127.0.0.1/evil.txt'), false);

  const htmlCheck = validateDownloadedFilterText('<!doctype html><html><script>alert(1)</script></html>');
  assert.equal(htmlCheck.valid, false);
});

// 14. Dynamic JS DOM script builder safely isolates observer and cleans up on pagehide
test('Scenario 14: Dynamic DOM Shield uses 120ms debounced observer, WeakSet & pagehide cleanup', () => {
  const script = buildUnifiedDomShieldScript({
    adShieldEnabled: true,
    cosmeticFilteringEnabled: true,
    smartScoringEnabled: true,
    transport: 'iframe',
  });
  assert.ok(script.includes('WeakSet'));
  assert.ok(script.includes('setTimeout(flushDomQueue, 120)'));
  assert.ok(script.includes('observer.disconnect()'));
  assert.ok(script.includes('postMessage'));
});

// 15. Private Mode browsing preserves protection without leaking URLs into diagnostics
test('Scenario 15: Private Mode keeps AdBlock active & masks private URLs and tokens in diagnostics', () => {
  const store = new AdBlockDiagnosticsStore();
  const privateEntry = store.record({
    kind: 'network',
    category: 'ad',
    rawUrl: 'https://secret-private-site.test/watch?token=abc123secret',
    resourceType: 'script',
    matchedRule: '||doubleclick.net^',
    reason: 'Blocked ad script',
    isPrivateSession: true,
    enabled: true,
  });
  assert.ok(privateEntry);
  assert.equal(privateEntry.domain, '[private-host]');
  assert.equal(privateEntry.redactedUrl, '[private-session-url]');

  const normalEntry = store.record({
    kind: 'tracker',
    category: 'tracker',
    rawUrl: 'https://news-public.test/page?access_token=supersecret999&page=2',
    resourceType: 'xhr',
    matchedRule: '||google-analytics.com^',
    reason: 'Blocked analytics',
    isPrivateSession: false,
    enabled: true,
  });
  assert.ok(normalEntry);
  assert.ok(!normalEntry.redactedUrl.includes('supersecret999'));
});

// 16. Search engine outbound redirects (e.g. Google Search -> destination) preserved; ad targets still blocked
test('Scenario 16: Search engine outbound redirect to normal site allowed while ad redirector blocked', () => {
  const guard = new RedirectGuard();
  const googleHop1 = guard.evaluateRedirect({
    tabId: 'tab_search',
    previousUrl: 'https://www.google.com/search?q=otakudesu',
    destinationUrl: 'https://www.google.com/url?sa=t&source=web&url=https://otakudesu.blog/',
    initiator: 'http-auto',
    userGesture: false,
    level: 'balanced',
    perSiteExceptions: [],
    nowMs: 1000,
  });
  assert.equal(googleHop1.blocked, false);

  const googleHop2 = guard.evaluateRedirect({
    tabId: 'tab_search',
    previousUrl: 'https://www.google.com/url?sa=t&source=web&url=https://otakudesu.blog/',
    destinationUrl: 'https://otakudesu.blog/',
    initiator: 'http-auto',
    userGesture: false,
    level: 'balanced',
    perSiteExceptions: [],
    nowMs: 1300,
  });
  assert.equal(googleHop2.blocked, false);
  assert.equal(googleHop2.rule, 'search-engine-outbound-allowed');

  const googleToAd = guard.evaluateRedirect({
    tabId: 'tab_search',
    previousUrl: 'https://www.google.com/url?sa=t&source=web',
    destinationUrl: 'https://popads.net/afu.php?zoneid=42',
    initiator: 'http-auto',
    userGesture: false,
    level: 'balanced',
    perSiteExceptions: [],
    nowMs: 1600,
  });
  assert.equal(googleToAd.blocked, true);
  assert.equal(googleToAd.rule, 'ad-redirector-blocked');
});

// 17. Filter update concurrency mutex guard prevents overlapping runs & cleans stuck updating state
test('Scenario 17: Filter update mutex prevents overlapping updates and startup resets stuck updating state', async () => {
  const manager = new FilterListManager();
  const originalFetch = globalThis.fetch;
  let releaseFetch: (() => void) | null = null;
  let callCount = 0;
  const fetchStarted = new Promise<void>((resolve) => {
    globalThis.fetch = (async () => {
      callCount += 1;
      if (callCount === 1) {
        resolve();
        await new Promise<void>((r) => {
          releaseFetch = r;
        });
      }
      return new Response('! Title: Test\n||ads.example.test^\n', {
        status: 200,
        headers: { 'Content-Type': 'text/plain' },
      });
    }) as typeof fetch;
  });

  try {
    const firstPromise = manager.updateAllEnabledLists(true);
    await fetchStarted;
    assert.equal(manager.isUpdating(), true);

    const overlapping = await manager.updateAllEnabledLists(true);
    assert.equal(overlapping.skippedBecauseBusy, true);
    assert.equal(overlapping.updatedIds.length, 0);

    if (releaseFetch) releaseFetch();
    await firstPromise;
    assert.equal(manager.isUpdating(), false);
  } finally {
    globalThis.fetch = originalFetch;
  }

  // Startup initialization always completes safely with no stuck 'updating' entries
  const recoveryManager = new FilterListManager();
  const entries = await recoveryManager.initialize();
  assert.ok(entries.length > 0);
  assert.ok(entries.every((e) => e.status !== 'updating'));
});

// 18. Auto DuckDuckGo search routing in Privacy Mode & restore when Privacy Mode is off
test('Scenario 18: Privacy Mode routes search queries and empty new tabs to DuckDuckGo and restores normal engine', () => {
  assert.equal(
    normalizeBrowserInput('android browser', { privacyMode: true, searchEngine: 'google' }),
    'https://duckduckgo.com/?q=android%20browser'
  );
  assert.equal(
    getDefaultHomeUrl({ privacyMode: true, searchEngine: 'google' }),
    'https://duckduckgo.com'
  );
  assert.equal(
    normalizeBrowserInput('android browser', { privacyMode: false, searchEngine: 'google' }),
    'https://www.google.com/search?q=android%20browser'
  );
  assert.equal(
    normalizeBrowserInput('android browser', { privacyMode: false, searchEngine: 'brave' }),
    'https://search.brave.com/search?q=android%20browser'
  );
  assert.equal(
    normalizeBrowserInput('example.com', { privacyMode: true, searchEngine: 'google' }),
    'https://example.com'
  );
});

// 19. DoH default configuration (Cloudflare enabled) & custom HTTPS URL validation
test('Scenario 19: DoH defaults to Cloudflare enabled and validates custom HTTPS endpoints strictly', () => {
  assert.equal(DEFAULT_DOH_SETTINGS.enabled, true);
  assert.equal(DEFAULT_DOH_SETTINGS.provider, 'cloudflare');
  assert.equal(
    resolveActiveDohEndpoint(DEFAULT_DOH_SETTINGS),
    DOH_PROVIDER_PRESETS.cloudflare.endpoint
  );
  assert.equal(DOH_PROVIDER_PRESETS.google.endpoint, 'https://dns.google/dns-query');
  assert.equal(DOH_PROVIDER_PRESETS.adguard.endpoint, 'https://dns.adguard-dns.com/dns-query');

  assert.equal(validateCustomDohUrl('https://dns.quad9.net/dns-query').valid, true);
  assert.equal(validateCustomDohUrl('http://dns.quad9.net/dns-query').valid, false);
  assert.equal(validateCustomDohUrl('https://localhost/dns-query').valid, false);
  assert.equal(validateCustomDohUrl('https://192.168.1.1/dns-query').valid, false);
  assert.equal(validateCustomDohUrl('https://169.254.169.254/latest/meta-data').valid, false);
  assert.equal(validateCustomDohUrl('https://user:pass@dns.quad9.net/dns-query').valid, false);
  assert.equal(validateCustomDohUrl('https://dns.quad9.net/dns query').valid, false);
});

async function run() {
  let passed = 0;
  for (const t of tests) {
    try {
      await t.fn();
      passed++;
      console.log(`PASS: ${t.name}`);
    } catch (err) {
      console.error(`FAIL: ${t.name}`);
      console.error(err);
      process.exitCode = 1;
    }
  }
  console.log(`\nSummary: ${passed}/${tests.length} automated AdBlock scenarios passed.`);
  if (passed !== tests.length) {
    process.exit(1);
  }
}

void run();
