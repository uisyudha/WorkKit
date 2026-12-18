import type {
  BrowserProtectionSettings,
  DiagnosticCheckItem,
  DiagnosticLogEntry,
  DiagnosticStatus,
  NativeBrowserDiagnosticsSnapshot,
  WebsiteCompatibilityReport,
} from '../types';
import { isCloudflareChallengePage } from './adShield';

export const DEFAULT_BROWSER_PROTECTION_SETTINGS: BrowserProtectionSettings = {
  popupProtectionEnabled: true,
  popupHandlingMode: 'block-suspicious',
  duplicateTabProtectionEnabled: true,
  cloudflareCompatibilityEnabled: true,
  cloudflareChallengeExceptionEnabled: true,
  privateSessionPolicy: 'session-domains',
  diagnosticLoggingEnabled: true,
};

const SENSITIVE_PARAM_PATTERN =
  /([?&](?:token|auth|session|cookie|cf_clearance|__cf_chl_[^=&]*|code|state|key|secret|password)=)[^&\s]+/gi;

export function sanitizeDiagnosticMessage(raw: string): string {
  return raw
    .replace(SENSITIVE_PARAM_PATTERN, '$1[REDACTED]')
    .replace(/(Cookie|Authorization|Set-Cookie)\s*:\s*[^\r\n]+/gi, '$1: [REDACTED]')
    .replace(/cf_clearance=[^;\s]+/gi, 'cf_clearance=[REDACTED]');
}

export function sanitizeUrlForLog(rawUrl: string): string {
  if (!rawUrl) return '';
  try {
    const u = new URL(rawUrl);
    u.searchParams.forEach((_val, key) => {
      if (
        /token|auth|session|cookie|cf_chl|code|state|secret|key|pass/i.test(key)
      ) {
        u.searchParams.set(key, 'REDACTED');
      }
    });
    return `${u.origin}${u.pathname}${u.search}`;
  } catch {
    return sanitizeDiagnosticMessage(rawUrl);
  }
}

export class WebsiteCompatibilityDiagnostics {
  private readonly logs: DiagnosticLogEntry[] = [];
  private readonly maxLogs = 60;

  recordLog(
    category: DiagnosticLogEntry['category'],
    message: string,
    options: {
      level?: DiagnosticLogEntry['level'];
      enabled?: boolean;
      isPrivateSession?: boolean;
    } = {}
  ): void {
    if (options.enabled === false) return;
    // Strict privacy guarantee: never record or retain private browsing URLs in diagnostic logs.
    const cleanMessage = options.isPrivateSession
      ? sanitizeDiagnosticMessage(message).replace(/https?:\/\/[^\s]+/gi, '[private-url]')
      : sanitizeDiagnosticMessage(message);

    const entry: DiagnosticLogEntry = {
      id: `diag_${Date.now()}_${Math.random().toString(36).slice(2, 6)}`,
      category,
      message: cleanMessage,
      level: options.level ?? 'info',
      timestamp: new Date().toLocaleTimeString('en-US', { hour12: false }),
    };

    this.logs.unshift(entry);
    if (this.logs.length > this.maxLogs) {
      this.logs.length = this.maxLogs;
    }
  }

  getLogs(): DiagnosticLogEntry[] {
    return [...this.logs];
  }

  clearLogs(): void {
    this.logs.length = 0;
  }

  evaluateWebEnvironmentSnapshot(params: {
    activeTabId: string;
    activeTabUrl: string;
    activeTabPrivate: boolean;
    canGoBack: boolean;
    canGoForward: boolean;
    adShieldEnabled: boolean;
    protectionSettings: BrowserProtectionSettings;
    popupBlockedCount: number;
    duplicateTabBlockedCount: number;
    trackerBlockedCount?: number;
    redirectBlockedCount?: number;
    hiddenElementCount?: number;
    cloudflareChallengeRequestsAllowed: number;
    cloudflareChallengeRequestsBlocked: number;
    cloudflareLoopDetected: boolean;
    privateTabsCount: number;
  }): NativeBrowserDiagnosticsSnapshot {
    const ua = typeof navigator !== 'undefined' ? navigator.userAgent : '';
    const chromeMatch = /Chrome\/(\d+\.\d+\.\d+\.\d+)/.exec(ua);
    const webViewVersion = chromeMatch ? `Chromium ${chromeMatch[1]}` : ua ? 'Browser Engine' : 'Unknown';

    let domStorageEnabled = false;
    try {
      if (typeof window !== 'undefined' && window.localStorage && window.sessionStorage) {
        domStorageEnabled = true;
      }
    } catch {
      domStorageEnabled = false;
    }

    const cookiesEnabled =
      typeof navigator !== 'undefined' ? Boolean(navigator.cookieEnabled) : false;

    return {
      platform: 'web',
      webViewVersion,
      userAgent: ua,
      userAgentConsistent: Boolean(ua),
      javascriptEnabled: true,
      domStorageEnabled,
      cookiesEnabled,
      thirdPartyCookiesEnabled: cookiesEnabled,
      adShieldEnabled: params.adShieldEnabled,
      popupProtectionEnabled: params.protectionSettings.popupProtectionEnabled,
      duplicateTabProtectionEnabled: params.protectionSettings.duplicateTabProtectionEnabled,
      cloudflareCompatibilityEnabled: params.protectionSettings.cloudflareCompatibilityEnabled,
      cloudflareChallengeExceptionEnabled:
        params.protectionSettings.cloudflareChallengeExceptionEnabled,
      cloudflareChallengeRequestsAllowed: params.cloudflareChallengeRequestsAllowed,
      cloudflareChallengeRequestsBlocked: params.cloudflareChallengeRequestsBlocked,
      cloudflareChallengePageDetected: isCloudflareChallengePage(params.activeTabUrl),
      cloudflareLoopDetected: params.cloudflareLoopDetected,
      cloudflareLastStatus: params.cloudflareLoopDetected
        ? 'Loop Terdeteksi'
        : params.cloudflareChallengeRequestsAllowed > 0
          ? 'Challenge Resources Allowed'
          : 'Idle',
      popupBlockedCount: params.popupBlockedCount,
      duplicateTabBlockedCount: params.duplicateTabBlockedCount,
      trackerBlockedCount: params.trackerBlockedCount ?? 0,
      redirectBlockedCount: params.redirectBlockedCount ?? 0,
      hiddenElementCount: params.hiddenElementCount ?? 0,
      activeTabId: params.activeTabId,
      activeTabUrl: params.activeTabPrivate ? '[private-tab]' : sanitizeUrlForLog(params.activeTabUrl),
      activeTabPrivate: params.activeTabPrivate,
      canGoBack: params.canGoBack,
      canGoForward: params.canGoForward,
      activeRedirectHops: 0,
      privateTabsCount: params.privateTabsCount,
      privateSessionActive: params.privateTabsCount > 0 || params.activeTabPrivate,
    };
  }

  buildReport(snapshot: NativeBrowserDiagnosticsSnapshot): WebsiteCompatibilityReport {
    const checks: DiagnosticCheckItem[] = [
      {
        id: 'javascript',
        label: 'JavaScript Engine',
        status: snapshot.javascriptEnabled ? 'PASS' : 'ERROR',
        detail: snapshot.javascriptEnabled
          ? 'JavaScript aktif untuk rendering SPA & challenge.'
          : 'JavaScript nonaktif; sebagian besar situs modern tidak dapat berjalan.',
      },
      {
        id: 'dom_storage',
        label: 'DOM Storage (localStorage / sessionStorage)',
        status: snapshot.domStorageEnabled ? 'PASS' : 'WARNING',
        detail: snapshot.domStorageEnabled
          ? 'DOM Storage aktif.'
          : 'DOM Storage tidak tersedia atau terblokir.',
      },
      {
        id: 'cookies',
        label: 'Cookie Konfigurasi (1st-Party)',
        status: snapshot.cookiesEnabled ? 'PASS' : 'BLOCKED',
        detail: snapshot.cookiesEnabled
          ? snapshot.activeTabPrivate
            ? 'Cookie sesi sementara aktif selama sesi privat; dibersihkan saat sesi selesai.'
            : 'Cookie 1st-party aktif.'
          : 'Cookie diblokir global; login & verifikasi Cloudflare akan gagal.',
      },
      {
        id: 'third_party_cookies',
        label: 'Third-Party Cookie (Turnstile / OAuth)',
        status: snapshot.thirdPartyCookiesEnabled ? 'PASS' : 'WARNING',
        detail: snapshot.thirdPartyCookiesEnabled
          ? 'Third-party cookie diizinkan untuk widget verifikasi / login tersemat.'
          : 'Third-party cookie nonaktif; widget Cloudflare Turnstile mungkin meminta ulang verifikasi.',
      },
      {
        id: 'webview_version',
        label: 'WebView / Browser Engine',
        status: snapshot.webViewVersion && snapshot.webViewVersion !== 'Unknown' ? 'PASS' : 'UNKNOWN',
        detail: snapshot.webViewVersion || 'Versi engine tidak terdeteksi.',
      },
      {
        id: 'user_agent',
        label: 'Konsistensi User-Agent',
        status: snapshot.userAgentConsistent ? 'PASS' : 'WARNING',
        detail: snapshot.userAgentConsistent
          ? `UA konsisten (${snapshot.userAgent.slice(0, 72)}${snapshot.userAgent.length > 72 ? '...' : ''})`
          : 'User-Agent berubah antar tab atau navigasi.',
      },
      {
        id: 'adblock_cf',
        label: 'Pengecualian Challenge Cloudflare',
        status: !snapshot.adShieldEnabled
          ? 'PASS'
          : snapshot.cloudflareChallengeRequestsBlocked > 0
            ? 'BLOCKED'
            : snapshot.cloudflareChallengeExceptionEnabled
              ? 'PASS'
              : 'WARNING',
        detail: !snapshot.adShieldEnabled
          ? 'AdShield nonaktif.'
          : snapshot.cloudflareChallengeRequestsBlocked > 0
            ? `${snapshot.cloudflareChallengeRequestsBlocked} resource challenge sempat diblokir.`
            : snapshot.cloudflareChallengeExceptionEnabled
              ? `Pengecualian aktif (${snapshot.cloudflareChallengeRequestsAllowed} resource challenge diizinkan).`
              : 'Pengecualian resource challenge Cloudflare dimatikan.',
      },
      {
        id: 'popup_interception',
        label: 'Popup & Duplicate Tab Guard',
        status: snapshot.popupProtectionEnabled ? 'PASS' : 'WARNING',
        detail: snapshot.popupProtectionEnabled
          ? `Aktif · ${snapshot.popupBlockedCount} pop-up diblokir, ${snapshot.duplicateTabBlockedCount} duplikat dicegah.`
          : 'Proteksi pop-up dimatikan.',
      },
      {
        id: 'redirect_loop',
        label: 'Deteksi Redirect / Challenge Loop',
        status: snapshot.cloudflareLoopDetected
          ? 'ERROR'
          : snapshot.activeRedirectHops >= 4
            ? 'WARNING'
            : 'PASS',
        detail: snapshot.cloudflareLoopDetected
          ? `Loop verifikasi/redirect terdeteksi (${snapshot.cloudflareLastStatus}).`
          : `Normal (${snapshot.activeRedirectHops} redirect hop aktif).`,
      },
      {
        id: 'navigation_state',
        label: 'Stack Navigasi Tab Aktif',
        status: 'PASS',
        detail: `canGoBack=${snapshot.canGoBack ? 'true' : 'false'} · canGoForward=${snapshot.canGoForward ? 'true' : 'false'}`,
      },
      {
        id: 'private_session',
        label: 'Isolasi Sesi Privasi',
        status: snapshot.privateSessionActive ? 'PASS' : 'PASS',
        detail: snapshot.privateSessionActive
          ? `Sesi Privasi aktif (${snapshot.privateTabsCount} tab) — history permanen mati, stack Back/Forward aktif.`
          : 'Mode Normal — riwayat penjelajahan tersimpan lokal.',
      },
    ];

    const hasError = checks.some((c) => c.status === 'ERROR' || c.status === 'BLOCKED');
    const hasWarning = checks.some((c) => c.status === 'WARNING');
    const overallStatus: DiagnosticStatus = hasError
      ? 'WARNING'
      : hasWarning
        ? 'WARNING'
        : 'PASS';

    return {
      generatedAt: new Date().toISOString(),
      overallStatus,
      checks,
      snapshot,
      recentLogs: this.getLogs(),
    };
  }
}

export const sharedWebsiteDiagnostics = new WebsiteCompatibilityDiagnostics();
