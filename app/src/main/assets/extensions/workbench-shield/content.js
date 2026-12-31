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

  function applyStyle() {
    if (!document.head && !document.documentElement) return;
    if (document.getElementById(STYLE_ID)) return;
    const style = document.createElement("style");
    style.id = STYLE_ID;
    style.textContent = COSMETIC_CSS;
    (document.head || document.documentElement).appendChild(style);
  }

  function removeStyle() {
    const existing = document.getElementById(STYLE_ID);
    if (existing && existing.parentNode) {
      existing.parentNode.removeChild(existing);
    }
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

  function hideAggressiveOverlays() {
    if (!STATE.enabled) return;
    const host = normalizeHost(location.hostname);
    if (isTurnstileHost(host) || isHostExempt(host, STATE.exceptions)) return;

    const candidates = document.querySelectorAll(
      "div[style*='z-index: 2147483647'], div[style*='z-index:2147483647'], [id*='popunder'], [class*='popunder'], [id*='ad-overlay'], [class*='ad-overlay']"
    );
    candidates.forEach(function (el) {
      if (isProtectedCaptchaNode(el)) return;
      if (el.querySelector && el.querySelector("iframe[src*='challenges.cloudflare.com'], .cf-turnstile, .g-recaptcha, .h-captcha")) {
        return;
      }
      const rect = el.getBoundingClientRect ? el.getBoundingClientRect() : null;
      if (rect && rect.width >= window.innerWidth * 0.6 && rect.height >= window.innerHeight * 0.6) {
        const tag = (el.tagName || "").toLowerCase();
        if (tag === "div" || tag === "aside") {
          el.style.setProperty("display", "none", "important");
          el.style.setProperty("pointer-events", "none", "important");
        }
      }
    });
  }

  let observer = null;
  let overlayScanTimer = null;

  function scheduleOverlayScan() {
    if (overlayScanTimer !== null) return;
    overlayScanTimer = setTimeout(function () {
      overlayScanTimer = null;
      hideAggressiveOverlays();
    }, 250);
  }

  function syncShield() {
    const host = normalizeHost(location.hostname);
    const shouldShield = STATE.enabled && !isTurnstileHost(host) && !isHostExempt(host, STATE.exceptions);

    if (shouldShield) {
      applyStyle();
      hideAggressiveOverlays();
      if (!observer && typeof MutationObserver !== "undefined") {
        observer = new MutationObserver(function (mutations) {
          for (let i = 0; i < mutations.length; i++) {
            const added = mutations[i].addedNodes;
            if (added && added.length > 0) {
              scheduleOverlayScan();
              return;
            }
          }
        });
        const root = document.documentElement || document.body;
        if (root) {
          observer.observe(root, { childList: true, subtree: true });
        }
      }
    } else {
      removeStyle();
      if (overlayScanTimer !== null) {
        clearTimeout(overlayScanTimer);
        overlayScanTimer = null;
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
