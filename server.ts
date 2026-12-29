import express from 'express';
import crypto from 'node:crypto';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { createServer as createViteServer } from 'vite';

const __filename = fileURLToPath(import.meta.url);
const __dirname = path.dirname(__filename);

const app = express();
app.use(express.json({ limit: '5mb' }));

import { isAdOrTrackerUrl, isExternalAppIntent } from './src/utils/adShield';
import { TRUSTED_FILTER_LIST_DEFINITIONS } from './src/utils/builtinFilterRules';
import { buildUnifiedDomShieldScript } from './src/utils/domShieldScriptBuilder';
import {
  DEFAULT_ADBLOCK_ENGINE_SETTINGS,
  FilterListManager,
  isTrustedFilterListUrl,
  validateDownloadedFilterText,
} from './src/utils/filterListManager';
import type { FilterListId } from './src/types';

const serverFilterManager = new FilterListManager();

function isPublicHttpUrl(rawUrl: string): URL | null {
  try {
    const parsed = new URL(rawUrl);
    if (parsed.protocol !== 'http:' && parsed.protocol !== 'https:') return null;
    const host = parsed.hostname.toLowerCase().replace(/^\[|\]$/g, '');
    if (
      !host ||
      host === 'localhost' ||
      host === '127.0.0.1' ||
      host === '0.0.0.0' ||
      host === '::1' ||
      host === '::' ||
      host === 'metadata.google.internal' ||
      host.startsWith('127.') ||
      host.startsWith('10.') ||
      host.startsWith('192.168.') ||
      host.startsWith('169.254.') ||
      /^172\.(1[6-9]|2\d|3[01])\./.test(host) ||
      /^(fe80|fc00|fd[0-9a-f]{2}):/i.test(host) ||
      /^0x[0-9a-f]+$/i.test(host) ||
      /^\d+$/.test(host) ||
      host.endsWith('.local') ||
      host.endsWith('.internal')
    ) {
      return null;
    }
    return parsed;
  } catch {
    return null;
  }
}

async function fetchWithSafeRedirects(
  rawUrl: string,
  init: RequestInit & { timeoutMs?: number } = {},
  maxHops = 5
): Promise<{ response: Response; finalUrl: string }> {
  let currentUrl = rawUrl;
  const timeoutMs = init.timeoutMs ?? 15000;
  for (let hop = 0; hop <= maxHops; hop++) {
    const safe = isPublicHttpUrl(currentUrl);
    if (!safe) {
      throw new Error('Blocked unsafe or private target URL');
    }
    const resp = await fetch(safe.toString(), {
      ...init,
      redirect: 'manual',
      signal: AbortSignal.timeout(timeoutMs),
    });
    if (resp.status >= 300 && resp.status < 400) {
      const loc = resp.headers.get('location');
      if (!loc) return { response: resp, finalUrl: safe.toString() };
      currentUrl = new URL(loc, safe).toString();
      continue;
    }
    return { response: resp, finalUrl: safe.toString() };
  }
  throw new Error('Too many redirects');
}

function detectSourceType(url: URL): 'youtube' | 'social' | 'direct' {
  const host = url.hostname.toLowerCase();
  if (host.includes('youtube.com') || host.includes('youtu.be')) {
    return 'youtube';
  }
  if (
    host.includes('tiktok.com') ||
    host.includes('instagram.com') ||
    host.includes('x.com') ||
    host.includes('twitter.com') ||
    host.includes('facebook.com') ||
    host.includes('fb.watch') ||
    host.includes('vimeo.com')
  ) {
    return 'social';
  }
  return 'direct';
}

app.post('/api/videograb/inspect', async (req, res) => {
  const { url } = req.body as { url?: string };
  if (!url || typeof url !== 'string') {
    return res.status(400).json({ error: 'URL is required' });
  }

  const parsed = isPublicHttpUrl(url.trim());
  if (!parsed) {
    return res.status(400).json({ error: 'Invalid or restricted URL. Use a public http(s) link.' });
  }

  const sourceType = detectSourceType(parsed);
  const pathSegment = parsed.pathname.split('/').filter(Boolean).pop() || 'media';

  if (sourceType === 'youtube') {
    try {
      const oembedUrl = `https://www.youtube.com/oembed?url=${encodeURIComponent(parsed.toString())}&format=json`;
      const resp = await fetch(oembedUrl, { signal: AbortSignal.timeout(5000) });
      if (resp.ok) {
        const data = (await resp.json()) as { title?: string; author_name?: string; thumbnail_url?: string };
        return res.json({
          sourceType,
          title: data.title || 'YouTube Media',
          author: data.author_name || 'YouTube',
          thumbnailUrl: data.thumbnail_url || null,
          contentType: 'video/mp4',
          contentLength: null,
          directDownloadable: false,
          filename: (data.title || 'youtube_media').replace(/[^\w.-]+/g, '_').slice(0, 60),
        });
      }
    } catch {
      // Fallback metadata when oEmbed is unreachable
    }

    return res.json({
      sourceType,
      title: `YouTube Video (${parsed.searchParams.get('v') || pathSegment})`,
      author: 'YouTube',
      thumbnailUrl: null,
      contentType: 'video/mp4',
      contentLength: null,
      directDownloadable: false,
      filename: `yt_${parsed.searchParams.get('v') || 'video'}`,
    });
  }

  if (sourceType === 'direct') {
    try {
      const headResp = await fetch(parsed.toString(), {
        method: 'HEAD',
        redirect: 'follow',
        signal: AbortSignal.timeout(6000),
      });
      const contentType = headResp.headers.get('content-type') || 'application/octet-stream';
      const contentLengthHeader = headResp.headers.get('content-length');
      const contentLength = contentLengthHeader ? Number(contentLengthHeader) : null;

      return res.json({
        sourceType,
        title: decodeURIComponent(pathSegment),
        author: parsed.hostname,
        thumbnailUrl: null,
        contentType,
        contentLength: Number.isFinite(contentLength) ? contentLength : null,
        directDownloadable: headResp.ok,
        filename: decodeURIComponent(pathSegment) || 'download.mp4',
      });
    } catch {
      return res.json({
        sourceType,
        title: decodeURIComponent(pathSegment),
        author: parsed.hostname,
        thumbnailUrl: null,
        contentType: 'video/mp4',
        contentLength: null,
        directDownloadable: false,
        filename: decodeURIComponent(pathSegment) || 'download.mp4',
      });
    }
  }

  return res.json({
    sourceType,
    title: `${parsed.hostname} Media`,
    author: parsed.hostname,
    thumbnailUrl: null,
    contentType: 'video/mp4',
    contentLength: null,
    directDownloadable: false,
    filename: `social_${Date.now()}.mp4`,
  });
});

app.get('/api/videograb/proxy', async (req, res) => {
  const rawUrl = typeof req.query.url === 'string' ? req.query.url : '';
  const filename =
    typeof req.query.filename === 'string'
      ? req.query.filename.replace(/[^\w.-]+/g, '_')
      : 'workkit_media.mp4';

  const parsed = isPublicHttpUrl(rawUrl);
  if (!parsed) {
    return res.status(400).json({ error: 'Invalid or restricted URL' });
  }

  try {
    const upstream = await fetch(parsed.toString(), {
      redirect: 'follow',
      signal: AbortSignal.timeout(25000),
    });
    if (!upstream.ok || !upstream.body) {
      return res.status(upstream.status || 502).json({ error: `Upstream returned HTTP ${upstream.status}` });
    }

    const contentType = upstream.headers.get('content-type') || 'application/octet-stream';
    const contentLength = upstream.headers.get('content-length');
    res.setHeader('Content-Type', contentType);
    if (contentLength) {
      res.setHeader('Content-Length', contentLength);
    }
    res.setHeader('Content-Disposition', `attachment; filename="${filename}"`);

    const arrayBuf = await upstream.arrayBuffer();
    return res.send(Buffer.from(arrayBuf));
  } catch (err) {
    const message = err instanceof Error ? err.message : 'Failed to fetch remote media';
    return res.status(502).json({ error: message });
  }
});

app.post('/api/health/proxy', async (req, res) => {
  const { url, method = 'GET', headers = {}, body } = req.body as {
    url?: string;
    method?: string;
    headers?: Record<string, string>;
    body?: unknown;
  };

  if (!url) {
    return res.status(400).json({ error: 'Target URL is required' });
  }

  const parsed = isPublicHttpUrl(url);
  if (!parsed) {
    return res.status(400).json({ error: 'Invalid or restricted target URL' });
  }

  const startedAt = Date.now();
  try {
    const allowedMethods = ['GET', 'POST', 'PUT', 'PATCH', 'DELETE'];
    const safeMethod = allowedMethods.includes(method.toUpperCase()) ? method.toUpperCase() : 'GET';

    const cleanHeaders: Record<string, string> = {};
    for (const [k, v] of Object.entries(headers || {})) {
      if (k && typeof v === 'string' && v.length > 0) {
        cleanHeaders[k] = v;
      }
    }
    if (!Object.keys(cleanHeaders).some((k) => k.toLowerCase() === 'user-agent')) {
      cleanHeaders['User-Agent'] = 'WorkBench/1.1';
    }

    const upstream = await fetch(parsed.toString(), {
      method: safeMethod,
      headers: cleanHeaders,
      body:
        safeMethod !== 'GET' && body !== undefined
          ? typeof body === 'string'
            ? body
            : JSON.stringify(body)
          : undefined,
      signal: AbortSignal.timeout(15000),
    });

    const elapsedMs = Date.now() - startedAt;
    const rawText = await upstream.text();
    let parsedJson: unknown = rawText;
    try {
      parsedJson = JSON.parse(rawText);
    } catch {
      // Keep raw text if response is not JSON
    }

    return res.json({
      status: upstream.status,
      statusText: upstream.statusText,
      elapsedMs,
      headers: Object.fromEntries(upstream.headers.entries()),
      data: parsedJson,
    });
  } catch (err) {
    const elapsedMs = Date.now() - startedAt;
    return res.status(502).json({
      status: 502,
      statusText: 'Bad Gateway',
      elapsedMs,
      error: err instanceof Error ? err.message : 'Upstream connection failed',
    });
  }
});

app.post('/api/health/decrypt-bpjs', (req, res) => {
  const { consId, secretKey, timestamp, encryptedPayload } = req.body as {
    consId?: string;
    secretKey?: string;
    timestamp?: string;
    encryptedPayload?: string;
  };

  if (!consId || !secretKey || !timestamp || !encryptedPayload) {
    return res.status(400).json({ error: 'consId, secretKey, timestamp, and encryptedPayload are required' });
  }

  try {
    const keySeed = `${consId}${secretKey}${timestamp}`;
    const keyHash = crypto.createHash('sha256').update(keySeed).digest();
    const iv = keyHash.subarray(0, 16);
    const decipher = crypto.createDecipheriv('aes-256-cbc', keyHash, iv);
    let decrypted = decipher.update(encryptedPayload, 'base64', 'utf8');
    decrypted += decipher.final('utf8');
    return res.json({ decrypted });
  } catch (err) {
    return res.status(400).json({
      error: err instanceof Error ? err.message : 'AES-256-CBC decryption failed',
    });
  }
});

// ============================================================
// Smart Browser Endpoints (AdShield Filter + Sniffer Proxy + YT)
// ============================================================

function buildBrowserShieldScript(pageUrl: string, adShieldEnabled: boolean): string {
  const cfg = JSON.stringify({ pageUrl, adShieldEnabled });
  return `
<script>
(function() {
  var CFG = ${cfg};
  var post = function(type, payload) {
    try {
      window.parent.postMessage(Object.assign({ __workbenchBrowser: true, type: type }, payload || {}), '*');
    } catch (e) {}
  };

  var AD_PATTERNS = [
    /doubleclick\\.net/i, /googlesyndication\\.com/i, /googleadservices\\.com/i,
    /popads\\.net/i, /popcash\\.net/i, /propellerads/i, /adsterra/i,
    /exoclick/i, /juicyads/i, /trafficjunky/i, /mgid\\.com/i, /taboola\\.com/i,
    /outbrain\\.com/i, /adnxs\\.com/i, /criteo\\./i, /onclickalgo/i,
    /betteradsystem/i, /histats\\.com/i, /\\/popunder/i, /\\/adserver/i, /vast\\.xml/i
  ];
  var INTENT_PREFIXES = [
    'intent:', 'market:', 'shopee:', 'tokopedia:', 'lazada:', 'blibli:',
    'bukalapak:', 'gojek:', 'grab:', 'dana:', 'ovo:', 'whatsapp:', 'tg:',
    'fb:', 'instagram:', 'tiktok:', 'snssdk'
  ];
  var IS_CF_RES = function(u) {
    try {
      var parsed = new URL(String(u || ''), document.baseURI || CFG.pageUrl);
      var h = parsed.hostname.toLowerCase();
      var p = parsed.pathname.toLowerCase();
      return (
        h === 'challenges.cloudflare.com' ||
        h.endsWith('.challenges.cloudflare.com') ||
        p.indexOf('/cdn-cgi/challenge-platform/') === 0 ||
        p.indexOf('/cdn-cgi/scripts/') === 0 ||
        p.indexOf('/turnstile/') === 0
      );
    } catch (e) { return false; }
  };
  var isAdUrl = function(u) {
    if (!CFG.adShieldEnabled || !u) return false;
    if (IS_CF_RES(u)) return false;
    var s = String(u);
    return AD_PATTERNS.some(function(re) { return re.test(s); });
  };
  var checkIntent = function(u) {
    var s = String(u || '').trim().toLowerCase();
    if (!s || s.startsWith('http://') || s.startsWith('https://') || s.startsWith('#') || s.startsWith('/')) return null;
    for (var i = 0; i < INTENT_PREFIXES.length; i++) {
      if (s.indexOf(INTENT_PREFIXES[i]) === 0) return INTENT_PREFIXES[i].replace(':', '');
    }
    if (/^[a-z][a-z0-9+.-]{1,24}:\\/\\//i.test(s)) return s.split(':')[0];
    if (s.indexOf('javascript:') === 0) return 'javascript';
    return null;
  };
  var reportedMedia = {};
  var reportMedia = function(rawUrl, mime) {
    if (!rawUrl) return;
    var s = String(rawUrl);
    if (s.indexOf('data:') === 0 || reportedMedia[s]) return;
    var lower = s.toLowerCase().split('?')[0];
    var mLower = String(mime || '').toLowerCase();
    var kind = null;
    if (/\\.m3u8$/.test(lower) || mLower.indexOf('mpegurl') !== -1) kind = 'm3u8';
    else if (/\\.mp4$/.test(lower) || mLower.indexOf('video/mp4') !== -1) kind = 'mp4';
    else if (/\\.webm$/.test(lower) || mLower.indexOf('video/webm') !== -1) kind = 'webm';
    else if (/\\.(mp3|m4a|aac)$/.test(lower) || mLower.indexOf('audio/') === 0) kind = 'audio';
    else if (mLower.indexOf('video/') === 0) kind = 'mp4';
    if (!kind) return;
    reportedMedia[s] = true;
    post('WB_MEDIA_DETECTED', { url: s, mimeType: mime || '', kind: kind, title: document.title || '' });
  };

  var NORM_URL = function(u) {
    try {
      var parsed = new URL(u, CFG.pageUrl);
      var p = parsed.pathname || '/';
      if (p.length > 1) p = p.replace(/\\/+$/, '') || '/';
      var kept = [];
      parsed.searchParams.forEach(function(val, key) {
        if (!/^(utm_source|utm_medium|utm_campaign|utm_term|utm_content|fbclid|gclid|mc_cid|mc_eid|_ga)$/i.test(key)) {
          kept.push([key, val]);
        }
      });
      kept.sort(function(a, b) { return a[0] < b[0] ? -1 : a[0] > b[0] ? 1 : (a[1] < b[1] ? -1 : a[1] > b[1] ? 1 : 0); });
      var q = kept.length ? '?' + kept.map(function(e) { return encodeURIComponent(e[0]) + '=' + encodeURIComponent(e[1]); }).join('&') : '';
      return parsed.protocol.toLowerCase() + '//' + parsed.hostname.toLowerCase() + p + q;
    } catch (e) {
      return String(u || '').split('#')[0].replace(/\\/+$/,'').toLowerCase();
    }
  };
  var REG_DOMAIN = function(u) {
    try {
      var h = new URL(u, CFG.pageUrl).hostname.toLowerCase().replace(/^www\\./, '');
      var p = h.split('.');
      if (p.length <= 2) return h;
      var l2 = p[p.length - 2] + '.' + p[p.length - 1];
      if (/^(co\\.id|ac\\.id|go\\.id|or\\.id|sch\\.id|web\\.id|co\\.uk|com\\.au|co\\.jp)$/.test(l2) && p.length >= 3) {
        return p[p.length - 3] + '.' + l2;
      }
      return l2;
    } catch (e) { return ''; }
  };
  var IS_SAME = function(u) {
    var a = REG_DOMAIN(CFG.pageUrl), b = REG_DOMAIN(u);
    return !!a && a === b;
  };

  // Smart window.open filter: block same-page click-hijack, ads, app-intents, cross-domain popups
  var origOpen = window.open;
  window.open = function(u) {
    var raw = String(u || '');
    var intent = checkIntent(raw);
    if (intent && CFG.adShieldEnabled) {
      post('WB_BLOCKED_INTENT', { scheme: intent, url: raw });
      return null;
    }
    try {
      var abs = new URL(raw, document.baseURI || CFG.pageUrl).toString();
      if (NORM_URL(abs) === NORM_URL(CFG.pageUrl)) {
        post('WB_BLOCKED_POPUP', { url: abs, canAllow: false });
        return null;
      }
      if (isAdUrl(abs)) {
        post('WB_BLOCKED_POPUP', { url: abs, canAllow: false });
        return null;
      }
      if (!CFG.adShieldEnabled || IS_SAME(abs)) {
        post('WB_OPEN_NEW_TAB', { url: abs });
        return null;
      }
      post('WB_BLOCKED_POPUP', { url: abs, canAllow: true });
      return null;
    } catch (e) {
      if (CFG.adShieldEnabled) {
        post('WB_BLOCKED_POPUP', { url: raw, canAllow: false });
        return null;
      }
    }
    return origOpen ? origOpen.apply(window, arguments) : null;
  };

  // Smart link & target="_blank" click guard
  document.addEventListener('click', function(ev) {
    var el = ev.target && ev.target.closest ? ev.target.closest('a, button, [data-href]') : null;
    if (!el) return;
    var href = el.getAttribute('href') || el.getAttribute('data-href') || '';
    if (!href || href.charAt(0) === '#') return;
    var intent = checkIntent(href);
    if (intent && CFG.adShieldEnabled) {
      ev.preventDefault();
      ev.stopImmediatePropagation();
      post('WB_BLOCKED_INTENT', { scheme: intent, url: href });
      return;
    }
    if (el.tagName === 'A') {
      try {
        var resolved = new URL(href, document.baseURI || CFG.pageUrl).toString();
        if (isAdUrl(resolved)) {
          ev.preventDefault();
          ev.stopImmediatePropagation();
          post('WB_BLOCKED_AD', { url: resolved });
          return;
        }
        if (CFG.adShieldEnabled) {
          var cs = getComputedStyle(el);
          var r = el.getBoundingClientRect();
          var isTrap = (parseFloat(cs.opacity || '1') < 0.08) || (r.width * r.height > window.innerWidth * window.innerHeight * 0.45 && !(el.textContent || '').trim());
          if (isTrap && !IS_SAME(resolved)) {
            ev.preventDefault();
            ev.stopImmediatePropagation();
            el.remove();
            post('WB_BLOCKED_POPUP', { url: resolved, canAllow: false });
            return;
          }
        }
        if (el.getAttribute('target') === '_blank') {
          ev.preventDefault();
          ev.stopImmediatePropagation();
          if (NORM_URL(resolved) === NORM_URL(CFG.pageUrl)) {
            post('WB_BLOCKED_POPUP', { url: resolved, canAllow: false });
          } else if (!CFG.adShieldEnabled || IS_SAME(resolved)) {
            post('WB_OPEN_NEW_TAB', { url: resolved });
          } else {
            post('WB_NAVIGATE', { url: resolved });
          }
          return;
        }
        if (/^https?:/i.test(resolved)) {
          ev.preventDefault();
          post('WB_NAVIGATE', { url: resolved });
        }
      } catch (e) {}
    }
  }, true);

  // Long-press / contextmenu on links -> Chrome-style link context menu
  var emitLinkContextMenu = function(el) {
    if (!el) return false;
    var rawHref = el.getAttribute('href') || '';
    if (!rawHref || rawHref.charAt(0) === '#') return false;
    try {
      var resolved = new URL(rawHref, document.baseURI || CFG.pageUrl).toString();
      if (!/^https?:/i.test(resolved)) return false;
      var img = el.querySelector ? el.querySelector('img') : null;
      var imgSrc = img && img.src ? img.src : '';
      post('WB_LINK_CONTEXT_MENU', {
        url: resolved,
        title: String(el.textContent || '').trim().slice(0, 140),
        imageUrl: imgSrc,
        kind: imgSrc ? 'image_link' : 'link'
      });
      return true;
    } catch (e) { return false; }
  };

  document.addEventListener('contextmenu', function(ev) {
    var el = ev.target && ev.target.closest ? ev.target.closest('a[href]') : null;
    if (!el) return;
    if (emitLinkContextMenu(el)) {
      ev.preventDefault();
      ev.stopImmediatePropagation();
    }
  }, true);

  // Intercept GET forms (e.g., Google Search, DuckDuckGo) so submitting navigates the Smart Browser cleanly
  document.addEventListener('submit', function(ev) {
    var form = ev.target;
    if (!form || form.tagName !== 'FORM') return;
    var method = String(form.getAttribute('method') || 'GET').toUpperCase();
    if (method !== 'GET') return;
    try {
      var action = form.getAttribute('action') || CFG.pageUrl;
      var target = new URL(action, document.baseURI || CFG.pageUrl);
      var fd = new FormData(form);
      fd.forEach(function(val, key) {
        target.searchParams.append(key, String(val));
      });
      if (/^https?:/i.test(target.toString())) {
        ev.preventDefault();
        ev.stopImmediatePropagation();
        post('WB_NAVIGATE', { url: target.toString() });
      }
    } catch (e) {}
  }, true);

  // Network Fetch & XHR interceptor
  if (typeof window.fetch === 'function') {
    var origFetch = window.fetch;
    window.fetch = function(input, init) {
      var u = typeof input === 'string' ? input : (input && input.url) || '';
      var intent = checkIntent(u);
      if (intent && CFG.adShieldEnabled) {
        post('WB_BLOCKED_INTENT', { scheme: intent, url: u });
        return Promise.reject(new Error('Blocked external scheme'));
      }
      if (isAdUrl(u)) {
        post('WB_BLOCKED_AD', { url: u });
        return Promise.resolve(new Response('', { status: 204 }));
      }
      reportMedia(u, '');
      return origFetch.apply(window, arguments).then(function(resp) {
        try {
          var ct = resp.headers && resp.headers.get ? resp.headers.get('content-type') : '';
          reportMedia(resp.url || u, ct);
        } catch (e) {}
        return resp;
      });
    };
  }

  if (window.XMLHttpRequest && XMLHttpRequest.prototype) {
    var origXhrOpen = XMLHttpRequest.prototype.open;
    XMLHttpRequest.prototype.open = function(method, url) {
      var s = String(url || '');
      if (isAdUrl(s)) {
        post('WB_BLOCKED_AD', { url: s });
        return origXhrOpen.call(this, method, 'about:blank');
      }
      reportMedia(s, '');
      return origXhrOpen.apply(this, arguments);
    };
  }

  // DOM video / media element sniffer + overlay cleaner
  var scanDomMedia = function() {
    document.querySelectorAll('video, source, audio').forEach(function(node) {
      var src = node.currentSrc || node.getAttribute('src') || '';
      if (src) reportMedia(src, node.getAttribute('type') || '');
    });
    if (CFG.adShieldEnabled) {
      document.querySelectorAll('[id*="pop"], [class*="ad-overlay"], [class*="popup-ad"], ins.adsbygoogle').forEach(function(adNode) {
        if (adNode && adNode.style) {
          adNode.style.display = 'none';
        }
      });
    }
  };
  var boot = function() {
    post('WB_PAGE_META', { title: document.title || CFG.pageUrl, url: CFG.pageUrl });
    document.querySelectorAll('video, source, audio').forEach(function(node) {
      var src = node.currentSrc || node.getAttribute('src') || '';
      if (src) reportMedia(src, node.getAttribute('type') || '');
    });
  };
  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', boot);
  } else {
    boot();
  }
})();
</script>
<script>
${buildUnifiedDomShieldScript({
  pageUrl,
  adShieldEnabled,
  cosmeticFilteringEnabled: true,
  smartScoringEnabled: true,
  adSpyglassProtectionEnabled: true,
  notificationPromptGuardEnabled: true,
  popupProtectionEnabled: true,
  redirectProtectionLevel: 'balanced',
  diagnosticMode: false,
  siteExceptionActive: false,
  genericSelectors: serverFilterManager.extractNativeRulePack(DEFAULT_ADBLOCK_ENGINE_SETTINGS).genericCosmeticSelectors,
  domainCosmeticRules: serverFilterManager.extractNativeRulePack(DEFAULT_ADBLOCK_ENGINE_SETTINGS).domainCosmeticRules,
  cosmeticExceptionRules: serverFilterManager.extractNativeRulePack(DEFAULT_ADBLOCK_ENGINE_SETTINGS).cosmeticExceptionRules,
  dynamicBlockedDomains: serverFilterManager.extractNativeRulePack(DEFAULT_ADBLOCK_ENGINE_SETTINGS).blockedDomains.slice(0, 250),
  transport: 'iframe',
})}
</script>`;
}

function isServerAdOrTracker(targetUrl: string, sourceUrl = '', reqType: 'script' | 'image' | 'sub_frame' | 'other' = 'other'): boolean {
  if (isAdOrTrackerUrl(targetUrl, true)) return true;
  const evalRes = serverFilterManager.evaluateNetworkRequest({
    url: targetUrl,
    sourceUrl: sourceUrl || targetUrl,
    type: reqType,
    settings: DEFAULT_ADBLOCK_ENGINE_SETTINGS,
    cloudflareChallengeExceptionEnabled: true,
  });
  return evalRes.blocked;
}

function rewriteHtmlForBrowser(
  html: string,
  baseUrl: string,
  adShieldEnabled: boolean
): { html: string; blockedCount: number } {
  let blockedCount = 0;
  let out = html;

  if (adShieldEnabled) {
    // Strip external ad scripts & ad iframes matched by EasyList/EasyPrivacy/AdGuard
    out = out.replace(/<script\b[^>]*src\s*=\s*["']([^"']+)["'][^>]*>[\s\S]*?<\/script>/gi, (full, src) => {
      try {
        const abs = new URL(src, baseUrl).toString();
        if (isServerAdOrTracker(abs, baseUrl, 'script')) {
          blockedCount++;
          return '<!-- blocked by AdShield -->';
        }
      } catch {
        // ignore invalid URL
      }
      return full;
    });

    out = out.replace(/<iframe\b[^>]*src\s*=\s*["']([^"']+)["'][^>]*>[\s\S]*?<\/iframe>/gi, (full, src) => {
      try {
        const abs = new URL(src, baseUrl).toString();
        if (isServerAdOrTracker(abs, baseUrl, 'sub_frame')) {
          blockedCount++;
          return '<!-- blocked ad iframe by AdShield -->';
        }
      } catch {
        // ignore invalid URL
      }
      return full;
    });
  }

  // Rewrite src / poster attributes cleanly through /api/browser/asset
  const assetAttrRegex = /\b(src|poster)\s*=\s*["']([^"']+)["']/gi;
  out = out.replace(assetAttrRegex, (full, attr, rawVal) => {
    const trimmed = String(rawVal).trim();
    if (!trimmed || trimmed.startsWith('data:') || trimmed.startsWith('blob:') || trimmed.startsWith('#')) {
      return full;
    }
    const intent = isExternalAppIntent(trimmed);
    if (intent.blocked) {
      if (adShieldEnabled) blockedCount++;
      return `${attr}="about:blank"`;
    }
    try {
      const abs = new URL(trimmed, baseUrl).toString();
      if (adShieldEnabled && isServerAdOrTracker(abs, baseUrl, 'other')) {
        blockedCount++;
        return `${attr}="about:blank"`;
      }
      const proxied = `/api/browser/asset?url=${encodeURIComponent(abs)}&source=${encodeURIComponent(baseUrl)}&adShield=${adShieldEnabled ? '1' : '0'}`;
      return `${attr}="${proxied}"`;
    } catch {
      return full;
    }
  });

  const baseTag = `<base href="${baseUrl.replace(/"/g, '&quot;')}">`;
  const cosmeticRes = adShieldEnabled
    ? serverFilterManager.getCosmeticRulesForPage(baseUrl, DEFAULT_ADBLOCK_ENGINE_SETTINGS.perSiteExceptions)
    : { styles: '', allowed: false };
  const cosmeticTag = cosmeticRes.styles
    ? `<style id="__wb_server_cosmetics">${cosmeticRes.styles}</style>`
    : '';
  const shieldScript = buildBrowserShieldScript(baseUrl, adShieldEnabled);

  if (/<head\b[^>]*>/i.test(out)) {
    out = out.replace(/<head\b[^>]*>/i, (m) => `${m}\n${baseTag}\n${cosmeticTag}\n${shieldScript}`);
  } else {
    out = `${baseTag}\n${cosmeticTag}\n${shieldScript}\n${out}`;
  }

  return { html: out, blockedCount };
}

app.get('/api/browser/filter-list', async (req, res) => {
  const rawId = typeof req.query.id === 'string' ? req.query.id.trim() : '';
  if (!Object.prototype.hasOwnProperty.call(TRUSTED_FILTER_LIST_DEFINITIONS, rawId)) {
    return res.status(400).send('Invalid filter list id');
  }
  const def = TRUSTED_FILTER_LIST_DEFINITIONS[rawId as FilterListId];
  if (!isTrustedFilterListUrl(def.sourceUrl)) {
    return res.status(403).send('Untrusted filter source URL');
  }

  try {
    const { response: upstream } = await fetchWithSafeRedirects(def.sourceUrl, {
      headers: {
        'User-Agent': 'WorkKit-SmartBrowser-FilterUpdater/1.0',
        Accept: 'text/plain,text/*;q=0.9',
      },
      timeoutMs: 20000,
    });
    if (!upstream.ok) {
      return res.status(upstream.status).send(`Upstream HTTP ${upstream.status}`);
    }
    const text = await upstream.text();
    const validation = validateDownloadedFilterText(text);
    if (!validation.valid) {
      return res.status(422).send(validation.reason || 'Filter validation failed');
    }
    res.setHeader('Content-Type', 'text/plain; charset=utf-8');
    res.setHeader('X-Content-Type-Options', 'nosniff');
    return res.send(text);
  } catch (err) {
    return res.status(502).send(err instanceof Error ? err.message : 'Failed to fetch filter list');
  }
});

const ALLOWED_DOH_PRESET_ENDPOINTS: Record<string, string> = {
  cloudflare: 'https://cloudflare-dns.com/dns-query',
  google: 'https://dns.google/dns-query',
  adguard: 'https://dns.adguard-dns.com/dns-query',
};

function isValidPublicDohHttpsUrl(rawUrl: string): boolean {
  try {
    const parsed = new URL(rawUrl);
    if (parsed.protocol !== 'https:') return false;
    if (parsed.username || parsed.password) return false;
    const host = parsed.hostname.toLowerCase().replace(/^\[|\]$/g, '');
    if (!host || !host.includes('.')) return false;
    if (host === 'localhost' || host.endsWith('.localhost') || host.endsWith('.local')) return false;
    if (host === '::1' || host === '0.0.0.0' || host === '::') return false;
    const m = /^(\d{1,3})\.(\d{1,3})\.(\d{1,3})\.(\d{1,3})$/.exec(host);
    if (m) {
      const a = Number(m[1]);
      const b = Number(m[2]);
      if (a === 127 || a === 10 || a === 0) return false;
      if (a === 169 && b === 254) return false;
      if (a === 172 && b >= 16 && b <= 31) return false;
      if (a === 192 && b === 168) return false;
      if (a === 100 && b >= 64 && b <= 127) return false;
    }
    if (host.startsWith('fc') || host.startsWith('fd') || host.startsWith('fe80:')) return false;
    return true;
  } catch {
    return false;
  }
}

function buildDnsWireQuery(domain: string, qtype = 1): Buffer {
  const labels = domain
    .toLowerCase()
    .split('.')
    .map((part) => part.trim())
    .filter(Boolean);
  const parts: Buffer[] = [];
  // Header: ID=0x0000 (RFC 8484), RD=1 (0x0100), QDCOUNT=1
  const header = Buffer.from([0x00, 0x00, 0x01, 0x00, 0x00, 0x01, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00]);
  parts.push(header);
  for (const label of labels) {
    const labelBuf = Buffer.from(label, 'ascii');
    parts.push(Buffer.from([labelBuf.length]));
    parts.push(labelBuf);
  }
  parts.push(Buffer.from([0x00, (qtype >> 8) & 0xff, qtype & 0xff, 0x00, 0x01]));
  return Buffer.concat(parts);
}

function skipDnsName(buf: Buffer, offset: number): number {
  let pos = offset;
  let guard = 0;
  while (pos < buf.length && guard++ < 128) {
    const len = buf[pos];
    if (len === 0) return pos + 1;
    if ((len & 0xc0) === 0xc0) return pos + 2;
    pos += 1 + len;
  }
  return buf.length;
}

function parseDnsWireAddresses(buf: Buffer): string[] {
  if (buf.length < 12) return [];
  const qdCount = buf.readUInt16BE(4);
  const anCount = buf.readUInt16BE(6);
  let pos = 12;
  for (let i = 0; i < qdCount; i++) {
    pos = skipDnsName(buf, pos) + 4;
    if (pos > buf.length) return [];
  }
  const ips: string[] = [];
  for (let i = 0; i < anCount && pos + 12 <= buf.length; i++) {
    pos = skipDnsName(buf, pos);
    if (pos + 10 > buf.length) break;
    const type = buf.readUInt16BE(pos);
    const rdLength = buf.readUInt16BE(pos + 8);
    pos += 10;
    if (pos + rdLength > buf.length) break;
    if (type === 1 && rdLength === 4) {
      ips.push(`${buf[pos]}.${buf[pos + 1]}.${buf[pos + 2]}.${buf[pos + 3]}`);
    } else if (type === 28 && rdLength === 16) {
      const segs: string[] = [];
      for (let s = 0; s < 16; s += 2) {
        segs.push(buf.readUInt16BE(pos + s).toString(16));
      }
      ips.push(segs.join(':'));
    }
    pos += rdLength;
  }
  return ips;
}

app.post('/api/browser/doh-test', async (req, res) => {
  const provider = typeof req.body?.provider === 'string' ? req.body.provider.trim() : 'cloudflare';
  const rawCustomEndpoint = typeof req.body?.endpoint === 'string' ? req.body.endpoint.trim() : '';
  const rawDomain = typeof req.body?.domain === 'string' ? req.body.domain.trim().toLowerCase() : 'example.com';

  const domain = /^[a-z0-9.-]+\.[a-z]{2,}$/i.test(rawDomain) ? rawDomain : 'example.com';
  const endpoint =
    provider === 'custom'
      ? rawCustomEndpoint
      : ALLOWED_DOH_PRESET_ENDPOINTS[provider] || ALLOWED_DOH_PRESET_ENDPOINTS.cloudflare;

  if (!isValidPublicDohHttpsUrl(endpoint)) {
    return res.status(400).json({
      ok: false,
      endpoint,
      domain,
      resolvedIps: [],
      latencyMs: 0,
      error: 'Invalid or restricted DoH endpoint URL (HTTPS public host required).',
    });
  }

  const startedAt = Date.now();
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), 8000);
  try {
    const queryPacket = buildDnsWireQuery(domain, 1);
    const upstream = await fetch(endpoint, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/dns-message',
        Accept: 'application/dns-message',
        'User-Agent': 'WorkBench-DoH-Tester/1.0',
      },
      body: new Uint8Array(queryPacket),
      redirect: 'error',
      signal: controller.signal,
    });
    const latencyMs = Date.now() - startedAt;
    if (!upstream.ok) {
      return res.status(502).json({
        ok: false,
        provider,
        endpoint,
        domain,
        resolvedIps: [],
        latencyMs,
        error: `DoH server responded HTTP ${upstream.status}`,
      });
    }
    const wireBuf = Buffer.from(await upstream.arrayBuffer());
    const resolvedIps = parseDnsWireAddresses(wireBuf);
    return res.json({
      ok: resolvedIps.length > 0,
      provider,
      endpoint,
      domain,
      resolvedIps,
      latencyMs,
      error: resolvedIps.length > 0 ? undefined : 'DoH server returned no A/AAAA records.',
    });
  } catch (err) {
    return res.status(502).json({
      ok: false,
      provider,
      endpoint,
      domain,
      resolvedIps: [],
      latencyMs: Date.now() - startedAt,
      error: err instanceof Error ? err.message : 'DoH request failed',
    });
  } finally {
    clearTimeout(timer);
  }
});

app.get('/api/browser/fetch', async (req, res) => {
  const rawUrl = typeof req.query.url === 'string' ? req.query.url.trim() : '';
  const adShieldEnabled = req.query.adShield !== '0';
  const desktopMode = req.query.desktopMode === '1';

  if (!rawUrl) {
    return res.status(400).send('URL is required');
  }

  const intent = isExternalAppIntent(rawUrl);
  if (intent.blocked) {
    return res.status(403).json({
      blocked: true,
      reason: 'external_intent',
      scheme: intent.scheme,
    });
  }

  if (!isPublicHttpUrl(rawUrl)) {
    return res.status(400).send('Invalid or restricted URL');
  }

  if (adShieldEnabled && isAdOrTrackerUrl(rawUrl)) {
    return res.status(200).send('<!doctype html><html><body><p style="font-family:sans-serif;padding:24px;">Diblokir oleh WorkBench AdShield.</p></body></html>');
  }

  try {
    const ua = desktopMode
      ? 'Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36'
      : 'Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36';

    const { response: upstream, finalUrl } = await fetchWithSafeRedirects(rawUrl, {
      headers: {
        'User-Agent': ua,
        Accept: 'text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8',
        'Accept-Language': 'id-ID,id;q=0.9,en-US;q=0.8,en;q=0.7',
      },
      timeoutMs: 18000,
    });

    const ct = upstream.headers.get('content-type') || 'text/html; charset=utf-8';
    res.setHeader('X-WorkBench-Final-Url', finalUrl);

    if (!ct.includes('text/html') && !ct.includes('application/xhtml')) {
      res.setHeader('Content-Type', ct);
      const buf = await upstream.arrayBuffer();
      return res.send(Buffer.from(buf));
    }

    const rawHtml = await upstream.text();
    const { html: safeHtml, blockedCount } = rewriteHtmlForBrowser(rawHtml, finalUrl, adShieldEnabled);

    // Also inspect raw HTML for embedded MP4 / M3U8 links so sniffed media is immediately available
    const m3u8Matches = Array.from(
      new Set(
        (rawHtml.match(/https?:\/\/[^\s"'<>\\]+?\.(?:m3u8|mp4|webm)(?:\?[^\s"'<>\\]*)?/gi) || []).slice(0, 12)
      )
    );

    const extraMetaScript = m3u8Matches.length
      ? `<script>try{window.parent.postMessage({__workbenchBrowser:true,type:'WB_HTML_MEDIA_LIST',urls:${JSON.stringify(m3u8Matches)},blockedCount:${blockedCount},finalUrl:${JSON.stringify(finalUrl)}},'*');}catch(e){}</script>`
      : `<script>try{window.parent.postMessage({__workbenchBrowser:true,type:'WB_FETCH_DONE',blockedCount:${blockedCount},finalUrl:${JSON.stringify(finalUrl)}},'*');}catch(e){}</script>`;

    res.setHeader('Content-Type', 'text/html; charset=utf-8');
    return res.send(`${safeHtml}\n${extraMetaScript}`);
  } catch (err) {
    const msg = err instanceof Error ? err.message : 'Failed to load page';
    return res
      .status(502)
      .setHeader('Content-Type', 'text/html; charset=utf-8')
      .send(
        `<!doctype html><html><body style="font-family:sans-serif;padding:24px;color:#334155;"><h3>Gagal memuat halaman</h3><p>${msg.replace(/[<>&]/g, '')}</p></body></html>`
      );
  }
});

app.get('/api/browser/asset', async (req, res) => {
  const rawUrl = typeof req.query.url === 'string' ? req.query.url.trim() : '';
  const sourceUrl = typeof req.query.source === 'string' ? req.query.source.trim() : '';
  const adShieldEnabled = req.query.adShield !== '0';

  if (!isPublicHttpUrl(rawUrl)) {
    return res.status(400).end();
  }
  if (adShieldEnabled && isServerAdOrTracker(rawUrl, sourceUrl, 'other')) {
    res.setHeader('X-WorkBench-Blocked', 'ad');
    return res.status(204).end();
  }

  try {
    const reqHeaders: Record<string, string> = {
      'User-Agent':
        'Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36',
    };
    if (typeof req.headers.range === 'string') {
      reqHeaders['Range'] = req.headers.range;
    }

    const { response: upstream } = await fetchWithSafeRedirects(rawUrl, {
      headers: reqHeaders,
      timeoutMs: 20000,
    });

    const ct = upstream.headers.get('content-type') || 'application/octet-stream';
    const cl = upstream.headers.get('content-length');
    const cr = upstream.headers.get('content-range');
    const ar = upstream.headers.get('accept-ranges');

    res.status(upstream.status);
    res.setHeader('Content-Type', ct);
    if (cl) res.setHeader('Content-Length', cl);
    if (cr) res.setHeader('Content-Range', cr);
    if (ar) res.setHeader('Accept-Ranges', ar);

    const buf = await upstream.arrayBuffer();
    return res.send(Buffer.from(buf));
  } catch {
    return res.status(502).end();
  }
});

app.post('/api/browser/youtube-info', async (req, res) => {
  const { url, videoId } = req.body as { url?: string; videoId?: string };
  const targetUrl =
    url && isPublicHttpUrl(url)
      ? url
      : videoId && /^[a-zA-Z0-9_-]{6,16}$/.test(videoId)
        ? `https://www.youtube.com/watch?v=${videoId}`
        : '';

  if (!targetUrl) {
    return res.status(400).json({ error: 'Valid YouTube URL or videoId required' });
  }

  let title = 'YouTube Video';
  let channel = 'YouTube';
  let thumbnailUrl = videoId ? `https://i.ytimg.com/vi/${videoId}/hqdefault.jpg` : '';
  const playlist: Array<{ videoId: string; title: string; channel: string; thumbnailUrl: string; url: string }> = [];

  try {
    const oembedUrl = `https://www.youtube.com/oembed?url=${encodeURIComponent(targetUrl)}&format=json`;
    const oResp = await fetch(oembedUrl, { signal: AbortSignal.timeout(5000) });
    if (oResp.ok) {
      const data = (await oResp.json()) as {
        title?: string;
        author_name?: string;
        thumbnail_url?: string;
      };
      if (data.title) title = data.title;
      if (data.author_name) channel = data.author_name;
      if (data.thumbnail_url) thumbnailUrl = data.thumbnail_url;
    }
  } catch {
    // Fallback below
  }

  // Fetch watch page metadata to extract suggested next videos cleanly
  try {
    const { response: watchResp } = await fetchWithSafeRedirects(targetUrl, {
      headers: {
        'User-Agent':
          'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36',
        'Accept-Language': 'en-US,en;q=0.9',
      },
      timeoutMs: 8000,
    });
    if (watchResp.ok) {
      const html = await watchResp.text();
      const vidMatches = html.matchAll(/"videoId":"([a-zA-Z0-9_-]{11})"[^}]{0,220}"title":\{"simpleText":"([^"]{3,90})"\}/g);
      const seen = new Set<string>(videoId ? [videoId] : []);
      for (const m of vidMatches) {
        const nextId = m[1];
        const nextTitle = m[2].replace(/\\u0026/g, '&');
        if (!seen.has(nextId)) {
          seen.add(nextId);
          playlist.push({
            videoId: nextId,
            title: nextTitle,
            channel: 'YouTube Suggested',
            thumbnailUrl: `https://i.ytimg.com/vi/${nextId}/hqdefault.jpg`,
            url: `https://www.youtube.com/watch?v=${nextId}`,
          });
          if (playlist.length >= 6) break;
        }
      }
    }
  } catch {
    // Suggested videos optional
  }

  return res.json({
    ok: true,
    videoId: videoId || '',
    title,
    channel,
    thumbnailUrl,
    url: targetUrl,
    playlist,
  });
});

// ============================================================
// Download Manager Endpoints (HTTP Range + Torrent Tracker)
// ============================================================

function parseFilenameFromHeaders(headers: Headers, fallbackUrl: URL): string {
  const disp = headers.get('content-disposition') || '';
  const utfMatch = /filename\*=UTF-8''([^;\n]+)/i.exec(disp);
  if (utfMatch?.[1]) {
    try {
      return decodeURIComponent(utfMatch[1]).replace(/[\\/:*?"<>|]/g, '_');
    } catch {
      // ignore
    }
  }
  const plainMatch = /filename=["']?([^"';\n]+)["']?/i.exec(disp);
  if (plainMatch?.[1]) {
    return plainMatch[1].trim().replace(/[\\/:*?"<>|]/g, '_');
  }
  const seg = fallbackUrl.pathname.split('/').filter(Boolean).pop() || 'download.bin';
  try {
    return decodeURIComponent(seg).replace(/[\\/:*?"<>|]/g, '_') || 'download.bin';
  } catch {
    return 'download.bin';
  }
}

app.post('/api/downloads/probe', async (req, res) => {
  const { url } = req.body as { url?: string };
  if (!url || typeof url !== 'string') {
    return res.status(400).json({ error: 'URL is required' });
  }
  const parsed = isPublicHttpUrl(url.trim());
  if (!parsed) {
    return res.status(400).json({ error: 'URL tidak valid atau mengarah ke jaringan lokal yang dibatasi.' });
  }

  try {
    let { response: upstream, finalUrl } = await fetchWithSafeRedirects(parsed.toString(), {
      method: 'HEAD',
      headers: { 'User-Agent': 'WorkBench-Downloader/1.2' },
      timeoutMs: 10000,
    });

    if (!upstream.ok || !upstream.headers.get('content-length')) {
      const ranged = await fetchWithSafeRedirects(parsed.toString(), {
        method: 'GET',
        headers: {
          'User-Agent': 'WorkBench-Downloader/1.2',
          Range: 'bytes=0-0',
        },
        timeoutMs: 10000,
      });
      upstream = ranged.response;
      finalUrl = ranged.finalUrl;
    }

    const finalParsed = new URL(finalUrl);
    const filename = parseFilenameFromHeaders(upstream.headers, finalParsed);
    const mimeType = upstream.headers.get('content-type') || 'application/octet-stream';
    const contentRange = upstream.headers.get('content-range') || '';
    const contentLengthHeader = upstream.headers.get('content-length');
    const acceptRanges = (upstream.headers.get('accept-ranges') || '').toLowerCase();

    let totalBytes = 0;
    const rangeTotalMatch = /\/(\d+)$/.exec(contentRange);
    if (rangeTotalMatch) {
      totalBytes = Number(rangeTotalMatch[1]) || 0;
    } else if (contentLengthHeader) {
      totalBytes = Number(contentLengthHeader) || 0;
    }

    const supportsRange = upstream.status === 206 || acceptRanges.includes('bytes');

    return res.json({
      ok: upstream.ok || upstream.status === 206,
      finalUrl,
      filename,
      mimeType,
      totalBytes,
      supportsRange,
      status: upstream.status,
    });
  } catch (err) {
    return res.status(502).json({
      error: err instanceof Error ? err.message : 'Gagal memeriksa URL unduhan',
    });
  }
});

app.get('/api/downloads/chunk', async (req, res) => {
  const rawUrl = typeof req.query.url === 'string' ? req.query.url.trim() : '';
  const start = typeof req.query.start === 'string' ? Number(req.query.start) : null;
  const end = typeof req.query.end === 'string' ? Number(req.query.end) : null;

  if (!isPublicHttpUrl(rawUrl)) {
    return res.status(400).json({ error: 'Invalid or restricted URL' });
  }

  const reqHeaders: Record<string, string> = {
    'User-Agent': 'WorkBench-Downloader/1.2',
  };
  if (start !== null && Number.isFinite(start) && start >= 0) {
    if (end !== null && Number.isFinite(end) && end >= start) {
      reqHeaders['Range'] = `bytes=${Math.floor(start)}-${Math.floor(end)}`;
    } else {
      reqHeaders['Range'] = `bytes=${Math.floor(start)}-`;
    }
  } else if (typeof req.headers.range === 'string') {
    reqHeaders['Range'] = req.headers.range;
  }

  try {
    const { response: upstream } = await fetchWithSafeRedirects(rawUrl, {
      method: 'GET',
      headers: reqHeaders,
      timeoutMs: 30000,
    });

    if (!upstream.ok && upstream.status !== 206) {
      return res.status(upstream.status).json({ error: `Upstream HTTP ${upstream.status}` });
    }

    res.status(upstream.status);
    const ct = upstream.headers.get('content-type') || 'application/octet-stream';
    const cl = upstream.headers.get('content-length');
    const cr = upstream.headers.get('content-range');
    res.setHeader('Content-Type', ct);
    if (cl) res.setHeader('Content-Length', cl);
    if (cr) res.setHeader('Content-Range', cr);
    res.setHeader('Accept-Ranges', 'bytes');

    const buf = await upstream.arrayBuffer();
    return res.send(Buffer.from(buf));
  } catch (err) {
    return res.status(502).json({
      error: err instanceof Error ? err.message : 'Failed to fetch range chunk',
    });
  }
});

function percentEncodeHashHex(hex: string): string {
  let out = '';
  for (let i = 0; i < hex.length; i += 2) {
    out += `%${hex.slice(i, i + 2).toUpperCase()}`;
  }
  return out;
}

function decodeSimpleBencodeDict(buf: Buffer, offset = 0): { val: unknown; next: number } {
  const ch = buf[offset];
  if (ch === 0x69) {
    const end = buf.indexOf(0x65, offset + 1);
    return { val: Number(buf.subarray(offset + 1, end).toString('utf8')), next: end + 1 };
  }
  if (ch === 0x6c) {
    const list: unknown[] = [];
    let cur = offset + 1;
    while (cur < buf.length && buf[cur] !== 0x65) {
      const item = decodeSimpleBencodeDict(buf, cur);
      list.push(item.val);
      cur = item.next;
    }
    return { val: list, next: cur + 1 };
  }
  if (ch === 0x64) {
    const dict: Record<string, unknown> = {};
    let cur = offset + 1;
    while (cur < buf.length && buf[cur] !== 0x65) {
      const k = decodeSimpleBencodeDict(buf, cur);
      const v = decodeSimpleBencodeDict(buf, k.next);
      dict[Buffer.isBuffer(k.val) ? k.val.toString('utf8') : String(k.val)] = v.val;
      cur = v.next;
    }
    return { val: dict, next: cur + 1 };
  }
  if (ch >= 0x30 && ch <= 0x39) {
    const colon = buf.indexOf(0x3a, offset);
    const len = Number(buf.subarray(offset, colon).toString('utf8'));
    const start = colon + 1;
    return { val: buf.subarray(start, start + len), next: start + len };
  }
  throw new Error('Invalid bencode');
}

app.post('/api/downloads/torrent/inspect', async (req, res) => {
  const { infoHash, trackers = [] } = req.body as {
    infoHash?: string;
    trackers?: string[];
  };

  if (!infoHash || !/^[a-fA-F0-9]{40}$/.test(infoHash.trim())) {
    return res.status(400).json({ error: 'Valid 40-char infoHash required' });
  }

  const cleanHash = infoHash.trim().toLowerCase();
  const encodedHash = percentEncodeHashHex(cleanHash);
  const peerId = `-WB0120-${crypto.randomBytes(6).toString('hex')}`;

  let bestSeeds = 0;
  let bestPeers = 0;
  let checkedTrackers = 0;
  const peerEndpoints: string[] = [];

  const httpTrackers = trackers.filter(
    (tr) => typeof tr === 'string' && isPublicHttpUrl(tr.trim()) !== null
  );

  for (const tracker of httpTrackers.slice(0, 4)) {
    try {
      const sep = tracker.includes('?') ? '&' : '?';
      const announceUrl = `${tracker}${sep}info_hash=${encodedHash}&peer_id=${encodeURIComponent(
        peerId
      )}&port=6881&uploaded=0&downloaded=0&left=1000&compact=1&numwant=20&event=started`;

      const { response: trResp } = await fetchWithSafeRedirects(announceUrl, {
        headers: { 'User-Agent': 'WorkBench-BitTorrent/1.2' },
        timeoutMs: 4500,
      });
      if (!trResp.ok) continue;
      checkedTrackers++;
      const arr = Buffer.from(await trResp.arrayBuffer());
      const parsed = decodeSimpleBencodeDict(arr, 0).val as Record<string, unknown>;
      const complete = Number(parsed.complete || 0);
      const incomplete = Number(parsed.incomplete || 0);
      if (Number.isFinite(complete) && complete > bestSeeds) bestSeeds = complete;
      if (Number.isFinite(incomplete) && incomplete > bestPeers) bestPeers = incomplete;

      if (Buffer.isBuffer(parsed.peers)) {
        const pBuf = parsed.peers;
        for (let i = 0; i + 6 <= pBuf.length; i += 6) {
          const ip = `${pBuf[i]}.${pBuf[i + 1]}.${pBuf[i + 2]}.${pBuf[i + 3]}`;
          const port = pBuf.readUInt16BE(i + 4);
          if (port > 0) peerEndpoints.push(`${ip}:${port}`);
        }
      }
    } catch {
      // Skip unreachable tracker
    }
  }

  return res.json({
    ok: true,
    infoHash: cleanHash,
    seeds: bestSeeds,
    peers: bestPeers,
    checkedTrackers,
    peerEndpoints: peerEndpoints.slice(0, 15),
  });
});

async function startServer() {
  const isProd = process.env.NODE_ENV === 'production';

  if (!isProd) {
    // Serve a WebSocket-free Vite client shim since HMR WebSockets are disabled in the preview proxy
    app.get('/@vite/client', (_req, res) => {
      res.setHeader('Content-Type', 'application/javascript; charset=utf-8');
      res.send(`
const sheetsMap = new Map();
if (typeof document !== 'undefined') {
  document.querySelectorAll('style[data-vite-dev-id]').forEach((el) => {
    sheetsMap.set(el.getAttribute('data-vite-dev-id'), el);
  });
}
export function updateStyle(id, content) {
  let style = sheetsMap.get(id);
  if (!style) {
    style = document.createElement('style');
    style.setAttribute('type', 'text/css');
    style.setAttribute('data-vite-dev-id', id);
    style.textContent = content;
    document.head.appendChild(style);
    sheetsMap.set(id, style);
  } else {
    style.textContent = content;
  }
}
export function removeStyle(id) {
  const style = sheetsMap.get(id);
  if (style && style.parentNode) {
    style.parentNode.removeChild(style);
    sheetsMap.delete(id);
  }
}
export function createHotContext() {
  return {
    data: {},
    accept() {},
    acceptExports() {},
    dispose() {},
    prune() {},
    decline() {},
    invalidate() {},
    on() {},
    off() {},
    send() {},
  };
}
export function injectQuery(url) {
  return url;
}
export class ErrorOverlay {}
`);
    });

    const vite = await createViteServer({
      server: { middlewareMode: true, hmr: false },
      appType: 'spa',
    });
    app.use(vite.middlewares);
  } else {
    const distPath = path.resolve(__dirname, 'dist');
    app.use(express.static(distPath));
    app.get('*', (_req, res) => {
      res.sendFile(path.join(distPath, 'index.html'));
    });
  }

  app.listen(3000, '0.0.0.0', () => {
    console.log('WorkKit server running at http://0.0.0.0:3000');
  });
}

startServer();
