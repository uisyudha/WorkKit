export const AD_DOMAIN_PATTERNS: RegExp[] = [
  /(^|\.)doubleclick\.net$/i,
  /(^|\.)googlesyndication\.com$/i,
  /(^|\.)googleadservices\.com$/i,
  /(^|\.)adservice\.google\./i,
  /(^|\.)adtrafficquality\.google$/i,
  /(^|\.)fundingchoicesmessages\.google\.com$/i,
  /(^|\.)imasdk\.googleapis\.com$/i,
  /(^|\.)2mdn\.net$/i,
  /(^|\.)googletagmanager\.com$/i,
  /(^|\.)google-analytics\.com$/i,
  /(^|\.)popads\.net$/i,
  /(^|\.)popcash\.net$/i,
  /(^|\.)propellerads\.com$/i,
  /(^|\.)propellerclick\.com$/i,
  /(^|\.)propush\.me$/i,
  /(^|\.)monetag\.com$/i,
  /(^|\.)alwingulla\.com$/i,
  /(^|\.)thaudray\.com$/i,
  /(^|\.)gloaphoo\.com$/i,
  /(^|\.)dolohen\.com$/i,
  /(^|\.)galaksion\.com$/i,
  /(^|\.)evadav\.com$/i,
  /(^|\.)richads\.com$/i,
  /(^|\.)adsterra\.com$/i,
  /(^|\.)highperformanceformat\.com$/i,
  /(^|\.)effectivegatecpm\.com$/i,
  /(^|\.)exoclick\.com$/i,
  /(^|\.)exosrv\.com$/i,
  /(^|\.)magsrv\.com$/i,
  /(^|\.)realsrv\.com$/i,
  /(^|\.)adtng\.com$/i,
  /(^|\.)adskeeper\.com$/i,
  /(^|\.)juicyads\.com$/i,
  /(^|\.)trafficjunky\.(net|com)$/i,
  /(^|\.)trafficstars\.com$/i,
  /(^|\.)ero-advertising\.com$/i,
  /(^|\.)mgid\.com$/i,
  /(^|\.)taboola\.com$/i,
  /(^|\.)outbrain\.com$/i,
  /(^|\.)adnxs\.com$/i,
  /(^|\.)adsrvr\.org$/i,
  /(^|\.)criteo\.(com|net)$/i,
  /(^|\.)rubiconproject\.com$/i,
  /(^|\.)pubmatic\.com$/i,
  /(^|\.)openx\.net$/i,
  /(^|\.)onclickalgo\.com$/i,
  /(^|\.)onclickperformance\.com$/i,
  /(^|\.)usrpubtrk\.com$/i,
  /(^|\.)betteradsystem\.com$/i,
  /(^|\.)acscdn\.com$/i,
  /(^|\.)acint\.net$/i,
  /(^|\.)tsyndicate\.com$/i,
  /(^|\.)histats\.com$/i,
  /(^|\.)amung\.us$/i,
  /(^|\.)clickadu\.com$/i,
  /(^|\.)hilltopads\.net$/i,
  /(^|\.)bidgear\.com$/i,
  /(^|\.)clksite\.com$/i,
  /(^|\.)ad-maven\.com$/i,
  /(^|\.)admaven\.com$/i,
  /(^|\.)adcash\.com$/i,
  /(^|\.)scorecardresearch\.com$/i,
  /(^|\.)quantserve\.com$/i,
  /(^|\.)yandex\.ru$/i,
];

export const AD_PATH_PATTERNS: RegExp[] = [
  /\/popunder/i,
  /\/adserver/i,
  /\/pagead\//i,
  /\/ads\/(banner|pop|vast|vmap)/i,
  /\/api\/stats\/(ads|atr)/i,
  /\/youtubei\/v1\/player\/ad_break/i,
  /\/get_midroll_info/i,
  /\/ptracking/i,
  /\/preroll/i,
  /\/outstream/i,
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

const SECOND_LEVEL_SUFFIXES = new Set([
  'co.id',
  'ac.id',
  'go.id',
  'or.id',
  'sch.id',
  'web.id',
  'net.id',
  'my.id',
  'co.uk',
  'org.uk',
  'ac.uk',
  'com.au',
  'net.au',
  'org.au',
  'co.jp',
  'ne.jp',
  'or.jp',
  'com.sg',
  'com.my',
]);

export function getRegistrableDomain(rawUrl: string): string {
  try {
    const host = new URL(rawUrl).hostname.toLowerCase().replace(/^www\./, '');
    const parts = host.split('.');
    if (parts.length <= 2) return host;
    const lastTwo = `${parts[parts.length - 2]}.${parts[parts.length - 1]}`;
    if (SECOND_LEVEL_SUFFIXES.has(lastTwo) && parts.length >= 3) {
      return `${parts[parts.length - 3]}.${lastTwo}`;
    }
    return lastTwo;
  } catch {
    return '';
  }
}

export function isSameSiteOrTrusted(baseUrl: string, targetUrl: string): boolean {
  const a = getRegistrableDomain(baseUrl);
  const b = getRegistrableDomain(targetUrl);
  if (a && a === b) return true;
  try {
    const h = new URL(targetUrl).hostname.toLowerCase();
    return (
      h === 'accounts.google.com' ||
      h === 'www.google.com' ||
      h === 'youtube.com' ||
      h.endsWith('.youtube.com')
    );
  } catch {
    return false;
  }
}

export function isAdOrTrackerUrl(rawUrl: string): boolean {
  try {
    const u = new URL(rawUrl);
    const host = u.hostname.toLowerCase();
    const full = `${u.pathname}${u.search}`.toLowerCase();
    if (
      host.endsWith('googlevideo.com') &&
      /[?&](ctier=l|oad=|adformat=)/i.test(full)
    ) {
      return true;
    }
    if (AD_DOMAIN_PATTERNS.some((re) => re.test(host))) return true;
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
  if (!trimmed) return 'https://www.google.com';
  if (/^https?:\/\//i.test(trimmed)) return trimmed;
  if (/^[a-z0-9-]+(\.[a-z0-9-]+)+([/:?#].*)?$/i.test(trimmed) && !trimmed.includes(' ')) {
    return `https://${trimmed}`;
  }
  return `https://www.google.com/search?q=${encodeURIComponent(trimmed)}`;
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
