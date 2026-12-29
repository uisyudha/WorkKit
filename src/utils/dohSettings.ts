import type { DohProviderId, DohSettings, DohTestResult } from '../types';
import { isNativeBridgeAvailable, WorkKitNative } from './nativeBridge';

export const DOH_SETTINGS_STORAGE_KEY = 'workkit_smart_browser_doh_v1';

export const DOH_PROVIDER_PRESETS: Record<
  Exclude<DohProviderId, 'custom'>,
  { label: string; endpoint: string; description: string; bootstrapIps: string[] }
> = {
  cloudflare: {
    label: 'Cloudflare',
    endpoint: 'https://cloudflare-dns.com/dns-query',
    description: 'Cepat & fokus privasi (default)',
    bootstrapIps: ['1.1.1.1', '1.0.0.1'],
  },
  google: {
    label: 'Google',
    endpoint: 'https://dns.google/dns-query',
    description: 'DNS publik global Google',
    bootstrapIps: ['8.8.8.8', '8.8.4.4'],
  },
  adguard: {
    label: 'AdGuard DNS',
    endpoint: 'https://dns.adguard-dns.com/dns-query',
    description: 'Blokir iklan & pelacak di tingkat DNS',
    bootstrapIps: ['94.140.14.14', '94.140.15.15'],
  },
};

export const DEFAULT_DOH_SETTINGS: DohSettings = {
  enabled: true,
  provider: 'cloudflare',
  customUrl: '',
};

function isPrivateOrLocalHostname(hostname: string): boolean {
  const host = hostname.trim().toLowerCase().replace(/^\[|\]$/g, '');
  if (!host) return true;
  if (host === 'localhost' || host.endsWith('.localhost') || host.endsWith('.local')) {
    return true;
  }
  if (host === '::1' || host === '0.0.0.0' || host === '::') {
    return true;
  }
  const ipv4Match = /^(\d{1,3})\.(\d{1,3})\.(\d{1,3})\.(\d{1,3})$/.exec(host);
  if (ipv4Match) {
    const a = Number(ipv4Match[1]);
    const b = Number(ipv4Match[2]);
    if (a === 127 || a === 10 || a === 0) return true;
    if (a === 169 && b === 254) return true;
    if (a === 172 && b >= 16 && b <= 31) return true;
    if (a === 192 && b === 168) return true;
    if (a === 100 && b >= 64 && b <= 127) return true;
  }
  return host.startsWith('fc') || host.startsWith('fd') || host.startsWith('fe80:');
}

export function validateCustomDohUrl(rawUrl: string): {
  valid: boolean;
  normalizedUrl: string;
  error?: string;
} {
  const trimmed = rawUrl.trim();
  if (!trimmed) {
    return {
      valid: false,
      normalizedUrl: '',
      error: 'Masukkan URL endpoint DoH HTTPS (contoh: https://dns.quad9.net/dns-query).',
    };
  }
  if (/\s/.test(trimmed)) {
    return {
      valid: false,
      normalizedUrl: '',
      error: 'URL DoH tidak boleh mengandung spasi.',
    };
  }

  let parsed: URL;
  try {
    parsed = new URL(trimmed);
  } catch {
    return {
      valid: false,
      normalizedUrl: '',
      error: 'Format URL DoH tidak valid.',
    };
  }

  if (parsed.protocol !== 'https:') {
    return {
      valid: false,
      normalizedUrl: '',
      error: 'Endpoint DoH wajib menggunakan protokol HTTPS.',
    };
  }
  if (parsed.username || parsed.password) {
    return {
      valid: false,
      normalizedUrl: '',
      error: 'URL DoH tidak boleh berisi kredensial username/password.',
    };
  }
  if (!parsed.hostname || !parsed.hostname.includes('.') || isPrivateOrLocalHostname(parsed.hostname)) {
    return {
      valid: false,
      normalizedUrl: '',
      error: 'Host DoH harus berupa domain/IP publik yang valid (bukan localhost atau jaringan lokal).',
    };
  }

  return {
    valid: true,
    normalizedUrl: parsed.toString(),
  };
}

export function resolveActiveDohEndpoint(settings: DohSettings): string {
  if (settings.provider === 'custom') {
    const check = validateCustomDohUrl(settings.customUrl);
    if (check.valid) return check.normalizedUrl;
    return DOH_PROVIDER_PRESETS.cloudflare.endpoint;
  }
  return DOH_PROVIDER_PRESETS[settings.provider].endpoint;
}

export function loadDohSettings(): DohSettings {
  if (typeof localStorage === 'undefined') {
    return { ...DEFAULT_DOH_SETTINGS };
  }
  try {
    const raw = localStorage.getItem(DOH_SETTINGS_STORAGE_KEY);
    if (!raw) return { ...DEFAULT_DOH_SETTINGS };
    const parsed = JSON.parse(raw) as Partial<DohSettings>;
    const provider: DohProviderId =
      parsed.provider === 'cloudflare' ||
      parsed.provider === 'google' ||
      parsed.provider === 'adguard' ||
      parsed.provider === 'custom'
        ? parsed.provider
        : DEFAULT_DOH_SETTINGS.provider;
    const customUrl = typeof parsed.customUrl === 'string' ? parsed.customUrl.trim() : '';
    const enabled = typeof parsed.enabled === 'boolean' ? parsed.enabled : DEFAULT_DOH_SETTINGS.enabled;
    return {
      enabled,
      provider,
      customUrl,
    };
  } catch {
    return { ...DEFAULT_DOH_SETTINGS };
  }
}

export function saveDohSettings(settings: DohSettings): void {
  if (typeof localStorage === 'undefined') return;
  try {
    localStorage.setItem(DOH_SETTINGS_STORAGE_KEY, JSON.stringify(settings));
  } catch {
    // Ignore storage write errors
  }
}

export async function runDohConnectivityTest(
  settings: DohSettings,
  domain = 'example.com'
): Promise<DohTestResult> {
  const endpoint =
    settings.provider === 'custom'
      ? validateCustomDohUrl(settings.customUrl).normalizedUrl
      : DOH_PROVIDER_PRESETS[settings.provider].endpoint;

  if (!endpoint) {
    return {
      ok: false,
      provider: settings.provider,
      endpoint: settings.customUrl,
      resolvedIps: [],
      latencyMs: 0,
      domain,
      mode: isNativeBridgeAvailable() ? 'native-doh' : 'server-doh',
      error: 'URL DoH kustom tidak valid.',
    };
  }

  if (isNativeBridgeAvailable() && WorkKitNative.testDohConnection) {
    const res = await WorkKitNative.testDohConnection({
      domain,
      provider: settings.provider,
      endpoint,
    });
    return {
      ok: Boolean(res.ok),
      provider: settings.provider,
      endpoint: res.endpoint || endpoint,
      resolvedIps: Array.isArray(res.resolvedIps) ? res.resolvedIps : [],
      latencyMs: typeof res.latencyMs === 'number' ? res.latencyMs : 0,
      domain,
      mode: 'native-doh',
      error: res.error,
    };
  }

  const startedAt = Date.now();
  const resp = await fetch('/api/browser/doh-test', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({
      provider: settings.provider,
      endpoint,
      domain,
    }),
  });
  const payload = (await resp.json().catch(() => null)) as Partial<DohTestResult> | null;
  const elapsed = Date.now() - startedAt;
  if (!resp.ok || !payload) {
    return {
      ok: false,
      provider: settings.provider,
      endpoint,
      resolvedIps: [],
      latencyMs: elapsed,
      domain,
      mode: 'server-doh',
      error: payload?.error || `HTTP ${resp.status} saat menguji endpoint DoH`,
    };
  }
  return {
    ok: Boolean(payload.ok),
    provider: settings.provider,
    endpoint: payload.endpoint || endpoint,
    resolvedIps: Array.isArray(payload.resolvedIps) ? payload.resolvedIps : [],
    latencyMs: typeof payload.latencyMs === 'number' ? payload.latencyMs : elapsed,
    domain: payload.domain || domain,
    mode: 'server-doh',
    error: payload.error,
  };
}
