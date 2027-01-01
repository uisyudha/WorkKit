(function () {
  "use strict";

  const config = {
    enabled: true,
    exceptions: []
  };

  function broadcastConfig() {
    if (!browser.tabs || !browser.tabs.query) return;
    browser.tabs.query({}).then(function (tabs) {
      tabs.forEach(function (tab) {
        if (tab.id != null) {
          browser.tabs.sendMessage(tab.id, {
            type: "SHIELD_CONFIG",
            enabled: config.enabled,
            exceptions: config.exceptions
          }).catch(function () {});
        }
      });
    }).catch(function () {});
  }

  if (browser.runtime && browser.runtime.connectNative) {
    try {
      const port = browser.runtime.connectNative("workkit_shield");
      port.onMessage.addListener(function (msg) {
        if (!msg || typeof msg !== "object") return;
        if (msg.type === "SHIELD_CONFIG") {
          const nextEnabled = msg.enabled !== false;
          const nextExceptions = Array.isArray(msg.exceptions) ? msg.exceptions : [];
          const changed =
            nextEnabled !== config.enabled ||
            nextExceptions.length !== config.exceptions.length ||
            nextExceptions.some(function (val, idx) { return val !== config.exceptions[idx]; });
          if (changed) {
            config.enabled = nextEnabled;
            config.exceptions = nextExceptions;
            broadcastConfig();
          }
        }
      });
      port.postMessage({ type: "READY" });
    } catch (_err) {
      // Fallback gracefully when native messaging port is unavailable.
    }
  }

  if (browser.runtime && browser.runtime.onMessage) {
    browser.runtime.onMessage.addListener(function (msg, _sender, sendResponse) {
      if (msg && msg.type === "GET_SHIELD_CONFIG") {
        sendResponse({
          enabled: config.enabled,
          exceptions: config.exceptions
        });
        return true;
      }
      return false;
    });
  }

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
    if (!clean || !Array.isArray(exceptions) || exceptions.length === 0) return false;
    return exceptions.some(function (entry) {
      const rule = normalizeHost(entry);
      return rule && (clean === rule || clean.endsWith("." + rule));
    });
  }

  function shouldAllowRequest(details) {
    if (!config.enabled) return true;
    const sourceUrl = details.documentUrl || details.originUrl || "";
    if (sourceUrl) {
      try {
        const sourceHost = normalizeHost(new URL(sourceUrl).hostname);
        if (isTurnstileHost(sourceHost) || isHostExempt(sourceHost, config.exceptions)) {
          return true;
        }
      } catch (_) {}
    }
    if (details.url) {
      try {
        const targetHost = normalizeHost(new URL(details.url).hostname);
        if (isTurnstileHost(targetHost) || isHostExempt(targetHost, config.exceptions)) {
          return true;
        }
      } catch (_) {}
    }
    return false;
  }

  const BLOCKED_REQUEST_PATTERNS = [
    "*://*.doubleclick.net/*",
    "*://*.googlesyndication.com/*",
    "*://*.googleadservices.com/*",
    "*://*.adservice.google.com/*",
    "*://*.moatads.com/*",
    "*://*.scorecardresearch.com/*",
    "*://*.quantserve.com/*",
    "*://*.criteo.com/*",
    "*://*.criteo.net/*",
    "*://*.adnxs.com/*",
    "*://*.taboola.com/*",
    "*://*.outbrain.com/*",
    "*://*.mgid.com/*",
    "*://*.popads.net/*",
    "*://*.popcash.net/*",
    "*://*.propellerads.com/*",
    "*://*.adsterra.com/*",
    "*://*.exoclick.com/*",
    "*://*.youtube.com/pagead/*",
    "*://*.youtube.com/api/stats/ads*",
    "*://*.youtube.com/ptracking*",
    "*://*.youtube.com/youtubei/v1/player/ad_break*",
    "*://*.googlevideo.com/ptracking*",
    "*://*.googlevideo.com/api/stats/ads*"
  ];

  if (browser.webRequest && browser.webRequest.onBeforeRequest) {
    try {
      browser.webRequest.onBeforeRequest.addListener(
        function (details) {
          if (shouldAllowRequest(details)) return {};
          return { cancel: true };
        },
        { urls: BLOCKED_REQUEST_PATTERNS },
        ["blocking"]
      );
    } catch (_err) {
      // Fail open gracefully if blocking webRequest is unavailable.
    }
  }
})();
