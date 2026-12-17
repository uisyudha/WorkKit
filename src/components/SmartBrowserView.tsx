import React, { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { Capacitor } from '@capacitor/core';
import {
  AppLogEntry,
  BrowserCookieSummaryItem,
  BrowserHistoryEntry,
  BrowserTabItem,
  SniffedMediaItem,
  WorkKitSettings,
  YouTubePlayerSession,
  YouTubeQueueEntry,
} from '../types';
import {
  detectMediaKind,
  extractYouTubeVideoId,
  isAdOrTrackerUrl,
  isExternalAppIntent,
  isYouTubeUrl,
  normalizeBrowserInput,
} from '../utils/adShield';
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
    label: 'YouTube Lo-fi',
    url: 'https://www.youtube.com/watch?v=jfKfPfyJRdk',
    icon: 'music_note',
    note: 'Stream Langsung',
  },
  {
    label: 'Big Buck Bunny (MP4)',
    url: 'https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/BigBuckBunny.mp4',
    icon: 'movie',
    note: 'Direct MP4 Sniffer Test',
  },
  {
    label: 'HLS Stream (.m3u8)',
    url: 'https://test-streams.mux.dev/x36xhzz/x36xhzz.m3u8',
    icon: 'live_tv',
    note: 'Adaptive .m3u8 Sniffer',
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
    const now = new Date();
    const isSameDay =
      date.getFullYear() === now.getFullYear() &&
      date.getMonth() === now.getMonth() &&
      date.getDate() === now.getDate();
    const timeStr = date.toLocaleTimeString('id-ID', {
      hour: '2-digit',
      minute: '2-digit',
      hour12: false,
    });
    if (isSameDay) return timeStr;
    const dayStr = date.toLocaleDateString('id-ID', {
      day: '2-digit',
      month: 'short',
    });
    return `${dayStr} · ${timeStr}`;
  } catch {
    return '';
  }
}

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
  const [historyTab, setHistoryTab] = useState<'history' | 'cookies'>('history');
  const [historySearch, setHistorySearch] = useState('');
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
  const activeTabIdRef = useRef<string>(activeTab?.id || '');
  activeTabIdRef.current = activeTab?.id || '';
  const nativeAttachedRef = useRef(false);
  const openNewTabRef = useRef<(url: string) => void>(() => {});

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

  const recordVisitedHistory = useCallback((rawUrl: string, rawTitle?: string) => {
    if (privacyModeRef.current) return;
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
              !externalModalOpen &&
              !menuOpen);

      if (!nativeAttachedRef.current) {
        nativeAttachedRef.current = true;
        void WorkKitNative.openEmbeddedBrowser({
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

  // Listen to native Android SmartBrowser, OS PiP & MediaSession events
  useEffect(() => {
    if (!nativeAvailable) return;
    let mounted = true;
    const handles: Array<{ remove: () => Promise<void> }> = [];

    void WorkKitNative.addListener('smartBrowserEvent', (ev) => {
      if (!mounted) return;
      const tabId = activeTabIdRef.current;
      if (!tabId) return;

      if (ev.type === 'blocked_intent') {
        updateTab(tabId, (t) => ({
          ...t,
          blockedRedirects: t.blockedRedirects + 1,
        }));
        const msg = `1 upaya buka aplikasi eksternal (${ev.detail || 'app'}) diblokir`;
        showToast(msg);
        onAddLog('Smart Browser', msg, 'warning');
      } else if (ev.type === 'blocked_ad') {
        updateTab(tabId, (t) => ({
          ...t,
          blockedAds: t.blockedAds + 1,
        }));
      } else if (ev.type === 'blocked_popup') {
        updateTab(tabId, (t) => ({
          ...t,
          blockedPopups: t.blockedPopups + 1,
        }));
        if (ev.canAllow && ev.url) {
          showToast('Tab lintas domain diblokir', ev.url);
        } else {
          showToast('1 pop-up iklan diblokir oleh AdShield');
        }
      } else if (ev.type === 'open_new_tab' && ev.url) {
        openNewTabRef.current(ev.url);
      } else if (ev.type === 'desktop_mode_changed') {
        setDesktopMode(Boolean(ev.desktopMode));
      } else if (ev.type === 'media_detected' && ev.url) {
        registerSniffedMedia(tabId, ev.url, ev.mimeType, ev.title);
      } else if (ev.type === 'page_started') {
        if (typeof ev.canGoBack === 'boolean') setNativeCanGoBack(ev.canGoBack);
        if (typeof ev.canGoForward === 'boolean') setNativeCanGoForward(ev.canGoForward);
        beginProgressBar(false);
        if (typeof ev.progress === 'number') {
          updateProgressBar(ev.progress);
        }
        if (ev.url) {
          setAddressInput(ev.url);
          updateTab(tabId, (t) => ({
            ...t,
            url: ev.url || t.url,
            loading: true,
          }));
        }
      } else if (ev.type === 'page_progress') {
        if (typeof ev.progress === 'number') {
          updateProgressBar(ev.progress);
        }
      } else if (ev.type === 'page_loaded') {
        if (typeof ev.canGoBack === 'boolean') setNativeCanGoBack(ev.canGoBack);
        if (typeof ev.canGoForward === 'boolean') setNativeCanGoForward(ev.canGoForward);
        finishProgressBar();
        if (ev.url) {
          setAddressInput(ev.url);
          const ytId = extractYouTubeVideoId(ev.url);
          const isYt = isYouTubeUrl(ev.url);
          updateTab(tabId, (t) => ({
            ...t,
            url: ev.url || t.url,
            title: ev.title || t.title,
            isYoutube: isYt && Boolean(ytId),
            youtubeVideoId: ytId,
            loading: false,
          }));
          recordVisitedHistory(ev.url, ev.title);
          if (isYt && ytId) {
            registerSniffedMedia(tabId, ev.url, 'video/mp4', ev.title || 'YouTube Video');
          }
        }
      } else if (ev.type === 'media_state') {
        const playing = Boolean(ev.playing);
        setNativeMediaPlaying(playing);
        if (ev.title) setNativeMediaTitle(ev.title);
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

      // 1. Check external app intent / deep links (intent://, shopee://, tokopedia://, lazada://, market://)
      const intentCheck = isExternalAppIntent(trimmed);
      if (intentCheck.blocked && adShieldEnabled) {
        updateTab(activeTab.id, (t) => ({
          ...t,
          blockedRedirects: t.blockedRedirects + 1,
        }));
        const msg = `1 upaya buka aplikasi eksternal (${intentCheck.scheme}://) diblokir`;
        showToast(msg);
        onAddLog('Smart Browser', msg, 'warning');
        return;
      }

      const normalized = normalizeBrowserInput(trimmed);

      // 2. Check ad/tracker URL navigation
      if (adShieldEnabled && isAdOrTrackerUrl(normalized)) {
        updateTab(activeTab.id, (t) => ({
          ...t,
          blockedAds: t.blockedAds + 1,
        }));
        showToast('Domain iklan / tracker diblokir oleh AdShield');
        onAddLog('Smart Browser', `Blocked ad navigation: ${normalized}`, 'warning');
        return;
      }

      const ytId = extractYouTubeVideoId(normalized);
      const isYt = isYouTubeUrl(normalized);
      const mediaKind = detectMediaKind(normalized);

      updateTab(activeTab.id, (t) => {
        const recordTabHistory = pushHistory && !privacyModeRef.current;
        const nextHistory = recordTabHistory
          ? [...t.history.slice(0, t.historyIndex + 1), normalized]
          : t.history;
        const nextIndex = recordTabHistory ? nextHistory.length - 1 : t.historyIndex;
        return {
          ...t,
          url: normalized,
          title: isYt ? 'YouTube Ad-Free' : normalized.replace(/^https?:\/\//, '').split('/')[0],
          history: nextHistory,
          historyIndex: nextIndex,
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
          void WorkKitNative.navigateEmbeddedBrowser({ url: normalized });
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
        recordVisitedHistory(normalized);
        finishProgressBar();
        onAddLog('Smart Browser', `Direct stream detected (${mediaKind.toUpperCase()}): ${normalized}`, 'success');
      } else {
        onAddLog('Smart Browser', `Navigating to ${normalized}`, 'info');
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
          updateTab(activeTab.id, (t) => ({
            ...t,
            blockedPopups: t.blockedPopups + 1,
          }));
          if (payload.canAllow && payload.url) {
            showToast('Tab lintas domain diblokir', payload.url);
          } else {
            showToast('1 pop-up / tab liar diblokir oleh AdShield');
          }
          onAddLog('Smart Browser', `Popup blocked: ${payload.url || 'unknown'}`, 'info');
          break;
        }
        case 'WB_OPEN_NEW_TAB': {
          if (payload.url) {
            openNewTabRef.current(payload.url);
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
          recordVisitedHistory(activeTab.url, activeTab.title);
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
          recordVisitedHistory(activeTab.url, resolvedTitle);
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
    nativeAvailable,
    navigateTo,
    onAddLog,
    recordVisitedHistory,
    registerSniffedMedia,
    showToast,
    updateTab,
  ]);

  const handleGoBackHistory = useCallback(() => {
    if (nativeAvailable && nativeCanGoBack) {
      void WorkKitNative.embeddedBrowserBack();
      return;
    }
    if (!activeTab || activeTab.historyIndex <= 0) return;
    const nextIdx = activeTab.historyIndex - 1;
    const target = activeTab.history[nextIdx];
    updateTab(activeTab.id, (t) => ({
      ...t,
      historyIndex: nextIdx,
    }));
    navigateTo(target, false);
  }, [activeTab, nativeAvailable, nativeCanGoBack, navigateTo, updateTab]);

  useEffect(() => {
    if (!registerBackHandler) return;
    registerBackHandler(async () => {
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

      if (downloadModalOpen) {
        setDownloadModalOpen(false);
        return true;
      }
      if (historySheetOpen) {
        setHistorySheetOpen(false);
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
      if (quickAccessOpen) {
        setQuickAccessOpen(false);
        return true;
      }

      if (nativeAvailable) {
        try {
          const res = await WorkKitNative.embeddedBrowserBack();
          if (res.wentBack) {
            return true;
          }
        } catch {
          // fall through to JS history check
        }
      }

      if (activeTab && activeTab.historyIndex > 0) {
        handleGoBackHistory();
        return true;
      }

      return false;
    });

    return () => {
      registerBackHandler(null);
    };
  }, [
    activeTab,
    downloadModalOpen,
    handleGoBackHistory,
    historySheetOpen,
    menuOpen,
    nativeAvailable,
    quickAccessOpen,
    registerBackHandler,
    shieldSheetOpen,
    tabsOpen,
  ]);

  const handleGoForwardHistory = () => {
    if (nativeAvailable && nativeCanGoForward) {
      void WorkKitNative.embeddedBrowserForward();
      return;
    }
    if (!activeTab || activeTab.historyIndex >= activeTab.history.length - 1) return;
    const nextIdx = activeTab.historyIndex + 1;
    const target = activeTab.history[nextIdx];
    updateTab(activeTab.id, (t) => ({
      ...t,
      historyIndex: nextIdx,
    }));
    navigateTo(target, false);
  };

  const handleRefresh = () => {
    beginProgressBar(!nativeAvailable);
    if (nativeAvailable && nativeAttachedRef.current) {
      void WorkKitNative.embeddedBrowserReload();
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
    setHistoryTab(initialTab);
    setHistorySheetOpen(true);
    void refreshCookieSummary();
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
    if (!next) {
      setTabs((prev) =>
        prev.map((t) => ({
          ...t,
          history: [t.url],
          historyIndex: 0,
        }))
      );
    }
    if (nativeAvailable && nativeAttachedRef.current) {
      try {
        await WorkKitNative.setEmbeddedPrivacyMode({ privacyMode: next });
      } catch {
        // ignore native toggle error
      }
    }
    const msg = next
      ? 'Mode Privasi aktif — riwayat & cookie tidak disimpan'
      : 'Mode Privasi dimatikan';
    showToast(msg);
    onAddLog('Smart Browser', msg, next ? 'warning' : 'info');
  };

  const handleSwitchTab = (tab: BrowserTabItem) => {
    setActiveTabId(tab.id);
    setTabsOpen(false);
    if (nativeAvailable && nativeAttachedRef.current) {
      void WorkKitNative.navigateEmbeddedBrowser({ url: tab.url });
    }
  };

  const handleNewTab = useCallback(
    (initialUrl = 'https://www.google.com') => {
      const newId = `tab_${Date.now()}_${Math.random().toString(36).slice(2, 5)}`;
      const ytId = extractYouTubeVideoId(initialUrl);
      const nextTab: BrowserTabItem = {
        id: newId,
        title: ytId ? 'YouTube Ad-Free' : initialUrl.replace(/^https?:\/\//, '').split('/')[0] || 'New Tab',
        url: initialUrl,
        history: [initialUrl],
        historyIndex: 0,
        loading: false,
        isYoutube: Boolean(ytId),
        youtubeVideoId: ytId,
        blockedAds: 0,
        blockedPopups: 0,
        blockedRedirects: 0,
        detectedMedia: ytId
          ? [
              {
                id: `yt_${ytId}`,
                url: initialUrl,
                pageUrl: initialUrl,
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
      setTabsOpen(false);
      if (nativeAvailable && nativeAttachedRef.current) {
        void WorkKitNative.navigateEmbeddedBrowser({ url: initialUrl });
      } else if (ytId) {
        void loadYouTubeContext(newId, initialUrl, ytId);
      }
    },
    [loadYouTubeContext, nativeAvailable, setActiveTabId, setTabs]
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
    if (tabs.length <= 1) return;
    const remaining = tabs.filter((t) => t.id !== tabId);
    setTabs(remaining);
    if (activeTabId === tabId) {
      setActiveTabId(remaining[0].id);
      if (nativeAvailable && nativeAttachedRef.current) {
        void WorkKitNative.navigateEmbeddedBrowser({ url: remaining[0].url });
      }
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
    ? nativeCanGoBack || Boolean(activeTab && activeTab.historyIndex > 0)
    : Boolean(activeTab && activeTab.historyIndex > 0);
  const canForward = nativeAvailable
    ? nativeCanGoForward || Boolean(activeTab && activeTab.historyIndex < activeTab.history.length - 1)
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

  return (
    <div className="min-h-screen max-w-[460px] md:max-w-[920px] xl:max-w-[1160px] mx-auto flex flex-col bg-light-surface dark:bg-dark-surface sm:border-x sm:border-light-outline-variant/60 dark:sm:border-dark-outline-variant/60 transition-colors duration-200 relative">
      {!isInOsPip && (
        <header className="sticky top-0 z-20 pt-safe bg-light-surface-container-low/95 dark:bg-dark-surface-container-low/95 backdrop-blur-md border-b border-light-outline-variant dark:border-dark-outline-variant shrink-0 relative">
          <div className="h-12 px-3 sm:px-4 flex items-center gap-1.5">
            {/* Back Arrow */}
            <button
              type="button"
              onClick={onBack}
              aria-label="Kembali ke WorkBench"
              className="inline-flex items-center justify-center w-9 h-9 rounded-md bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant text-light-on-surface dark:text-dark-on-surface hover:border-light-primary dark:hover:border-dark-primary active:scale-95 transition-all duration-150 shrink-0"
            >
              <span className="material-symbols-outlined text-[18px]" aria-hidden="true">
                arrow_back
              </span>
            </button>

            {/* Pill URL Input with SSL/Privacy Indicator & Integrated Reload */}
            <form
              onSubmit={(e) => {
                e.preventDefault();
                setQuickAccessOpen(false);
                navigateTo(addressInput, true);
                urlInputRef.current?.blur();
              }}
              className={`flex-1 min-w-0 h-9 pl-2.5 pr-1 rounded-full bg-light-surface-container dark:bg-dark-surface-container border flex items-center gap-1.5 transition-colors ${
                privacyMode
                  ? 'border-violet-500/70 dark:border-violet-400/70 focus-within:border-violet-600 dark:focus-within:border-violet-300'
                  : 'border-light-outline-variant dark:border-dark-outline-variant focus-within:border-light-primary dark:focus-within:border-dark-primary'
              }`}
            >
              <span
                className={`material-symbols-outlined text-[15px] shrink-0 ${
                  privacyMode
                    ? 'text-violet-600 dark:text-violet-400'
                    : activeTab?.isYoutube
                      ? 'text-light-primary dark:text-dark-primary'
                      : 'text-light-success dark:text-dark-success'
                }`}
                aria-hidden="true"
              >
                {privacyMode ? 'visibility_off' : activeTab?.isYoutube ? 'smart_display' : 'lock'}
              </span>
              <input
                ref={urlInputRef}
                type="text"
                aria-label="Alamat situs web atau pencarian"
                placeholder="Ketik URL atau cari di Google..."
                value={addressInput}
                onFocus={() => setQuickAccessOpen(true)}
                onChange={(e) => setAddressInput(e.target.value)}
                className="w-full min-w-0 bg-transparent border-0 p-0 font-mono text-mono-sm text-light-on-surface dark:text-dark-on-surface placeholder:text-light-on-surface-variant/75 dark:placeholder:text-dark-on-surface-variant/75 focus:ring-0 focus:outline-none"
              />
              <button
                type="button"
                onClick={handleRefresh}
                aria-label="Muat ulang halaman"
                className="inline-flex items-center justify-center w-7 h-7 rounded-full text-light-on-surface-variant dark:text-dark-on-surface-variant hover:text-light-primary dark:hover:text-dark-primary hover:bg-light-surface-container-low/70 dark:hover:bg-dark-surface-container-low/70 transition-colors shrink-0"
              >
                <span className="material-symbols-outlined text-[17px]" aria-hidden="true">
                  refresh
                </span>
              </button>
            </form>

            {/* Compact Shield Adblock Counter Badge */}
            <button
              type="button"
              id="shield-sheet-btn"
              onClick={() => {
                setMenuOpen(false);
                setShieldSheetOpen(true);
              }}
              aria-haspopup="dialog"
              aria-expanded={shieldSheetOpen}
              aria-label="Ringkasan perisai privasi"
              className={`inline-flex items-center gap-1 h-8 px-2.5 rounded-full font-label text-label-sm whitespace-nowrap transition-colors shrink-0 ${
                adShieldEnabled
                  ? 'bg-light-success-container dark:bg-dark-success-container text-light-on-success-container dark:text-dark-on-success-container'
                  : 'bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant text-light-on-surface-variant dark:text-dark-on-surface-variant'
              }`}
            >
              <span className="material-symbols-outlined text-[15px]" aria-hidden="true">
                {adShieldEnabled ? 'shield' : 'shield_locked'}
              </span>
              <span className="tabular-nums">
                {adShieldEnabled ? totalBlocked : 'Off'}
              </span>
            </button>

            {/* 3-Dot Menu & Dropdown Popover */}
            <div ref={menuContainerRef} className="relative shrink-0">
              <button
                type="button"
                id="browser-menu-btn"
                onClick={() => setMenuOpen((prev) => !prev)}
                aria-haspopup="menu"
                aria-expanded={menuOpen}
                aria-label="Menu peramban"
                className="inline-flex items-center justify-center w-9 h-9 rounded-md bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant text-light-on-surface dark:text-dark-on-surface hover:border-light-primary dark:hover:border-dark-primary active:scale-95 transition-all duration-150"
              >
                <span className="material-symbols-outlined text-[18px]" aria-hidden="true">
                  more_vert
                </span>
              </button>

              {menuOpen && (
                <div
                  role="menu"
                  aria-label="Menu peramban"
                  className="absolute right-0 top-[calc(100%+6px)] z-30 w-56 rounded-xl bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant dark:border-dark-outline-variant p-1.5 flex flex-col gap-0.5 shadow-lg"
                >
                  {onToggleTheme && (
                    <button
                      type="button"
                      role="menuitem"
                      onClick={() => {
                        onToggleTheme();
                        setMenuOpen(false);
                      }}
                      className="w-full min-h-[42px] px-2.5 rounded-lg flex items-center gap-2.5 text-left text-light-on-surface dark:text-dark-on-surface hover:bg-light-surface-container dark:hover:bg-dark-surface-container transition-colors"
                    >
                      <span
                        className="material-symbols-outlined text-[18px] text-light-primary dark:text-dark-primary shrink-0"
                        aria-hidden="true"
                      >
                        {isDark ? 'light_mode' : 'dark_mode'}
                      </span>
                      <span className="font-body text-body-md">
                        {isDark ? 'Mode Terang' : 'Mode Gelap'}
                      </span>
                    </button>
                  )}

                  <button
                    type="button"
                    role="menuitem"
                    onClick={() => {
                      setMenuOpen(false);
                      setQuickAccessOpen(true);
                      window.requestAnimationFrame(() => urlInputRef.current?.focus());
                    }}
                    className="w-full min-h-[42px] px-2.5 rounded-lg flex items-center gap-2.5 text-left text-light-on-surface dark:text-dark-on-surface hover:bg-light-surface-container dark:hover:bg-dark-surface-container transition-colors"
                  >
                    <span
                      className="material-symbols-outlined text-[18px] text-light-primary dark:text-dark-primary shrink-0"
                      aria-hidden="true"
                    >
                      add_box
                    </span>
                    <span className="font-body text-body-md">Pintasan &amp; URL</span>
                  </button>

                  <button
                    type="button"
                    role="menuitem"
                    onClick={() => {
                      setMenuOpen(false);
                      handleToggleDesktopMode();
                    }}
                    className="w-full min-h-[42px] px-2.5 rounded-lg flex items-center justify-between gap-2 text-left text-light-on-surface dark:text-dark-on-surface hover:bg-light-surface-container dark:hover:bg-dark-surface-container transition-colors"
                  >
                    <span className="flex items-center gap-2.5">
                      <span
                        className="material-symbols-outlined text-[18px] text-light-primary dark:text-dark-primary shrink-0"
                        aria-hidden="true"
                      >
                        {desktopMode ? 'desktop_windows' : 'smartphone'}
                      </span>
                      <span className="font-body text-body-md">
                        {desktopMode ? 'Mode Desktop' : 'Mode Mobile'}
                      </span>
                    </span>
                    {desktopMode && (
                      <span className="px-1.5 py-0.5 rounded-full bg-light-primary-container dark:bg-dark-primary-container text-light-primary dark:text-dark-primary font-label text-[10px]">
                        Aktif
                      </span>
                    )}
                  </button>

                  <button
                    type="button"
                    role="menuitem"
                    onClick={() => {
                      setMenuOpen(false);
                      setTabsOpen(true);
                    }}
                    className="w-full min-h-[42px] px-2.5 rounded-lg flex items-center justify-between gap-2 text-left text-light-on-surface dark:text-dark-on-surface hover:bg-light-surface-container dark:hover:bg-dark-surface-container transition-colors"
                  >
                    <span className="flex items-center gap-2.5">
                      <span
                        className="material-symbols-outlined text-[18px] text-light-primary dark:text-dark-primary shrink-0"
                        aria-hidden="true"
                      >
                        tab
                      </span>
                      <span className="font-body text-body-md">Kelola Tab</span>
                    </span>
                    <span className="px-1.5 py-0.5 rounded-full bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant font-label text-[11px] tabular-nums">
                      {tabs.length}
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
                      className="w-full min-h-[42px] px-2.5 rounded-lg flex items-center gap-2.5 text-left text-light-on-surface dark:text-dark-on-surface hover:bg-light-surface-container dark:hover:bg-dark-surface-container transition-colors"
                    >
                      <span
                        className="material-symbols-outlined text-[18px] text-light-primary dark:text-dark-primary shrink-0"
                        aria-hidden="true"
                      >
                        picture_in_picture_alt
                      </span>
                      <span className="font-body text-body-md">Mode Picture-in-Picture</span>
                    </button>
                  )}

                  <button
                    type="button"
                    role="menuitem"
                    onClick={() => {
                      setMenuOpen(false);
                      void handleTogglePrivacyMode();
                    }}
                    className="w-full min-h-[42px] px-2.5 rounded-lg flex items-center justify-between gap-2 text-left text-light-on-surface dark:text-dark-on-surface hover:bg-light-surface-container dark:hover:bg-dark-surface-container transition-colors"
                  >
                    <span className="flex items-center gap-2.5">
                      <span
                        className="material-symbols-outlined text-[18px] text-violet-600 dark:text-violet-400 shrink-0"
                        aria-hidden="true"
                      >
                        visibility_off
                      </span>
                      <span className="font-body text-body-md">Mode Privasi</span>
                    </span>
                    <span
                      className={`px-1.5 py-0.5 rounded-full font-label text-[10px] ${
                        privacyMode
                          ? 'bg-violet-600/15 dark:bg-violet-400/20 text-violet-700 dark:text-violet-300'
                          : 'bg-light-surface-container dark:bg-dark-surface-container text-light-on-surface-variant dark:text-dark-on-surface-variant'
                      }`}
                    >
                      {privacyMode ? 'Aktif' : 'Off'}
                    </span>
                  </button>

                  <button
                    type="button"
                    role="menuitem"
                    onClick={() => handleOpenHistorySheet('history')}
                    className="w-full min-h-[42px] px-2.5 rounded-lg flex items-center justify-between gap-2 text-left text-light-on-surface dark:text-dark-on-surface hover:bg-light-surface-container dark:hover:bg-dark-surface-container transition-colors"
                  >
                    <span className="flex items-center gap-2.5">
                      <span
                        className="material-symbols-outlined text-[18px] text-light-primary dark:text-dark-primary shrink-0"
                        aria-hidden="true"
                      >
                        history
                      </span>
                      <span className="font-body text-body-md">Riwayat &amp; Cookie</span>
                    </span>
                    <span className="px-1.5 py-0.5 rounded-full bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant font-label text-[11px] tabular-nums">
                      {historyEntries.length}
                    </span>
                  </button>

                  <button
                    type="button"
                    role="menuitem"
                    onClick={() => {
                      setMenuOpen(false);
                      setShieldSheetOpen(true);
                    }}
                    className="w-full min-h-[42px] px-2.5 rounded-lg flex items-center gap-2.5 text-left text-light-on-surface dark:text-dark-on-surface hover:bg-light-surface-container dark:hover:bg-dark-surface-container transition-colors"
                  >
                    <span
                      className="material-symbols-outlined text-[18px] text-light-success dark:text-dark-success shrink-0"
                      aria-hidden="true"
                    >
                      verified_user
                    </span>
                    <span className="font-body text-body-md">Statistik Perisai</span>
                  </button>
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
                    ? 'bg-violet-600 dark:bg-violet-400'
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
          <div className="px-3 py-1.5 bg-violet-950/90 dark:bg-violet-950/80 border-b border-violet-500/40 text-violet-100 flex items-center justify-between gap-2 shrink-0">
            <div className="flex items-center gap-1.5 min-w-0">
              <span className="material-symbols-outlined text-[15px] text-violet-300 shrink-0" aria-hidden="true">
                visibility_off
              </span>
              <span className="font-label text-[11px] truncate">
                Mode Privasi Aktif · Riwayat &amp; Cookie tidak disimpan
              </span>
            </div>
            <button
              type="button"
              onClick={() => void handleTogglePrivacyMode()}
              className="px-2 py-0.5 rounded bg-violet-500/30 hover:bg-violet-500/50 text-violet-50 font-label text-[10px] whitespace-nowrap shrink-0 transition-colors"
            >
              Matikan
            </button>
          </div>
        )}

        {/* Collapsible Quick-Access Shortcuts (Shown on URL focus or menu action) */}
        {!isInOsPip && quickAccessOpen && (
          <div className="px-4 py-3 bg-light-surface-container-low dark:bg-dark-surface-container-low border-b border-light-outline-variant dark:border-dark-outline-variant flex flex-col gap-2.5 shrink-0">
            <div className="flex items-center justify-between gap-2">
              <span className="font-label text-label-sm uppercase text-light-on-surface-variant dark:text-dark-on-surface-variant">
                Pintasan Cepat
              </span>
              <button
                type="button"
                onClick={() => setQuickAccessOpen(false)}
                className="font-label text-label-sm text-light-primary dark:text-dark-primary px-2 py-1 rounded-md hover:bg-light-surface-container dark:hover:bg-dark-surface-container transition-colors"
              >
                Tutup
              </button>
            </div>
            <div
              className="flex items-center gap-2 overflow-x-auto no-scrollbar"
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
                    className={`inline-flex items-center gap-1.5 min-h-[40px] px-3 rounded-full border font-label text-label-sm whitespace-nowrap shrink-0 transition-colors ${
                      isActiveSite
                        ? 'bg-light-primary-container dark:bg-dark-secondary-container border-light-primary dark:border-dark-primary text-light-on-primary-container dark:text-dark-on-secondary-container'
                        : 'bg-light-surface-container dark:bg-dark-surface-container border-light-outline-variant dark:border-dark-outline-variant text-light-on-surface dark:text-dark-on-surface hover:border-light-primary dark:hover:border-dark-primary'
                    }`}
                  >
                    <span
                      className={`material-symbols-outlined text-[16px] ${
                        isActiveSite ? '' : 'text-light-primary dark:text-dark-primary'
                      }`}
                      aria-hidden="true"
                    >
                      {bm.icon}
                    </span>
                    <span>{bm.label}</span>
                  </button>
                );
              })}

              <button
                type="button"
                onClick={() => {
                  handleToggleDesktopMode();
                  setQuickAccessOpen(false);
                }}
                aria-pressed={desktopMode}
                className={`inline-flex items-center gap-1.5 min-h-[40px] px-3 rounded-full border font-label text-label-sm whitespace-nowrap shrink-0 transition-colors ${
                  desktopMode
                    ? 'bg-light-primary-container dark:bg-dark-secondary-container border-light-primary dark:border-dark-primary text-light-on-primary-container dark:text-dark-on-secondary-container'
                    : 'bg-light-surface-container dark:bg-dark-surface-container border-light-outline-variant dark:border-dark-outline-variant text-light-on-surface dark:text-dark-on-surface hover:border-light-primary dark:hover:border-dark-primary'
                }`}
              >
                <span className="material-symbols-outlined text-[16px]" aria-hidden="true">
                  {desktopMode ? 'desktop_windows' : 'smartphone'}
                </span>
                <span>{desktopMode ? 'Mode Desktop' : 'Mode Mobile'}</span>
              </button>

              <button
                type="button"
                onClick={() => {
                  void handleTogglePrivacyMode();
                  setQuickAccessOpen(false);
                }}
                aria-pressed={privacyMode}
                className={`inline-flex items-center gap-1.5 min-h-[40px] px-3 rounded-full border font-label text-label-sm whitespace-nowrap shrink-0 transition-colors ${
                  privacyMode
                    ? 'bg-violet-600/15 dark:bg-violet-500/25 border-violet-500 text-violet-700 dark:text-violet-300'
                    : 'bg-light-surface-container dark:bg-dark-surface-container border-light-outline-variant dark:border-dark-outline-variant text-light-on-surface dark:text-dark-on-surface hover:border-light-primary dark:hover:border-dark-primary'
                }`}
              >
                <span className="material-symbols-outlined text-[16px]" aria-hidden="true">
                  visibility_off
                </span>
                <span>{privacyMode ? 'Privasi Aktif' : 'Mode Privasi'}</span>
              </button>

              <button
                type="button"
                onClick={() => handleOpenHistorySheet('history')}
                className="inline-flex items-center gap-1.5 min-h-[40px] px-3 rounded-full border bg-light-surface-container dark:bg-dark-surface-container border-light-outline-variant dark:border-dark-outline-variant text-light-on-surface dark:text-dark-on-surface hover:border-light-primary dark:hover:border-dark-primary font-label text-label-sm whitespace-nowrap shrink-0 transition-colors"
              >
                <span className="material-symbols-outlined text-[16px] text-light-primary dark:text-dark-primary" aria-hidden="true">
                  history
                </span>
                <span>Riwayat &amp; Cookie</span>
              </button>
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

      {/* Slim Bottom Browser Bar (Back, Forward, Video Sniffer, Tabs, Home) */}
      {!isInOsPip && (
        <nav
          aria-label="Kontrol peramban"
          className="sticky bottom-0 z-20 pb-safe bg-light-surface-container-low/95 dark:bg-dark-surface-container-low/95 backdrop-blur-md border-t border-light-outline-variant dark:border-dark-outline-variant px-4 py-1"
        >
          <div className="grid grid-cols-5 gap-1 items-center">
            <button
              type="button"
              onClick={handleGoBackHistory}
              disabled={!canBack}
              aria-label="Halaman sebelumnya"
              className="min-h-[44px] inline-flex items-center justify-center rounded-md text-light-on-surface dark:text-dark-on-surface hover:bg-light-surface-container dark:hover:bg-dark-surface-container disabled:opacity-40 disabled:cursor-not-allowed transition-colors"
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
              className="min-h-[44px] inline-flex items-center justify-center rounded-md text-light-on-surface dark:text-dark-on-surface hover:bg-light-surface-container dark:hover:bg-dark-surface-container disabled:opacity-40 disabled:cursor-not-allowed transition-colors"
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
              className="min-h-[44px] inline-flex items-center justify-center rounded-md text-light-primary dark:text-dark-primary hover:bg-light-surface-container dark:hover:bg-dark-surface-container transition-colors relative"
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
              onClick={() => setTabsOpen(true)}
              aria-label={`${tabs.length} tab terbuka`}
              className="min-h-[44px] inline-flex items-center justify-center rounded-md text-light-on-surface dark:text-dark-on-surface hover:bg-light-surface-container dark:hover:bg-dark-surface-container transition-colors"
            >
              <span className="inline-flex items-center justify-center w-5 h-5 rounded-sm border-2 border-light-on-surface dark:border-dark-on-surface font-label text-[11px] leading-none tabular-nums">
                {tabs.length}
              </span>
            </button>

            <button
              type="button"
              onClick={onBack}
              aria-label="Beranda WorkBench"
              className="min-h-[44px] inline-flex items-center justify-center rounded-md text-light-on-surface dark:text-dark-on-surface hover:bg-light-surface-container dark:hover:bg-dark-surface-container transition-colors"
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
                handleNewTab(target);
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

      {/* Tab Manager Sheet */}
      {tabsOpen && (
        <div className="fixed inset-0 z-50 flex items-end sm:items-center justify-center bg-black/60 p-0 sm:p-4 backdrop-blur-xs">
          <div className="w-full max-w-[440px] max-h-[80vh] overflow-y-auto rounded-t-2xl sm:rounded-xl bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant dark:border-dark-outline-variant p-4 pb-[calc(1rem+env(safe-area-inset-bottom,0px))] flex flex-col gap-4">
            <div className="flex items-center justify-between border-b border-light-outline-variant dark:border-dark-outline-variant pb-3">
              <h2 className="font-headline text-headline-md text-light-on-surface dark:text-dark-on-surface">
                Tab Manager ({tabs.length})
              </h2>
              <div className="flex items-center gap-gutter-xs">
                <button
                  type="button"
                  onClick={() => handleNewTab('https://www.google.com')}
                  className="inline-flex items-center gap-1 min-h-[44px] px-gutter-md rounded-md bg-light-primary dark:bg-dark-primary text-light-on-primary dark:text-dark-on-primary font-label text-label-sm"
                >
                  <span className="material-symbols-outlined text-[16px]">add</span>
                  <span>Tab Baru</span>
                </button>
                <button
                  type="button"
                  onClick={() => setTabsOpen(false)}
                  aria-label="Tutup tab manager"
                  className="w-11 h-11 rounded-md bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant inline-flex items-center justify-center"
                >
                  <span className="material-symbols-outlined text-[20px]">close</span>
                </button>
              </div>
            </div>

            <div className="flex flex-col gap-gutter-sm">
              {tabs.map((t) => {
                const isCurrent = t.id === activeTab?.id;
                return (
                  <div
                    key={t.id}
                    className={`flex items-center justify-between gap-gutter-sm p-gutter-sm rounded-md border ${
                      isCurrent
                        ? 'bg-light-primary-container/40 dark:bg-dark-secondary-container/60 border-light-primary dark:border-dark-primary'
                        : 'bg-light-surface-container dark:bg-dark-surface-container border-light-outline-variant dark:border-dark-outline-variant'
                    }`}
                  >
                    <button
                      type="button"
                      onClick={() => handleSwitchTab(t)}
                      className="flex-1 min-w-0 text-left flex flex-col gap-0.5"
                    >
                      <span className="font-title text-body-md font-semibold text-light-on-surface dark:text-dark-on-surface truncate">
                        {t.title || 'New Tab'}
                      </span>
                      <span className="font-mono text-[11px] text-light-on-surface-variant dark:text-dark-on-surface-variant truncate">
                        {t.url}
                      </span>
                    </button>
                    {tabs.length > 1 && (
                      <button
                        type="button"
                        onClick={() => handleCloseTab(t.id)}
                        aria-label="Tutup tab"
                        className="w-10 h-10 rounded-md inline-flex items-center justify-center text-light-on-surface-variant hover:text-light-error"
                      >
                        <span className="material-symbols-outlined text-[18px]">close</span>
                      </button>
                    )}
                  </div>
                );
              })}
            </div>
          </div>
        </div>
      )}

      {/* History, Cookie & Privacy Manager Sheet */}
      {historySheetOpen && (
        <div
          role="dialog"
          aria-modal="true"
          aria-labelledby="history-sheet-title"
          onClick={(e) => {
            if (e.target === e.currentTarget) setHistorySheetOpen(false);
          }}
          className="fixed inset-0 z-50 flex items-end sm:items-center justify-center bg-black/60 p-0 sm:p-4 backdrop-blur-xs"
        >
          <div className="w-full max-w-[460px] max-h-[90dvh] sm:max-h-[82vh] overflow-hidden rounded-t-2xl sm:rounded-xl bg-light-surface-container-low dark:bg-dark-surface-container-low border-t sm:border border-light-outline-variant dark:border-dark-outline-variant p-4 pb-[calc(1rem+env(safe-area-inset-bottom,0px))] flex flex-col gap-3">
            <div className="w-10 h-1 rounded-full bg-light-outline-variant dark:bg-dark-outline-variant mx-auto sm:hidden shrink-0" aria-hidden="true" />

            {/* Header */}
            <div className="flex items-center justify-between gap-gutter-sm shrink-0">
              <div className="flex items-center gap-2 min-w-0">
                <span className="material-symbols-outlined text-[22px] text-light-primary dark:text-dark-primary shrink-0" aria-hidden="true">
                  {historyTab === 'history' ? 'history' : 'cookie'}
                </span>
                <h2
                  id="history-sheet-title"
                  className="font-headline text-headline-md text-light-on-surface dark:text-dark-on-surface truncate"
                >
                  Riwayat, Cookie &amp; Privasi
                </h2>
              </div>
              <button
                type="button"
                onClick={() => setHistorySheetOpen(false)}
                aria-label="Tutup pengelola riwayat dan cookie"
                className="inline-flex items-center justify-center w-10 h-10 rounded-md bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant text-light-on-surface-variant dark:text-dark-on-surface-variant shrink-0"
              >
                <span className="material-symbols-outlined text-[20px]" aria-hidden="true">
                  close
                </span>
              </button>
            </div>

            {/* In-Sheet Privacy Mode Toggle Card */}
            <div className="p-2.5 rounded-lg bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant flex items-center justify-between gap-3 shrink-0">
              <div className="flex items-center gap-2.5 min-w-0">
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
                <div className="min-w-0">
                  <p className="font-title text-body-md font-semibold text-light-on-surface dark:text-dark-on-surface">
                    Mode Privasi
                  </p>
                  <p className="font-body text-[11px] text-light-on-surface-variant dark:text-dark-on-surface-variant truncate">
                    {privacyMode
                      ? 'Aktif · Tidak menyimpan riwayat, cookie & cache'
                      : 'Nonaktif · Riwayat & cookie disimpan normal'}
                  </p>
                </div>
              </div>
              <button
                type="button"
                role="switch"
                aria-checked={privacyMode}
                onClick={() => void handleTogglePrivacyMode()}
                className={`min-h-[34px] px-3 rounded-full font-label text-label-sm whitespace-nowrap shrink-0 transition-colors ${
                  privacyMode
                    ? 'bg-violet-600 dark:bg-violet-500 text-white'
                    : 'bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant dark:border-dark-outline-variant text-light-on-surface dark:text-dark-on-surface'
                }`}
              >
                {privacyMode ? 'Aktif' : 'Aktifkan'}
              </button>
            </div>

            {/* Segmented Tab Switcher */}
            <div className="grid grid-cols-2 gap-1 p-1 rounded-lg bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant shrink-0">
              <button
                type="button"
                onClick={() => setHistoryTab('history')}
                className={`min-h-[36px] rounded-md font-label text-label-sm transition-colors ${
                  historyTab === 'history'
                    ? 'bg-light-primary dark:bg-dark-primary text-light-on-primary dark:text-dark-on-primary'
                    : 'text-light-on-surface-variant dark:text-dark-on-surface-variant hover:text-light-on-surface dark:hover:text-dark-on-surface'
                }`}
              >
                Riwayat ({historyEntries.length})
              </button>
              <button
                type="button"
                onClick={() => {
                  setHistoryTab('cookies');
                  void refreshCookieSummary();
                }}
                className={`min-h-[36px] rounded-md font-label text-label-sm transition-colors ${
                  historyTab === 'cookies'
                    ? 'bg-light-primary dark:bg-dark-primary text-light-on-primary dark:text-dark-on-primary'
                    : 'text-light-on-surface-variant dark:text-dark-on-surface-variant hover:text-light-on-surface dark:hover:text-dark-on-surface'
                }`}
              >
                Cookie &amp; Data ({cookieSummary.domains.length})
              </button>
            </div>

            {historyTab === 'history' ? (
              <>
                <div className="flex items-center gap-2 shrink-0">
                  <div className="flex-1 min-w-0 h-10 px-2.5 rounded-md bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant focus-within:border-light-primary dark:focus-within:border-dark-primary flex items-center gap-2">
                    <span className="material-symbols-outlined text-[18px] text-light-on-surface-variant dark:text-dark-on-surface-variant shrink-0">
                      search
                    </span>
                    <input
                      type="text"
                      value={historySearch}
                      onChange={(e) => setHistorySearch(e.target.value)}
                      placeholder="Cari judul, URL, atau domain..."
                      aria-label="Cari riwayat penelusuran"
                      className="w-full min-w-0 bg-transparent border-0 p-0 font-body text-body-sm text-light-on-surface dark:text-dark-on-surface placeholder:text-light-on-surface-variant/70 dark:placeholder:text-dark-on-surface-variant/70 focus:ring-0 focus:outline-none"
                    />
                    {historySearch && (
                      <button
                        type="button"
                        onClick={() => setHistorySearch('')}
                        aria-label="Bersihkan pencarian riwayat"
                        className="text-light-on-surface-variant dark:text-dark-on-surface-variant"
                      >
                        <span className="material-symbols-outlined text-[16px]">close</span>
                      </button>
                    )}
                  </div>
                  <button
                    type="button"
                    disabled={historyEntries.length === 0}
                    onClick={handleClearAllHistory}
                    className="h-10 px-3 rounded-md bg-light-error-container/70 dark:bg-dark-error-container/50 text-light-error dark:text-dark-error font-label text-label-sm whitespace-nowrap shrink-0 disabled:opacity-40"
                  >
                    Hapus Semua
                  </button>
                </div>

                <div className="flex-1 min-h-0 overflow-y-auto overscroll-contain flex flex-col gap-2 pr-0.5">
                  {filteredHistoryEntries.length === 0 ? (
                    <div className="py-10 px-4 text-center flex flex-col items-center gap-2 text-light-on-surface-variant dark:text-dark-on-surface-variant">
                      <span className="material-symbols-outlined text-[30px] opacity-70">
                        history_toggle_off
                      </span>
                      <p className="font-body text-body-sm">
                        {historyEntries.length === 0
                          ? 'Belum ada riwayat penelusuran tersimpan.'
                          : 'Tidak ada riwayat yang cocok dengan pencarian.'}
                      </p>
                    </div>
                  ) : (
                    filteredHistoryEntries.map((entry) => (
                      <div
                        key={entry.id}
                        className="shrink-0 p-2.5 rounded-md bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant flex items-center justify-between gap-2"
                      >
                        <button
                          type="button"
                          onClick={() => {
                            setHistorySheetOpen(false);
                            navigateTo(entry.url, true);
                          }}
                          className="flex-1 min-w-0 text-left flex flex-col gap-0.5"
                        >
                          <div className="flex items-center justify-between gap-2">
                            <span className="font-title text-body-sm font-semibold text-light-on-surface dark:text-dark-on-surface truncate">
                              {entry.title}
                            </span>
                            <span className="font-mono text-[10px] text-light-on-surface-variant dark:text-dark-on-surface-variant whitespace-nowrap shrink-0">
                              {formatVisitedTime(entry.visitedAt)}
                            </span>
                          </div>
                          <span className="font-mono text-[11px] text-light-on-surface-variant dark:text-dark-on-surface-variant truncate">
                            {entry.url}
                          </span>
                        </button>
                        <button
                          type="button"
                          onClick={() => handleDeleteHistoryItem(entry.id)}
                          aria-label={`Hapus riwayat ${entry.title}`}
                          className="w-9 h-9 rounded-md inline-flex items-center justify-center text-light-on-surface-variant hover:text-light-error dark:hover:text-dark-error shrink-0"
                        >
                          <span className="material-symbols-outlined text-[18px]">delete</span>
                        </button>
                      </div>
                    ))
                  )}
                </div>
              </>
            ) : (
              <>
                <div className="grid grid-cols-2 gap-2 shrink-0">
                  <button
                    type="button"
                    onClick={() => void handleClearCookies()}
                    disabled={!cookieSummary.hasCookies && cookieSummary.domains.length === 0}
                    className="min-h-[40px] px-3 rounded-md bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant hover:border-light-error dark:hover:border-dark-error text-light-error dark:text-dark-error font-label text-label-sm inline-flex items-center justify-center gap-1.5 disabled:opacity-40"
                  >
                    <span className="material-symbols-outlined text-[16px]">cookie_off</span>
                    <span>Hapus Semua Cookie</span>
                  </button>
                  <button
                    type="button"
                    onClick={() => void handleClearSiteData()}
                    className="min-h-[40px] px-3 rounded-md bg-light-error-container/70 dark:bg-dark-error-container/50 text-light-error dark:text-dark-error font-label text-label-sm inline-flex items-center justify-center gap-1.5"
                  >
                    <span className="material-symbols-outlined text-[16px]">cleaning_services</span>
                    <span>Hapus Cache &amp; Data</span>
                  </button>
                </div>

                <div className="flex items-center justify-between text-light-on-surface-variant dark:text-dark-on-surface-variant shrink-0">
                  <span className="font-body text-[12px]">
                    {privacyMode
                      ? 'Cookie diblokir selama Mode Privasi aktif'
                      : cookieSummary.hasCookies
                        ? `${cookieSummary.domains.length} domain menyimpan cookie`
                        : 'Tidak ada cookie terdeteksi'}
                  </span>
                  <button
                    type="button"
                    onClick={() => void refreshCookieSummary()}
                    className="font-label text-label-sm text-light-primary dark:text-dark-primary inline-flex items-center gap-1"
                  >
                    <span className="material-symbols-outlined text-[15px]">refresh</span>
                    <span>Segarkan</span>
                  </button>
                </div>

                <div className="flex-1 min-h-0 overflow-y-auto overscroll-contain flex flex-col gap-2 pr-0.5">
                  {cookieSummary.loading ? (
                    <div className="py-10 text-center font-body text-body-sm text-light-on-surface-variant dark:text-dark-on-surface-variant">
                      Memeriksa cookie tersimpan...
                    </div>
                  ) : cookieSummary.domains.length === 0 ? (
                    <div className="py-10 px-4 text-center flex flex-col items-center gap-2 text-light-on-surface-variant dark:text-dark-on-surface-variant">
                      <span className="material-symbols-outlined text-[30px] opacity-70">
                        cookie
                      </span>
                      <p className="font-body text-body-sm">
                        {cookieSummary.hasCookies
                          ? 'Ada cookie aktif di WebView dari domain lain. Gunakan "Hapus Semua Cookie" untuk membersihkannya.'
                          : 'Belum ada cookie domain yang terdeteksi.'}
                      </p>
                    </div>
                  ) : (
                    cookieSummary.domains.map((item) => (
                      <div
                        key={item.domain}
                        className="shrink-0 p-2.5 rounded-md bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant flex items-center justify-between gap-2"
                      >
                        <div className="min-w-0 flex-1 flex flex-col gap-0.5">
                          <div className="flex items-center gap-2">
                            <span className="font-title text-body-sm font-semibold text-light-on-surface dark:text-dark-on-surface truncate">
                              {item.domain}
                            </span>
                            <span className="px-1.5 py-0.5 rounded-full bg-light-primary-container dark:bg-dark-primary-container text-light-primary dark:text-dark-primary font-label text-[10px] tabular-nums shrink-0">
                              {item.cookieCount} cookie
                            </span>
                          </div>
                          {item.preview && (
                            <span className="font-mono text-[11px] text-light-on-surface-variant dark:text-dark-on-surface-variant truncate">
                              {item.preview}
                            </span>
                          )}
                        </div>
                        <button
                          type="button"
                          onClick={() => void handleClearCookies(item.domain)}
                          aria-label={`Hapus cookie untuk ${item.domain}`}
                          className="w-9 h-9 rounded-md inline-flex items-center justify-center text-light-on-surface-variant hover:text-light-error dark:hover:text-dark-error shrink-0"
                        >
                          <span className="material-symbols-outlined text-[18px]">delete</span>
                        </button>
                      </div>
                    ))
                  )}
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
                <span className="font-label text-label-sm uppercase text-light-on-surface-variant dark:text-dark-on-surface-variant">
                  Stream Sumber ({activeTab.detectedMedia.length})
                </span>
                <div className="flex flex-col gap-1.5 max-h-36 overflow-y-auto">
                  {activeTab.detectedMedia.map((m) => (
                    <button
                      key={m.id}
                      type="button"
                      onClick={() => setSelectedMediaId(m.id)}
                      className={`p-2 rounded border text-left flex items-center justify-between gap-2 ${
                        (selectedMediaId || activeTab.detectedMedia[0].id) === m.id
                          ? 'border-light-primary dark:border-dark-primary bg-light-primary-container/40 dark:bg-dark-secondary-container/60'
                          : 'border-light-outline-variant dark:border-dark-outline-variant bg-light-surface-container dark:bg-dark-surface-container'
                      }`}
                    >
                      <div className="min-w-0">
                        <p className="font-body text-body-sm font-medium truncate">{m.title}</p>
                        <p className="font-mono text-[10px] text-light-on-surface-variant dark:text-dark-on-surface-variant truncate">
                          {m.url}
                        </p>
                      </div>
                      <span className="font-mono text-[10px] uppercase px-1.5 py-0.5 rounded bg-light-surface-container-low dark:bg-dark-surface-container-low shrink-0">
                        {m.kind}
                      </span>
                    </button>
                  ))}
                </div>
              </div>
            )}

            <div className="space-y-1.5">
              <span className="font-label text-label-sm uppercase text-light-on-surface-variant dark:text-dark-on-surface-variant">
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
    </div>
  );
};
