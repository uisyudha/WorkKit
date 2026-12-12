import express from 'express';
import crypto from 'node:crypto';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { createServer as createViteServer } from 'vite';

const __filename = fileURLToPath(import.meta.url);
const __dirname = path.dirname(__filename);

const app = express();
app.use(express.json({ limit: '5mb' }));

function isPublicHttpUrl(rawUrl: string): URL | null {
  try {
    const parsed = new URL(rawUrl);
    if (parsed.protocol !== 'http:' && parsed.protocol !== 'https:') return null;
    const host = parsed.hostname.toLowerCase();
    if (
      host === 'localhost' ||
      host === '127.0.0.1' ||
      host === '0.0.0.0' ||
      host === '::1' ||
      host.startsWith('10.') ||
      host.startsWith('192.168.') ||
      /^172\.(1[6-9]|2\d|3[01])\./.test(host) ||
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
