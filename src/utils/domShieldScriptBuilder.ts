export interface DomShieldScriptConfig {
  pageUrl?: string;
  adShieldEnabled: boolean;
  cosmeticFilteringEnabled: boolean;
  smartScoringEnabled: boolean;
  adSpyglassProtectionEnabled: boolean;
  notificationPromptGuardEnabled: boolean;
  popupProtectionEnabled: boolean;
  redirectProtectionLevel: 'off' | 'balanced' | 'strict';
  diagnosticMode: boolean;
  siteExceptionActive: boolean;
  genericSelectors: string[];
  domainCosmeticRules: Record<string, string[]>;
  cosmeticExceptionRules: Record<string, string[]>;
  dynamicBlockedDomains: string[];
  transport: 'webview' | 'iframe';
}

const DEFAULT_SAFE_GENERIC_SELECTORS = [
  '.adsbygoogle',
  'ins.adsbygoogle',
  '.ad-banner',
  '.ad-container',
  '.ad-wrapper',
  '.ad-slot',
  '.ad-box',
  '.ad-overlay',
  '.popup-ad',
  '.popunder-overlay',
  '.sticky-ad',
  '.floating-ad',
  '[data-ad-slot]',
  '[data-ad-client]',
  '[data-google-query-id]',
  '[data-adspyglass]',
  '[class*="adspyglass"]',
  '[id*="adspyglass"]',
  '[data-zone-id]',
  'iframe[src*="doubleclick.net"]',
  'iframe[src*="googlesyndication.com"]',
  'iframe[src*="adnxs.com"]',
  'iframe[src*="adsterra"]',
  'iframe[src*="exoclick"]',
  'iframe[src*="magsrv"]',
  'iframe[src*="adspyglass"]',
];

const AD_DOMAIN_SIGNATURE_LIST = [
  'doubleclick.net',
  'googlesyndication.com',
  'googleadservices.com',
  'popads.net',
  'popcash.net',
  'propellerads',
  'propellerclick',
  'monetag',
  'adsterra',
  'highperformanceformat',
  'effectivegatecpm',
  'exoclick',
  'exosrv',
  'magsrv',
  'juicyads',
  'trafficjunky',
  'trafficstars',
  'adspyglass',
  'onclickalgo',
  'betteradsystem',
  'hilltopads',
  'clickadu',
  'admaven',
  'ad-maven',
  'adcash',
  'mgid.com',
  'taboola.com',
  'outbrain.com',
  'histats.com',
];

export function buildUnifiedDomShieldScript(config: Partial<DomShieldScriptConfig> = {}): string {
  const cfg = {
    pageUrl: config.pageUrl || '',
    adShieldEnabled: config.adShieldEnabled ?? true,
    cosmeticFilteringEnabled: config.cosmeticFilteringEnabled ?? true,
    smartScoringEnabled: config.smartScoringEnabled ?? true,
    adSpyglassProtectionEnabled: config.adSpyglassProtectionEnabled ?? true,
    notificationPromptGuardEnabled: config.notificationPromptGuardEnabled ?? true,
    popupProtectionEnabled: config.popupProtectionEnabled ?? true,
    redirectProtectionLevel: config.redirectProtectionLevel ?? 'balanced',
    diagnosticMode: config.diagnosticMode ?? false,
    siteExceptionActive: config.siteExceptionActive ?? false,
    genericSelectors: (config.genericSelectors && config.genericSelectors.length > 0
      ? config.genericSelectors
      : DEFAULT_SAFE_GENERIC_SELECTORS
    ).slice(0, 320),
    domainCosmeticRules: config.domainCosmeticRules || {},
    cosmeticExceptionRules: config.cosmeticExceptionRules || {},
    dynamicBlockedDomains: (config.dynamicBlockedDomains || []).slice(0, 400),
    adDomainSignatures: AD_DOMAIN_SIGNATURE_LIST,
    transport: config.transport || 'webview',
  };

  const serializedCfg = JSON.stringify(cfg).replace(/<\/script>/gi, '<\\/script>');

  return `(function() {
  var CFG = ${serializedCfg};
  if (window.__wbDomShieldActive && window.__wbUpdateDomShieldConfig) {
    try { window.__wbUpdateDomShieldConfig(CFG); } catch (e) {}
    return;
  }
  window.__wbDomShieldActive = true;

  var emitEvent = function(type, payload) {
    var data = Object.assign({ type: type }, payload || {});
    if (CFG.transport === 'webview' && window.WorkKitBrowserBridge) {
      try {
        if (type === 'WB_BLOCKED_POPUP' && typeof window.WorkKitBrowserBridge.onBlockedPopup === 'function') {
          window.WorkKitBrowserBridge.onBlockedPopup(String(data.url || ''), !!data.canAllow);
          return;
        }
        if (type === 'WB_BLOCKED_INTENT' && typeof window.WorkKitBrowserBridge.onBlockedIntent === 'function') {
          window.WorkKitBrowserBridge.onBlockedIntent(String(data.scheme || 'intent'), String(data.url || ''));
          return;
        }
        if (type === 'WB_BLOCKED_REDIRECT' && typeof window.WorkKitBrowserBridge.onBlockedRedirect === 'function') {
          window.WorkKitBrowserBridge.onBlockedRedirect(String(data.url || ''), String(data.reason || ''));
          return;
        }
        if (type === 'WB_COSMETIC_HIDDEN' && typeof window.WorkKitBrowserBridge.onCosmeticHidden === 'function') {
          window.WorkKitBrowserBridge.onCosmeticHidden(Number(data.count || 1), String(data.selector || ''), Number(data.score || 50));
          return;
        }
        if (type === 'WB_ADBLOCK_DIAG' && typeof window.WorkKitBrowserBridge.onAdBlockDiag === 'function') {
          window.WorkKitBrowserBridge.onAdBlockDiag(JSON.stringify(data));
          return;
        }
      } catch (e) {}
    }
    if (CFG.transport === 'iframe') {
      try {
        window.parent.postMessage(Object.assign({ __workbenchBrowser: true, type: type }, payload || {}), '*');
      } catch (e) {}
    }
  };

  var getPageHost = function() {
    try {
      return (location.hostname || new URL(CFG.pageUrl || location.href).hostname || '').toLowerCase().replace(/^www\\./, '');
    } catch (e) { return ''; }
  };

  var isProtectionPausedForSite = function() {
    return !!CFG.siteExceptionActive || !CFG.adShieldEnabled;
  };

  var isAdSignatureUrl = function(raw) {
    if (!raw) return false;
    var s = String(raw).toLowerCase();
    for (var i = 0; i < CFG.adDomainSignatures.length; i++) {
      if (s.indexOf(CFG.adDomainSignatures[i]) !== -1) return true;
    }
    for (var j = 0; j < CFG.dynamicBlockedDomains.length; j++) {
      var d = CFG.dynamicBlockedDomains[j];
      if (d && s.indexOf(d) !== -1) return true;
    }
    return /\\/popunder|\\/adserver|\\/afu\\.php|\\/apu\\.php|vast\\.xml|click\\.php\\?.*zone/i.test(s);
  };

  // Layer B: Cosmetic CSS Rules (Domain + Generic respecting #@# exceptions)
  var STYLE_ID = '__wb_cosmetic_shield_style';
  var buildCosmeticStyle = function() {
    var existing = document.getElementById(STYLE_ID);
    if (isProtectionPausedForSite() || !CFG.cosmeticFilteringEnabled) {
      if (existing && existing.parentNode) existing.parentNode.removeChild(existing);
      return;
    }
    var host = getPageHost();
    var excMap = {};
    if (host && CFG.cosmeticExceptionRules) {
      Object.keys(CFG.cosmeticExceptionRules).forEach(function(dom) {
        if (host === dom || host.endsWith('.' + dom)) {
          (CFG.cosmeticExceptionRules[dom] || []).forEach(function(sel) { excMap[sel] = true; });
        }
      });
    }
    var activeSelectors = [];
    (CFG.genericSelectors || []).forEach(function(sel) {
      if (sel && !excMap[sel]) activeSelectors.push(sel);
    });
    if (host && CFG.domainCosmeticRules) {
      Object.keys(CFG.domainCosmeticRules).forEach(function(dom) {
        if (host === dom || host.endsWith('.' + dom)) {
          (CFG.domainCosmeticRules[dom] || []).forEach(function(sel) {
            if (sel && !excMap[sel]) activeSelectors.push(sel);
          });
        }
      });
    }
    // Preserve legitimate player controls on YouTube while removing ad overlay containers
    var cssText = activeSelectors.length
      ? activeSelectors.slice(0, 300).join(',\\n') + ' { display: none !important; visibility: hidden !important; pointer-events: none !important; height: 0 !important; min-height: 0 !important; }'
      : '';
    if (!cssText) return;
    if (!existing) {
      existing = document.createElement('style');
      existing.id = STYLE_ID;
      (document.head || document.documentElement).appendChild(existing);
    }
    existing.textContent = cssText;
  };

  // Layer C: Smart Scoring DOM Detector & Debounced MutationObserver
  var processedNodes = typeof WeakSet !== 'undefined' ? new WeakSet() : null;
  var totalHiddenReported = 0;

  var isLegitUiElement = function(el) {
    try {
      var role = (el.getAttribute('role') || '').toLowerCase();
      if (role === 'dialog' || role === 'alertdialog' || role === 'navigation' || role === 'menu') return true;
      var cls = (typeof el.className === 'string' ? el.className : '').toLowerCase();
      var id = (el.id || '').toLowerCase();
      if (/cookie|consent|login|signin|auth|checkout|payment|modal|dialog|player|video|ytp-|turnstile|cf-turnstile/.test(cls + ' ' + id)) {
        return true;
      }
      if (el.querySelector && el.querySelector('video, input[type="password"], form[action*="login"], form[action*="auth"]')) {
        return true;
      }
    } catch (e) {}
    return false;
  };

  var evaluateDomCandidate = function(el) {
    if (!el || el.nodeType !== 1 || isProtectionPausedForSite()) return false;
    if (processedNodes && processedNodes.has(el)) return false;
    if (el.tagName === 'HTML' || el.tagName === 'BODY' || el.tagName === 'HEAD' || el.tagName === 'VIDEO' || el.tagName === 'AUDIO') {
      return false;
    }
    if (isLegitUiElement(el)) {
      if (processedNodes) processedNodes.add(el);
      return false;
    }

    var score = 0;
    var reasons = [];
    var tag = el.tagName;
    var cls = (typeof el.className === 'string' ? el.className : '').toLowerCase();
    var id = (el.id || '').toLowerCase();
    var attrCombined = cls + ' ' + id;

    if (tag === 'INS' && cls.indexOf('adsbygoogle') !== -1) {
      score += 70;
      reasons.push('adsbygoogle');
    }

    if (/(\\bad[-_]|[-_]ad\\b|adsbox|ad-slot|ad-banner|popup-ad|popunder|adspyglass|sticky-ad|floating-ad)/.test(attrCombined) ||
        el.hasAttribute('data-adspyglass') || el.hasAttribute('data-ad-slot') || el.hasAttribute('data-zone-id')) {
      score += 25;
      reasons.push('ad-selector');
    }

    if (tag === 'IFRAME') {
      var src = el.getAttribute('src') || '';
      if (isAdSignatureUrl(src)) {
        score += 65;
        reasons.push('ad-iframe-src');
      } else {
        try {
          if (src && /^https?:/i.test(src)) {
            var uHost = new URL(src, location.href).hostname.toLowerCase();
            var pHost = getPageHost();
            if (pHost && uHost !== pHost && !uHost.endsWith('.' + pHost) && /ads|promo|banner|zone|track|pop/.test(src.toLowerCase())) {
              score += 50;
              reasons.push('3p-ad-iframe');
            }
          }
        } catch (e) {}
      }
    }

    // Check AdSpyglass / dynamic overlay & floating candidates only if they carry suspicious traits or are <a> traps
    if (score >= 20 || (CFG.adSpyglassProtectionEnabled && (tag === 'DIV' || tag === 'A') && (el.style.position === 'fixed' || Number(el.style.zIndex || 0) >= 900))) {
      try {
        var cs = getComputedStyle(el);
        var isFixed = cs.position === 'fixed' || cs.position === 'sticky';
        var z = parseInt(cs.zIndex || '0', 10) || 0;
        var rect = el.getBoundingClientRect();
        var vpArea = Math.max(1, window.innerWidth * window.innerHeight);
        var areaRatio = (rect.width * rect.height) / vpArea;

        if (isFixed) { score += 10; reasons.push('fixed'); }
        if (z >= 999) { score += 10; reasons.push('high-z'); }

        var isEmptyClickTrap =
          (tag === 'A' || (el.children && el.children.length === 0)) &&
          areaRatio > 0.35 &&
          parseFloat(cs.opacity || '1') < 0.12 &&
          !(el.textContent || '').trim();
        if (isEmptyClickTrap) {
          score += 55;
          reasons.push('transparent-click-trap');
        }
      } catch (e) {}
    }

    // Only act if Smart Scoring passes threshold AND not purely layout properties
    var threshold = CFG.smartScoringEnabled ? 50 : 65;
    if (score >= threshold && !(reasons.length <= 2 && reasons.every(function(r) { return r === 'fixed' || r === 'high-z'; }))) {
      try {
        el.style.setProperty('display', 'none', 'important');
        el.style.setProperty('visibility', 'hidden', 'important');
        el.style.setProperty('pointer-events', 'none', 'important');
        if (processedNodes) processedNodes.add(el);
        totalHiddenReported++;
        emitEvent('WB_COSMETIC_HIDDEN', {
          count: 1,
          selector: (tag.toLowerCase() + (id ? '#' + id : '') + (cls ? '.' + cls.split(/\\s+/)[0] : '')).slice(0, 80),
          score: score
        });
        if (CFG.diagnosticMode) {
          emitEvent('WB_ADBLOCK_DIAG', {
            kind: 'cosmetic',
            category: 'cosmetic',
            url: location.href,
            selector: reasons.join('+'),
            score: score,
            reason: 'Hidden dynamic ad/overlay (' + reasons.join(', ') + ')'
          });
        }
        return true;
      } catch (e) {}
    }

    if (processedNodes) processedNodes.add(el);
    return false;
  };

  var pendingQueue = [];
  var flushTimer = null;
  var CANDIDATE_SELECTOR = 'ins.adsbygoogle, iframe, [data-ad-slot], [data-adspyglass], [data-zone-id], [class*="ad-"], [class*="ads-"], [class*="pop"], [id*="ad-"], [id*="pop"], [style*="z-index"], [style*="fixed"]';

  var collectFromRoot = function(root) {
    if (!root || !root.querySelectorAll) return;
    try {
      var matches = root.querySelectorAll(CANDIDATE_SELECTOR);
      var cap = Math.min(matches.length, 80);
      for (var i = 0; i < cap; i++) {
        pendingQueue.push(matches[i]);
      }
      if (root.shadowRoot) {
        collectFromRoot(root.shadowRoot);
      }
    } catch (e) {}
  };

  var flushDomQueue = function() {
    flushTimer = null;
    if (isProtectionPausedForSite()) {
      pendingQueue.length = 0;
      return;
    }
    var batch = pendingQueue.splice(0, 80);
    for (var i = 0; i < batch.length; i++) {
      var node = batch[i];
      if (node && node.isConnected) {
        evaluateDomCandidate(node);
        if (node.shadowRoot) collectFromRoot(node.shadowRoot);
      }
    }
    if (pendingQueue.length > 0) {
      flushTimer = setTimeout(flushDomQueue, 120);
    }
  };

  var scheduleFlush = function() {
    if (flushTimer) return;
    flushTimer = setTimeout(flushDomQueue, 120);
  };

  var observer = null;
  var startObserver = function() {
    if (observer || !document.documentElement || typeof MutationObserver === 'undefined') return;
    observer = new MutationObserver(function(mutations) {
      if (isProtectionPausedForSite()) return;
      for (var i = 0; i < mutations.length; i++) {
        var added = mutations[i].addedNodes;
        for (var j = 0; j < added.length; j++) {
          var n = added[j];
          if (n && n.nodeType === 1) {
            pendingQueue.push(n);
            collectFromRoot(n);
          }
        }
      }
      if (pendingQueue.length > 0) scheduleFlush();
    });
    observer.observe(document.documentElement, { childList: true, subtree: true });
  };

  // Notification Prompt Guard (deceptive notification push traps)
  if (!window.__wbNotifGuardInstalled && typeof Notification !== 'undefined') {
    window.__wbNotifGuardInstalled = true;
    var origRequestPerm = Notification.requestPermission;
    if (typeof origRequestPerm === 'function') {
      Notification.requestPermission = function(cb) {
        if (!isProtectionPausedForSite() && CFG.notificationPromptGuardEnabled) {
          var res = 'denied';
          if (typeof cb === 'function') { try { cb(res); } catch (e) {} }
          emitEvent('WB_ADBLOCK_DIAG', {
            kind: 'popup',
            category: 'popup',
            url: location.href,
            reason: 'Blocked deceptive Notification.requestPermission prompt'
          });
          return Promise.resolve(res);
        }
        return origRequestPerm.apply(Notification, arguments);
      };
    }
  }

  // Layer E: Meta-Refresh & Deceptive Redirect Guard
  var checkMetaRefresh = function() {
    if (isProtectionPausedForSite() || CFG.redirectProtectionLevel === 'off') return;
    var metas = document.querySelectorAll('meta[http-equiv="refresh" i]');
    metas.forEach(function(m) {
      var content = m.getAttribute('content') || '';
      var match = /url\\s*=\\s*['"]?([^'">\\s]+)/i.exec(content);
      if (match && match[1]) {
        var target = match[1];
        try {
          var abs = new URL(target, location.href).toString();
          var targetHost = new URL(abs).hostname.toLowerCase();
          var curHost = getPageHost();
          var isSearchHost = /(^|\.)(google\.[a-z.]+|bing\.com|duckduckgo\.com|search\.yahoo\.com|yandex\.(com|ru)|startpage\.com|search\.brave\.com)$/i.test(curHost);
          if (isAdSignatureUrl(abs) || (!isSearchHost && curHost && targetHost !== curHost && !targetHost.endsWith('.' + curHost))) {
            m.remove();
            emitEvent('WB_BLOCKED_REDIRECT', { url: abs, reason: 'Blocked deceptive meta-refresh redirect' });
          }
        } catch (e) {}
      }
    });
  };

  // Guard location.replace / location.assign when invoked cross-domain to an ad URL
  try {
    var origReplace = window.location.replace;
    if (typeof origReplace === 'function') {
      window.location.replace = function(targetUrl) {
        var abs = String(targetUrl || '');
        if (!isProtectionPausedForSite() && CFG.redirectProtectionLevel !== 'off' && isAdSignatureUrl(abs)) {
          emitEvent('WB_BLOCKED_REDIRECT', { url: abs, reason: 'Blocked JS location.replace ad redirect' });
          return;
        }
        return origReplace.call(window.location, targetUrl);
      };
    }
  } catch (e) {}

  window.__wbUpdateDomShieldConfig = function(nextCfg) {
    CFG = Object.assign({}, CFG, nextCfg || {});
    buildCosmeticStyle();
    collectFromRoot(document);
    checkMetaRefresh();
    scheduleFlush();
  };

  var boot = function() {
    buildCosmeticStyle();
    collectFromRoot(document);
    checkMetaRefresh();
    startObserver();
    if (pendingQueue.length > 0) scheduleFlush();
  };

  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', boot, { once: true });
  } else {
    boot();
  }

  window.addEventListener('pagehide', function() {
    if (flushTimer) { clearTimeout(flushTimer); flushTimer = null; }
    if (observer) { observer.disconnect(); observer = null; }
  });
})();`;
}
