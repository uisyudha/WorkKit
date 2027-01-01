(function () {
  "use strict";

  const STATE = {
    enabled: true,
    exceptions: []
  };

  function normalizeHost(hostname) {
    return (hostname || "").toLowerCase().replace(/^www\./, "");
  }

  function isTurnstileHost(host) {
    return (
      host === "challenges.cloudflare.com" ||
      host.endsWith(".challenges.cloudflare.com")
    );
  }

  function isHostExempt(host, exceptions) {
    const clean = normalizeHost(host);
    if (!clean) return false;
    return exceptions.some(function (entry) {
      const rule = normalizeHost(entry);
      return rule && (clean === rule || clean.endsWith("." + rule));
    });
  }

  const COSMETIC_CSS = [
    "ins.adsbygoogle",
    "iframe[id^='google_ads_iframe']",
    "iframe[src*='doubleclick.net']",
    "iframe[src*='googlesyndication.com']",
    "div[id^='div-gpt-ad']",
    "div[class*='ad-slot']",
    "div[class*='ad-banner']",
    "div[class*='ad-container']",
    "div[class*='sponsored-post']",
    "aside[class*='ad-']",
    "[data-ad-slot]",
    "[data-testid='ad-container']",
    ".taboola-widget",
    "#taboola-below-article-thumbnails",
    ".OUTBRAIN",
    ".ob-widget",
    ".mgbox",
    ".ad-sticky-bottom",
    ".floating-ad-banner"
  ].join(",\n") + " {\n  display: none !important;\n  visibility: hidden !important;\n  height: 0 !important;\n  min-height: 0 !important;\n  pointer-events: none !important;\n}\n";

  const STYLE_ID = "workkit-cosmetic-shield-style";
  const YT_STYLE_ID = "workkit-youtube-shield-style";

  const YT_COSMETIC_CSS = [
    "ytmusic-mealbar-promo-renderer",
    "ytmusic-statement-banner-renderer",
    "ytmusic-banner-promo-renderer",
    "ytd-ad-slot-renderer",
    "ytd-banner-promo-renderer",
    "ytd-in-feed-ad-layout-renderer",
    "ytd-display-ad-renderer",
    "ytd-promoted-sparkles-web-renderer",
    "ytd-companion-slot-renderer",
    "ytd-action-companion-ad-renderer",
    "ytd-player-legacy-desktop-watch-ads-renderer",
    "ytm-promoted-sparkles-web-renderer",
    "ytm-companion-ad-renderer",
    ".ytp-ad-overlay-container",
    ".ytp-ad-overlay-slot",
    ".ytp-ad-image-overlay",
    ".ytp-ad-text-overlay",
    ".ytp-ad-player-overlay-instream-info",
    ".ytp-ad-preview-container",
    ".ytp-ad-message-container",
    "#player-ads",
    "#masthead-ad",
    ".video-ads.ytp-ad-module > .ytp-ad-player-overlay"
  ].join(",\n") + " {\n  display: none !important;\n  visibility: hidden !important;\n  height: 0 !important;\n  min-height: 0 !important;\n  pointer-events: none !important;\n}\n";

  function isYouTubeHost(host) {
    return (
      host === "youtube.com" ||
      host.endsWith(".youtube.com") ||
      host === "youtu.be"
    );
  }

  function applyStyle() {
    if (!document.head && !document.documentElement) return;
    if (!document.getElementById(STYLE_ID)) {
      const style = document.createElement("style");
      style.id = STYLE_ID;
      style.textContent = COSMETIC_CSS;
      (document.head || document.documentElement).appendChild(style);
    }
    const host = normalizeHost(location.hostname);
    if (isYouTubeHost(host) && !document.getElementById(YT_STYLE_ID)) {
      const ytStyle = document.createElement("style");
      ytStyle.id = YT_STYLE_ID;
      ytStyle.textContent = YT_COSMETIC_CSS;
      (document.head || document.documentElement).appendChild(ytStyle);
    }
  }

  function removeStyle() {
    [STYLE_ID, YT_STYLE_ID].forEach(function (id) {
      const existing = document.getElementById(id);
      if (existing && existing.parentNode) {
        existing.parentNode.removeChild(existing);
      }
    });
  }

  function isProtectedCaptchaNode(el) {
    if (!el || !el.getAttribute) return false;
    const id = (el.id || "").toLowerCase();
    const cls = (typeof el.className === "string" ? el.className : "").toLowerCase();
    if (
      id.includes("turnstile") ||
      id.includes("cf-") ||
      cls.includes("cf-turnstile") ||
      cls.includes("h-captcha") ||
      cls.includes("g-recaptcha")
    ) {
      return true;
    }
    return false;
  }

  const inspectedOverlays = typeof WeakSet !== "undefined" ? new WeakSet() : null;
  let lastScrollAt = 0;

  if (typeof window !== "undefined" && window.addEventListener) {
    window.addEventListener("scroll", function () {
      lastScrollAt = Date.now();
    }, { passive: true, capture: true });
  }

  function isTinySubframe() {
    try {
      return window.top !== window.self && (window.innerWidth < 200 || window.innerHeight < 200);
    } catch (_) {
      return false;
    }
  }

  function hideAggressiveOverlays() {
    if (!STATE.enabled || isTinySubframe()) return;
    const host = normalizeHost(location.hostname);
    if (isTurnstileHost(host) || isHostExempt(host, STATE.exceptions)) return;

    const candidates = document.querySelectorAll(
      "div[style*='z-index: 2147483647'], div[style*='z-index:2147483647'], [id*='popunder'], [class*='popunder'], [id*='ad-overlay'], [class*='ad-overlay']"
    );
    const minW = window.innerWidth * 0.6;
    const minH = window.innerHeight * 0.6;
    for (let i = 0; i < candidates.length; i++) {
      const el = candidates[i];
      if (inspectedOverlays && inspectedOverlays.has(el)) continue;
      if (isProtectedCaptchaNode(el)) {
        if (inspectedOverlays) inspectedOverlays.add(el);
        continue;
      }
      const tag = (el.tagName || "").toLowerCase();
      if (tag !== "div" && tag !== "aside") {
        if (inspectedOverlays) inspectedOverlays.add(el);
        continue;
      }
      if (el.querySelector && el.querySelector("iframe[src*='challenges.cloudflare.com'], .cf-turnstile, .g-recaptcha, .h-captcha")) {
        if (inspectedOverlays) inspectedOverlays.add(el);
        continue;
      }
      const rect = el.getBoundingClientRect ? el.getBoundingClientRect() : null;
      if (rect && rect.width >= minW && rect.height >= minH) {
        el.style.setProperty("display", "none", "important");
        el.style.setProperty("pointer-events", "none", "important");
      }
      if (inspectedOverlays) inspectedOverlays.add(el);
    }
  }

  let observer = null;
  let overlayScanTimer = null;
  let overlayIdleHandle = null;

  function runOverlayScanWhenIdle() {
    if (Date.now() - lastScrollAt < 350) {
      overlayScanTimer = setTimeout(runOverlayScanWhenIdle, 500);
      return;
    }
    if (typeof requestIdleCallback === "function") {
      overlayIdleHandle = requestIdleCallback(function () {
        overlayIdleHandle = null;
        hideAggressiveOverlays();
      }, { timeout: 1000 });
    } else {
      hideAggressiveOverlays();
    }
  }

  function scheduleOverlayScan() {
    if (overlayScanTimer !== null || overlayIdleHandle !== null) return;
    overlayScanTimer = setTimeout(function () {
      overlayScanTimer = null;
      runOverlayScanWhenIdle();
    }, 1200);
  }

  function hasRelevantAddedContainer(mutations) {
    for (let i = 0; i < mutations.length; i++) {
      const added = mutations[i].addedNodes;
      if (!added || added.length === 0) continue;
      for (let j = 0; j < added.length; j++) {
        const node = added[j];
        if (node && node.nodeType === 1) {
          const tag = node.tagName;
          if (tag === "DIV" || tag === "ASIDE" || tag === "SECTION") {
            return true;
          }
        }
      }
    }
    return false;
  }

  let ytAdGuardTimer = null;
  let ytAdActive = false;
  let ytSavedMuted = false;
  let ytActiveVideo = null;
  let cachedYtPlayer = null;
  let ytSpaListenersInstalled = false;

  function invalidateYouTubePlayerCache() {
    cachedYtPlayer = null;
  }

  function installYouTubeSpaListeners() {
    if (ytSpaListenersInstalled || typeof window === "undefined" || !window.addEventListener) return;
    ytSpaListenersInstalled = true;
    ["yt-navigate-finish", "yt-page-data-updated", "popstate"].forEach(function (evt) {
      window.addEventListener(evt, invalidateYouTubePlayerCache, { passive: true });
    });
  }

  function isUsableYouTubePlayer(el) {
    if (!el || !el.isConnected) return false;
    if (el.hidden || el.getAttribute("aria-hidden") === "true") return false;
    return !!el.querySelector("video");
  }

  function resolveActiveYouTubePlayer() {
    if (isUsableYouTubePlayer(cachedYtPlayer)) {
      return cachedYtPlayer;
    }
    const candidates = document.querySelectorAll(
      "ytmusic-player #movie_player, #movie_player, .html5-video-player"
    );
    let fallback = null;
    for (let i = 0; i < candidates.length; i++) {
      const el = candidates[i];
      if (!el || !el.isConnected) continue;
      if (!fallback) fallback = el;
      if (isUsableYouTubePlayer(el)) {
        cachedYtPlayer = el;
        return el;
      }
    }
    cachedYtPlayer = fallback;
    return fallback;
  }

  function restoreYouTubeVideoMute() {
    if (ytAdActive && ytActiveVideo) {
      try {
        ytActiveVideo.muted = ytSavedMuted;
      } catch (_) {}
    }
    ytAdActive = false;
    ytActiveVideo = null;
  }

  function checkYouTubeInPlayerAd() {
    if (!STATE.enabled || isTinySubframe()) {
      restoreYouTubeVideoMute();
      return;
    }
    const host = normalizeHost(location.hostname);
    if (!isYouTubeHost(host) || isHostExempt(host, STATE.exceptions)) {
      restoreYouTubeVideoMute();
      return;
    }
    const player = resolveActiveYouTubePlayer();
    const isAdShowing = !!(
      player &&
      (player.classList.contains("ad-showing") || player.classList.contains("ad-interrupting"))
    );
    const video = player ? player.querySelector("video") : null;

    if (isAdShowing) {
      if (video) {
        if (!ytAdActive) {
          ytSavedMuted = !!video.muted;
          ytActiveVideo = video;
          ytAdActive = true;
        } else if (ytActiveVideo !== video) {
          // Keep original pre-ad mute preference when YouTube swaps <video> elements.
          ytActiveVideo = video;
        }
        if (!video.muted) {
          try {
            video.muted = true;
          } catch (_) {}
        }
      }

      const skipSelector =
        ".ytp-ad-skip-button, .ytp-ad-skip-button-modern, .ytp-skip-ad-button, button.ytp-ad-skip-button-modern, .ytp-ad-skip-button-slot button";
      const skipBtn = (player && player.querySelector(skipSelector)) || document.querySelector(skipSelector);
      if (skipBtn && typeof skipBtn.click === "function") {
        try {
          skipBtn.click();
        } catch (_) {}
      }

      if (
        video &&
        video.readyState >= 1 &&
        Number.isFinite(video.duration) &&
        video.duration > 0 &&
        video.currentTime < video.duration - 0.1
      ) {
        try {
          video.currentTime = video.duration;
        } catch (_) {}
      }
    } else if (ytAdActive) {
      restoreYouTubeVideoMute();
    }
  }

  function startYouTubeAdGuard() {
    if (ytAdGuardTimer !== null || isTinySubframe()) return;
    if (!isYouTubeHost(normalizeHost(location.hostname))) return;
    installYouTubeSpaListeners();
    ytAdGuardTimer = setInterval(checkYouTubeInPlayerAd, 400);
    checkYouTubeInPlayerAd();
  }

  function stopYouTubeAdGuard() {
    if (ytAdGuardTimer !== null) {
      clearInterval(ytAdGuardTimer);
      ytAdGuardTimer = null;
    }
    cachedYtPlayer = null;
    restoreYouTubeVideoMute();
  }

  function syncShield() {
    const host = normalizeHost(location.hostname);
    const shouldShield = STATE.enabled && !isTurnstileHost(host) && !isHostExempt(host, STATE.exceptions);

    if (shouldShield) {
      applyStyle();
      if (isTinySubframe()) return;
      if (isYouTubeHost(host)) {
        startYouTubeAdGuard();
      }
      if (document.body) {
        scheduleOverlayScan();
      }
      if (!observer && typeof MutationObserver !== "undefined" && document.body) {
        observer = new MutationObserver(function (mutations) {
          if (hasRelevantAddedContainer(mutations)) {
            scheduleOverlayScan();
          }
        });
        observer.observe(document.body, { childList: true, subtree: true });
      }
    } else {
      removeStyle();
      stopYouTubeAdGuard();
      if (overlayScanTimer !== null) {
        clearTimeout(overlayScanTimer);
        overlayScanTimer = null;
      }
      if (overlayIdleHandle !== null && typeof cancelIdleCallback === "function") {
        cancelIdleCallback(overlayIdleHandle);
        overlayIdleHandle = null;
      }
      if (observer) {
        observer.disconnect();
        observer = null;
      }
    }
  }

  if (typeof browser !== "undefined" && browser.runtime && browser.runtime.onMessage) {
    browser.runtime.onMessage.addListener(function (msg) {
      if (!msg || msg.type !== "SHIELD_CONFIG") return;
      STATE.enabled = msg.enabled !== false;
      STATE.exceptions = Array.isArray(msg.exceptions) ? msg.exceptions : [];
      syncShield();
    });
  }

  if (typeof browser !== "undefined" && browser.runtime && browser.runtime.sendMessage) {
    browser.runtime.sendMessage({ type: "GET_SHIELD_CONFIG" }).then(function (resp) {
      if (resp && typeof resp === "object") {
        STATE.enabled = resp.enabled !== false;
        STATE.exceptions = Array.isArray(resp.exceptions) ? resp.exceptions : [];
        syncShield();
      }
    }).catch(function () {
      syncShield();
    });
  } else {
    syncShield();
  }

  if (document.readyState === "loading") {
    document.addEventListener("DOMContentLoaded", syncShield, { once: true });
  } else {
    syncShield();
  }

  // Keep YouTube / YouTube Music audio & video alive when minimized to background / Dynamic Island.
  // GeckoView content scripts run in an isolated world; page scripts (m.youtube.com) must be
  // patched via wrappedJSObject + exportFunction to bypass both sandbox isolation and CSP.
  try {
    const mediaHost = normalizeHost(location.hostname);
    const isYouTubeFamily =
      mediaHost === "youtube.com" ||
      mediaHost.endsWith(".youtube.com") ||
      mediaHost === "youtu.be";
    if (isYouTubeFamily) {
      const targetWin = (typeof window !== "undefined" && window.wrappedJSObject) ? window.wrappedJSObject : window;
      const targetDoc = (typeof document !== "undefined" && document.wrappedJSObject) ? document.wrappedJSObject : document;
      const exportFn = (typeof exportFunction === "function")
        ? function (fn) { return exportFunction(fn, targetWin); }
        : function (fn) { return fn; };

      const defineGetter = function (obj, prop, getterFn) {
        if (!obj) return;
        try {
          Object.defineProperty(obj, prop, {
            get: exportFn(getterFn),
            enumerable: true,
            configurable: true
          });
        } catch (_) {}
      };

      const docProto = (targetWin && targetWin.Document && targetWin.Document.prototype)
        ? targetWin.Document.prototype
        : null;

      [docProto, targetDoc].forEach(function (target) {
        defineGetter(target, "hidden", function () { return false; });
        defineGetter(target, "mozHidden", function () { return false; });
        defineGetter(target, "webkitHidden", function () { return false; });
        defineGetter(target, "visibilityState", function () { return "visible"; });
        defineGetter(target, "webkitVisibilityState", function () { return "visible"; });
      });

      if (docProto) {
        try {
          docProto.hasFocus = exportFn(function () { return true; });
        } catch (_) {}
      }
      if (targetDoc) {
        try {
          targetDoc.hasFocus = exportFn(function () { return true; });
        } catch (_) {}
      }

      const stopHiddenEvent = function (ev) {
        try {
          ev.stopImmediatePropagation();
        } catch (_) {}
      };

      ["visibilitychange", "webkitvisibilitychange", "mozvisibilitychange", "pagehide", "freeze"].forEach(function (evt) {
        try {
          document.addEventListener(evt, stopHiddenEvent, true);
        } catch (_) {}
        try {
          window.addEventListener(evt, stopHiddenEvent, true);
        } catch (_) {}
      });
    }
  } catch (_) {}
})();
