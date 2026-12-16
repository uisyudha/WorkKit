export const AD_DOMAIN_PATTERNS: RegExp[] = [
  /(^|\.)doubleclick\.net$/i,
  /(^|\.)googlesyndication\.com$/i,
  /(^|\.)googleadservices\.com$/i,
  /(^|\.)adservice\.google\./i,
  /(^|\.)googletagmanager\.com$/i,
  /(^|\.)google-analytics\.com$/i,
  /(^|\.)popads\.net$/i,
  /(^|\.)popcash\.net$/i,
  /(^|\.)propellerads\.com$/i,
  /(^|\.)propush\.me$/i,
  /(^|\.)adsterra\.com$/i,
  /(^|\.)highperformanceformat\.com$/i,
  /(^|\.)effectivegatecpm\.com$/i,
  /(^|\.)exoclick\.com$/i,
  /(^|\.)realsrv\.com$/i,
  /(^|\.)juicyads\.com$/i,
  /(^|\.)trafficjunky\.(net|com)$/i,
  /(^|\.)mgid\.com$/i,
  /(^|\.)taboola\.com$/i,
  /(^|\.)outbrain\.com$/i,
  /(^|\.)adnxs\.com$/i,
  /(^|\.)criteo\.(com|net)$/i,
  /(^|\.)rubiconproject\.com$/i,
  /(^|\.)pubmatic\.com$/i,
  /(^|\.)openx\.net$/i,
  /(^|\.)onclickalgo\.com$/i,
  /(^|\.)betteradsystem\.com$/i,
  /(^|\.)acscdn\.com$/i,
  /(^|\.)tsyndicate\.com$/i,
  /(^|\.)histats\.com$/i,
  /(^|\.)yandex\.ru$/i,
];

export const AD_PATH_PATTERNS: RegExp[] = [
  /\/popunder/i,
  /\/adserver/i,
  /\/pagead\//i,
  /\/ads\/(banner|pop|vast|vmap)/i,
  /vast\.xml/i,
  /click\.php\?.*zone/i,
];

export const EXTERNAL_INTENT_SCHEMES = [
  'intent:',
  'market:',
  'shopee:',
  'tokopedia:',
  'lazada:',
  'blibli:',
  'bukalapak:',
  'gojek:',
  'grab:',
  'dana:',
  'ovo:',
  'whatsapp:',
  'tg:',
  'fb:',
  'instagram:',
  'tiktok:',
  'snssdk',
  'mailto:',
  'tel:',
  'sms:',
];

export function isAdOrTrackerUrl(rawUrl: string): boolean {
  try {
    const u = new URL(rawUrl);
    const host = u.hostname.toLowerCase();
    if (AD_DOMAIN_PATTERNS.some((re) => re.test(host))) return true;
    const full = `${u.pathname}${u.search}`;
    if (AD_PATH_PATTERNS.some((re) => re.test(full))) return true;
    return false;
  } catch {
    return false;
  }
}

export function isExternalAppIntent(rawUrl: string): { blocked: boolean; scheme: string } {
  const trimmed = rawUrl.trim();
  if (!trimmed) return { blocked: false, scheme: '' };
  const lower = trimmed.toLowerCase();
  if (lower.startsWith('http://') || lower.startsWith('https://') || lower.startsWith('about:') || lower.startsWith('blob:')) {
    return { blocked: false, scheme: '' };
  }
  const colonIdx = lower.indexOf(':');
  const scheme = colonIdx > 0 ? lower.slice(0, colonIdx + 1) : 'unknown:';
  if (
    EXTERNAL_INTENT_SCHEMES.some((s) => lower.startsWith(s)) ||
    (/^[a-z][a-z0-9+.-]{1,24}:\/\//i.test(trimmed) && !lower.startsWith('http://') && !lower.startsWith('https://')) ||
    lower.startsWith('javascript:') ||
    lower.startsWith('vbscript:')
  ) {
    return { blocked: true, scheme: scheme.replace(/:$/, '') };
  }
  return { blocked: false, scheme: '' };
}

export function extractYouTubeVideoId(rawUrl: string): string | null {
  try {
    const u = new URL(rawUrl);
    const host = u.hostname.toLowerCase();
    if (host.includes('youtu.be')) {
      const seg = u.pathname.split('/').filter(Boolean)[0];
      return seg && /^[a-zA-Z0-9_-]{6,16}$/.test(seg) ? seg : null;
    }
    if (host.includes('youtube.com') || host.includes('youtube-nocookie.com')) {
      const v = u.searchParams.get('v');
      if (v && /^[a-zA-Z0-9_-]{6,16}$/.test(v)) return v;
      const parts = u.pathname.split('/').filter(Boolean);
      if (parts.length >= 2 && ['shorts', 'embed', 'live', 'v'].includes(parts[0])) {
        return /^[a-zA-Z0-9_-]{6,16}$/.test(parts[1]) ? parts[1] : null;
      }
    }
    return null;
  } catch {
    return null;
  }
}

export function isYouTubeUrl(rawUrl: string): boolean {
  try {
    const host = new URL(rawUrl).hostname.toLowerCase();
    return (
      host.includes('youtube.com') ||
      host.includes('youtu.be') ||
      host.includes('youtube-nocookie.com')
    );
  } catch {
    return false;
  }
}

export function normalizeBrowserInput(input: string): string {
  const trimmed = input.trim();
  if (!trimmed) return 'https://www.youtube.com/watch?v=dQw4w9WgXcQ';
  if (/^https?:\/\//i.test(trimmed)) return trimmed;
  if (/^[a-z0-9-]+(\.[a-z0-9-]+)+([/:?#].*)?$/i.test(trimmed) && !trimmed.includes(' ')) {
    return `https://${trimmed}`;
  }
  return `https://html.duckduckgo.com/html/?q=${encodeURIComponent(trimmed)}`;
}

export function detectMediaKind(
  url: string,
  mimeType?: string
): 'mp4' | 'm3u8' | 'webm' | 'youtube' | 'audio' | null {
  if (isYouTubeUrl(url)) return 'youtube';
  const lowerUrl = url.toLowerCase().split('?')[0];
  const lowerMime = (mimeType || '').toLowerCase();
  if (lowerUrl.endsWith('.m3u8') || lowerMime.includes('mpegurl')) return 'm3u8';
  if (lowerUrl.endsWith('.mp4') || lowerMime.includes('video/mp4')) return 'mp4';
  if (lowerUrl.endsWith('.webm') || lowerMime.includes('video/webm')) return 'webm';
  if (
    lowerUrl.endsWith('.mp3') ||
    lowerUrl.endsWith('.m4a') ||
    lowerUrl.endsWith('.aac') ||
    lowerMime.startsWith('audio/')
  ) {
    return 'audio';
  }
  if (lowerMime.startsWith('video/')) return 'mp4';
  return null;
}
