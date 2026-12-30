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
          config.enabled = msg.enabled !== false;
          config.exceptions = Array.isArray(msg.exceptions) ? msg.exceptions : [];
          broadcastConfig();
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
})();
