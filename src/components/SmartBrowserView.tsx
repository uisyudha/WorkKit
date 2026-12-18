import React, { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { Capacitor } from '@capacitor/core';
import {
  AppLogEntry,
  BrowserCookieSummaryItem,
  BrowserHistoryEntry,
  BrowserProtectionSettings,
  BrowserTabItem,
  DiagnosticStatus,
  SniffedMediaItem,
  WebsiteCompatibilityReport,
  WorkKitSettings,
  YouTubePlayerSession,
  YouTubeQueueEntry,
} from '../types';
import {
  detectMediaKind,
  evaluateUrlShield,
  extractYouTubeVideoId,
  isCloudflareChallengePage,
  isYouTubeUrl,
  normalizeBrowserInput,
} from '../utils/adShield';
import {
  isDuplicateTab,
  sharedPopupClassifier,
} from '../utils/popupClassifier';
import {
  DEFAULT_BROWSER_PROTECTION_SETTINGS,
  sharedWebsiteDiagnostics,
} from '../utils/websiteCompatibilityDiagnostics';
import { isNativeBridgeAvailable, WorkKitNative } from '../utils/nativeBridge';

export interface SmartBrowserDownloadPayload {
  url: string;
  pageUrl: string;
  title: string;
  filename: string;
  qualityLabel: string;
  formatMode: 'mp4' | 'mp3';
  mimeType: string;
}

interface SmartBrowserViewProps {
  onBack: () => void;
  settings: WorkKitSettings;
  tabs: BrowserTabItem[];
  setTabs: React.Dispatch<React.SetStateAction<BrowserTabItem[]>>;
  activeTabId: string;
  setActiveTabId: React.Dispatch<React.SetStateAction<string>>;
  adShieldEnabled: boolean;
  setAdShieldEnabled: React.Dispatch<React.SetStateAction<boolean>>;
  youtubeSession: YouTubePlayerSession;
  setYoutubeSession: React.Dispatch<React.SetStateAction<YouTubePlayerSession>>;
  externalModalOpen?: boolean;
  onSendToDownloadManager: (payload: SmartBrowserDownloadPayload) => void;
  onAddLog: (module: AppLogEntry['module'], message: string, level?: AppLogEntry['level']) => void;
  isDark?: boolean;
  onToggleTheme?: () => void;
  registerBackHandler?: (handler: (() => Promise<boolean>) | null) => void;
}

const BOOKMARKS = [
  {
    label: 'Google',
    url: 'https://www.google.com',
    icon: 'travel_explore',
    note: 'Pencarian Web',
  },
  {
    label: 'YouTube',
    url: 'https://www.youtube.com',
    icon: 'smart_display',
    note: 'Mobile · Background & Dynamic Island',
  },
  {
    label: 'YouTube Music',
    url: 'https://music.youtube.com',
    icon: 'music_note',
    note: 'Musik & Background Audio',
  },
];

const RESOLUTION_PRESETS = [
  { id: 'mp4-1080', label: 'MP4 1080p Full HD', quality: '1080p', mode: 'mp4' as const, ext: 'mp4' },
  { id: 'mp4-720', label: 'MP4 720p HD', quality: '720p', mode: 'mp4' as const, ext: 'mp4' },
  { id: 'mp4-480', label: 'MP4 480p SD', quality: '480p', mode: 'mp4' as const, ext: 'mp4' },
  { id: 'mp3-192', label: 'MP3 Audio (192 kbps)', quality: '192kbps MP3', mode: 'mp3' as const, ext: 'mp3' },
];

const BROWSER_HISTORY_STORAGE_KEY = 'workkit_smart_browser_history_v1';
const BROWSER_PRIVACY_STORAGE_KEY = 'workkit_smart_browser_privacy_v1';
const BROWSER_PROTECTION_STORAGE_KEY = 'workkit_smart_browser_protection_v1';
const MAX_HISTORY_ENTRIES = 150;

function extractDomainLabel(rawUrl: string): string {
  try {
    const parsed = new URL(rawUrl);
    return parsed.hostname.replace(/^www\./i, '') || rawUrl;
  } catch {
    return rawUrl.replace(/^https?:\/\//i, '').split('/')[0] || 'web';
  }
}

function formatVisitedTime(ts: number): string {
  try {
    const date = new Date(ts);
    return date.toLocaleTimeString('id-ID', {
      hour: '2-digit',
      minute: '2-digit',
      hour12: false,
    });
  } catch {
    return '';
  }
}

function getHistoryDateKey(ts: number): string {
  const d = new Date(ts);
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
}

function formatChromeDateHeading(ts: number): string {
  try {
    const date = new Date(ts);
    const now = new Date();
    const startOfToday = new Date(now.getFullYear(), now.getMonth(), now.getDate()).getTime();
    const startOfTarget = new Date(date.getFullYear(), date.getMonth(), date.getDate()).getTime();
    const diffDays = Math.round((startOfToday - startOfTarget) / (24 * 60 * 60 * 1000));
    const formattedDate = date.toLocaleDateString('id-ID', {
      day: 'numeric',
      month: 'short',
      year: 'numeric',
    });
    if (diffDays === 0) return `Hari ini - ${formattedDate}`;
    if (diffDays === 1) return `Kemarin - ${formattedDate}`;
    return date.toLocaleDateString('id-ID', {
      weekday: 'long',
      day: 'numeric',
      month: 'short',
      year: 'numeric',
    });
  } catch {
    return '';
  }
}

const DOMAIN_AVATAR_COLORS = [
  'bg-blue-600/12 text-blue-700 dark:bg-blue-400/20 dark:text-blue-300',
  'bg-emerald-600/12 text-emerald-700 dark:bg-emerald-400/20 dark:text-emerald-300',
  'bg-amber-600/12 text-amber-800 dark:bg-amber-400/20 dark:text-amber-300',
  'bg-rose-600/12 text-rose-700 dark:bg-rose-400/20 dark:text-rose-300',
  'bg-indigo-600/12 text-indigo-700 dark:bg-indigo-400/20 dark:text-indigo-300',
  'bg-teal-600/12 text-teal-700 dark:bg-teal-400/20 dark:text-teal-300',
];

const DomainAvatar: React.FC<{ domain: string; size?: 'sm' | 'md' }> = ({ domain, size = 'md' }) => {
  const clean = (domain || 'web').toLowerCase().replace(/^www\./, '');
  const dim = size === 'sm' ? 'w-7 h-7' : 'w-9 h-9';
  const letter = (clean[0] || 'W').toUpperCase();

  let hash = 0;
  for (let i = 0; i < clean.length; i += 1) {
    hash = (hash * 31 + clean.charCodeAt(i)) >>> 0;
  }
  const palette = DOMAIN_AVATAR_COLORS[hash % DOMAIN_AVATAR_COLORS.length];

  if (clean.includes('github.com')) {
    return (
      <span className={`${dim} rounded-full bg-light-surface-container dark:bg-dark-surface-container text-light-on-surface dark:text-dark-on-surface inline-flex items-center justify-center shrink-0`}>
        <svg viewBox="0 0 24 24" className="w-[18px] h-[18px] fill-current" aria-hidden="true">
          <path d="M12 2C6.48 2 2 6.58 2 12.22c0 4.52 2.87 8.35 6.84 9.7.5.1.68-.22.68-.49 0-.24-.01-.88-.01-1.72-2.78.62-3.37-1.37-3.37-1.37-.45-1.18-1.11-1.49-1.11-1.49-.91-.64.07-.63.07-.63 1 .07 1.53 1.05 1.53 1.05.9 1.57 2.35 1.12 2.92.85.09-.66.35-1.12.63-1.37-2.22-.26-4.56-1.14-4.56-5.06 0-1.12.39-2.03 1.03-2.75-.1-.26-.45-1.3.1-2.71 0 0 .84-.27 2.75 1.05A9.3 9.3 0 0 1 12 6.84c.85 0 1.71.12 2.51.35 1.91-1.32 2.75-1.05 2.75-1.05.55 1.41.2 2.45.1 2.71.64.72 1.03 1.63 1.03 2.75 0 3.93-2.34 4.8-4.57 5.05.36.32.68.94.68 1.9 0 1.37-.01 2.48-.01 2.82 0 .27.18.6.69.49A10.22 10.22 0 0 0 22 12.22C22 6.58 17.52 2 12 2z" />
        </svg>
      </span>
    );
  }

  if (clean.includes('youtube.com') || clean.includes('youtu.be')) {
    return (
      <span className={`${dim} rounded-full bg-rose-600/12 dark:bg-rose-500/20 text-rose-600 dark:text-rose-400 inline-flex items-center justify-center shrink-0`}>
        <span className="material-symbols-outlined text-[18px]" aria-hidden="true">
          smart_display
        </span>
      </span>
    );
  }

  if (clean.includes('google.com')) {
    return (
      <span className={`${dim} rounded-full bg-blue-600/12 dark:bg-blue-400/20 text-blue-600 dark:text-blue-400 inline-flex items-center justify-center shrink-0 font-headline font-bold text-[15px]`}>
        G
      </span>
    );
  }

  return (
    <span className={`${dim} rounded-full ${palette} inline-flex items-center justify-center shrink-0 font-headline font-semibold text-[14px]`}>
      {letter}
    </span>
  );
};

function loadBrowserHistory(): BrowserHistoryEntry[] {
  if (typeof window === 'undefined') return [];
  try {
    const raw = window.localStorage.getItem(BROWSER_HISTORY_STORAGE_KEY);
    if (!raw) return [];
    const parsed = JSON.parse(raw);
    if (!Array.isArray(parsed)) return [];
    return parsed
      .filter(
        (item): item is BrowserHistoryEntry =>
          Boolean(item) &&
          typeof item.id === 'string' &&
          typeof item.url === 'string' &&
          typeof item.visitedAt === 'number'
      )
      .slice(0, MAX_HISTORY_ENTRIES);
  } catch {
    return [];
  }
}

function saveBrowserHistory(entries: BrowserHistoryEntry[]): void {
  if (typeof window === 'undefined') return;
  try {
    window.localStorage.setItem(BROWSER_HISTORY_STORAGE_KEY, JSON.stringify(entries.slice(0, MAX_HISTORY_ENTRIES)));
  } catch {
    // ignore storage quota errors
  }
}

function loadPrivacyMode(): boolean {
  if (typeof window === 'undefined') return false;
  try {
    return window.localStorage.getItem(BROWSER_PRIVACY_STORAGE_KEY) === '1';
  } catch {
    return false;
  }
}

function loadProtectionSettings(): BrowserProtectionSettings {
  if (typeof window === 'undefined') return DEFAULT_BROWSER_PROTECTION_SETTINGS;
  try {
    const raw = window.localStorage.getItem(BROWSER_PROTECTION_STORAGE_KEY);
    if (!raw) return DEFAULT_BROWSER_PROTECTION_SETTINGS;
    const parsed = JSON.parse(raw) as Partial<BrowserProtectionSettings>;
    return {
      popupProtectionEnabled:
        typeof parsed.popupProtectionEnabled === 'boolean'
          ? parsed.popupProtectionEnabled
          : DEFAULT_BROWSER_PROTECTION_SETTINGS.popupProtectionEnabled,
      popupHandlingMode:
        parsed.popupHandlingMode === 'allow-trusted' ? 'allow-trusted' : 'block-suspicious',
      duplicateTabProtectionEnabled:
        typeof parsed.duplicateTabProtectionEnabled === 'boolean'
          ? parsed.duplicateTabProtectionEnabled
          : DEFAULT_BROWSER_PROTECTION_SETTINGS.duplicateTabProtectionEnabled,
      cloudflareCompatibilityEnabled:
        typeof parsed.cloudflareCompatibilityEnabled === 'boolean'
          ? parsed.cloudflareCompatibilityEnabled
          : DEFAULT_BROWSER_PROTECTION_SETTINGS.cloudflareCompatibilityEnabled,
      cloudflareChallengeExceptionEnabled:
        typeof parsed.cloudflareChallengeExceptionEnabled === 'boolean'
          ? parsed.cloudflareChallengeExceptionEnabled
          : DEFAULT_BROWSER_PROTECTION_SETTINGS.cloudflareChallengeExceptionEnabled,
      privateSessionPolicy:
        parsed.privateSessionPolicy === 'strict-all-site-data'
          ? 'strict-all-site-data'
          : 'session-domains',
      diagnosticLoggingEnabled:
        typeof parsed.diagnosticLoggingEnabled === 'boolean'
          ? parsed.diagnosticLoggingEnabled
          : DEFAULT_BROWSER_PROTECTION_SETTINGS.diagnosticLoggingEnabled,
    };
  } catch {
    return DEFAULT_BROWSER_PROTECTION_SETTINGS;
  }
}

function saveProtectionSettings(next: BrowserProtectionSettings): void {
  if (typeof window === 'undefined') return;
  try {
    window.localStorage.setItem(BROWSER_PROTECTION_STORAGE_KEY, JSON.stringify(next));
  } catch {
    // ignore storage errors
  }
}

function getDiagnosticStatusBadgeClass(status: DiagnosticStatus): string {
  switch (status) {
    case 'PASS':
      return 'bg-emerald-600/15 text-emerald-700 dark:bg-emerald-400/20 dark:text-emerald-300';
    case 'WARNING':
      return 'bg-amber-600/15 text-amber-800 dark:bg-amber-400/20 dark:text-amber-300';
    case 'BLOCKED':
    case 'ERROR':
      return 'bg-rose-600/15 text-rose-700 dark:bg-rose-400/20 dark:text-rose-300';
    default:
      return 'bg-zinc-500/15 text-zinc-700 dark:bg-zinc-400/20 dark:text-zinc-300';
  }
}

export const SmartBrowserView: React.FC<SmartBrowserViewProps> = ({
  onBack,
  settings,
  tabs,
  setTabs,
  activeTabId,
  setActiveTabId,
  adShieldEnabled,
  setAdShieldEnabled,
  youtubeSession,
  setYoutubeSession,
  externalModalOpen = false,
  onSendToDownloadManager,
  onAddLog,
  isDark,
  onToggleTheme,
  registerBackHandler,
}) => {
  const activeTab = useMemo(
    () => tabs.find((t) => t.id === activeTabId) ?? tabs[0],
    [tabs, activeTabId]
  );

  const [addressInput, setAddressInput] = useState(activeTab?.url || 'https://www.google.com');
  const [tabsOpen, setTabsOpen] = useState(false);
  const [shieldSheetOpen, setShieldSheetOpen] = useState(false);
  const [downloadModalOpen, setDownloadModalOpen] = useState(false);
  const [menuOpen, setMenuOpen] = useState(false);
  const [quickAccessOpen, setQuickAccessOpen] = useState(false);
  const [selectedMediaId, setSelectedMediaId] = useState<string>('');
  const [selectedPresetId, setSelectedPresetId] = useState<string>('mp4-720');
  const [toastMsg, setToastMsg] = useState<string | null>(null);
  const [toastActionUrl, setToastActionUrl] = useState<string | null>(null);
  const [iframeRefreshKey, setIframeRefreshKey] = useState(0);
  const [desktopMode, setDesktopMode] = useState<boolean>(false);
  const [nativeCanGoBack, setNativeCanGoBack] = useState(false);
  const [nativeCanGoForward, setNativeCanGoForward] = useState(false);
  const [isInOsPip, setIsInOsPip] = useState(false);
  const [isNativeFullscreen, setIsNativeFullscreen] = useState(false);
  const [nativeMediaPlaying, setNativeMediaPlaying] = useState(false);
  const [nativeMediaTitle, setNativeMediaTitle] = useState('');
  const [privacyMode, setPrivacyMode] = useState<boolean>(loadPrivacyMode);
  const [historyEntries, setHistoryEntries] = useState<BrowserHistoryEntry[]>(loadBrowserHistory);
  const [historySheetOpen, setHistorySheetOpen] = useState(false);
  const [diagnosticsSheetOpen, setDiagnosticsSheetOpen] = useState(false);
  const [diagnosticsTab, setDiagnosticsTab] = useState<'settings' | 'report'>('settings');
  const [protectionSettings, setProtectionSettings] = useState<BrowserProtectionSettings>(
    loadProtectionSettings
  );
  const [compatibilityReport, setCompatibilityReport] = useState<WebsiteCompatibilityReport | null>(null);
  const [diagnosticsLoading, setDiagnosticsLoading] = useState(false);
  const [historyTab, setHistoryTab] = useState<'history' | 'cookies'>('history');
  const [historySearch, setHistorySearch] = useState('');
  const [historySearchOpen, setHistorySearchOpen] = useState(false);
  const [clearHistoryChecked, setClearHistoryChecked] = useState(true);
  const [clearCookiesChecked, setClearCookiesChecked] = useState(true);
  const [clearCacheChecked, setClearCacheChecked] = useState(true);
  const [cookieSummary, setCookieSummary] = useState<{
    hasCookies: boolean;
    domains: BrowserCookieSummaryItem[];
    loading: boolean;
  }>({ hasCookies: false, domains: [], loading: false });
  const [loadProgress, setLoadProgress] = useState(0);
  const [progressVisible, setProgressVisible] = useState(false);

  const viewportRef = useRef<HTMLDivElement | null>(null);
  const inlineYtIframeRef = useRef<HTMLIFrameElement | null>(null);
  const menuContainerRef = useRef<HTMLDivElement | null>(null);
  const urlInputRef = useRef<HTMLInputElement | null>(null);
  const toastTimerRef = useRef<number | null>(null);
  const progressHideTimerRef = useRef<number | null>(null);
  const webProgressTimerRef = useRef<number | null>(null);
  const privacyModeRef = useRef<boolean>(privacyMode);
  privacyModeRef.current = privacyMode;
  const protectionSettingsRef = useRef<BrowserProtectionSettings>(protectionSettings);
  protectionSettingsRef.current = protectionSettings;
  const activeTabIdRef = useRef<string>(activeTab?.id || '');
  activeTabIdRef.current = activeTab?.id || '';
  const tabsRef = useRef<BrowserTabItem[]>(tabs);
  tabsRef.current = tabs;
  const nativeAttachedRef = useRef(false);
  const openNewTabRef = useRef<(url: string, openerTabId?: string, manual?: boolean) => void>(() => {});
  const diagCountersRef = useRef({
    popupBlockedCount: 0,
    duplicateTabBlockedCount: 0,
    cloudflareChallengeRequestsAllowed: 0,
    cloudflareChallengeRequestsBlocked: 0,
    cloudflareLoopDetected: false,
  });

  useEffect(() => {
    if (!menuOpen) return;
    const handleOutside = (ev: MouseEvent) => {
      if (menuContainerRef.current && !menuContainerRef.current.contains(ev.target as Node)) {
        setMenuOpen(false);
      }
    };
    const handleEscape = (ev: KeyboardEvent) => {
      if (ev.key === 'Escape') setMenuOpen(false);
    };
    document.addEventListener('mousedown', handleOutside);
    document.addEventListener('keydown', handleEscape);
    return () => {
      document.removeEventListener('mousedown', handleOutside);
      document.removeEventListener('keydown', handleEscape);
    };
  }, [menuOpen]);

  const apiBase = settings.apiBaseUrl ? settings.apiBaseUrl.trim().replace(/\/+$/, '') : '';
  const nativeAvailable = isNativeBridgeAvailable();
  const canUseWebProxy = !Capacitor.isNativePlatform() || Boolean(apiBase);

  const showToast = useCallback((msg: string, actionUrl: string | null = null) => {
    setToastMsg(msg);
    setToastActionUrl(actionUrl);
    if (toastTimerRef.current !== null) {
      window.clearTimeout(toastTimerRef.current);
    }
    toastTimerRef.current = window.setTimeout(() => {
      setToastMsg(null);
      setToastActionUrl(null);
      toastTimerRef.current = null;
    }, actionUrl ? 4500 : 3200);
  }, []);

  const clearProgressTimers = useCallback(() => {
    if (progressHideTimerRef.current !== null) {
      window.clearTimeout(progressHideTimerRef.current);
      progressHideTimerRef.current = null;
    }
    if (webProgressTimerRef.current !== null) {
      window.clearInterval(webProgressTimerRef.current);
      webProgressTimerRef.current = null;
    }
  }, []);

  const beginProgressBar = useCallback(
    (simulateWeb = false) => {
      clearProgressTimers();
      setProgressVisible(true);
      setLoadProgress(14);
      if (simulateWeb) {
        webProgressTimerRef.current = window.setInterval(() => {
          setLoadProgress((prev) => {
            if (prev >= 92) return prev;
            const step = Math.max(2, Math.round((92 - prev) * 0.16));
            return Math.min(92, prev + step);
          });
        }, 140);
      }
    },
    [clearProgressTimers]
  );

  const updateProgressBar = useCallback(
    (pct: number) => {
      if (progressHideTimerRef.current !== null) {
        window.clearTimeout(progressHideTimerRef.current);
        progressHideTimerRef.current = null;
      }
      const clamped = Math.max(8, Math.min(100, Math.round(pct)));
      setProgressVisible(true);
      setLoadProgress((prev) => (clamped >= 100 ? 100 : Math.max(prev, clamped)));
      if (clamped >= 100) {
        if (webProgressTimerRef.current !== null) {
          window.clearInterval(webProgressTimerRef.current);
          webProgressTimerRef.current = null;
        }
        progressHideTimerRef.current = window.setTimeout(() => {
          setProgressVisible(false);
          setLoadProgress(0);
          progressHideTimerRef.current = null;
        }, 260);
      }
    },
    []
  );

  const finishProgressBar = useCallback(() => {
    clearProgressTimers();
    setProgressVisible(true);
    setLoadProgress(100);
    progressHideTimerRef.current = window.setTimeout(() => {
      setProgressVisible(false);
      setLoadProgress(0);
      progressHideTimerRef.current = null;
    }, 260);
  }, [clearProgressTimers]);

  useEffect(() => {
    return () => {
      clearProgressTimers();
      if (toastTimerRef.current !== null) {
        window.clearTimeout(toastTimerRef.current);
      }
    };
  }, [clearProgressTimers]);

  const recordBrowserDiagLog = useCallback(
    (
      category: 'Cloudflare' | 'Popup' | 'Privacy' | 'Navigation',
      message: string,
      level: 'info' | 'warning' | 'error' = 'info',
      isPrivateTab?: boolean
    ) => {
      sharedWebsiteDiagnostics.recordLog(category, message, {
        level,
        enabled: protectionSettingsRef.current.diagnosticLoggingEnabled,
        isPrivateSession: isPrivateTab ?? privacyModeRef.current,
      });
    },
    []
  );

  // Browsing History (permanent): strictly Normal Mode only. Never persists Private Mode URLs.
  const recordVisitedHistory = useCallback(
    (rawUrl: string, rawTitle?: string, tabIsPrivate?: boolean) => {
      if (privacyModeRef.current || tabIsPrivate) return;
      const cleanUrl = rawUrl.trim();
      if (
        !cleanUrl ||
        cleanUrl === 'about:blank' ||
        cleanUrl.startsWith('javascript:') ||
        cleanUrl.startsWith('data:')
      ) {
        return;
      }
    const domain = extractDomainLabel(cleanUrl);
    const title = (rawTitle || '').trim() || domain;
    const now = Date.now();

    setHistoryEntries((prev) => {
      const latest = prev[0];
      if (latest && latest.url === cleanUrl) {
        const updated = [
          { ...latest, title, domain, visitedAt: now },
          ...prev.slice(1),
        ];
        saveBrowserHistory(updated);
        return updated;
      }
      const next: BrowserHistoryEntry[] = [
        {
          id: `hist_${now}_${Math.random().toString(36).slice(2, 6)}`,
          url: cleanUrl,
          title,
          domain,
          visitedAt: now,
        },
        ...prev.filter((item) => item.url !== cleanUrl || now - item.visitedAt > 5 * 60 * 1000),
      ].slice(0, MAX_HISTORY_ENTRIES);
      saveBrowserHistory(next);
      return next;
    });
  }, []);

  useEffect(() => {
    if (activeTab) {
      setAddressInput(activeTab.url);
    }
  }, [activeTab?.id, activeTab?.url]);

  const updateTab = useCallback(
    (tabId: string, updater: (prev: BrowserTabItem) => BrowserTabItem) => {
      setTabs((prev) => prev.map((t) => (t.id === tabId ? updater(t) : t)));
    },
    [setTabs]
  );

  const registerSniffedMedia = useCallback(
    (tabId: string, rawUrl: string, mimeType = '', titleOverride = '') => {
      const kind = detectMediaKind(rawUrl, mimeType);
      if (!kind) return;
      updateTab(tabId, (tab) => {
        if (tab.detectedMedia.some((m) => m.url === rawUrl)) return tab;
        const cleanTitle =
          titleOverride ||
          tab.title ||
          rawUrl.split('/').pop()?.split('?')[0] ||
          'Detected Video';
        const nextItem: SniffedMediaItem = {
          id: `media_${Date.now()}_${Math.random().toString(36).slice(2, 6)}`,
          url: rawUrl,
          pageUrl: tab.url,
          title: cleanTitle,
          mimeType:
            mimeType ||
            (kind === 'm3u8'
              ? 'application/vnd.apple.mpegurl'
              : kind === 'audio'
                ? 'audio/mpeg'
                : 'video/mp4'),
          kind,
          qualityLabel:
            kind === 'm3u8'
              ? 'HLS Adaptive'
              : kind === 'youtube'
                ? 'YouTube Stream'
                : kind.toUpperCase(),
          detectedAt: new Date().toLocaleTimeString('en-US', { hour12: false }),
        };
        return {
          ...tab,
          detectedMedia: [nextItem, ...tab.detectedMedia].slice(0, 12),
        };
      });
    },
    [updateTab]
  );

  const loadYouTubeContext = useCallback(
    async (tabId: string, url: string, videoId: string) => {
      let title = `YouTube (${videoId})`;
      let channel = 'YouTube';
      let thumbnailUrl = `https://i.ytimg.com/vi/${videoId}/hqdefault.jpg`;
      let playlist: YouTubeQueueEntry[] = [];

      try {
        if (canUseWebProxy) {
          const resp = await fetch(`${apiBase}/api/browser/youtube-info`, {
            method: 'POST',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({ url, videoId }),
          });
          if (resp.ok) {
            const data = (await resp.json()) as {
              title?: string;
              channel?: string;
              thumbnailUrl?: string;
              playlist?: YouTubeQueueEntry[];
            };
            title = data.title || title;
            channel = data.channel || channel;
            thumbnailUrl = data.thumbnailUrl || thumbnailUrl;
            if (Array.isArray(data.playlist)) playlist = data.playlist;
          }
        }
      } catch {
        // Fallback oEmbed client-side
      }

      if (title === `YouTube (${videoId})`) {
        try {
          const oResp = await fetch(
            `https://www.youtube.com/oembed?url=${encodeURIComponent(url)}&format=json`
          );
          if (oResp.ok) {
            const data = (await oResp.json()) as {
              title?: string;
              author_name?: string;
              thumbnail_url?: string;
            };
            title = data.title || title;
            channel = data.author_name || channel;
            thumbnailUrl = data.thumbnail_url || thumbnailUrl;
          }
        } catch {
          // keep fallback
        }
      }

      updateTab(tabId, (t) => ({
        ...t,
        title,
        loading: false,
      }));
      recordVisitedHistory(url, title);
      finishProgressBar();
      registerSniffedMedia(tabId, url, 'video/mp4', title);

      if (!nativeAvailable) {
        setYoutubeSession({
          active: true,
          mode: 'inline',
          videoId,
          title,
          channel,
          thumbnailUrl,
          url,
          isPlaying: true,
          currentTimeSec: 0,
          durationSec: 0,
          playlist,
          playlistIndex: 0,
        });
      }
    },
    [
      apiBase,
      canUseWebProxy,
      finishProgressBar,
      nativeAvailable,
      recordVisitedHistory,
      registerSniffedMedia,
      setYoutubeSession,
      updateTab,
    ]
  );

  // Sync protection & compatibility configuration into native WebView
  useEffect(() => {
    if (!nativeAvailable) return;
    void WorkKitNative.setEmbeddedBrowserConfig(protectionSettings).catch(() => {});
  }, [nativeAvailable, protectionSettings]);

  const refreshDiagnosticsReport = useCallback(async () => {
    setDiagnosticsLoading(true);
    const currentTab = tabsRef.current.find((t) => t.id === activeTabIdRef.current) ?? activeTab;
    try {
      if (nativeAvailable) {
        const snap = await WorkKitNative.getBrowserDiagnostics({ tabId: currentTab?.id });
        setCompatibilityReport(sharedWebsiteDiagnostics.buildReport(snap));
      } else {
        const snap = sharedWebsiteDiagnostics.evaluateWebEnvironmentSnapshot({
          activeTabId: currentTab?.id || 'tab_home',
          activeTabUrl: currentTab?.url || 'https://www.google.com',
          activeTabPrivate: Boolean(currentTab?.isPrivate || privacyModeRef.current),
          canGoBack: Boolean(currentTab && currentTab.historyIndex > 0),
          canGoForward: Boolean(
            currentTab && currentTab.historyIndex < currentTab.history.length - 1
          ),
          adShieldEnabled,
          protectionSettings: protectionSettingsRef.current,
          popupBlockedCount: diagCountersRef.current.popupBlockedCount,
          duplicateTabBlockedCount: diagCountersRef.current.duplicateTabBlockedCount,
          cloudflareChallengeRequestsAllowed:
            diagCountersRef.current.cloudflareChallengeRequestsAllowed,
          cloudflareChallengeRequestsBlocked:
            diagCountersRef.current.cloudflareChallengeRequestsBlocked,
          cloudflareLoopDetected: diagCountersRef.current.cloudflareLoopDetected,
          privateTabsCount: tabsRef.current.filter((t) => t.isPrivate || privacyModeRef.current).length,
        });
        setCompatibilityReport(sharedWebsiteDiagnostics.buildReport(snap));
      }
    } catch {
      // keep existing report if diagnostics call fails
    } finally {
      setDiagnosticsLoading(false);
    }
  }, [activeTab, adShieldEnabled, nativeAvailable]);

  const updateProtectionSettings = useCallback(
    (patch: Partial<BrowserProtectionSettings>) => {
      setProtectionSettings((prev) => {
        const next = { ...prev, ...patch };
        saveProtectionSettings(next);
        if (nativeAvailable) {
          void WorkKitNative.setEmbeddedBrowserConfig(next).catch(() => {});
        }
        return next;
      });
    },
    [nativeAvailable]
  );

  // Measure viewport & attach/update real native Android WebView when running on APK
  const syncNativeViewport = useCallback(
    (visibleOverride?: boolean) => {
      if (!nativeAvailable || !viewportRef.current || !activeTab) return;
      const rect = viewportRef.current.getBoundingClientRect();
      if (rect.width < 40 || rect.height < 40) return;

      const shouldShow =
        visibleOverride !== undefined
          ? visibleOverride
          : isNativeFullscreen ||
            (!tabsOpen &&
              !downloadModalOpen &&
              !shieldSheetOpen &&
              !historySheetOpen &&
              !diagnosticsSheetOpen &&
              !externalModalOpen &&
              !menuOpen);

      if (!nativeAttachedRef.current) {
        nativeAttachedRef.current = true;
        void WorkKitNative.openEmbeddedBrowser({
          tabId: activeTab.id,
          url: activeTab.url || 'https://www.google.com',
          adShield: adShieldEnabled,
          desktopMode,
          privacyMode,
          x: rect.left,
          y: rect.top,
          width: rect.width,
          height: rect.height,
          visible: shouldShow,
        });
        void WorkKitNative.setEmbeddedBrowserConfig(protectionSettingsRef.current).catch(() => {});
      } else {
        void WorkKitNative.setEmbeddedBrowserVisible({
          visible: shouldShow,
          x: rect.left,
          y: rect.top,
          width: rect.width,
          height: rect.height,
        });
      }
    },
    [
      activeTab,
      adShieldEnabled,
      desktopMode,
      diagnosticsSheetOpen,
      downloadModalOpen,
      externalModalOpen,
      historySheetOpen,
      isNativeFullscreen,
      menuOpen,
      nativeAvailable,
      privacyMode,
      shieldSheetOpen,
      tabsOpen,
    ]
  );

  useEffect(() => {
    if (!nativeAvailable) return;
    const raf = window.requestAnimationFrame(() => syncNativeViewport());
    const el = viewportRef.current;
    let ro: ResizeObserver | null = null;
    if (el && typeof ResizeObserver !== 'undefined') {
      ro = new ResizeObserver(() => syncNativeViewport());
      ro.observe(el);
    }
    const onResize = () => syncNativeViewport();
    window.addEventListener('resize', onResize);

    return () => {
      window.cancelAnimationFrame(raf);
      ro?.disconnect();
      window.removeEventListener('resize', onResize);
    };
  }, [nativeAvailable, syncNativeViewport]);

  // Teardown embedded native WebView when leaving Smart Browser screen
  useEffect(() => {
    if (!nativeAvailable) return;
    return () => {
      nativeAttachedRef.current = false;
      void WorkKitNative.closeEmbeddedBrowser().catch(() => {});
    };
  }, [nativeAvailable]);

  const handlePopupRequest = useCallback(
    (params: {
      sourceTabId: string;
      sourceUrl: string;
      destinationUrl: string;
      userGesture: boolean;
      manualNewTab?: boolean;
      redirectChain?: string[];
    }) => {
      const result = sharedPopupClassifier.classify({
        sourceTabId: params.sourceTabId,
        sourceUrl: params.sourceUrl,
        destinationUrl: params.destinationUrl,
        userGesture: params.userGesture,
        manualNewTab: params.manualNewTab,
        redirectChain: params.redirectChain,
        openTabs: tabsRef.current,
        adShieldEnabled,
        popupProtectionEnabled: protectionSettingsRef.current.popupProtectionEnabled,
        popupHandlingMode: protectionSettingsRef.current.popupHandlingMode,
        duplicateTabProtectionEnabled:
          protectionSettingsRef.current.duplicateTabProtectionEnabled,
        cloudflareChallengeExceptionEnabled:
          protectionSettingsRef.current.cloudflareChallengeExceptionEnabled,
      });

      const targetTab = tabsRef.current.find((t) => t.id === params.sourceTabId);
      const isPrivateTab = Boolean(targetTab?.isPrivate || privacyModeRef.current);

      if (result.decision === 'ALLOW') {
        openNewTabRef.current(params.destinationUrl, params.sourceTabId, Boolean(params.manualNewTab));
        return result;
      }

      if (result.decision === 'IGNORE') {
        if (result.rule === 'duplicate-tab') {
          diagCountersRef.current.duplicateTabBlockedCount += 1;
          updateTab(params.sourceTabId, (t) => ({
            ...t,
            blockedPopups: t.blockedPopups + 1,
          }));
          recordBrowserDiagLog(
            'Popup',
            `Duplicate tab spawn ignored (${result.targetDomain || 'same-page'})`,
            'info',
            isPrivateTab
          );
        }
        return result;
      }

      // Decision === 'BLOCK'
      diagCountersRef.current.popupBlockedCount += 1;
      if (result.rule === 'external-intent') {
        updateTab(params.sourceTabId, (t) => ({
          ...t,
          blockedRedirects: t.blockedRedirects + 1,
        }));
      } else {
        updateTab(params.sourceTabId, (t) => ({
          ...t,
          blockedPopups: t.blockedPopups + 1,
        }));
      }

      recordBrowserDiagLog(
        'Popup',
        `Popup blocked [${result.rule}] target=${result.targetDomain || 'unknown'}`,
        'warning',
        isPrivateTab
      );

      if (!result.suppressToast && params.sourceTabId === activeTabIdRef.current) {
        if (result.canUserOverride && params.destinationUrl) {
          showToast('Tab lintas domain diblokir', params.destinationUrl);
        } else if (result.rule === 'same-page-popup') {
          showToast('Pop-up halaman identik dicegah');
        } else {
          showToast('1 pop-up iklan diblokir oleh AdShield');
        }
      }
      return result;
    },
    [adShieldEnabled, recordBrowserDiagLog, showToast, updateTab]
  );

  // Listen to native Android SmartBrowser, OS PiP & MediaSession events
  useEffect(() => {
    if (!nativeAvailable) return;
    let mounted = true;
    const handles: Array<{ remove: () => Promise<void> }> = [];

    void WorkKitNative.addListener('smartBrowserEvent', (ev) => {
      if (!mounted) return;
      const targetTabId = ev.tabId || activeTabIdRef.current;
      if (!targetTabId) return;
      const isActiveTabEvent = targetTabId === activeTabIdRef.current;
      const targetTab = tabsRef.current.find((t) => t.id === targetTabId);
      const tabIsPrivate = Boolean(ev.isPrivate ?? targetTab?.isPrivate ?? privacyModeRef.current);

      if (ev.type === 'blocked_intent') {
        updateTab(targetTabId, (t) => ({
          ...t,
          blockedRedirects: t.blockedRedirects + 1,
        }));
        const msg = `1 upaya buka aplikasi eksternal (${ev.detail || 'app'}) diblokir`;
        if (isActiveTabEvent) showToast(msg);
        onAddLog('Smart Browser', msg, 'warning');
        recordBrowserDiagLog('Popup', `External intent blocked (${ev.detail || 'app'})`, 'warning', tabIsPrivate);
      } else if (ev.type === 'blocked_ad') {
        updateTab(targetTabId, (t) => ({
          ...t,
          blockedAds: t.blockedAds + 1,
        }));
      } else if (ev.type === 'blocked_duplicate') {
        diagCountersRef.current.duplicateTabBlockedCount += 1;
        updateTab(targetTabId, (t) => ({
          ...t,
          blockedPopups: t.blockedPopups + 1,
        }));
        if (isActiveTabEvent && !ev.suppressToast) {
          showToast('Tab duplikat halaman yang sama dicegah');
        }
        recordBrowserDiagLog('Popup', `Duplicate tab blocked (${ev.rule || 'duplicate'})`, 'info', tabIsPrivate);
      } else if (ev.type === 'blocked_popup') {
        diagCountersRef.current.popupBlockedCount += 1;
        updateTab(targetTabId, (t) => ({
          ...t,
          blockedPopups: t.blockedPopups + 1,
        }));
        if (isActiveTabEvent && !ev.suppressToast) {
          if (ev.canAllow && ev.url) {
            showToast('Tab lintas domain diblokir', ev.url);
          } else {
            showToast('1 pop-up iklan diblokir oleh AdShield');
          }
        }
        recordBrowserDiagLog('Popup', `Native popup blocked (${ev.rule || 'popup'})`, 'warning', tabIsPrivate);
      } else if (ev.type === 'diag_log' && ev.detail) {
        recordBrowserDiagLog(
          ev.category || 'Navigation',
          ev.detail,
          ev.level || 'info',
          tabIsPrivate
        );
      } else if (ev.type === 'open_new_tab' && ev.url) {
        openNewTabRef.current(ev.url, targetTabId, false);
      } else if (ev.type === 'desktop_mode_changed') {
        setDesktopMode(Boolean(ev.desktopMode));
      } else if (ev.type === 'media_detected' && ev.url) {
        registerSniffedMedia(targetTabId, ev.url, ev.mimeType, ev.title);
      } else if (ev.type === 'page_started') {
        if (isActiveTabEvent) {
          if (typeof ev.canGoBack === 'boolean') setNativeCanGoBack(ev.canGoBack);
          if (typeof ev.canGoForward === 'boolean') setNativeCanGoForward(ev.canGoForward);
          beginProgressBar(false);
          if (typeof ev.progress === 'number') {
            updateProgressBar(ev.progress);
          }
          if (ev.url) {
            setAddressInput(ev.url);
          }
        }
        updateTab(targetTabId, (t) => ({
          ...t,
          url: ev.url || t.url,
          isPrivate: tabIsPrivate,
          canGoBack: typeof ev.canGoBack === 'boolean' ? ev.canGoBack : t.canGoBack,
          canGoForward: typeof ev.canGoForward === 'boolean' ? ev.canGoForward : t.canGoForward,
          loading: true,
        }));
      } else if (ev.type === 'page_progress') {
        if (isActiveTabEvent && typeof ev.progress === 'number') {
          updateProgressBar(ev.progress);
        }
      } else if (ev.type === 'page_loaded') {
        if (isActiveTabEvent) {
          if (typeof ev.canGoBack === 'boolean') setNativeCanGoBack(ev.canGoBack);
          if (typeof ev.canGoForward === 'boolean') setNativeCanGoForward(ev.canGoForward);
          finishProgressBar();
          if (ev.url) {
            setAddressInput(ev.url);
          }
        }
        if (ev.url) {
          const ytId = extractYouTubeVideoId(ev.url);
          const isYt = isYouTubeUrl(ev.url);
          updateTab(targetTabId, (t) => ({
            ...t,
            url: ev.url || t.url,
            title: ev.title || t.title,
            isPrivate: tabIsPrivate,
            canGoBack: typeof ev.canGoBack === 'boolean' ? ev.canGoBack : t.canGoBack,
            canGoForward: typeof ev.canGoForward === 'boolean' ? ev.canGoForward : t.canGoForward,
            isYoutube: isYt && Boolean(ytId),
            youtubeVideoId: ytId,
            loading: false,
          }));
          // Persistent browsing history ONLY in Normal mode (never in Private Mode)
          recordVisitedHistory(ev.url, ev.title, tabIsPrivate);
          if (isYt && ytId) {
            registerSniffedMedia(targetTabId, ev.url, 'video/mp4', ev.title || 'YouTube Video');
          }
        }
      } else if (ev.type === 'media_state') {
        const playing = Boolean(ev.playing);
        if (isActiveTabEvent || playing) {
          setNativeMediaPlaying(playing);
          if (ev.title) setNativeMediaTitle(ev.title);
        }
      } else if (ev.type === 'fullscreen_changed') {
        setIsNativeFullscreen(Boolean(ev.inFullscreen));
      }
    }).then((h) => handles.push(h));

    void WorkKitNative.addListener('pictureInPictureChanged', (ev) => {
      if (!mounted) return;
      setIsInOsPip(Boolean(ev.inPip));
    }).then((h) => handles.push(h));

    return () => {
      mounted = false;
      handles.forEach((h) => void h.remove());
    };
  }, [
    beginProgressBar,
    finishProgressBar,
    nativeAvailable,
    onAddLog,
    recordBrowserDiagLog,
    recordVisitedHistory,
    registerSniffedMedia,
    showToast,
    updateProgressBar,
    updateTab,
  ]);

  const navigateTo = useCallback(
    (rawInput: string, pushHistory = true) => {
      if (!activeTab) return;
      const trimmed = rawInput.trim();
      if (!trimmed) return;

      const cfExcept = protectionSettingsRef.current.cloudflareChallengeExceptionEnabled;
      const shieldCheck = evaluateUrlShield(trimmed, {
        adShieldEnabled,
        cloudflareChallengeExceptionEnabled: cfExcept,
      });

      // 1. Check external app intent / deep links
      if (shieldCheck.blocked && shieldCheck.reason === 'external-intent') {
        updateTab(activeTab.id, (t) => ({
          ...t,
          blockedRedirects: t.blockedRedirects + 1,
        }));
        const msg = `1 upaya buka aplikasi eksternal (${shieldCheck.scheme || 'app'}://) diblokir`;
        showToast(msg);
        onAddLog('Smart Browser', msg, 'warning');
        return;
      }

      const normalized = normalizeBrowserInput(trimmed);
      const navShield = evaluateUrlShield(normalized, {
        adShieldEnabled,
        cloudflareChallengeExceptionEnabled: cfExcept,
      });

      // 2. Check ad/tracker URL navigation (honoring Cloudflare challenge resource exception)
      if (navShield.blocked) {
        updateTab(activeTab.id, (t) => ({
          ...t,
          blockedAds: t.blockedAds + 1,
        }));
        showToast('Domain iklan / tracker diblokir oleh AdShield');
        onAddLog('Smart Browser', `Blocked ad navigation: ${normalized}`, 'warning');
        return;
      }

      if (navShield.reason === 'cloudflare-challenge-exception' || isCloudflareChallengePage(normalized)) {
        diagCountersRef.current.cloudflareChallengeRequestsAllowed += 1;
        recordBrowserDiagLog(
          'Cloudflare',
          'Navigasi halaman/resource verifikasi Cloudflare diizinkan',
          'info',
          Boolean(activeTab.isPrivate || privacyModeRef.current)
        );
      }

      const ytId = extractYouTubeVideoId(normalized);
      const isYt = isYouTubeUrl(normalized);
      const mediaKind = detectMediaKind(normalized);

      updateTab(activeTab.id, (t) => {
        // Navigation History (Back/Forward stack) ALWAYS maintained in BOTH Normal & Private mode!
        const nextHistory = pushHistory
          ? [...t.history.slice(0, t.historyIndex + 1), normalized]
          : t.history;
        const nextIndex = pushHistory ? nextHistory.length - 1 : t.historyIndex;
        return {
          ...t,
          url: normalized,
          title: isYt ? 'YouTube Ad-Free' : normalized.replace(/^https?:\/\//, '').split('/')[0],
          isPrivate: Boolean(t.isPrivate || privacyModeRef.current),
          history: nextHistory,
          historyIndex: nextIndex,
          canGoBack: nativeAvailable ? t.canGoBack : nextIndex > 0,
          canGoForward: nativeAvailable ? t.canGoForward : nextIndex < nextHistory.length - 1,
          loading: nativeAvailable || (!isYt && mediaKind !== 'mp4' && mediaKind !== 'm3u8' && mediaKind !== 'webm'),
          isYoutube: isYt && Boolean(ytId),
          youtubeVideoId: ytId,
          detectedMedia: [],
          lastError: null,
        };
      });
      setAddressInput(normalized);
      beginProgressBar(!nativeAvailable);

      if (nativeAvailable) {
        if (nativeAttachedRef.current) {
          void WorkKitNative.navigateEmbeddedBrowser({ url: normalized, tabId: activeTab.id });
        } else {
          syncNativeViewport(true);
        }
        if (isYt && ytId) {
          registerSniffedMedia(activeTab.id, normalized, 'video/mp4', 'YouTube Video');
        } else if (mediaKind && mediaKind !== 'youtube') {
          registerSniffedMedia(activeTab.id, normalized);
        }
        onAddLog('Smart Browser', `Navigating to ${normalized}`, 'info');
        return;
      }

      // Web fallback path
      setIframeRefreshKey((k) => k + 1);
      if (isYt && ytId) {
        void loadYouTubeContext(activeTab.id, normalized, ytId);
        onAddLog('Smart Browser', `YouTube Ad-Free mode active: ${ytId}`, 'info');
      } else if (mediaKind && mediaKind !== 'youtube') {
        registerSniffedMedia(activeTab.id, normalized);
        recordVisitedHistory(normalized, undefined, activeTab.isPrivate);
        finishProgressBar();
        onAddLog('Smart Browser', `Direct stream detected (${mediaKind.toUpperCase()}): ${normalized}`, 'success');
      } else {
        onAddLog(
          'Smart Browser',
          privacyModeRef.current ? 'Navigating in private tab' : `Navigating to ${normalized}`,
          'info'
        );
      }
    },
    [
      activeTab,
      adShieldEnabled,
      beginProgressBar,
      finishProgressBar,
      loadYouTubeContext,
      nativeAvailable,
      onAddLog,
      recordBrowserDiagLog,
      recordVisitedHistory,
      registerSniffedMedia,
      showToast,
      syncNativeViewport,
      updateTab,
    ]
  );

  // Sync YouTube inline iframe playback state on Web fallback
  useEffect(() => {
    if (nativeAvailable || !activeTab?.isYoutube || !youtubeSession.active || youtubeSession.mode !== 'inline') {
      return;
    }
    try {
      const cmd = youtubeSession.isPlaying ? 'playVideo' : 'pauseVideo';
      inlineYtIframeRef.current?.contentWindow?.postMessage(
        JSON.stringify({ event: 'command', func: cmd, args: [] }),
        '*'
      );
    } catch {
      // ignore postMessage errors
    }
  }, [nativeAvailable, activeTab?.isYoutube, youtubeSession.active, youtubeSession.mode, youtubeSession.isPlaying]);

  // Listen to Shield & Video Sniffer postMessages from proxied webpage iframe (Web mode)
  useEffect(() => {
    if (nativeAvailable) return;
    const onMessage = (ev: MessageEvent) => {
      const payload = ev.data as {
        __workbenchBrowser?: boolean;
        type?: string;
        url?: string;
        scheme?: string;
        mimeType?: string;
        title?: string;
        urls?: string[];
        blockedCount?: number;
        canAllow?: boolean;
      } | null;

      if (!payload || !payload.__workbenchBrowser || !activeTab) return;

      switch (payload.type) {
        case 'WB_BLOCKED_INTENT': {
          updateTab(activeTab.id, (t) => ({
            ...t,
            blockedRedirects: t.blockedRedirects + 1,
          }));
          const schemeLabel = payload.scheme ? ` (${payload.scheme}://)` : '';
          const msg = `1 upaya buka aplikasi eksternal${schemeLabel} diblokir`;
          showToast(msg);
          onAddLog('Smart Browser', msg, 'warning');
          break;
        }
        case 'WB_BLOCKED_POPUP': {
          diagCountersRef.current.popupBlockedCount += 1;
          updateTab(activeTab.id, (t) => ({
            ...t,
            blockedPopups: t.blockedPopups + 1,
          }));
          if (payload.canAllow && payload.url) {
            showToast('Tab lintas domain diblokir', payload.url);
          } else {
            showToast('1 pop-up / tab liar diblokir oleh AdShield');
          }
          recordBrowserDiagLog('Popup', 'Web fallback blocked popup attempt', 'warning', activeTab.isPrivate);
          break;
        }
        case 'WB_OPEN_NEW_TAB': {
          if (payload.url) {
            handlePopupRequest({
              sourceTabId: activeTab.id,
              sourceUrl: activeTab.url,
              destinationUrl: payload.url,
              userGesture: true,
              manualNewTab: false,
            });
          }
          break;
        }
        case 'WB_BLOCKED_AD': {
          updateTab(activeTab.id, (t) => ({
            ...t,
            blockedAds: t.blockedAds + 1,
          }));
          break;
        }
        case 'WB_MEDIA_DETECTED': {
          if (payload.url) {
            registerSniffedMedia(activeTab.id, payload.url, payload.mimeType, payload.title);
          }
          break;
        }
        case 'WB_HTML_MEDIA_LIST': {
          updateTab(activeTab.id, (t) => ({
            ...t,
            loading: false,
            blockedAds: t.blockedAds + (payload.blockedCount || 0),
          }));
          finishProgressBar();
          if (Array.isArray(payload.urls)) {
            payload.urls.forEach((u) => registerSniffedMedia(activeTab.id, u));
          }
          break;
        }
        case 'WB_FETCH_DONE': {
          updateTab(activeTab.id, (t) => ({
            ...t,
            loading: false,
            blockedAds: t.blockedAds + (payload.blockedCount || 0),
          }));
          recordVisitedHistory(activeTab.url, activeTab.title, activeTab.isPrivate);
          finishProgressBar();
          break;
        }
        case 'WB_PAGE_META': {
          const resolvedTitle = payload.title || activeTab.title;
          updateTab(activeTab.id, (t) => ({
            ...t,
            loading: false,
            title: payload.title || t.title,
          }));
          recordVisitedHistory(activeTab.url, resolvedTitle, activeTab.isPrivate);
          finishProgressBar();
          break;
        }
        case 'WB_NAVIGATE': {
          if (payload.url) {
            navigateTo(payload.url, true);
          }
          break;
        }
      }
    };

    window.addEventListener('message', onMessage);
    return () => window.removeEventListener('message', onMessage);
  }, [
    activeTab,
    finishProgressBar,
    handlePopupRequest,
    nativeAvailable,
    navigateTo,
    onAddLog,
    recordBrowserDiagLog,
    recordVisitedHistory,
    registerSniffedMedia,
    showToast,
    updateTab,
  ]);

  const handleGoBackHistory = useCallback(() => {
    const targetTab = tabsRef.current.find((t) => t.id === activeTabIdRef.current) ?? activeTab;
    if (!targetTab) return;
    if (nativeAvailable) {
      void WorkKitNative.embeddedBrowserBack({ tabId: targetTab.id })
        .then((res) => {
          if (typeof res.canGoBack === 'boolean') setNativeCanGoBack(res.canGoBack);
          if (typeof res.canGoForward === 'boolean') setNativeCanGoForward(res.canGoForward);
          updateTab(targetTab.id, (t) => ({
            ...t,
            canGoBack: typeof res.canGoBack === 'boolean' ? res.canGoBack : t.canGoBack,
            canGoForward: typeof res.canGoForward === 'boolean' ? res.canGoForward : t.canGoForward,
          }));
        })
        .catch(() => {});
      return;
    }
    if (targetTab.historyIndex <= 0) return;
    const nextIdx = targetTab.historyIndex - 1;
    const targetUrl = targetTab.history[nextIdx];
    updateTab(targetTab.id, (t) => ({
      ...t,
      historyIndex: nextIdx,
      canGoBack: nextIdx > 0,
      canGoForward: nextIdx < t.history.length - 1,
    }));
    navigateTo(targetUrl, false);
  }, [activeTab, nativeAvailable, navigateTo, updateTab]);

  useEffect(() => {
    if (!registerBackHandler) return;
    registerBackHandler(async () => {
      // Priority 1: Exit fullscreen video player
      if (nativeAvailable) {
        try {
          const fs = await WorkKitNative.exitEmbeddedFullscreen();
          if (fs.exited) {
            setIsNativeFullscreen(false);
            return true;
          }
        } catch {
          // ignore native fullscreen exit errors
        }
      }

      if (typeof document !== 'undefined' && document.fullscreenElement) {
        try {
          await document.exitFullscreen();
          return true;
        } catch {
          // ignore web fullscreen exit errors
        }
      }

      // Priority 2: Close open modals / dialogs / sheets
      if (diagnosticsSheetOpen) {
        setDiagnosticsSheetOpen(false);
        return true;
      }
      if (downloadModalOpen) {
        setDownloadModalOpen(false);
        return true;
      }
      if (historySheetOpen) {
        if (historySearchOpen) {
          setHistorySearchOpen(false);
          setHistorySearch('');
        } else if (historyTab === 'cookies') {
          setHistoryTab('history');
        } else {
          setHistorySheetOpen(false);
        }
        return true;
      }
      if (shieldSheetOpen) {
        setShieldSheetOpen(false);
        return true;
      }
      if (tabsOpen) {
        setTabsOpen(false);
        return true;
      }
      if (menuOpen) {
        setMenuOpen(false);
        return true;
      }

      // Priority 3: Blur focused address bar & close quick access overlay
      if (
        typeof document !== 'undefined' &&
        urlInputRef.current &&
        document.activeElement === urlInputRef.current
      ) {
        urlInputRef.current.blur();
        setQuickAccessOpen(false);
        return true;
      }
      if (quickAccessOpen) {
        setQuickAccessOpen(false);
        return true;
      }

      const currentTab =
        tabsRef.current.find((t) => t.id === activeTabIdRef.current) ?? activeTab;

      // Priority 4: WebView / tab Navigation Back (works in BOTH Normal & Private mode)
      if (nativeAvailable) {
        try {
          const res = await WorkKitNative.embeddedBrowserBack({ tabId: currentTab?.id });
          if (typeof res.canGoBack === 'boolean') setNativeCanGoBack(res.canGoBack);
          if (typeof res.canGoForward === 'boolean') setNativeCanGoForward(res.canGoForward);
          if (currentTab) {
            updateTab(currentTab.id, (t) => ({
              ...t,
              canGoBack: typeof res.canGoBack === 'boolean' ? res.canGoBack : t.canGoBack,
              canGoForward: typeof res.canGoForward === 'boolean' ? res.canGoForward : t.canGoForward,
            }));
          }
          if (res.wentBack) {
            return true;
          }
        } catch {
          // fall through to child-tab / web history check
        }
      } else if (currentTab && currentTab.historyIndex > 0) {
        handleGoBackHistory();
        return true;
      }

      // Priority 5: Switch back to parent/previous tab when spawned tab is at root
      if (currentTab?.openerTabId && tabsRef.current.length > 1) {
        const parentTab = tabsRef.current.find((t) => t.id === currentTab.openerTabId);
        if (parentTab) {
          const closingId = currentTab.id;
          sharedPopupClassifier.resetTab(closingId);
          setTabs((prev) => prev.filter((t) => t.id !== closingId));
          setActiveTabId(parentTab.id);
          setAddressInput(parentTab.url);
          clearProgressTimers();
          setProgressVisible(false);
          setLoadProgress(0);
          if (nativeAvailable && nativeAttachedRef.current) {
            try {
              const sw = await WorkKitNative.switchEmbeddedTab({
                tabId: parentTab.id,
                url: parentTab.url,
                adShield: adShieldEnabled,
                desktopMode,
                privacyMode: Boolean(parentTab.isPrivate ?? privacyMode),
              });
              setNativeCanGoBack(Boolean(sw.canGoBack));
              setNativeCanGoForward(Boolean(sw.canGoForward));
              updateTab(parentTab.id, (t) => ({
                ...t,
                canGoBack: Boolean(sw.canGoBack),
                canGoForward: Boolean(sw.canGoForward),
                url: sw.currentUrl || t.url,
                title: sw.currentTitle || t.title,
              }));
              if (sw.currentUrl) {
                setAddressInput(sw.currentUrl);
              }
            } catch {
              // ignore native switch errors
            }
            void WorkKitNative.closeEmbeddedTab({ tabId: closingId });
          }
          return true;
        }
      }

      // Priority 6: Hand off to App-level exit / home flow
      return false;
    });

    return () => {
      registerBackHandler(null);
    };
  }, [
    activeTab,
    adShieldEnabled,
    clearProgressTimers,
    desktopMode,
    diagnosticsSheetOpen,
    downloadModalOpen,
    handleGoBackHistory,
    historySearchOpen,
    historySheetOpen,
    historyTab,
    menuOpen,
    nativeAvailable,
    privacyMode,
    quickAccessOpen,
    registerBackHandler,
    setActiveTabId,
    setTabs,
    shieldSheetOpen,
    tabsOpen,
    updateTab,
  ]);

  const handleGoForwardHistory = () => {
    const targetTab = tabsRef.current.find((t) => t.id === activeTabIdRef.current) ?? activeTab;
    if (!targetTab) return;
    if (nativeAvailable) {
      void WorkKitNative.embeddedBrowserForward({ tabId: targetTab.id })
        .then((res) => {
          if (typeof res.canGoBack === 'boolean') setNativeCanGoBack(res.canGoBack);
          if (typeof res.canGoForward === 'boolean') setNativeCanGoForward(res.canGoForward);
          updateTab(targetTab.id, (t) => ({
            ...t,
            canGoBack: typeof res.canGoBack === 'boolean' ? res.canGoBack : t.canGoBack,
            canGoForward: typeof res.canGoForward === 'boolean' ? res.canGoForward : t.canGoForward,
          }));
        })
        .catch(() => {});
      return;
    }
    if (targetTab.historyIndex >= targetTab.history.length - 1) return;
    const nextIdx = targetTab.historyIndex + 1;
    const targetUrl = targetTab.history[nextIdx];
    updateTab(targetTab.id, (t) => ({
      ...t,
      historyIndex: nextIdx,
      canGoBack: nextIdx > 0,
      canGoForward: nextIdx < t.history.length - 1,
    }));
    navigateTo(targetUrl, false);
  };

  const handleRefresh = () => {
    beginProgressBar(!nativeAvailable);
    if (nativeAvailable && nativeAttachedRef.current) {
      void WorkKitNative.embeddedBrowserReload({ tabId: activeTab?.id });
      return;
    }
    navigateTo(activeTab?.url || addressInput, false);
  };

  const refreshCookieSummary = useCallback(async () => {
    setCookieSummary((prev) => ({ ...prev, loading: true }));
    if (nativeAvailable) {
      try {
        const urlSet = new Set<string>();
        tabs.forEach((t) => {
          if (t.url) urlSet.add(t.url);
          t.history.forEach((u) => urlSet.add(u));
        });
        historyEntries.slice(0, 40).forEach((h) => urlSet.add(h.url));
        BOOKMARKS.forEach((b) => urlSet.add(b.url));
        if (addressInput.startsWith('http')) urlSet.add(addressInput);
        const res = await WorkKitNative.getBrowserCookies({ urls: Array.from(urlSet) });
        setCookieSummary({
          hasCookies: Boolean(res.hasCookies),
          domains: Array.isArray(res.domains) ? res.domains : [],
          loading: false,
        });
        return;
      } catch {
        setCookieSummary({ hasCookies: false, domains: [], loading: false });
        return;
      }
    }

    try {
      const rawCookie = typeof document !== 'undefined' ? document.cookie : '';
      const pairs = rawCookie
        .split(';')
        .map((c) => c.trim())
        .filter(Boolean);
      const host = typeof window !== 'undefined' ? window.location.hostname || 'localhost' : 'localhost';
      setCookieSummary({
        hasCookies: pairs.length > 0,
        domains:
          pairs.length > 0
            ? [
                {
                  domain: host,
                  cookieCount: pairs.length,
                  preview: pairs
                    .slice(0, 4)
                    .map((p) => p.split('=')[0]?.trim())
                    .filter(Boolean)
                    .join(', '),
                },
              ]
            : [],
        loading: false,
      });
    } catch {
      setCookieSummary({ hasCookies: false, domains: [], loading: false });
    }
  }, [addressInput, historyEntries, nativeAvailable, tabs]);

  const handleClearCookies = async (domain?: string) => {
    try {
      if (nativeAvailable) {
        await WorkKitNative.clearBrowserCookies(domain ? { domain } : {});
      } else if (typeof document !== 'undefined') {
        const pairs = document.cookie
          .split(';')
          .map((c) => c.split('=')[0]?.trim())
          .filter(Boolean);
        pairs.forEach((name) => {
          document.cookie = `${name}=; expires=Thu, 01 Jan 1970 00:00:00 GMT; path=/`;
        });
      }
      await refreshCookieSummary();
      const msg = domain ? `Cookie ${domain} dihapus` : 'Semua cookie browser dihapus';
      showToast(msg);
      onAddLog('Smart Browser', msg, 'info');
    } catch {
      showToast('Gagal menghapus cookie browser');
    }
  };

  const handleClearSiteData = async () => {
    try {
      if (nativeAvailable) {
        await WorkKitNative.clearBrowserSiteData();
      } else if (typeof document !== 'undefined') {
        const pairs = document.cookie
          .split(';')
          .map((c) => c.split('=')[0]?.trim())
          .filter(Boolean);
        pairs.forEach((name) => {
          document.cookie = `${name}=; expires=Thu, 01 Jan 1970 00:00:00 GMT; path=/`;
        });
      }
      await refreshCookieSummary();
      const msg = 'Cache, penyimpanan situs, & cookie dibersihkan';
      showToast(msg);
      onAddLog('Smart Browser', msg, 'info');
    } catch {
      showToast('Gagal membersihkan data situs');
    }
  };

  const handleDeleteHistoryItem = (id: string) => {
    setHistoryEntries((prev) => {
      const next = prev.filter((item) => item.id !== id);
      saveBrowserHistory(next);
      return next;
    });
  };

  const handleClearAllHistory = () => {
    setHistoryEntries([]);
    saveBrowserHistory([]);
    showToast('Semua riwayat penelusuran dihapus');
    onAddLog('Smart Browser', 'Cleared browser history', 'info');
  };

  const handleOpenHistorySheet = (initialTab: 'history' | 'cookies' = 'history') => {
    setMenuOpen(false);
    setQuickAccessOpen(false);
    setHistorySearchOpen(false);
    setHistorySearch('');
    setHistoryTab(initialTab);
    setHistorySheetOpen(true);
    void refreshCookieSummary();
  };

  const handleClearSelectedBrowsingData = async () => {
    if (!clearHistoryChecked && !clearCookiesChecked && !clearCacheChecked) {
      showToast('Pilih minimal satu jenis data untuk dihapus');
      return;
    }
    if (clearHistoryChecked) {
      setHistoryEntries([]);
      saveBrowserHistory([]);
    }
    if (clearCacheChecked) {
      await handleClearSiteData();
    } else if (clearCookiesChecked) {
      await handleClearCookies();
    }
    const parts: string[] = [];
    if (clearHistoryChecked) parts.push('riwayat');
    if (clearCookiesChecked) parts.push('cookie');
    if (clearCacheChecked) parts.push('cache');
    showToast(`Data penjelajahan (${parts.join(', ')}) dihapus`);
  };

  const handleTogglePrivacyMode = async () => {
    const next = !privacyMode;
    setPrivacyMode(next);
    if (typeof window !== 'undefined') {
      try {
        window.localStorage.setItem(BROWSER_PRIVACY_STORAGE_KEY, next ? '1' : '0');
      } catch {
        // ignore storage errors
      }
    }

    if (next) {
      // Entering Private Mode: keep current tab's active page while marking tabs private,
      // keeping navigation Back/Forward stack functional while permanently halting Browsing History writes.
      setTabs((prev) =>
        prev.map((t) => ({
          ...t,
          isPrivate: true,
        }))
      );
      if (nativeAvailable && nativeAttachedRef.current) {
        try {
          await WorkKitNative.setEmbeddedPrivacyMode({ privacyMode: true });
        } catch {
          // ignore native toggle error
        }
      }
      recordBrowserDiagLog('Privacy', 'Private session started (navigation stack preserved, permanent history paused)', 'info', true);
    } else {
      // Leaving Private Mode: perform session cleanup for private session cookies/storage/cache
      const privateTabIds = tabsRef.current.filter((t) => t.isPrivate).map((t) => t.id);
      setTabs((prev) =>
        prev.map((t) => ({
          ...t,
          isPrivate: false,
          history: [t.url],
          historyIndex: 0,
          canGoBack: false,
          canGoForward: false,
        }))
      );
      setNativeCanGoBack(false);
      setNativeCanGoForward(false);
      if (nativeAvailable && nativeAttachedRef.current) {
        try {
          await WorkKitNative.closePrivateSession({
            tabIds: privateTabIds,
            strictAllSiteData:
              protectionSettingsRef.current.privateSessionPolicy === 'strict-all-site-data',
          });
          await WorkKitNative.setEmbeddedPrivacyMode({ privacyMode: false });
        } catch {
          // ignore native session cleanup error
        }
      }
      recordBrowserDiagLog('Privacy', 'Private session closed and session site data cleared', 'info', false);
    }

    const msg = next
      ? 'Mode Privasi aktif — riwayat permanen mati, Back/Forward tab tetap aktif'
      : 'Mode Privasi dimatikan — data sesi privat dibersihkan';
    showToast(msg);
    onAddLog('Smart Browser', next ? 'Private mode enabled' : 'Private mode ended & cleaned', next ? 'warning' : 'info');
  };

  const handleSwitchTab = (tab: BrowserTabItem) => {
    setActiveTabId(tab.id);
    setAddressInput(tab.url);
    setTabsOpen(false);
    clearProgressTimers();
    setProgressVisible(false);
    setLoadProgress(0);
    if (nativeAvailable && nativeAttachedRef.current) {
      void WorkKitNative.switchEmbeddedTab({
        tabId: tab.id,
        url: tab.url,
        adShield: adShieldEnabled,
        desktopMode,
        privacyMode: Boolean(tab.isPrivate ?? privacyMode),
      })
        .then((res) => {
          setNativeCanGoBack(Boolean(res.canGoBack));
          setNativeCanGoForward(Boolean(res.canGoForward));
          updateTab(tab.id, (t) => ({
            ...t,
            canGoBack: Boolean(res.canGoBack),
            canGoForward: Boolean(res.canGoForward),
            url: res.currentUrl || t.url,
            title: res.currentTitle || t.title,
          }));
          if (res.currentUrl && res.currentUrl !== tab.url) {
            setAddressInput(res.currentUrl);
          }
        })
        .catch(() => {});
    } else {
      setNativeCanGoBack(tab.historyIndex > 0);
      setNativeCanGoForward(tab.historyIndex < tab.history.length - 1);
    }
  };

  const handleNewTab = useCallback(
    (initialUrl = 'https://www.google.com', openerTabId?: string, manualNewTab = true) => {
      const normalizedUrl = normalizeBrowserInput(initialUrl);
      // Duplicate tab check ONLY for non-manual / programmatic new-tab requests
      if (
        !manualNewTab &&
        protectionSettingsRef.current.duplicateTabProtectionEnabled &&
        isDuplicateTab(normalizedUrl, tabsRef.current, openerTabId, false)
      ) {
        diagCountersRef.current.duplicateTabBlockedCount += 1;
        recordBrowserDiagLog('Popup', 'Prevented duplicate tab creation', 'info', privacyModeRef.current);
        return;
      }

      const newId = `tab_${Date.now()}_${Math.random().toString(36).slice(2, 5)}`;
      const ytId = extractYouTubeVideoId(normalizedUrl);
      const isPrivateTab = privacyModeRef.current;
      const nextTab: BrowserTabItem = {
        id: newId,
        openerTabId,
        title: ytId ? 'YouTube Ad-Free' : normalizedUrl.replace(/^https?:\/\//, '').split('/')[0] || 'New Tab',
        url: normalizedUrl,
        isPrivate: isPrivateTab,
        history: [normalizedUrl],
        historyIndex: 0,
        canGoBack: false,
        canGoForward: false,
        loading: nativeAvailable,
        isYoutube: Boolean(ytId),
        youtubeVideoId: ytId,
        blockedAds: 0,
        blockedPopups: 0,
        blockedRedirects: 0,
        detectedMedia: ytId
          ? [
              {
                id: `yt_${ytId}`,
                url: normalizedUrl,
                pageUrl: normalizedUrl,
                title: 'YouTube Video',
                mimeType: 'video/mp4',
                kind: 'youtube',
                qualityLabel: 'YouTube Stream',
                detectedAt: new Date().toLocaleTimeString('en-US', { hour12: false }),
              },
            ]
          : [],
      };
      setTabs((prev) => [...prev, nextTab]);
      setActiveTabId(newId);
      setAddressInput(normalizedUrl);
      setNativeCanGoBack(false);
      setNativeCanGoForward(false);
      setTabsOpen(false);
      beginProgressBar(!nativeAvailable);
      if (nativeAvailable && nativeAttachedRef.current) {
        void WorkKitNative.switchEmbeddedTab({
          tabId: newId,
          url: normalizedUrl,
          adShield: adShieldEnabled,
          desktopMode,
          privacyMode: isPrivateTab,
        });
      } else if (ytId) {
        void loadYouTubeContext(newId, normalizedUrl, ytId);
      }
    },
    [
      adShieldEnabled,
      beginProgressBar,
      desktopMode,
      loadYouTubeContext,
      nativeAvailable,
      recordBrowserDiagLog,
      setActiveTabId,
      setTabs,
    ]
  );

  openNewTabRef.current = handleNewTab;

  const handleToggleDesktopMode = () => {
    const next = !desktopMode;
    setDesktopMode(next);
    if (nativeAvailable && nativeAttachedRef.current) {
      void WorkKitNative.setEmbeddedDesktopMode({ desktopMode: next, manual: true });
    } else {
      setIframeRefreshKey((k) => k + 1);
    }
    showToast(next ? 'Mode Desktop diaktifkan' : 'Mode Mobile diaktifkan');
  };

  const handleCloseTab = (tabId: string) => {
    const currentTabs = tabsRef.current;
    if (currentTabs.length <= 1) return;
    const closingTab = currentTabs.find((t) => t.id === tabId);
    const remaining = currentTabs.filter((t) => t.id !== tabId);
    const nextActive =
      (closingTab?.openerTabId &&
        remaining.find((t) => t.id === closingTab.openerTabId)) ||
      remaining[0];

    sharedPopupClassifier.resetTab(tabId);
    setTabs(remaining);
    if (activeTabIdRef.current === tabId && nextActive) {
      setActiveTabId(nextActive.id);
      setAddressInput(nextActive.url);
      clearProgressTimers();
      setProgressVisible(false);
      setLoadProgress(0);
      if (nativeAvailable && nativeAttachedRef.current) {
        void WorkKitNative.switchEmbeddedTab({
          tabId: nextActive.id,
          url: nextActive.url,
          adShield: adShieldEnabled,
          desktopMode,
          privacyMode: Boolean(nextActive.isPrivate ?? privacyMode),
        })
          .then((res) => {
            setNativeCanGoBack(Boolean(res.canGoBack));
            setNativeCanGoForward(Boolean(res.canGoForward));
            updateTab(nextActive.id, (t) => ({
              ...t,
              canGoBack: Boolean(res.canGoBack),
              canGoForward: Boolean(res.canGoForward),
            }));
          })
          .catch(() => {});
      } else {
        setNativeCanGoBack(nextActive.historyIndex > 0);
        setNativeCanGoForward(nextActive.historyIndex < nextActive.history.length - 1);
      }
    }
    if (nativeAvailable && nativeAttachedRef.current) {
      void WorkKitNative.closeEmbeddedTab({ tabId });
      // If closing the last private tab in strict mode or ending private session cleanly
      if (closingTab?.isPrivate && !remaining.some((t) => t.isPrivate)) {
        void WorkKitNative.closePrivateSession({
          tabIds: [tabId],
          strictAllSiteData:
            protectionSettingsRef.current.privateSessionPolicy === 'strict-all-site-data',
        });
      }
    }
    if (closingTab?.isPrivate) {
      recordBrowserDiagLog('Privacy', 'Closed private tab & cleared tab navigation stack', 'info', true);
    }
  };

  const handleOpenDownloadModal = () => {
    if (!activeTab) return;
    if (activeTab.detectedMedia.length > 0) {
      setSelectedMediaId(activeTab.detectedMedia[0].id);
    }
    setDownloadModalOpen(true);
  };

  const handleConfirmSendDownload = () => {
    if (!activeTab) return;
    const chosenMedia =
      activeTab.detectedMedia.find((m) => m.id === selectedMediaId) ?? activeTab.detectedMedia[0];
    const preset = RESOLUTION_PRESETS.find((p) => p.id === selectedPresetId) ?? RESOLUTION_PRESETS[1];
    const targetUrl = chosenMedia?.url || activeTab.url;
    const rawTitle =
      chosenMedia?.title ||
      (activeTab.isYoutube ? youtubeSession.title : activeTab.title) ||
      'smart_browser_video';
    const safeBase = rawTitle.replace(/[^\w.-]+/g, '_').slice(0, 52) || 'browser_video';
    const ext =
      chosenMedia?.kind === 'webm' && preset.mode === 'mp4'
        ? 'webm'
        : preset.ext;

    onSendToDownloadManager({
      url: targetUrl,
      pageUrl: activeTab.url,
      title: rawTitle,
      filename: `${safeBase}_${preset.quality.replace(/\s+/g, '')}.${ext}`,
      qualityLabel: preset.label,
      formatMode: preset.mode,
      mimeType: preset.mode === 'mp3' ? 'audio/mpeg' : 'video/mp4',
    });
    setDownloadModalOpen(false);
    showToast(`Ditambahkan ke Download Manager (${preset.label})`);
  };

  const handleEnterSystemPip = async () => {
    if (nativeAvailable) {
      try {
        await WorkKitNative.setMediaPlaybackState({
          title: nativeMediaTitle || activeTab?.title || 'Smart Browser',
          artist: 'WorkBench Smart Browser',
          isPlaying: true,
          autoPip: true,
        });
        const res = await WorkKitNative.enterPictureInPicture();
        if (!res.supported) {
          showToast('Picture-in-Picture sistem tidak tersedia di perangkat ini');
        }
      } catch {
        showToast('Gagal mengaktifkan System Picture-in-Picture');
      }
      return;
    }

    setYoutubeSession((prev) => ({
      ...prev,
      active: true,
      mode: 'pip',
    }));
  };

  const directMediaKind = activeTab ? detectMediaKind(activeTab.url) : null;
  const isDirectVideo =
    directMediaKind === 'mp4' || directMediaKind === 'webm' || directMediaKind === 'audio';

  const totalBlocked =
    (activeTab?.blockedAds || 0) +
    (activeTab?.blockedPopups || 0) +
    (activeTab?.blockedRedirects || 0);

  const proxyIframeSrc =
    activeTab && canUseWebProxy
      ? `${apiBase}/api/browser/fetch?url=${encodeURIComponent(activeTab.url)}&adShield=${
          adShieldEnabled ? '1' : '0'
        }&desktopMode=${desktopMode ? '1' : '0'}&_r=${iframeRefreshKey}`
      : '';

  const showInlineYoutubeStage =
    !nativeAvailable &&
    Boolean(activeTab?.isYoutube && activeTab.youtubeVideoId) &&
    youtubeSession.mode === 'inline';

  const canBack = nativeAvailable
    ? Boolean(activeTab?.canGoBack) || nativeCanGoBack || Boolean(activeTab && activeTab.historyIndex > 0)
    : Boolean(activeTab && activeTab.historyIndex > 0);
  const canForward = nativeAvailable
    ? Boolean(activeTab?.canGoForward) ||
      nativeCanGoForward ||
      Boolean(activeTab && activeTab.historyIndex < activeTab.history.length - 1)
    : Boolean(activeTab && activeTab.historyIndex < activeTab.history.length - 1);

  const filteredHistoryEntries = useMemo(() => {
    const q = historySearch.trim().toLowerCase();
    if (!q) return historyEntries;
    return historyEntries.filter(
      (item) =>
        item.title.toLowerCase().includes(q) ||
        item.url.toLowerCase().includes(q) ||
        item.domain.toLowerCase().includes(q)
    );
  }, [historyEntries, historySearch]);

  const groupedHistory = useMemo(() => {
    const groups: Array<{ dateKey: string; heading: string; items: BrowserHistoryEntry[] }> = [];
    const map = new Map<string, { dateKey: string; heading: string; items: BrowserHistoryEntry[] }>();
    for (const entry of filteredHistoryEntries) {
      const key = getHistoryDateKey(entry.visitedAt);
      let group = map.get(key);
      if (!group) {
        group = {
          dateKey: key,
          heading: formatChromeDateHeading(entry.visitedAt),
          items: [],
        };
        map.set(key, group);
        groups.push(group);
      }
      group.items.push(entry);
    }
    return groups;
  }, [filteredHistoryEntries]);

  return (
    <div className="min-h-screen max-w-[460px] md:max-w-[920px] xl:max-w-[1160px] mx-auto flex flex-col bg-light-surface dark:bg-dark-surface sm:border-x sm:border-light-outline-variant/60 dark:sm:border-dark-outline-variant/60 transition-colors duration-200 relative">
      {!isInOsPip && (
        <header
          className={`sticky top-0 z-20 pt-safe backdrop-blur-md border-b shrink-0 relative transition-colors ${
            privacyMode
              ? 'bg-zinc-900 text-zinc-100 border-zinc-800'
              : 'bg-light-surface/95 dark:bg-dark-surface/95 border-light-outline-variant/80 dark:border-dark-outline-variant/80'
          }`}
        >
          <div className="h-[54px] px-2 sm:px-4 flex items-center gap-1">
            {/* Back to WorkBench */}
            <button
              type="button"
              onClick={onBack}
              aria-label="Kembali ke WorkBench"
              className={`inline-flex items-center justify-center w-10 h-10 rounded-full active:scale-95 transition-all duration-150 shrink-0 ${
                privacyMode
                  ? 'text-zinc-200 hover:bg-zinc-800'
                  : 'text-light-on-surface dark:text-dark-on-surface hover:bg-light-surface-container dark:hover:bg-dark-surface-container'
              }`}
            >
              <span className="material-symbols-outlined text-[20px]" aria-hidden="true">
                arrow_back
              </span>
            </button>

            {/* Chrome-Style Pill Omnibox */}
            <form
              onSubmit={(e) => {
                e.preventDefault();
                setQuickAccessOpen(false);
                navigateTo(addressInput, true);
                urlInputRef.current?.blur();
              }}
              className={`flex-1 min-w-0 h-10 pl-1.5 pr-1 rounded-full flex items-center gap-1 transition-colors ${
                privacyMode
                  ? 'bg-zinc-800/95 text-zinc-100 focus-within:ring-1 focus-within:ring-violet-400/70'
                  : 'bg-light-surface-container dark:bg-dark-surface-container text-light-on-surface dark:text-dark-on-surface focus-within:ring-1 focus-within:ring-light-primary/60 dark:focus-within:ring-dark-primary/60'
              }`}
            >
              {/* Left Site Info / Shield / Privacy Button */}
              <button
                type="button"
                id="shield-sheet-btn"
                onClick={() => {
                  setMenuOpen(false);
                  setShieldSheetOpen(true);
                }}
                aria-haspopup="dialog"
                aria-expanded={shieldSheetOpen}
                aria-label="Keamanan situs & perisai iklan"
                className={`inline-flex items-center justify-center gap-1 h-8 px-2 rounded-full transition-colors shrink-0 ${
                  privacyMode
                    ? 'text-violet-300 hover:bg-zinc-700'
                    : adShieldEnabled
                      ? 'text-light-success dark:text-dark-success hover:bg-light-surface-container-low dark:hover:bg-dark-surface-container-low'
                      : 'text-light-on-surface-variant dark:text-dark-on-surface-variant hover:bg-light-surface-container-low dark:hover:bg-dark-surface-container-low'
                }`}
              >
                <span className="material-symbols-outlined text-[16px]" aria-hidden="true">
                  {privacyMode
                    ? 'visibility_off'
                    : activeTab?.isYoutube
                      ? 'smart_display'
                      : adShieldEnabled
                        ? 'lock'
                        : 'shield_locked'}
                </span>
                {adShieldEnabled && totalBlocked > 0 && (
                  <span className="font-label text-[11px] font-semibold tabular-nums">
                    {totalBlocked}
                  </span>
                )}
              </button>

              <input
                ref={urlInputRef}
                type="text"
                aria-label="Telusuri atau ketik URL"
                placeholder="Telusuri atau ketik URL"
                value={addressInput}
                onFocus={() => setQuickAccessOpen(true)}
                onChange={(e) => setAddressInput(e.target.value)}
                className={`w-full min-w-0 bg-transparent border-0 p-0 font-body text-[14px] focus:ring-0 focus:outline-none ${
                  privacyMode
                    ? 'text-zinc-100 placeholder:text-zinc-400'
                    : 'text-light-on-surface dark:text-dark-on-surface placeholder:text-light-on-surface-variant/75 dark:placeholder:text-dark-on-surface-variant/75'
                }`}
              />

              <button
                type="button"
                onClick={handleRefresh}
                aria-label="Muat ulang halaman"
                className={`inline-flex items-center justify-center w-8 h-8 rounded-full transition-colors shrink-0 ${
                  privacyMode
                    ? 'text-zinc-300 hover:bg-zinc-700'
                    : 'text-light-on-surface-variant dark:text-dark-on-surface-variant hover:text-light-primary dark:hover:text-dark-primary hover:bg-light-surface-container-low/70 dark:hover:bg-dark-surface-container-low/70'
                }`}
              >
                <span className="material-symbols-outlined text-[18px]" aria-hidden="true">
                  refresh
                </span>
              </button>
            </form>

            {/* Chrome Square Tab Counter Button */}
            <button
              type="button"
              onClick={() => {
                setMenuOpen(false);
                setTabsOpen(true);
              }}
              aria-label={`Buka pengelola ${tabs.length} tab`}
              className={`inline-flex items-center justify-center w-10 h-10 rounded-full active:scale-95 transition-all duration-150 shrink-0 ${
                privacyMode
                  ? 'text-zinc-100 hover:bg-zinc-800'
                  : 'text-light-on-surface dark:text-dark-on-surface hover:bg-light-surface-container dark:hover:bg-dark-surface-container'
              }`}
            >
              <span
                className={`inline-flex items-center justify-center min-w-[21px] h-[21px] px-1 rounded-[6px] border-2 font-label text-[11px] font-bold leading-none tabular-nums ${
                  privacyMode
                    ? 'border-zinc-200 text-zinc-100'
                    : 'border-light-on-surface dark:border-dark-on-surface'
                }`}
              >
                {tabs.length}
              </span>
            </button>

            {/* Chrome 3-Dot Overflow Menu */}
            <div ref={menuContainerRef} className="relative shrink-0">
              <button
                type="button"
                id="browser-menu-btn"
                onClick={() => setMenuOpen((prev) => !prev)}
                aria-haspopup="menu"
                aria-expanded={menuOpen}
                aria-label="Opsi lainnya"
                className={`inline-flex items-center justify-center w-10 h-10 rounded-full active:scale-95 transition-all duration-150 ${
                  privacyMode
                    ? 'text-zinc-100 hover:bg-zinc-800'
                    : 'text-light-on-surface dark:text-dark-on-surface hover:bg-light-surface-container dark:hover:bg-dark-surface-container'
                }`}
              >
                <span className="material-symbols-outlined text-[21px]" aria-hidden="true">
                  more_vert
                </span>
              </button>

              {menuOpen && (
                <div
                  role="menu"
                  aria-label="Menu peramban"
                  className="absolute right-0 top-[calc(100%+4px)] z-30 w-72 rounded-2xl bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant/80 dark:border-dark-outline-variant/80 overflow-hidden shadow-xl flex flex-col"
                >
                  {/* Chrome Quick-Action Row */}
                  <div className="grid grid-cols-5 border-b border-light-outline-variant/70 dark:border-dark-outline-variant/70 bg-light-surface-container/60 dark:bg-dark-surface-container/60">
                    <button
                      type="button"
                      onClick={() => {
                        setMenuOpen(false);
                        handleGoForwardHistory();
                      }}
                      disabled={!canForward}
                      aria-label="Maju"
                      className="h-12 inline-flex items-center justify-center text-light-on-surface dark:text-dark-on-surface hover:bg-light-surface-container dark:hover:bg-dark-surface-container disabled:opacity-35 transition-colors"
                    >
                      <span className="material-symbols-outlined text-[20px]">arrow_forward</span>
                    </button>
                    <button
                      type="button"
                      onClick={() => {
                        setMenuOpen(false);
                        setQuickAccessOpen(true);
                      }}
                      aria-label="Pintasan"
                      className="h-12 inline-flex items-center justify-center text-light-on-surface dark:text-dark-on-surface hover:bg-light-surface-container dark:hover:bg-dark-surface-container transition-colors"
                    >
                      <span className="material-symbols-outlined text-[20px]">star_outline</span>
                    </button>
                    <button
                      type="button"
                      onClick={() => {
                        setMenuOpen(false);
                        if (activeTab && activeTab.detectedMedia.length > 0) {
                          handleOpenDownloadModal();
                        } else {
                          showToast('Video Sniffer aktif · Belum ada stream terdeteksi');
                        }
                      }}
                      aria-label="Unduh media terdeteksi"
                      className="h-12 inline-flex items-center justify-center text-light-on-surface dark:text-dark-on-surface hover:bg-light-surface-container dark:hover:bg-dark-surface-container transition-colors"
                    >
                      <span className="material-symbols-outlined text-[20px]">download</span>
                    </button>
                    <button
                      type="button"
                      onClick={() => {
                        setMenuOpen(false);
                        setShieldSheetOpen(true);
                      }}
                      aria-label="Info & Perisai Situs"
                      className="h-12 inline-flex items-center justify-center text-light-on-surface dark:text-dark-on-surface hover:bg-light-surface-container dark:hover:bg-dark-surface-container transition-colors"
                    >
                      <span className="material-symbols-outlined text-[20px]">info</span>
                    </button>
                    <button
                      type="button"
                      onClick={() => {
                        setMenuOpen(false);
                        handleRefresh();
                      }}
                      aria-label="Muat ulang"
                      className="h-12 inline-flex items-center justify-center text-light-on-surface dark:text-dark-on-surface hover:bg-light-surface-container dark:hover:bg-dark-surface-container transition-colors"
                    >
                      <span className="material-symbols-outlined text-[20px]">refresh</span>
                    </button>
                  </div>

                  {/* Chrome Clean Overflow Items */}
                  <div className="py-1.5 flex flex-col">
                    <button
                      type="button"
                      role="menuitem"
                      onClick={() => {
                        setMenuOpen(false);
                        handleNewTab('https://www.google.com', activeTab?.id);
                      }}
                      className="w-full min-h-[46px] px-4 flex items-center gap-3.5 text-left text-light-on-surface dark:text-dark-on-surface hover:bg-light-surface-container dark:hover:bg-dark-surface-container transition-colors"
                    >
                      <span className="material-symbols-outlined text-[20px] text-light-on-surface-variant dark:text-dark-on-surface-variant shrink-0" aria-hidden="true">
                        add_box
                      </span>
                      <span className="font-body text-[15px]">Tab baru</span>
                    </button>

                    <button
                      type="button"
                      role="menuitem"
                      onClick={() => {
                        setMenuOpen(false);
                        void handleTogglePrivacyMode();
                      }}
                      className="w-full min-h-[46px] px-4 flex items-center justify-between gap-2 text-left text-light-on-surface dark:text-dark-on-surface hover:bg-light-surface-container dark:hover:bg-dark-surface-container transition-colors"
                    >
                      <span className="flex items-center gap-3.5">
                        <span
                          className={`material-symbols-outlined text-[20px] shrink-0 ${
                            privacyMode
                              ? 'text-violet-600 dark:text-violet-400'
                              : 'text-light-on-surface-variant dark:text-dark-on-surface-variant'
                          }`}
                          aria-hidden="true"
                        >
                          visibility_off
                        </span>
                        <span className="font-body text-[15px]">Mode Privasi</span>
                      </span>
                      <span className={`font-label text-[12px] ${privacyMode ? 'text-violet-600 dark:text-violet-400' : 'text-light-on-surface-variant dark:text-dark-on-surface-variant'}`}>
                        {privacyMode ? 'Aktif' : 'Off'}
                      </span>
                    </button>

                    <button
                      type="button"
                      role="menuitem"
                      onClick={() => handleOpenHistorySheet('history')}
                      className="w-full min-h-[46px] px-4 flex items-center justify-between gap-2 text-left text-light-on-surface dark:text-dark-on-surface hover:bg-light-surface-container dark:hover:bg-dark-surface-container transition-colors"
                    >
                      <span className="flex items-center gap-3.5">
                        <span className="material-symbols-outlined text-[20px] text-light-on-surface-variant dark:text-dark-on-surface-variant shrink-0" aria-hidden="true">
                          history
                        </span>
                        <span className="font-body text-[15px]">Riwayat</span>
                      </span>
                      <span className="font-label text-[12px] text-light-on-surface-variant dark:text-dark-on-surface-variant tabular-nums">
                        {historyEntries.length}
                      </span>
                    </button>

                    <button
                      type="button"
                      role="menuitem"
                      onClick={() => handleOpenHistorySheet('cookies')}
                      className="w-full min-h-[46px] px-4 flex items-center gap-3.5 text-left text-light-on-surface dark:text-dark-on-surface hover:bg-light-surface-container dark:hover:bg-dark-surface-container transition-colors"
                    >
                      <span className="material-symbols-outlined text-[20px] text-light-on-surface-variant dark:text-dark-on-surface-variant shrink-0" aria-hidden="true">
                        delete_sweep
                      </span>
                      <span className="font-body text-[15px]">Hapus data penjelajahan</span>
                    </button>

                    <div className="my-1 border-t border-light-outline-variant/60 dark:border-dark-outline-variant/60" />

                    <button
                      type="button"
                      role="menuitem"
                      onClick={() => {
                        setMenuOpen(false);
                        handleToggleDesktopMode();
                      }}
                      className="w-full min-h-[46px] px-4 flex items-center justify-between gap-2 text-left text-light-on-surface dark:text-dark-on-surface hover:bg-light-surface-container dark:hover:bg-dark-surface-container transition-colors"
                    >
                      <span className="flex items-center gap-3.5">
                        <span className="material-symbols-outlined text-[20px] text-light-on-surface-variant dark:text-dark-on-surface-variant shrink-0" aria-hidden="true">
                          {desktopMode ? 'desktop_windows' : 'smartphone'}
                        </span>
                        <span className="font-body text-[15px]">Situs desktop</span>
                      </span>
                      <span
                        className={`material-symbols-outlined text-[20px] ${
                          desktopMode
                            ? 'text-light-primary dark:text-dark-primary'
                            : 'text-light-on-surface-variant/60 dark:text-dark-on-surface-variant/60'
                        }`}
                        aria-hidden="true"
                      >
                        {desktopMode ? 'check_box' : 'check_box_outline_blank'}
                      </span>
                    </button>

                    <button
                      type="button"
                      role="menuitem"
                      onClick={() => {
                        setMenuOpen(false);
                        setShieldSheetOpen(true);
                      }}
                      className="w-full min-h-[46px] px-4 flex items-center justify-between gap-2 text-left text-light-on-surface dark:text-dark-on-surface hover:bg-light-surface-container dark:hover:bg-dark-surface-container transition-colors"
                    >
                      <span className="flex items-center gap-3.5">
                        <span
                          className={`material-symbols-outlined text-[20px] shrink-0 ${
                            adShieldEnabled
                              ? 'text-light-success dark:text-dark-success'
                              : 'text-light-on-surface-variant dark:text-dark-on-surface-variant'
                          }`}
                          aria-hidden="true"
                        >
                          verified_user
                        </span>
                        <span className="font-body text-[15px]">Perlindungan Perisai</span>
                      </span>
                      <span className="font-label text-[12px] text-light-on-surface-variant dark:text-dark-on-surface-variant tabular-nums">
                        {adShieldEnabled ? `${totalBlocked} diblokir` : 'Off'}
                      </span>
                    </button>

                    <button
                      type="button"
                      role="menuitem"
                      onClick={() => {
                        setMenuOpen(false);
                        setDiagnosticsTab('settings');
                        setDiagnosticsSheetOpen(true);
                        void refreshDiagnosticsReport();
                      }}
                      className="w-full min-h-[46px] px-4 flex items-center justify-between gap-2 text-left text-light-on-surface dark:text-dark-on-surface hover:bg-light-surface-container dark:hover:bg-dark-surface-container transition-colors"
                    >
                      <span className="flex items-center gap-3.5">
                        <span className="material-symbols-outlined text-[20px] text-light-on-surface-variant dark:text-dark-on-surface-variant shrink-0" aria-hidden="true">
                          tune
                        </span>
                        <span className="font-body text-[15px]">Diagnostik &amp; Pengaturan</span>
                      </span>
                      <span className="font-label text-[12px] text-light-primary dark:text-dark-primary">
                        WebView
                      </span>
                    </button>

                    {((nativeAvailable && (nativeMediaPlaying || activeTab?.isYoutube)) ||
                      activeTab?.isYoutube) && (
                      <button
                        type="button"
                        role="menuitem"
                        onClick={() => {
                          setMenuOpen(false);
                          void handleEnterSystemPip();
                        }}
                        className="w-full min-h-[46px] px-4 flex items-center gap-3.5 text-left text-light-on-surface dark:text-dark-on-surface hover:bg-light-surface-container dark:hover:bg-dark-surface-container transition-colors"
                      >
                        <span className="material-symbols-outlined text-[20px] text-light-on-surface-variant dark:text-dark-on-surface-variant shrink-0" aria-hidden="true">
                          picture_in_picture_alt
                        </span>
                        <span className="font-body text-[15px]">Picture-in-Picture</span>
                      </button>
                    )}

                    {onToggleTheme && (
                      <button
                        type="button"
                        role="menuitem"
                        onClick={() => {
                          onToggleTheme();
                          setMenuOpen(false);
                        }}
                        className="w-full min-h-[46px] px-4 flex items-center gap-3.5 text-left text-light-on-surface dark:text-dark-on-surface hover:bg-light-surface-container dark:hover:bg-dark-surface-container transition-colors"
                      >
                        <span className="material-symbols-outlined text-[20px] text-light-on-surface-variant dark:text-dark-on-surface-variant shrink-0" aria-hidden="true">
                          {isDark ? 'light_mode' : 'dark_mode'}
                        </span>
                        <span className="font-body text-[15px]">
                          {isDark ? 'Tema Terang' : 'Tema Gelap'}
                        </span>
                      </button>
                    )}
                  </div>
                </div>
              )}
            </div>
          </div>

          {/* Chrome-Style Linear Progress Bar Anchored to Header Bottom */}
          {progressVisible && (
            <div
              role="progressbar"
              aria-label="Progres memuat halaman"
              aria-valuemin={0}
              aria-valuemax={100}
              aria-valuenow={loadProgress}
              className="absolute bottom-0 left-0 right-0 h-[3px] bg-light-surface-container-high/70 dark:bg-dark-surface-container-high/70 overflow-hidden pointer-events-none"
            >
              <div
                className={`h-full transition-[width] duration-200 ease-out relative overflow-hidden ${
                  privacyMode
                    ? 'bg-violet-500 dark:bg-violet-400'
                    : 'bg-light-primary dark:bg-dark-primary'
                }`}
                style={{ width: `${Math.max(8, loadProgress)}%` }}
              >
                <span className="absolute inset-0 bg-gradient-to-r from-transparent via-white/35 to-transparent animate-pulse" />
              </div>
            </div>
          )}
        </header>
      )}

      {/* Maximized Browser Viewport */}
      <main className="flex-1 flex flex-col relative min-h-[380px] bg-light-surface-container-lowest dark:bg-dark-surface-container-lowest">
        {/* Privacy Mode Active Indicator Strip */}
        {!isInOsPip && privacyMode && (
          <div className="px-4 py-1.5 bg-zinc-900 border-b border-zinc-800 text-zinc-200 flex items-center justify-between gap-2 shrink-0">
            <div className="flex items-center gap-2 min-w-0">
              <span className="material-symbols-outlined text-[15px] text-violet-300 shrink-0" aria-hidden="true">
                visibility_off
              </span>
              <span className="font-body text-[12px] truncate">
                Mode Privasi aktif · Riwayat permanen mati, navigasi Back/Forward tetap aktif
              </span>
            </div>
            <button
              type="button"
              onClick={() => void handleTogglePrivacyMode()}
              className="px-2.5 py-1 rounded-full text-violet-300 hover:bg-zinc-800 font-label text-[11px] whitespace-nowrap shrink-0 transition-colors"
            >
              Matikan
            </button>
          </div>
        )}

        {/* Chrome-Style Quick Access Speed Dial (Shown on Omnibox focus or menu action) */}
        {!isInOsPip && quickAccessOpen && (
          <div className="px-4 py-3.5 bg-light-surface-container-low dark:bg-dark-surface-container-low border-b border-light-outline-variant/80 dark:border-dark-outline-variant/80 flex flex-col gap-3 shrink-0">
            <div className="flex items-center justify-between gap-2">
              <span className="font-title text-[13px] font-medium text-light-on-surface-variant dark:text-dark-on-surface-variant">
                Pintasan &amp; Akses Cepat
              </span>
              <button
                type="button"
                onClick={() => setQuickAccessOpen(false)}
                className="font-label text-label-sm text-light-primary dark:text-dark-primary px-2.5 py-1 rounded-full hover:bg-light-surface-container dark:hover:bg-dark-surface-container transition-colors"
              >
                Tutup
              </button>
            </div>
            <div
              className="grid grid-cols-3 gap-2"
              role="list"
              aria-label="Pintasan cepat"
            >
              {BOOKMARKS.map((bm) => {
                const isActiveSite = Boolean(
                  activeTab?.url && activeTab.url.startsWith(bm.url)
                );
                return (
                  <button
                    key={bm.label}
                    type="button"
                    onClick={() => {
                      setQuickAccessOpen(false);
                      navigateTo(bm.url, true);
                    }}
                    className="flex flex-col items-center gap-1.5 py-1.5 px-1 rounded-xl hover:bg-light-surface-container dark:hover:bg-dark-surface-container transition-colors"
                  >
                    <span
                      className={`w-11 h-11 rounded-full inline-flex items-center justify-center transition-colors ${
                        isActiveSite
                          ? 'bg-light-primary dark:bg-dark-primary text-light-on-primary dark:text-dark-on-primary'
                          : 'bg-light-surface-container dark:bg-dark-surface-container text-light-primary dark:text-dark-primary'
                      }`}
                    >
                      <span className="material-symbols-outlined text-[20px]" aria-hidden="true">
                        {bm.icon}
                      </span>
                    </span>
                    <span className="font-body text-[11px] text-light-on-surface dark:text-dark-on-surface text-center leading-tight line-clamp-1 w-full">
                      {bm.label}
                    </span>
                  </button>
                );
              })}
            </div>
          </div>
        )}

        {nativeAvailable ? (
          <div
            ref={viewportRef}
            className="flex-1 w-full min-h-[380px] bg-white dark:bg-dark-surface-container-lowest flex items-center justify-center relative"
          >
            {!tabsOpen &&
              !downloadModalOpen &&
              !shieldSheetOpen &&
              !historySheetOpen &&
              !diagnosticsSheetOpen &&
              !externalModalOpen &&
              !menuOpen && (
                <div className="text-center px-6 py-8 text-light-on-surface-variant dark:text-dark-on-surface-variant select-none">
                  <span className="material-symbols-outlined text-[28px] text-light-primary dark:text-dark-primary">
                    language
                  </span>
                  <p className="font-body text-body-sm mt-2">
                    Memuat halaman browser native...
                  </p>
                </div>
              )}
          </div>
        ) : activeTab?.isYoutube && activeTab.youtubeVideoId ? (
          <div className="flex-1 p-page-margin flex flex-col gap-gutter-md">
            {/* YouTube Ad-Free Stage (Web Browser Mode) */}
            <div className="bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant dark:border-dark-outline-variant rounded-md overflow-hidden">
              <div className="px-gutter-md py-gutter-sm bg-light-primary-container/50 dark:bg-dark-secondary-container/60 border-b border-light-outline-variant dark:border-dark-outline-variant flex items-center justify-between gap-gutter-sm flex-wrap">
                <div className="flex items-center gap-1.5 min-w-0">
                  <span className="material-symbols-outlined text-[18px] text-light-primary dark:text-dark-primary shrink-0">
                    verified_user
                  </span>
                  <span className="font-label text-label-sm text-light-on-surface dark:text-dark-on-surface truncate">
                    Mode YouTube Ad-Free · Background Play Aktif
                  </span>
                </div>
                <button
                  type="button"
                  onClick={() => void handleEnterSystemPip()}
                  className="inline-flex items-center gap-1 px-gutter-sm py-1 rounded bg-light-surface-container-low dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant font-label text-[11px] text-light-primary dark:text-dark-primary hover:border-light-primary whitespace-nowrap"
                >
                  <span className="material-symbols-outlined text-[15px]">picture_in_picture_alt</span>
                  <span>Minimize (PiP)</span>
                </button>
              </div>

              {showInlineYoutubeStage ? (
                <div className="relative w-full aspect-video bg-black">
                  <iframe
                    ref={inlineYtIframeRef}
                    src={`https://www.youtube-nocookie.com/embed/${encodeURIComponent(
                      activeTab.youtubeVideoId
                    )}?autoplay=1&rel=0&modestbranding=1&playsinline=1&enablejsapi=1`}
                    title={youtubeSession.title || 'YouTube Ad-Free'}
                    allow="accelerometer; autoplay; clipboard-write; encrypted-media; gyroscope; picture-in-picture"
                    allowFullScreen
                    className="w-full h-full border-0"
                  />
                </div>
              ) : (
                <div className="p-gutter-lg flex flex-col items-center justify-center text-center gap-gutter-sm bg-light-surface-container dark:bg-dark-surface-container">
                  <span className="material-symbols-outlined text-[30px] text-light-primary dark:text-dark-primary">
                    picture_in_picture_alt
                  </span>
                  <p className="font-title text-title-md text-light-on-surface dark:text-dark-on-surface">
                    Video diputar di Floating Mini-Player (PiP)
                  </p>
                  <button
                    type="button"
                    onClick={() =>
                      setYoutubeSession((prev) => ({
                        ...prev,
                        mode: 'inline',
                      }))
                    }
                    className="px-gutter-md py-2 rounded bg-light-primary dark:bg-dark-primary text-light-on-primary dark:text-dark-on-primary font-label text-label-sm"
                  >
                    Kembalikan ke Layar Browser
                  </button>
                </div>
              )}

              <div className="p-gutter-md flex items-center justify-between gap-gutter-sm flex-wrap">
                <div className="min-w-0 flex-1">
                  <h2 className="font-title text-title-md text-light-on-surface dark:text-dark-on-surface truncate">
                    {youtubeSession.title || activeTab.title}
                  </h2>
                  <p className="font-body text-body-sm text-light-on-surface-variant dark:text-dark-on-surface-variant truncate">
                    {youtubeSession.channel || 'YouTube'} · Bebas iklan overlay &amp; skip otomatis
                  </p>
                </div>
                <button
                  type="button"
                  onClick={() =>
                    setYoutubeSession((prev) => ({ ...prev, isPlaying: !prev.isPlaying }))
                  }
                  className="inline-flex items-center gap-1 px-gutter-md py-2 rounded bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant font-label text-label-sm"
                >
                  <span className="material-symbols-outlined text-[16px]">
                    {youtubeSession.isPlaying ? 'pause' : 'play_arrow'}
                  </span>
                  <span>{youtubeSession.isPlaying ? 'Pause' : 'Play'}</span>
                </button>
              </div>
            </div>

            {youtubeSession.playlist.length > 0 && (
              <section className="flex flex-col gap-gutter-sm">
                <h3 className="font-label text-label-sm uppercase text-light-on-surface-variant dark:text-dark-on-surface-variant">
                  Antrean Berikutnya (Next)
                </h3>
                <div className="grid grid-cols-1 md:grid-cols-2 gap-gutter-sm">
                  {youtubeSession.playlist.map((entry) => (
                    <button
                      key={entry.videoId}
                      type="button"
                      onClick={() => navigateTo(entry.url, true)}
                      className="flex items-center gap-gutter-sm p-gutter-sm rounded-md bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant dark:border-dark-outline-variant hover:border-light-primary text-left"
                    >
                      <img
                        src={entry.thumbnailUrl}
                        alt={entry.title}
                        referrerPolicy="no-referrer"
                        className="w-20 h-12 rounded object-cover shrink-0 bg-zinc-800"
                      />
                      <div className="min-w-0 flex-1">
                        <p className="font-body text-body-sm font-medium text-light-on-surface dark:text-dark-on-surface line-clamp-2">
                          {entry.title}
                        </p>
                        <p className="font-mono text-[11px] text-light-on-surface-variant dark:text-dark-on-surface-variant truncate">
                          {entry.channel}
                        </p>
                      </div>
                    </button>
                  ))}
                </div>
              </section>
            )}
          </div>
        ) : isDirectVideo && activeTab && canUseWebProxy ? (
          <div className="flex-1 p-page-margin flex flex-col gap-gutter-md">
            <div className="bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant dark:border-dark-outline-variant rounded-md overflow-hidden">
              <div className="px-gutter-md py-gutter-sm border-b border-light-outline-variant dark:border-dark-outline-variant flex items-center justify-between">
                <span className="font-label text-label-sm text-light-primary dark:text-dark-primary">
                  Direct Stream Detected ({directMediaKind?.toUpperCase()})
                </span>
                <span className="font-mono text-[11px] text-light-on-surface-variant dark:text-dark-on-surface-variant truncate max-w-[200px]">
                  {activeTab.url.split('/').pop()}
                </span>
              </div>
              <video
                key={activeTab.url}
                src={`${apiBase}/api/browser/asset?url=${encodeURIComponent(activeTab.url)}&adShield=0`}
                controls
                playsInline
                onLoadedData={() => {
                  recordVisitedHistory(activeTab.url, activeTab.title);
                  finishProgressBar();
                }}
                className="w-full aspect-video bg-black"
              />
            </div>
          </div>
        ) : canUseWebProxy ? (
          <div className="flex-1 flex flex-col relative bg-white dark:bg-dark-surface-container-lowest">
            <iframe
              key={`${activeTab?.id}_${iframeRefreshKey}_${adShieldEnabled ? '1' : '0'}`}
              src={proxyIframeSrc}
              title={activeTab?.title || 'Smart Browser Content'}
              allow="accelerometer; autoplay; clipboard-write; encrypted-media; gyroscope; picture-in-picture; fullscreen"
              allowFullScreen
              sandbox="allow-scripts allow-forms allow-same-origin"
              onLoad={() => {
                if (activeTab?.url) {
                  recordVisitedHistory(activeTab.url, activeTab.title);
                }
                finishProgressBar();
              }}
              className="flex-1 w-full min-h-[480px] border-0 bg-white"
            />
          </div>
        ) : (
          <div className="flex-1 p-page-margin flex items-center justify-center text-center">
            <div className="max-w-sm rounded-md p-gutter-lg bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant dark:border-dark-outline-variant flex flex-col gap-gutter-sm">
              <span className="material-symbols-outlined text-[32px] text-light-primary dark:text-dark-primary">
                public_off
              </span>
              <h2 className="font-title text-title-md text-light-on-surface dark:text-dark-on-surface">
                Bridge Native Tidak Tersedia
              </h2>
              <p className="font-body text-body-sm text-light-on-surface-variant dark:text-dark-on-surface-variant">
                Aktifkan backend URL di Pengaturan atau jalankan di APK Android untuk menjelajah secara langsung.
              </p>
            </div>
          </div>
        )}

      </main>

      {/* Slim Bottom Browser Bar (Back, Forward, Video Sniffer, History, Home) */}
      {!isInOsPip && (
        <nav
          aria-label="Kontrol peramban"
          className={`sticky bottom-0 z-20 pb-safe backdrop-blur-md border-t px-3 py-1 transition-colors ${
            privacyMode
              ? 'bg-zinc-900/95 border-zinc-800 text-zinc-100'
              : 'bg-light-surface/95 dark:bg-dark-surface/95 border-light-outline-variant/80 dark:border-dark-outline-variant/80'
          }`}
        >
          <div className="grid grid-cols-5 gap-1 items-center">
            <button
              type="button"
              onClick={handleGoBackHistory}
              disabled={!canBack}
              aria-label="Halaman sebelumnya"
              className="min-h-[44px] inline-flex items-center justify-center rounded-full text-light-on-surface dark:text-dark-on-surface hover:bg-light-surface-container dark:hover:bg-dark-surface-container disabled:opacity-35 disabled:cursor-not-allowed transition-colors"
            >
              <span className="material-symbols-outlined text-[20px]" aria-hidden="true">
                arrow_back
              </span>
            </button>

            <button
              type="button"
              onClick={handleGoForwardHistory}
              disabled={!canForward}
              aria-label="Halaman berikutnya"
              className="min-h-[44px] inline-flex items-center justify-center rounded-full text-light-on-surface dark:text-dark-on-surface hover:bg-light-surface-container dark:hover:bg-dark-surface-container disabled:opacity-35 disabled:cursor-not-allowed transition-colors"
            >
              <span className="material-symbols-outlined text-[20px]" aria-hidden="true">
                arrow_forward
              </span>
            </button>

            <button
              type="button"
              onClick={() => {
                if (activeTab && activeTab.detectedMedia.length > 0) {
                  handleOpenDownloadModal();
                } else {
                  showToast('Video Sniffer aktif · Belum ada stream terdeteksi di halaman ini');
                }
              }}
              aria-label={
                activeTab && activeTab.detectedMedia.length > 0
                  ? `Video Sniffer (${activeTab.detectedMedia.length} media terdeteksi)`
                  : 'Video Sniffer'
              }
              className="min-h-[44px] inline-flex items-center justify-center rounded-full text-light-primary dark:text-dark-primary hover:bg-light-surface-container dark:hover:bg-dark-surface-container transition-colors relative"
            >
              <span className="material-symbols-outlined text-[20px]" aria-hidden="true">
                video_library
              </span>
              {activeTab && activeTab.detectedMedia.length > 0 && (
                <span className="absolute top-1.5 right-3 min-w-[16px] h-4 px-1 rounded-full bg-light-primary dark:bg-dark-primary text-light-on-primary dark:text-dark-on-primary font-label text-[10px] leading-4 tabular-nums">
                  {activeTab.detectedMedia.length}
                </span>
              )}
            </button>

            <button
              type="button"
              onClick={() => handleOpenHistorySheet('history')}
              aria-label="Buka riwayat penjelajahan"
              className="min-h-[44px] inline-flex items-center justify-center rounded-full text-light-on-surface dark:text-dark-on-surface hover:bg-light-surface-container dark:hover:bg-dark-surface-container transition-colors"
            >
              <span className="material-symbols-outlined text-[20px]" aria-hidden="true">
                history
              </span>
            </button>

            <button
              type="button"
              onClick={onBack}
              aria-label="Beranda WorkBench"
              className="min-h-[44px] inline-flex items-center justify-center rounded-full text-light-on-surface dark:text-dark-on-surface hover:bg-light-surface-container dark:hover:bg-dark-surface-container transition-colors"
            >
              <span className="material-symbols-outlined text-[20px]" aria-hidden="true">
                home
              </span>
            </button>
          </div>
        </nav>
      )}

      {/* Lightweight Blocked Intent / Action Toast */}
      {toastMsg && !isInOsPip && (
        <div
          role="status"
          aria-live="polite"
          className="fixed bottom-[calc(4.25rem+env(safe-area-inset-bottom,0px))] left-1/2 -translate-x-1/2 z-50 px-4 py-2 rounded-full bg-zinc-900 dark:bg-zinc-100 text-white dark:text-zinc-900 font-body text-body-sm shadow-xl flex items-center gap-2 whitespace-nowrap max-w-[92vw]"
        >
          <span className="material-symbols-outlined text-[16px] text-amber-400 dark:text-amber-600 shrink-0">
            shield
          </span>
          <span className="truncate">{toastMsg}</span>
          {toastActionUrl && (
            <button
              type="button"
              onClick={() => {
                const target = toastActionUrl;
                setToastMsg(null);
                setToastActionUrl(null);
                handleNewTab(target, activeTab?.id, true);
              }}
              className="px-2 py-0.5 rounded-full bg-light-primary text-light-on-primary font-label text-[11px] shrink-0"
            >
              Buka
            </button>
          )}
        </div>
      )}

      {/* Bottom Sheet: Detail Statistik Perisai */}
      {shieldSheetOpen && (
        <div
          role="dialog"
          aria-modal="true"
          aria-labelledby="shield-sheet-title"
          onClick={(e) => {
            if (e.target === e.currentTarget) setShieldSheetOpen(false);
          }}
          className="fixed inset-0 z-50 flex items-end sm:items-center justify-center bg-black/60 p-0 sm:p-4 backdrop-blur-xs"
        >
          <div className="w-full max-w-[440px] bg-light-surface-container-low dark:bg-dark-surface-container-low border-t sm:border border-light-outline-variant dark:border-dark-outline-variant rounded-t-2xl sm:rounded-xl p-4 pb-[calc(1rem+env(safe-area-inset-bottom,0px))] flex flex-col gap-4">
            <div className="w-10 h-1 rounded-full bg-light-outline-variant dark:bg-dark-outline-variant mx-auto sm:hidden" aria-hidden="true" />

            <div className="flex items-center justify-between gap-gutter-sm">
              <div className="flex items-center gap-gutter-sm">
                <span
                  className={`material-symbols-outlined text-[22px] ${
                    adShieldEnabled
                      ? 'text-light-success dark:text-dark-success'
                      : 'text-light-on-surface-variant dark:text-dark-on-surface-variant'
                  }`}
                  aria-hidden="true"
                >
                  {adShieldEnabled ? 'verified_user' : 'shield'}
                </span>
                <h2
                  id="shield-sheet-title"
                  className="font-headline text-headline-md text-light-on-surface dark:text-dark-on-surface"
                >
                  Perlindungan Perisai
                </h2>
              </div>
              <button
                type="button"
                onClick={() => setShieldSheetOpen(false)}
                aria-label="Tutup ringkasan perisai"
                className="inline-flex items-center justify-center w-11 h-11 rounded-md bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant text-light-on-surface-variant dark:text-dark-on-surface-variant"
              >
                <span className="material-symbols-outlined text-[20px]" aria-hidden="true">
                  close
                </span>
              </button>
            </div>

            <div className="grid grid-cols-2 gap-gutter-sm">
              <div className="p-gutter-md rounded-md bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant flex flex-col gap-1">
                <span className="font-body text-body-sm text-light-on-surface-variant dark:text-dark-on-surface-variant">
                  Iklan Diblokir
                </span>
                <span className="font-headline text-headline-md text-light-on-surface dark:text-dark-on-surface tabular-nums">
                  {activeTab?.blockedAds || 0}
                </span>
              </div>
              <div className="p-gutter-md rounded-md bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant flex flex-col gap-1">
                <span className="font-body text-body-sm text-light-on-surface-variant dark:text-dark-on-surface-variant">
                  Pop-up Dicegah
                </span>
                <span className="font-headline text-headline-md text-light-on-surface dark:text-dark-on-surface tabular-nums">
                  {activeTab?.blockedPopups || 0}
                </span>
              </div>
              <div className="p-gutter-md rounded-md bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant flex flex-col gap-1">
                <span className="font-body text-body-sm text-light-on-surface-variant dark:text-dark-on-surface-variant">
                  Pelacak Intent
                </span>
                <span className="font-headline text-headline-md text-light-on-surface dark:text-dark-on-surface tabular-nums">
                  {activeTab?.blockedRedirects || 0}
                </span>
              </div>
              <div className="p-gutter-md rounded-md bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant flex flex-col gap-1">
                <span className="font-body text-body-sm text-light-on-surface-variant dark:text-dark-on-surface-variant">
                  Media Terdeteksi
                </span>
                <span className="font-headline text-headline-md text-light-on-surface dark:text-dark-on-surface tabular-nums">
                  {activeTab?.detectedMedia.length || 0}
                </span>
              </div>
            </div>

            {nativeAvailable && nativeMediaPlaying && (
              <div className="px-gutter-md py-gutter-sm rounded-md bg-light-secondary-container dark:bg-dark-secondary-container text-light-on-secondary-container dark:text-dark-on-secondary-container font-mono text-mono-sm flex items-center gap-2">
                <span className="material-symbols-outlined text-[18px] shrink-0">music_note</span>
                <span className="truncate">OS Background &amp; Dynamic Island aktif</span>
              </div>
            )}

            <div className="flex flex-col gap-gutter-xs">
              <button
                type="button"
                onClick={() => {
                  const next = !adShieldEnabled;
                  setAdShieldEnabled(next);
                  if (nativeAvailable) {
                    void WorkKitNative.setEmbeddedBrowserAdShield({ adShield: next });
                  }
                  showToast(next ? 'AdShield diaktifkan' : 'AdShield dimatikan');
                }}
                aria-pressed={adShieldEnabled}
                className={`w-full min-h-[48px] rounded-md font-label text-label-lg transition-colors ${
                  adShieldEnabled
                    ? 'bg-light-primary dark:bg-dark-primary text-light-on-primary dark:text-dark-on-primary'
                    : 'bg-light-success-container dark:bg-dark-success-container text-light-on-success-container dark:text-dark-on-success-container'
                }`}
              >
                {adShieldEnabled ? 'Nonaktifkan Perisai Sementara' : 'Aktifkan Perisai Kembali'}
              </button>

              <button
                type="button"
                onClick={() => {
                  setShieldSheetOpen(false);
                  setDiagnosticsTab('report');
                  setDiagnosticsSheetOpen(true);
                  void refreshDiagnosticsReport();
                }}
                className="w-full min-h-[44px] rounded-md bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant text-light-on-surface dark:text-dark-on-surface font-label text-label-sm inline-flex items-center justify-center gap-1.5"
              >
                <span className="material-symbols-outlined text-[16px]">troubleshoot</span>
                <span>Diagnostik Kompatibilitas &amp; Cloudflare</span>
              </button>

              <button
                type="button"
                onClick={() => {
                  setShieldSheetOpen(false);
                  navigateTo('shopee://product/redirect-test', false);
                }}
                className="w-full min-h-[44px] rounded-md bg-light-warning-container/70 dark:bg-dark-warning-container/40 border border-light-warning/30 text-light-on-warning-container dark:text-dark-on-warning-container font-label text-label-sm inline-flex items-center justify-center gap-1.5"
              >
                <span className="material-symbols-outlined text-[16px]">phonelink_lock</span>
                <span>Uji Blokir Redirect Eksternal</span>
              </button>
            </div>
          </div>
        </div>
      )}

      {/* Chrome-Style Fullscreen Tab Grid Switcher */}
      {tabsOpen && (
        <div
          role="dialog"
          aria-modal="true"
          aria-label="Pengelola Tab"
          className="fixed inset-0 z-50 bg-light-surface dark:bg-dark-surface flex flex-col pt-safe pb-safe"
        >
          <div className="w-full max-w-[820px] mx-auto flex-1 min-h-0 flex flex-col">
            {/* Chrome Tab Switcher Header */}
            <div className="h-14 px-3 sm:px-5 flex items-center justify-between gap-2 border-b border-light-outline-variant/70 dark:border-dark-outline-variant/70 shrink-0">
              <div className="flex items-center gap-2">
                <button
                  type="button"
                  onClick={() => handleNewTab('https://www.google.com')}
                  className="inline-flex items-center gap-1.5 min-h-[40px] px-3.5 rounded-full bg-light-surface-container dark:bg-dark-surface-container hover:bg-light-surface-container-high dark:hover:bg-dark-surface-container-high text-light-on-surface dark:text-dark-on-surface font-label text-label-md transition-colors"
                >
                  <span className="material-symbols-outlined text-[18px]" aria-hidden="true">
                    add
                  </span>
                  <span>Tab baru</span>
                </button>
                <button
                  type="button"
                  onClick={() => void handleTogglePrivacyMode()}
                  aria-pressed={privacyMode}
                  className={`inline-flex items-center gap-1.5 min-h-[40px] px-3 rounded-full font-label text-label-sm transition-colors ${
                    privacyMode
                      ? 'bg-violet-600/15 dark:bg-violet-400/20 text-violet-700 dark:text-violet-300'
                      : 'text-light-on-surface-variant dark:text-dark-on-surface-variant hover:bg-light-surface-container dark:hover:bg-dark-surface-container'
                  }`}
                >
                  <span className="material-symbols-outlined text-[17px]" aria-hidden="true">
                    visibility_off
                  </span>
                  <span>Privasi</span>
                </button>
              </div>
              <div className="flex items-center gap-1">
                <span className="font-body text-[13px] text-light-on-surface-variant dark:text-dark-on-surface-variant px-2 tabular-nums">
                  {tabs.length} tab
                </span>
                <button
                  type="button"
                  onClick={() => setTabsOpen(false)}
                  aria-label="Tutup pengelola tab"
                  className="w-11 h-11 rounded-full inline-flex items-center justify-center text-light-on-surface dark:text-dark-on-surface hover:bg-light-surface-container dark:hover:bg-dark-surface-container transition-colors"
                >
                  <span className="material-symbols-outlined text-[22px]" aria-hidden="true">
                    close
                  </span>
                </button>
              </div>
            </div>

            {/* Chrome 2-Column Tab Card Grid */}
            <div className="flex-1 min-h-0 overflow-y-auto p-4 grid grid-cols-2 sm:grid-cols-3 gap-3 content-start">
              {tabs.map((t) => {
                const isCurrent = t.id === activeTab?.id;
                const tabDomain = extractDomainLabel(t.url);
                return (
                  <div
                    key={t.id}
                    className={`rounded-2xl overflow-hidden flex flex-col bg-light-surface-container-low dark:bg-dark-surface-container-low transition-all ${
                      isCurrent
                        ? 'ring-2 ring-light-primary dark:ring-dark-primary shadow-md'
                        : 'border border-light-outline-variant/80 dark:border-dark-outline-variant/80'
                    }`}
                  >
                    <div className="h-11 pl-3 pr-1 flex items-center justify-between gap-1.5 bg-light-surface-container dark:bg-dark-surface-container">
                      <button
                        type="button"
                        onClick={() => handleSwitchTab(t)}
                        className="flex-1 min-w-0 flex items-center gap-2 text-left py-1"
                      >
                        <DomainAvatar domain={tabDomain} size="sm" />
                        <span className="font-title text-[13px] font-medium text-light-on-surface dark:text-dark-on-surface truncate">
                          {t.title || tabDomain}
                        </span>
                      </button>
                      {tabs.length > 1 && (
                        <button
                          type="button"
                          onClick={() => handleCloseTab(t.id)}
                          aria-label={`Tutup tab ${t.title || tabDomain}`}
                          className="w-9 h-9 rounded-full inline-flex items-center justify-center text-light-on-surface-variant dark:text-dark-on-surface-variant hover:text-light-error dark:hover:text-dark-error shrink-0"
                        >
                          <span className="material-symbols-outlined text-[18px]" aria-hidden="true">
                            close
                          </span>
                        </button>
                      )}
                    </div>

                    <button
                      type="button"
                      onClick={() => handleSwitchTab(t)}
                      className="flex-1 min-h-[112px] p-3 text-left flex flex-col justify-between gap-2 hover:bg-light-surface-container/40 dark:hover:bg-dark-surface-container/40 transition-colors"
                    >
                      <div className="flex flex-col gap-1">
                        <span className="font-body text-[12px] font-medium text-light-on-surface dark:text-dark-on-surface truncate">
                          {tabDomain}
                        </span>
                        <span className="font-body text-[11px] text-light-on-surface-variant dark:text-dark-on-surface-variant line-clamp-2 break-all">
                          {t.url}
                        </span>
                      </div>
                      <div className="flex items-center gap-1.5 text-[11px] text-light-on-surface-variant dark:text-dark-on-surface-variant">
                        {isCurrent && (
                          <span className="font-medium text-light-primary dark:text-dark-primary">
                            Aktif
                          </span>
                        )}
                        {isCurrent && t.detectedMedia.length > 0 && <span aria-hidden="true">·</span>}
                        {t.detectedMedia.length > 0 && (
                          <span className="tabular-nums">{t.detectedMedia.length} media</span>
                        )}
                      </div>
                    </button>
                  </div>
                );
              })}
            </div>
          </div>
        </div>
      )}

      {/* Full-Screen Google Chrome–Style History & Browsing Data View */}
      {historySheetOpen && (
        <div
          role="dialog"
          aria-modal="true"
          aria-labelledby="history-sheet-title"
          className="fixed inset-0 z-50 bg-light-surface dark:bg-dark-surface flex flex-col pt-safe pb-safe"
        >
          <div className="w-full max-w-[720px] mx-auto flex-1 min-h-0 flex flex-col">
            {historyTab === 'history' ? (
              <>
                {/* Chrome History Top Bar */}
                <div className="h-14 px-2 sm:px-4 flex items-center justify-between gap-2 shrink-0">
                  {historySearchOpen ? (
                    <div className="flex-1 flex items-center gap-1">
                      <button
                        type="button"
                        onClick={() => {
                          setHistorySearchOpen(false);
                          setHistorySearch('');
                        }}
                        aria-label="Kembali dari pencarian riwayat"
                        className="w-11 h-11 rounded-full inline-flex items-center justify-center text-light-on-surface dark:text-dark-on-surface hover:bg-light-surface-container dark:hover:bg-dark-surface-container shrink-0"
                      >
                        <span className="material-symbols-outlined text-[22px]" aria-hidden="true">
                          arrow_back
                        </span>
                      </button>
                      <input
                        type="text"
                        autoFocus
                        value={historySearch}
                        onChange={(e) => setHistorySearch(e.target.value)}
                        placeholder="Telusuri riwayat Anda"
                        aria-label="Cari riwayat penelusuran"
                        className="flex-1 min-w-0 bg-transparent border-0 p-0 font-body text-[16px] text-light-on-surface dark:text-dark-on-surface placeholder:text-light-on-surface-variant/75 dark:placeholder:text-dark-on-surface-variant/75 focus:ring-0 focus:outline-none"
                      />
                      {historySearch && (
                        <button
                          type="button"
                          onClick={() => setHistorySearch('')}
                          aria-label="Bersihkan kata kunci"
                          className="w-11 h-11 rounded-full inline-flex items-center justify-center text-light-on-surface-variant dark:text-dark-on-surface-variant shrink-0"
                        >
                          <span className="material-symbols-outlined text-[20px]" aria-hidden="true">
                            close
                          </span>
                        </button>
                      )}
                    </div>
                  ) : (
                    <>
                      <h2
                        id="history-sheet-title"
                        className="pl-2 font-headline text-[22px] font-normal tracking-tight text-light-on-surface dark:text-dark-on-surface truncate"
                      >
                        Riwayat
                      </h2>
                      <div className="flex items-center gap-0.5 shrink-0">
                        <button
                          type="button"
                          onClick={() => setHistorySearchOpen(true)}
                          aria-label="Cari riwayat"
                          className="w-11 h-11 rounded-full inline-flex items-center justify-center text-light-on-surface dark:text-dark-on-surface hover:bg-light-surface-container dark:hover:bg-dark-surface-container transition-colors"
                        >
                          <span className="material-symbols-outlined text-[22px]" aria-hidden="true">
                            search
                          </span>
                        </button>
                        <button
                          type="button"
                          onClick={() => setHistorySheetOpen(false)}
                          aria-label="Tutup riwayat"
                          className="w-11 h-11 rounded-full inline-flex items-center justify-center text-light-on-surface dark:text-dark-on-surface hover:bg-light-surface-container dark:hover:bg-dark-surface-container transition-colors"
                        >
                          <span className="material-symbols-outlined text-[22px]" aria-hidden="true">
                            close
                          </span>
                        </button>
                      </div>
                    </>
                  )}
                </div>

                {/* Chrome Info Subtitle + "Delete browsing data..." Link */}
                <div className="px-4 pb-3 border-b border-light-outline-variant/80 dark:border-dark-outline-variant/80 flex flex-col items-start gap-2.5 shrink-0">
                  <p className="font-body text-[14px] leading-relaxed text-light-on-surface-variant dark:text-dark-on-surface-variant">
                    {privacyMode
                      ? 'Mode Privasi aktif. Situs yang Anda kunjungi saat ini tidak disimpan di riwayat atau cookie.'
                      : 'Riwayat penelusuran dari tab Smart Browser tersimpan secara lokal di perangkat Anda.'}
                  </p>
                  <button
                    type="button"
                    onClick={() => {
                      setHistoryTab('cookies');
                      void refreshCookieSummary();
                    }}
                    className="py-1 font-title text-[14px] font-medium text-light-primary dark:text-dark-primary hover:underline text-left"
                  >
                    Hapus data penjelajahan...
                  </button>
                </div>

                {/* Chrome Date-Grouped Unboxed History List */}
                <div className="flex-1 min-h-0 overflow-y-auto overscroll-contain pb-6">
                  {groupedHistory.length === 0 ? (
                    <div className="py-16 px-6 text-center flex flex-col items-center gap-3 text-light-on-surface-variant dark:text-dark-on-surface-variant">
                      <span className="material-symbols-outlined text-[36px] opacity-60" aria-hidden="true">
                        history_toggle_off
                      </span>
                      <p className="font-body text-[14px]">
                        {historyEntries.length === 0
                          ? 'Belum ada riwayat penelusuran tersimpan.'
                          : 'Tidak ada halaman yang cocok dengan pencarian Anda.'}
                      </p>
                    </div>
                  ) : (
                    groupedHistory.map((group) => (
                      <section key={group.dateKey} className="pt-4">
                        <h3 className="px-4 pb-1.5 font-title text-[13px] font-medium text-light-on-surface-variant dark:text-dark-on-surface-variant">
                          {group.heading}
                        </h3>
                        <div className="flex flex-col">
                          {group.items.map((entry) => (
                            <div
                              key={entry.id}
                              className="min-h-[60px] pl-4 pr-1.5 py-2 flex items-center gap-3.5 hover:bg-light-surface-container/60 dark:hover:bg-dark-surface-container/60 transition-colors"
                            >
                              <button
                                type="button"
                                onClick={() => {
                                  setHistorySheetOpen(false);
                                  navigateTo(entry.url, true);
                                }}
                                className="flex-1 min-w-0 flex items-center gap-3.5 text-left"
                              >
                                <DomainAvatar domain={entry.domain} />
                                <div className="min-w-0 flex-1 flex flex-col gap-0.5">
                                  <span className="font-body text-[15px] text-light-on-surface dark:text-dark-on-surface truncate">
                                    {entry.title}
                                  </span>
                                  <span className="font-body text-[13px] text-light-on-surface-variant dark:text-dark-on-surface-variant truncate">
                                    {entry.domain}
                                    <span aria-hidden="true"> · </span>
                                    <span className="tabular-nums">{formatVisitedTime(entry.visitedAt)}</span>
                                  </span>
                                </div>
                              </button>
                              <button
                                type="button"
                                onClick={() => handleDeleteHistoryItem(entry.id)}
                                aria-label={`Hapus riwayat ${entry.title}`}
                                className="w-11 h-11 rounded-full inline-flex items-center justify-center text-light-on-surface-variant/85 dark:text-dark-on-surface-variant/85 hover:text-light-error dark:hover:text-dark-error shrink-0 transition-colors"
                              >
                                <span className="material-symbols-outlined text-[20px]" aria-hidden="true">
                                  cancel
                                </span>
                              </button>
                            </div>
                          ))}
                        </div>
                      </section>
                    ))
                  )}
                </div>
              </>
            ) : (
              <>
                {/* Chrome "Delete browsing data" & Cookie Management Subview */}
                <div className="h-14 px-2 sm:px-4 flex items-center justify-between gap-2 border-b border-light-outline-variant/80 dark:border-dark-outline-variant/80 shrink-0">
                  <div className="flex items-center gap-1 min-w-0">
                    <button
                      type="button"
                      onClick={() => setHistoryTab('history')}
                      aria-label="Kembali ke riwayat"
                      className="w-11 h-11 rounded-full inline-flex items-center justify-center text-light-on-surface dark:text-dark-on-surface hover:bg-light-surface-container dark:hover:bg-dark-surface-container shrink-0"
                    >
                      <span className="material-symbols-outlined text-[22px]" aria-hidden="true">
                        arrow_back
                      </span>
                    </button>
                    <h2
                      id="history-sheet-title"
                      className="font-headline text-[20px] font-normal tracking-tight text-light-on-surface dark:text-dark-on-surface truncate"
                    >
                      Hapus data penjelajahan
                    </h2>
                  </div>
                  <button
                    type="button"
                    onClick={() => setHistorySheetOpen(false)}
                    aria-label="Tutup"
                    className="w-11 h-11 rounded-full inline-flex items-center justify-center text-light-on-surface dark:text-dark-on-surface hover:bg-light-surface-container dark:hover:bg-dark-surface-container shrink-0"
                  >
                    <span className="material-symbols-outlined text-[22px]" aria-hidden="true">
                      close
                    </span>
                  </button>
                </div>

                <div className="flex-1 min-h-0 overflow-y-auto overscroll-contain pb-6">
                  {/* Chrome Selectable Clear Checkboxes */}
                  <div className="flex flex-col border-b border-light-outline-variant/80 dark:border-dark-outline-variant/80 py-2">
                    <button
                      type="button"
                      onClick={() => setClearHistoryChecked((v) => !v)}
                      className="min-h-[60px] px-4 py-2 flex items-center gap-3.5 text-left hover:bg-light-surface-container/60 dark:hover:bg-dark-surface-container/60 transition-colors"
                    >
                      <span
                        className={`material-symbols-outlined text-[22px] shrink-0 ${
                          clearHistoryChecked
                            ? 'text-light-primary dark:text-dark-primary'
                            : 'text-light-on-surface-variant dark:text-dark-on-surface-variant'
                        }`}
                        aria-hidden="true"
                      >
                        {clearHistoryChecked ? 'check_box' : 'check_box_outline_blank'}
                      </span>
                      <div className="min-w-0 flex-1 flex flex-col">
                        <span className="font-body text-[15px] text-light-on-surface dark:text-dark-on-surface">
                          Riwayat penjelajahan
                        </span>
                        <span className="font-body text-[13px] text-light-on-surface-variant dark:text-dark-on-surface-variant tabular-nums">
                          {historyEntries.length} item tersimpan
                        </span>
                      </div>
                    </button>

                    <button
                      type="button"
                      onClick={() => setClearCookiesChecked((v) => !v)}
                      className="min-h-[60px] px-4 py-2 flex items-center gap-3.5 text-left hover:bg-light-surface-container/60 dark:hover:bg-dark-surface-container/60 transition-colors"
                    >
                      <span
                        className={`material-symbols-outlined text-[22px] shrink-0 ${
                          clearCookiesChecked
                            ? 'text-light-primary dark:text-dark-primary'
                            : 'text-light-on-surface-variant dark:text-dark-on-surface-variant'
                        }`}
                        aria-hidden="true"
                      >
                        {clearCookiesChecked ? 'check_box' : 'check_box_outline_blank'}
                      </span>
                      <div className="min-w-0 flex-1 flex flex-col">
                        <span className="font-body text-[15px] text-light-on-surface dark:text-dark-on-surface">
                          Cookie dan data situs
                        </span>
                        <span className="font-body text-[13px] text-light-on-surface-variant dark:text-dark-on-surface-variant tabular-nums">
                          {cookieSummary.domains.length} domain terdeteksi
                        </span>
                      </div>
                    </button>

                    <button
                      type="button"
                      onClick={() => setClearCacheChecked((v) => !v)}
                      className="min-h-[60px] px-4 py-2 flex items-center gap-3.5 text-left hover:bg-light-surface-container/60 dark:hover:bg-dark-surface-container/60 transition-colors"
                    >
                      <span
                        className={`material-symbols-outlined text-[22px] shrink-0 ${
                          clearCacheChecked
                            ? 'text-light-primary dark:text-dark-primary'
                            : 'text-light-on-surface-variant dark:text-dark-on-surface-variant'
                        }`}
                        aria-hidden="true"
                      >
                        {clearCacheChecked ? 'check_box' : 'check_box_outline_blank'}
                      </span>
                      <div className="min-w-0 flex-1 flex flex-col">
                        <span className="font-body text-[15px] text-light-on-surface dark:text-dark-on-surface">
                          Cache gambar, file &amp; WebStorage
                        </span>
                        <span className="font-body text-[13px] text-light-on-surface-variant dark:text-dark-on-surface-variant">
                          Mengosongkan cache memori WebView
                        </span>
                      </div>
                    </button>

                    <div className="px-4 py-3 flex items-center justify-end gap-2">
                      <button
                        type="button"
                        onClick={() => void handleClearSelectedBrowsingData()}
                        className="min-h-[42px] px-5 rounded-full bg-light-primary dark:bg-dark-primary text-light-on-primary dark:text-dark-on-primary font-label text-label-md hover:opacity-95 active:scale-[0.99] transition-all"
                      >
                        Hapus data
                      </button>
                    </div>
                  </div>

                  {/* Per-Domain Cookie Inspector */}
                  <section className="pt-4">
                    <div className="px-4 pb-2 flex items-center justify-between gap-2">
                      <h3 className="font-title text-[13px] font-medium text-light-on-surface-variant dark:text-dark-on-surface-variant">
                        Cookie aktif per domain
                      </h3>
                      <button
                        type="button"
                        onClick={() => void refreshCookieSummary()}
                        className="font-label text-[13px] text-light-primary dark:text-dark-primary inline-flex items-center gap-1 py-1"
                      >
                        <span className="material-symbols-outlined text-[16px]" aria-hidden="true">
                          refresh
                        </span>
                        <span>Segarkan</span>
                      </button>
                    </div>

                    {cookieSummary.loading ? (
                      <div className="py-10 px-4 text-center font-body text-[14px] text-light-on-surface-variant dark:text-dark-on-surface-variant">
                        Memeriksa cookie tersimpan...
                      </div>
                    ) : cookieSummary.domains.length === 0 ? (
                      <div className="py-10 px-6 text-center flex flex-col items-center gap-2 text-light-on-surface-variant dark:text-dark-on-surface-variant">
                        <span className="material-symbols-outlined text-[32px] opacity-60" aria-hidden="true">
                          cookie
                        </span>
                        <p className="font-body text-[14px]">
                          {privacyMode
                            ? 'Penyimpanan cookie diblokir selama Mode Privasi aktif.'
                            : cookieSummary.hasCookies
                              ? 'Ada cookie WebView aktif dari domain lain. Centang "Cookie dan data situs" lalu ketuk "Hapus data".'
                              : 'Belum ada cookie domain yang terdeteksi.'}
                        </p>
                      </div>
                    ) : (
                      <div className="flex flex-col">
                        {cookieSummary.domains.map((item) => (
                          <div
                            key={item.domain}
                            className="min-h-[60px] pl-4 pr-1.5 py-2 flex items-center gap-3.5 hover:bg-light-surface-container/60 dark:hover:bg-dark-surface-container/60 transition-colors"
                          >
                            <DomainAvatar domain={item.domain} />
                            <div className="min-w-0 flex-1 flex flex-col gap-0.5">
                              <span className="font-body text-[15px] text-light-on-surface dark:text-dark-on-surface truncate">
                                {item.domain}
                              </span>
                              <span className="font-body text-[13px] text-light-on-surface-variant dark:text-dark-on-surface-variant truncate tabular-nums">
                                {item.cookieCount} cookie
                                {item.preview ? ` · ${item.preview}` : ''}
                              </span>
                            </div>
                            <button
                              type="button"
                              onClick={() => void handleClearCookies(item.domain)}
                              aria-label={`Hapus cookie untuk ${item.domain}`}
                              className="w-11 h-11 rounded-full inline-flex items-center justify-center text-light-on-surface-variant/85 dark:text-dark-on-surface-variant/85 hover:text-light-error dark:hover:text-dark-error shrink-0 transition-colors"
                            >
                              <span className="material-symbols-outlined text-[20px]" aria-hidden="true">
                                cancel
                              </span>
                            </button>
                          </div>
                        ))}
                      </div>
                    )}
                  </section>
                </div>
              </>
            )}
          </div>
        </div>
      )}

      {/* Video Sniffer -> Download Manager Resolution Picker */}
      {downloadModalOpen && activeTab && (
        <div className="fixed inset-0 z-50 flex items-end sm:items-center justify-center bg-black/60 p-0 sm:p-4 backdrop-blur-xs">
          <div className="w-full max-w-[440px] max-h-[85vh] overflow-y-auto rounded-t-2xl sm:rounded-xl bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant dark:border-dark-outline-variant p-4 pb-[calc(1rem+env(safe-area-inset-bottom,0px))] flex flex-col gap-4">
            <div className="flex items-center justify-between border-b border-light-outline-variant dark:border-dark-outline-variant pb-3">
              <div>
                <h2 className="font-headline text-headline-md text-light-on-surface dark:text-dark-on-surface">
                  Unduh Video Terdeteksi
                </h2>
                <p className="font-body text-body-sm text-light-on-surface-variant dark:text-dark-on-surface-variant">
                  Pilih stream &amp; resolusi untuk dikirim ke Download Manager.
                </p>
              </div>
              <button
                type="button"
                onClick={() => setDownloadModalOpen(false)}
                aria-label="Tutup"
                className="w-11 h-11 rounded-md bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant inline-flex items-center justify-center shrink-0"
              >
                <span className="material-symbols-outlined text-[20px]">close</span>
              </button>
            </div>

            {activeTab.detectedMedia.length > 1 && (
              <div className="space-y-1.5">
                <span className="font-title text-[13px] font-medium text-light-on-surface-variant dark:text-dark-on-surface-variant">
                  Stream Sumber ({activeTab.detectedMedia.length})
                </span>
                <div className="flex flex-col gap-1.5 max-h-36 overflow-y-auto">
                  {activeTab.detectedMedia.map((m) => (
                    <button
                      key={m.id}
                      type="button"
                      onClick={() => setSelectedMediaId(m.id)}
                      className={`p-2.5 rounded-lg border text-left flex items-center justify-between gap-2 ${
                        (selectedMediaId || activeTab.detectedMedia[0].id) === m.id
                          ? 'border-light-primary dark:border-dark-primary bg-light-primary-container/40 dark:bg-dark-secondary-container/60'
                          : 'border-light-outline-variant dark:border-dark-outline-variant bg-light-surface-container dark:bg-dark-surface-container'
                      }`}
                    >
                      <div className="min-w-0">
                        <p className="font-body text-body-sm font-medium truncate">{m.title}</p>
                        <p className="font-mono text-[11px] text-light-on-surface-variant dark:text-dark-on-surface-variant truncate">
                          {m.url}
                        </p>
                      </div>
                      <span className="font-label text-[11px] text-light-on-surface-variant dark:text-dark-on-surface-variant shrink-0">
                        {m.kind.toUpperCase()}
                      </span>
                    </button>
                  ))}
                </div>
              </div>
            )}

            <div className="space-y-1.5">
              <span className="font-title text-[13px] font-medium text-light-on-surface-variant dark:text-dark-on-surface-variant">
                Format &amp; Resolusi
              </span>
              <div className="grid grid-cols-1 gap-gutter-xs">
                {RESOLUTION_PRESETS.map((preset) => {
                  const selected = selectedPresetId === preset.id;
                  return (
                    <button
                      key={preset.id}
                      type="button"
                      onClick={() => setSelectedPresetId(preset.id)}
                      className={`min-h-[44px] px-gutter-md py-2 rounded border flex items-center justify-between text-left transition-colors ${
                        selected
                          ? 'border-light-primary dark:border-dark-primary bg-light-primary-container/50 dark:bg-dark-secondary-container/70 text-light-on-surface dark:text-dark-on-surface'
                          : 'border-light-outline-variant dark:border-dark-outline-variant bg-light-surface-container dark:bg-dark-surface-container text-light-on-surface-variant dark:text-dark-on-surface-variant'
                      }`}
                    >
                      <span className="font-label text-label-lg">{preset.label}</span>
                      <span className="material-symbols-outlined text-[18px]">
                        {selected ? 'radio_button_checked' : 'radio_button_unchecked'}
                      </span>
                    </button>
                  );
                })}
              </div>
            </div>

            <div className="flex justify-end gap-gutter-sm pt-2">
              <button
                type="button"
                onClick={() => setDownloadModalOpen(false)}
                className="min-h-[42px] px-gutter-lg rounded bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant font-label text-label-lg"
              >
                Batal
              </button>
              <button
                type="button"
                onClick={handleConfirmSendDownload}
                className="min-h-[42px] px-gutter-lg rounded bg-light-primary dark:bg-dark-primary text-light-on-primary dark:text-dark-on-primary font-label text-label-lg inline-flex items-center gap-1.5"
              >
                <span className="material-symbols-outlined text-[18px]">downloading</span>
                <span>Kirim ke Download Manager</span>
              </button>
            </div>
          </div>
        </div>
      )}

      {/* Browser Protection Settings & Website Compatibility Diagnostics Modal */}
      {diagnosticsSheetOpen && (
        <div
          role="dialog"
          aria-modal="true"
          aria-labelledby="diagnostics-sheet-title"
          className="fixed inset-0 z-50 bg-light-surface dark:bg-dark-surface flex flex-col pt-safe pb-safe"
        >
          <div className="w-full max-w-[720px] mx-auto flex-1 min-h-0 flex flex-col">
            <div className="h-14 px-2 sm:px-4 flex items-center justify-between gap-2 border-b border-light-outline-variant/80 dark:border-dark-outline-variant/80 shrink-0">
              <div className="flex items-center gap-2 min-w-0">
                <span className="material-symbols-outlined text-[22px] text-light-primary dark:text-dark-primary shrink-0">
                  tune
                </span>
                <h2
                  id="diagnostics-sheet-title"
                  className="font-headline text-[19px] font-normal tracking-tight text-light-on-surface dark:text-dark-on-surface truncate"
                >
                  Diagnostik &amp; Pengaturan Browser
                </h2>
              </div>
              <div className="flex items-center gap-1 shrink-0">
                <button
                  type="button"
                  onClick={() => void refreshDiagnosticsReport()}
                  aria-label="Segarkan diagnostik"
                  className="w-11 h-11 rounded-full inline-flex items-center justify-center text-light-on-surface dark:text-dark-on-surface hover:bg-light-surface-container dark:hover:bg-dark-surface-container"
                >
                  <span className={`material-symbols-outlined text-[20px] ${diagnosticsLoading ? 'animate-spin' : ''}`}>
                    refresh
                  </span>
                </button>
                <button
                  type="button"
                  onClick={() => setDiagnosticsSheetOpen(false)}
                  aria-label="Tutup diagnostik"
                  className="w-11 h-11 rounded-full inline-flex items-center justify-center text-light-on-surface dark:text-dark-on-surface hover:bg-light-surface-container dark:hover:bg-dark-surface-container"
                >
                  <span className="material-symbols-outlined text-[22px]">close</span>
                </button>
              </div>
            </div>

            <div className="px-4 py-2 border-b border-light-outline-variant/60 dark:border-dark-outline-variant/60 flex items-center gap-2 shrink-0">
              <button
                type="button"
                onClick={() => setDiagnosticsTab('settings')}
                className={`min-h-[38px] px-4 rounded-full font-label text-label-md transition-colors ${
                  diagnosticsTab === 'settings'
                    ? 'bg-light-primary dark:bg-dark-primary text-light-on-primary dark:text-dark-on-primary'
                    : 'bg-light-surface-container dark:bg-dark-surface-container text-light-on-surface-variant dark:text-dark-on-surface-variant'
                }`}
              >
                Pengaturan Proteksi
              </button>
              <button
                type="button"
                onClick={() => {
                  setDiagnosticsTab('report');
                  void refreshDiagnosticsReport();
                }}
                className={`min-h-[38px] px-4 rounded-full font-label text-label-md transition-colors ${
                  diagnosticsTab === 'report'
                    ? 'bg-light-primary dark:bg-dark-primary text-light-on-primary dark:text-dark-on-primary'
                    : 'bg-light-surface-container dark:bg-dark-surface-container text-light-on-surface-variant dark:text-dark-on-surface-variant'
                }`}
              >
                Diagnostik Situs
              </button>
            </div>

            <div className="flex-1 min-h-0 overflow-y-auto overscroll-contain p-4 pb-8 flex flex-col gap-3">
              {diagnosticsTab === 'settings' ? (
                <>
                  <button
                    type="button"
                    onClick={() =>
                      updateProtectionSettings({
                        popupProtectionEnabled: !protectionSettings.popupProtectionEnabled,
                      })
                    }
                    className="p-3.5 rounded-xl bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant/80 dark:border-dark-outline-variant/80 flex items-center justify-between gap-3 text-left"
                  >
                    <div className="min-w-0 flex-1">
                      <p className="font-title text-[14px] font-medium text-light-on-surface dark:text-dark-on-surface">
                        Perlindungan Pop-up &amp; Click-Hijack
                      </p>
                      <p className="font-body text-[12px] text-light-on-surface-variant dark:text-dark-on-surface-variant">
                        Memblokir pop-up tanpa interaksi, domain iklan, &amp; skrip redirect pemutar video.
                      </p>
                    </div>
                    <span
                      className={`px-2.5 py-1 rounded-full font-label text-[11px] shrink-0 ${
                        protectionSettings.popupProtectionEnabled
                          ? 'bg-emerald-600/15 text-emerald-700 dark:bg-emerald-400/20 dark:text-emerald-300'
                          : 'bg-zinc-500/15 text-zinc-700 dark:text-zinc-300'
                      }`}
                    >
                      {protectionSettings.popupProtectionEnabled ? 'Aktif' : 'Mati'}
                    </span>
                  </button>

                  <div className="p-3.5 rounded-xl bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant/80 dark:border-dark-outline-variant/80 flex flex-col gap-2">
                    <p className="font-title text-[14px] font-medium text-light-on-surface dark:text-dark-on-surface">
                      Mode Penanganan Pop-up
                    </p>
                    <div className="grid grid-cols-2 gap-2">
                      <button
                        type="button"
                        onClick={() => updateProtectionSettings({ popupHandlingMode: 'block-suspicious' })}
                        className={`min-h-[42px] px-3 rounded-lg border font-label text-[12px] transition-colors ${
                          protectionSettings.popupHandlingMode === 'block-suspicious'
                            ? 'border-light-primary dark:border-dark-primary bg-light-primary-container/50 dark:bg-dark-secondary-container/60 text-light-on-surface dark:text-dark-on-surface'
                            : 'border-light-outline-variant dark:border-dark-outline-variant text-light-on-surface-variant dark:text-dark-on-surface-variant'
                        }`}
                      >
                        Blokir Mencurigakan
                      </button>
                      <button
                        type="button"
                        onClick={() => updateProtectionSettings({ popupHandlingMode: 'allow-trusted' })}
                        className={`min-h-[42px] px-3 rounded-lg border font-label text-[12px] transition-colors ${
                          protectionSettings.popupHandlingMode === 'allow-trusted'
                            ? 'border-light-primary dark:border-dark-primary bg-light-primary-container/50 dark:bg-dark-secondary-container/60 text-light-on-surface dark:text-dark-on-surface'
                            : 'border-light-outline-variant dark:border-dark-outline-variant text-light-on-surface-variant dark:text-dark-on-surface-variant'
                        }`}
                      >
                        Izinkan Lintas Terpercaya
                      </button>
                    </div>
                  </div>

                  <button
                    type="button"
                    onClick={() =>
                      updateProtectionSettings({
                        duplicateTabProtectionEnabled: !protectionSettings.duplicateTabProtectionEnabled,
                      })
                    }
                    className="p-3.5 rounded-xl bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant/80 dark:border-dark-outline-variant/80 flex items-center justify-between gap-3 text-left"
                  >
                    <div className="min-w-0 flex-1">
                      <p className="font-title text-[14px] font-medium text-light-on-surface dark:text-dark-on-surface">
                        Cegah Tab Duplikat Otomatis
                      </p>
                      <p className="font-body text-[12px] text-light-on-surface-variant dark:text-dark-on-surface-variant">
                        Mencegah situs membuka tab baru berisi URL yang sudah terbuka (kecuali tombol Tab Baru manual).
                      </p>
                    </div>
                    <span
                      className={`px-2.5 py-1 rounded-full font-label text-[11px] shrink-0 ${
                        protectionSettings.duplicateTabProtectionEnabled
                          ? 'bg-emerald-600/15 text-emerald-700 dark:bg-emerald-400/20 dark:text-emerald-300'
                          : 'bg-zinc-500/15 text-zinc-700 dark:text-zinc-300'
                      }`}
                    >
                      {protectionSettings.duplicateTabProtectionEnabled ? 'Aktif' : 'Mati'}
                    </span>
                  </button>

                  <button
                    type="button"
                    onClick={() =>
                      updateProtectionSettings({
                        cloudflareCompatibilityEnabled: !protectionSettings.cloudflareCompatibilityEnabled,
                      })
                    }
                    className="p-3.5 rounded-xl bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant/80 dark:border-dark-outline-variant/80 flex items-center justify-between gap-3 text-left"
                  >
                    <div className="min-w-0 flex-1">
                      <p className="font-title text-[14px] font-medium text-light-on-surface dark:text-dark-on-surface">
                        Kompatibilitas Verifikasi Cloudflare
                      </p>
                      <p className="font-body text-[12px] text-light-on-surface-variant dark:text-dark-on-surface-variant">
                        Menjaga cookie sesi, third-party cookie Turnstile, &amp; storage aktif agar verifikasi tidak berulang.
                      </p>
                    </div>
                    <span
                      className={`px-2.5 py-1 rounded-full font-label text-[11px] shrink-0 ${
                        protectionSettings.cloudflareCompatibilityEnabled
                          ? 'bg-emerald-600/15 text-emerald-700 dark:bg-emerald-400/20 dark:text-emerald-300'
                          : 'bg-zinc-500/15 text-zinc-700 dark:text-zinc-300'
                      }`}
                    >
                      {protectionSettings.cloudflareCompatibilityEnabled ? 'Aktif' : 'Mati'}
                    </span>
                  </button>

                  <button
                    type="button"
                    onClick={() =>
                      updateProtectionSettings({
                        cloudflareChallengeExceptionEnabled:
                          !protectionSettings.cloudflareChallengeExceptionEnabled,
                      })
                    }
                    className="p-3.5 rounded-xl bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant/80 dark:border-dark-outline-variant/80 flex items-center justify-between gap-3 text-left"
                  >
                    <div className="min-w-0 flex-1">
                      <p className="font-title text-[14px] font-medium text-light-on-surface dark:text-dark-on-surface">
                        Pengecualian Resource Challenge
                      </p>
                      <p className="font-body text-[12px] text-light-on-surface-variant dark:text-dark-on-surface-variant">
                        Mengizinkan challenges.cloudflare.com &amp; /cdn-cgi/challenge-platform/* saat AdShield menyala.
                      </p>
                    </div>
                    <span
                      className={`px-2.5 py-1 rounded-full font-label text-[11px] shrink-0 ${
                        protectionSettings.cloudflareChallengeExceptionEnabled
                          ? 'bg-emerald-600/15 text-emerald-700 dark:bg-emerald-400/20 dark:text-emerald-300'
                          : 'bg-zinc-500/15 text-zinc-700 dark:text-zinc-300'
                      }`}
                    >
                      {protectionSettings.cloudflareChallengeExceptionEnabled ? 'Aktif' : 'Mati'}
                    </span>
                  </button>

                  <div className="p-3.5 rounded-xl bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant/80 dark:border-dark-outline-variant/80 flex flex-col gap-2">
                    <p className="font-title text-[14px] font-medium text-light-on-surface dark:text-dark-on-surface">
                      Kebijakan Pembersihan Sesi Privasi
                    </p>
                    <div className="grid grid-cols-2 gap-2">
                      <button
                        type="button"
                        onClick={() => updateProtectionSettings({ privateSessionPolicy: 'session-domains' })}
                        className={`min-h-[42px] px-3 rounded-lg border font-label text-[12px] transition-colors ${
                          protectionSettings.privateSessionPolicy === 'session-domains'
                            ? 'border-light-primary dark:border-dark-primary bg-light-primary-container/50 dark:bg-dark-secondary-container/60 text-light-on-surface dark:text-dark-on-surface'
                            : 'border-light-outline-variant dark:border-dark-outline-variant text-light-on-surface-variant dark:text-dark-on-surface-variant'
                        }`}
                      >
                        Domain Sesi Privat
                      </button>
                      <button
                        type="button"
                        onClick={() =>
                          updateProtectionSettings({ privateSessionPolicy: 'strict-all-site-data' })
                        }
                        className={`min-h-[42px] px-3 rounded-lg border font-label text-[12px] transition-colors ${
                          protectionSettings.privateSessionPolicy === 'strict-all-site-data'
                            ? 'border-light-primary dark:border-dark-primary bg-light-primary-container/50 dark:bg-dark-secondary-container/60 text-light-on-surface dark:text-dark-on-surface'
                            : 'border-light-outline-variant dark:border-dark-outline-variant text-light-on-surface-variant dark:text-dark-on-surface-variant'
                        }`}
                      >
                        Bersihkan Ketat Semua
                      </button>
                    </div>
                  </div>

                  <button
                    type="button"
                    onClick={() =>
                      updateProtectionSettings({
                        diagnosticLoggingEnabled: !protectionSettings.diagnosticLoggingEnabled,
                      })
                    }
                    className="p-3.5 rounded-xl bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant/80 dark:border-dark-outline-variant/80 flex items-center justify-between gap-3 text-left"
                  >
                    <div className="min-w-0 flex-1">
                      <p className="font-title text-[14px] font-medium text-light-on-surface dark:text-dark-on-surface">
                        Log Diagnostik Terproteksi
                      </p>
                      <p className="font-body text-[12px] text-light-on-surface-variant dark:text-dark-on-surface-variant">
                        Mencatat event Cloudflare/Popup tanpa menyimpan cookie, token, maupun URL Mode Privasi.
                      </p>
                    </div>
                    <span
                      className={`px-2.5 py-1 rounded-full font-label text-[11px] shrink-0 ${
                        protectionSettings.diagnosticLoggingEnabled
                          ? 'bg-emerald-600/15 text-emerald-700 dark:bg-emerald-400/20 dark:text-emerald-300'
                          : 'bg-zinc-500/15 text-zinc-700 dark:text-zinc-300'
                      }`}
                    >
                      {protectionSettings.diagnosticLoggingEnabled ? 'Aktif' : 'Mati'}
                    </span>
                  </button>
                </>
              ) : (
                <>
                  {compatibilityReport ? (
                    <>
                      <div className="p-3.5 rounded-xl bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant/80 dark:border-dark-outline-variant/80 flex items-center justify-between gap-3">
                        <div className="min-w-0">
                          <p className="font-title text-[14px] font-medium text-light-on-surface dark:text-dark-on-surface">
                            Status Kompatibilitas Keseluruhan
                          </p>
                          <p className="font-mono text-[11px] text-light-on-surface-variant dark:text-dark-on-surface-variant truncate">
                            {compatibilityReport.snapshot.webViewVersion} · {compatibilityReport.snapshot.activeTabUrl}
                          </p>
                        </div>
                        <span
                          className={`px-2.5 py-1 rounded-full font-label text-[11px] font-semibold shrink-0 ${getDiagnosticStatusBadgeClass(
                            compatibilityReport.overallStatus
                          )}`}
                        >
                          {compatibilityReport.overallStatus}
                        </span>
                      </div>

                      <div className="flex flex-col gap-2">
                        {compatibilityReport.checks.map((chk) => (
                          <div
                            key={chk.id}
                            className="p-3 rounded-xl bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant/80 dark:border-dark-outline-variant/80 flex items-start justify-between gap-3"
                          >
                            <div className="min-w-0 flex-1">
                              <p className="font-title text-[13px] font-medium text-light-on-surface dark:text-dark-on-surface">
                                {chk.label}
                              </p>
                              <p className="font-body text-[12px] text-light-on-surface-variant dark:text-dark-on-surface-variant break-words">
                                {chk.detail}
                              </p>
                            </div>
                            <span
                              className={`px-2 py-0.5 rounded-full font-label text-[10px] font-semibold shrink-0 ${getDiagnosticStatusBadgeClass(
                                chk.status
                              )}`}
                            >
                              {chk.status}
                            </span>
                          </div>
                        ))}
                      </div>

                      <div className="pt-2 flex flex-col gap-2">
                        <div className="flex items-center justify-between gap-2">
                          <h3 className="font-title text-[13px] font-medium text-light-on-surface-variant dark:text-dark-on-surface-variant">
                            Log Diagnostik Terbaru ({compatibilityReport.recentLogs.length})
                          </h3>
                          <div className="flex items-center gap-2">
                            <button
                              type="button"
                              onClick={() => {
                                sharedWebsiteDiagnostics.clearLogs();
                                void refreshDiagnosticsReport();
                              }}
                              className="font-label text-[12px] text-light-error dark:text-dark-error hover:underline"
                            >
                              Bersihkan Log
                            </button>
                            <button
                              type="button"
                              onClick={() => {
                                try {
                                  void navigator.clipboard?.writeText(
                                    JSON.stringify(compatibilityReport, null, 2)
                                  );
                                  showToast('Laporan diagnostik tersalin (cookie & URL privat disensor)');
                                } catch {
                                  showToast('Clipboard tidak tersedia');
                                }
                              }}
                              className="font-label text-[12px] text-light-primary dark:text-dark-primary hover:underline"
                            >
                              Salin Laporan
                            </button>
                          </div>
                        </div>

                        {compatibilityReport.recentLogs.length === 0 ? (
                          <div className="p-4 rounded-xl bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant/60 dark:border-dark-outline-variant/60 text-center font-body text-[12px] text-light-on-surface-variant dark:text-dark-on-surface-variant">
                            Belum ada log diagnostik tercatat.
                          </div>
                        ) : (
                          <div className="flex flex-col gap-1.5">
                            {compatibilityReport.recentLogs.slice(0, 20).map((entry) => (
                              <div
                                key={entry.id}
                                className="px-3 py-2 rounded-lg bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant/60 dark:border-dark-outline-variant/60 font-mono text-[11px] flex items-start gap-2"
                              >
                                <span className="text-light-primary dark:text-dark-primary shrink-0">
                                  [{entry.category}]
                                </span>
                                <span className="flex-1 min-w-0 break-words text-light-on-surface dark:text-dark-on-surface">
                                  {entry.message}
                                </span>
                                <span className="text-light-on-surface-variant dark:text-dark-on-surface-variant shrink-0 tabular-nums">
                                  {entry.timestamp}
                                </span>
                              </div>
                            ))}
                          </div>
                        )}
                      </div>
                    </>
                  ) : (
                    <div className="py-12 text-center font-body text-[13px] text-light-on-surface-variant dark:text-dark-on-surface-variant">
                      Memuat laporan diagnostik...
                    </div>
                  )}
                </>
              )}
            </div>
          </div>
        </div>
      )}
    </div>
  );
};
