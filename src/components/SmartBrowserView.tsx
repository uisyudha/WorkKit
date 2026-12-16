import React, { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { TopBar } from './TopBar';
import {
  AppLogEntry,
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
  onSendToDownloadManager: (payload: SmartBrowserDownloadPayload) => void;
  onAddLog: (module: AppLogEntry['module'], message: string, level?: AppLogEntry['level']) => void;
}

const BOOKMARKS = [
  {
    label: 'YouTube Ad-Free',
    url: 'https://www.youtube.com/watch?v=jfKfPfyJRdk',
    icon: 'smart_display',
    note: 'Lo-fi Radio · Background & PiP',
  },
  {
    label: 'Big Buck Bunny (MP4)',
    url: 'https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/BigBuckBunny.mp4',
    icon: 'movie',
    note: 'Direct MP4 Sniffer Test',
  },
  {
    label: 'HLS Stream Test (.m3u8)',
    url: 'https://test-streams.mux.dev/x36xhzz/x36xhzz.m3u8',
    icon: 'live_tv',
    note: 'Adaptive .m3u8 Sniffer',
  },
  {
    label: 'Cari di Web (DDG)',
    url: 'https://html.duckduckgo.com/html/',
    icon: 'travel_explore',
    note: 'Clean HTML Search',
  },
];

const RESOLUTION_PRESETS = [
  { id: 'mp4-1080', label: 'MP4 1080p Full HD', quality: '1080p', mode: 'mp4' as const, ext: 'mp4' },
  { id: 'mp4-720', label: 'MP4 720p HD', quality: '720p', mode: 'mp4' as const, ext: 'mp4' },
  { id: 'mp4-480', label: 'MP4 480p SD', quality: '480p', mode: 'mp4' as const, ext: 'mp4' },
  { id: 'mp3-192', label: 'MP3 Audio (192 kbps)', quality: '192kbps MP3', mode: 'mp3' as const, ext: 'mp3' },
];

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
  onSendToDownloadManager,
  onAddLog,
}) => {
  const activeTab = useMemo(
    () => tabs.find((t) => t.id === activeTabId) ?? tabs[0],
    [tabs, activeTabId]
  );

  const [addressInput, setAddressInput] = useState(activeTab?.url || '');
  const [tabsOpen, setTabsOpen] = useState(false);
  const [downloadModalOpen, setDownloadModalOpen] = useState(false);
  const [selectedMediaId, setSelectedMediaId] = useState<string>('');
  const [selectedPresetId, setSelectedPresetId] = useState<string>('mp4-720');
  const [toastMsg, setToastMsg] = useState<string | null>(null);
  const [iframeRefreshKey, setIframeRefreshKey] = useState(0);

  const inlineYtIframeRef = useRef<HTMLIFrameElement | null>(null);
  const toastTimerRef = useRef<number | null>(null);
  const apiBase = settings.apiBaseUrl ? settings.apiBaseUrl.trim().replace(/\/+$/, '') : '';
  const nativeAvailable = isNativeBridgeAvailable();

  const showToast = useCallback((msg: string) => {
    setToastMsg(msg);
    if (toastTimerRef.current !== null) {
      window.clearTimeout(toastTimerRef.current);
    }
    toastTimerRef.current = window.setTimeout(() => {
      setToastMsg(null);
      toastTimerRef.current = null;
    }, 3200);
  }, []);

  useEffect(() => {
    if (activeTab) {
      setAddressInput(activeTab.url);
    }
  }, [activeTab?.id, activeTab?.url]);

  // Restore inline mode when returning to Smart Browser while a YouTube video is active on this tab
  useEffect(() => {
    if (
      activeTab?.isYoutube &&
      activeTab.youtubeVideoId &&
      youtubeSession.active &&
      youtubeSession.videoId === activeTab.youtubeVideoId &&
      youtubeSession.mode !== 'inline'
    ) {
      // Keep PiP or inline according to user choice; do not overwrite user minimize unless requested
    }
  }, [activeTab, youtubeSession]);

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
          qualityLabel: kind === 'm3u8' ? 'HLS Adaptive' : kind === 'youtube' ? 'YouTube Stream' : kind.toUpperCase(),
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
      } catch {
        // Fallback oEmbed client-side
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
      registerSniffedMedia(tabId, url, 'video/mp4', title);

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
    },
    [apiBase, registerSniffedMedia, setYoutubeSession, updateTab]
  );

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
        const nextHistory = pushHistory
          ? [...t.history.slice(0, t.historyIndex + 1), normalized]
          : t.history;
        const nextIndex = pushHistory ? nextHistory.length - 1 : t.historyIndex;
        return {
          ...t,
          url: normalized,
          title: isYt ? 'YouTube Ad-Free' : normalized.replace(/^https?:\/\//, '').split('/')[0],
          history: nextHistory,
          historyIndex: nextIndex,
          loading: !isYt && mediaKind !== 'mp4' && mediaKind !== 'm3u8' && mediaKind !== 'webm',
          isYoutube: isYt && Boolean(ytId),
          youtubeVideoId: ytId,
          detectedMedia: [],
          lastError: null,
        };
      });
      setAddressInput(normalized);
      setIframeRefreshKey((k) => k + 1);

      if (isYt && ytId) {
        void loadYouTubeContext(activeTab.id, normalized, ytId);
        onAddLog('Smart Browser', `YouTube Ad-Free mode active: ${ytId}`, 'info');
      } else if (mediaKind && mediaKind !== 'youtube') {
        registerSniffedMedia(activeTab.id, normalized);
        onAddLog('Smart Browser', `Direct stream detected (${mediaKind.toUpperCase()}): ${normalized}`, 'success');
      } else {
        onAddLog('Smart Browser', `Navigating to ${normalized}`, 'info');
      }
    },
    [
      activeTab,
      adShieldEnabled,
      loadYouTubeContext,
      onAddLog,
      registerSniffedMedia,
      showToast,
      updateTab,
    ]
  );

  // Sync YouTube inline iframe playback state + visibility background guard
  useEffect(() => {
    if (!activeTab?.isYoutube || !youtubeSession.active || youtubeSession.mode !== 'inline') return;
    try {
      const cmd = youtubeSession.isPlaying ? 'playVideo' : 'pauseVideo';
      inlineYtIframeRef.current?.contentWindow?.postMessage(
        JSON.stringify({ event: 'command', func: cmd, args: [] }),
        '*'
      );
    } catch {
      // ignore postMessage errors
    }
  }, [activeTab?.isYoutube, youtubeSession.active, youtubeSession.mode, youtubeSession.isPlaying]);

  // Listen to Shield & Video Sniffer postMessages from proxied webpage iframe
  useEffect(() => {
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
        finalUrl?: string;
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
          showToast('1 pop-up / tab liar diblokir oleh AdShield');
          onAddLog('Smart Browser', `Popup blocked: ${payload.url || 'unknown'}`, 'info');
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
          break;
        }
        case 'WB_PAGE_META': {
          updateTab(activeTab.id, (t) => ({
            ...t,
            loading: false,
            title: payload.title || t.title,
          }));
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
  }, [activeTab, navigateTo, onAddLog, registerSniffedMedia, showToast, updateTab]);

  // Listen to native Android SmartBrowser events if invoked
  useEffect(() => {
    if (!nativeAvailable || !activeTab) return;
    let mounted = true;
    const handles: Array<{ remove: () => Promise<void> }> = [];
    void WorkKitNative.addListener('smartBrowserEvent', (ev) => {
      if (!mounted) return;
      if (ev.type === 'blocked_intent') {
        updateTab(activeTab.id, (t) => ({
          ...t,
          blockedRedirects: t.blockedRedirects + 1,
        }));
        const msg = `1 upaya buka aplikasi eksternal (${ev.detail || 'app'}) diblokir`;
        showToast(msg);
        onAddLog('Smart Browser', msg, 'warning');
      } else if (ev.type === 'blocked_ad') {
        updateTab(activeTab.id, (t) => ({
          ...t,
          blockedAds: t.blockedAds + 1,
        }));
      } else if (ev.type === 'blocked_popup') {
        updateTab(activeTab.id, (t) => ({
          ...t,
          blockedPopups: t.blockedPopups + 1,
        }));
      } else if (ev.type === 'media_detected' && ev.url) {
        registerSniffedMedia(activeTab.id, ev.url, ev.mimeType, ev.title);
      } else if (ev.type === 'page_loaded' && ev.url) {
        updateTab(activeTab.id, (t) => ({
          ...t,
          url: ev.url || t.url,
          title: ev.title || t.title,
          loading: false,
        }));
      }
    }).then((h) => handles.push(h));

    return () => {
      mounted = false;
      handles.forEach((h) => void h.remove());
    };
  }, [activeTab, nativeAvailable, onAddLog, registerSniffedMedia, showToast, updateTab]);

  const handleGoBackHistory = () => {
    if (!activeTab || activeTab.historyIndex <= 0) return;
    const nextIdx = activeTab.historyIndex - 1;
    const target = activeTab.history[nextIdx];
    updateTab(activeTab.id, (t) => ({
      ...t,
      historyIndex: nextIdx,
    }));
    navigateTo(target, false);
  };

  const handleGoForwardHistory = () => {
    if (!activeTab || activeTab.historyIndex >= activeTab.history.length - 1) return;
    const nextIdx = activeTab.historyIndex + 1;
    const target = activeTab.history[nextIdx];
    updateTab(activeTab.id, (t) => ({
      ...t,
      historyIndex: nextIdx,
    }));
    navigateTo(target, false);
  };

  const handleNewTab = (initialUrl = 'https://www.youtube.com/watch?v=jfKfPfyJRdk') => {
    const newId = `tab_${Date.now()}_${Math.random().toString(36).slice(2, 5)}`;
    const ytId = extractYouTubeVideoId(initialUrl);
    const nextTab: BrowserTabItem = {
      id: newId,
      title: ytId ? 'YouTube Ad-Free' : 'New Tab',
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
    if (ytId) {
      void loadYouTubeContext(newId, initialUrl, ytId);
    }
  };

  const handleCloseTab = (tabId: string) => {
    if (tabs.length <= 1) return;
    const remaining = tabs.filter((t) => t.id !== tabId);
    setTabs(remaining);
    if (activeTabId === tabId) {
      setActiveTabId(remaining[0].id);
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

  const handleOpenNativeWebView = async () => {
    if (!activeTab || !nativeAvailable) return;
    try {
      const res = await WorkKitNative.openSmartBrowser({
        url: activeTab.url,
        adShield: adShieldEnabled,
      });
      if (res.finalUrl) {
        navigateTo(res.finalUrl, true);
      }
      if (Array.isArray(res.detectedMedia)) {
        res.detectedMedia.forEach((m) =>
          registerSniffedMedia(activeTab.id, m.url, m.mimeType, res.title)
        );
      }
    } catch (err) {
      showToast(err instanceof Error ? err.message : 'Native WebView ditutup');
    }
  };

  const directMediaKind = activeTab ? detectMediaKind(activeTab.url) : null;
  const isDirectVideo =
    directMediaKind === 'mp4' || directMediaKind === 'webm' || directMediaKind === 'audio';

  const totalBlocked =
    (activeTab?.blockedAds || 0) +
    (activeTab?.blockedPopups || 0) +
    (activeTab?.blockedRedirects || 0);

  const proxyIframeSrc = activeTab
    ? `${apiBase}/api/browser/fetch?url=${encodeURIComponent(activeTab.url)}&adShield=${
        adShieldEnabled ? '1' : '0'
      }&_r=${iframeRefreshKey}`
    : '';

  const showInlineYoutubeStage =
    Boolean(activeTab?.isYoutube && activeTab.youtubeVideoId) &&
    youtubeSession.mode === 'inline';

  return (
    <div className="min-h-screen max-w-[460px] md:max-w-[920px] xl:max-w-[1160px] mx-auto flex flex-col bg-light-surface dark:bg-dark-surface sm:border-x sm:border-light-outline-variant/60 dark:sm:border-dark-outline-variant/60 transition-colors duration-200 relative">
      <TopBar
        title="Smart Browser"
        onBack={onBack}
        rightSlot={
          <div className="flex items-center gap-gutter-xs">
            <button
              type="button"
              onClick={() => {
                setAdShieldEnabled((prev) => !prev);
                showToast(!adShieldEnabled ? 'AdShield diaktifkan' : 'AdShield dimatikan');
              }}
              aria-pressed={adShieldEnabled}
              className={`inline-flex items-center gap-1 px-gutter-sm py-1 rounded-full font-label text-[11px] whitespace-nowrap shrink-0 border transition-colors ${
                adShieldEnabled
                  ? 'bg-light-success-container dark:bg-dark-success-container border-light-success/30 dark:border-dark-success/30 text-light-on-success-container dark:text-dark-on-success-container'
                  : 'bg-light-surface-container dark:bg-dark-surface-container border-light-outline-variant dark:border-dark-outline-variant text-light-on-surface-variant dark:text-dark-on-surface-variant'
              }`}
            >
              <span className="material-symbols-outlined text-[14px]" aria-hidden="true">
                {adShieldEnabled ? 'verified_user' : 'shield'}
              </span>
              <span className="tabular-nums">
                {adShieldEnabled ? `Shield ON · ${totalBlocked}` : 'Shield OFF'}
              </span>
            </button>
            <button
              type="button"
              onClick={() => setTabsOpen(true)}
              aria-label="Open tab manager"
              className="inline-flex items-center gap-1 px-gutter-sm py-1 rounded bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant font-mono text-[11px] text-light-on-surface dark:text-dark-on-surface whitespace-nowrap shrink-0 tabular-nums"
            >
              <span className="material-symbols-outlined text-[15px]" aria-hidden="true">
                tab
              </span>
              <span>{tabs.length}</span>
            </button>
          </div>
        }
      />

      {/* Browser Address & Navigation Toolbar */}
      <div className="px-page-margin py-gutter-sm bg-light-surface-container-low dark:bg-dark-surface-container-low border-b border-light-outline-variant dark:border-dark-outline-variant flex flex-col gap-gutter-xs">
        <form
          onSubmit={(e) => {
            e.preventDefault();
            navigateTo(addressInput, true);
          }}
          className="flex items-center gap-gutter-xs"
        >
          <button
            type="button"
            onClick={handleGoBackHistory}
            disabled={!activeTab || activeTab.historyIndex <= 0}
            aria-label="Back"
            className="w-10 h-10 rounded bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant inline-flex items-center justify-center text-light-on-surface dark:text-dark-on-surface disabled:opacity-35 shrink-0"
          >
            <span className="material-symbols-outlined text-[18px]">arrow_back</span>
          </button>
          <button
            type="button"
            onClick={handleGoForwardHistory}
            disabled={!activeTab || activeTab.historyIndex >= activeTab.history.length - 1}
            aria-label="Forward"
            className="w-10 h-10 rounded bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant inline-flex items-center justify-center text-light-on-surface dark:text-dark-on-surface disabled:opacity-35 shrink-0"
          >
            <span className="material-symbols-outlined text-[18px]">arrow_forward</span>
          </button>

          <div className="flex-1 min-w-0 flex items-center gap-1.5 h-10 px-gutter-sm rounded bg-light-surface-container dark:bg-dark-surface-container-lowest border border-light-outline-variant dark:border-dark-outline-variant focus-within:border-light-primary dark:focus-within:border-dark-primary">
            <span
              className="material-symbols-outlined text-[16px] text-light-primary dark:text-dark-primary shrink-0"
              aria-hidden="true"
            >
              {activeTab?.isYoutube ? 'smart_display' : 'lock'}
            </span>
            <input
              type="text"
              aria-label="URL atau pencarian"
              placeholder="Masukkan URL atau kata kunci..."
              value={addressInput}
              onChange={(e) => setAddressInput(e.target.value)}
              className="w-full min-w-0 bg-transparent border-0 p-0 font-mono text-mono-sm text-light-on-surface dark:text-dark-on-surface focus:outline-none"
            />
            <button
              type="submit"
              aria-label="Buka URL"
              className="text-light-primary dark:text-dark-primary font-label text-[11px] px-1.5 py-0.5 rounded hover:bg-light-primary-container dark:hover:bg-dark-primary-container/30 shrink-0"
            >
              Go
            </button>
          </div>

          <button
            type="button"
            onClick={() => navigateTo(activeTab?.url || addressInput, false)}
            aria-label="Refresh"
            className="w-10 h-10 rounded bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant inline-flex items-center justify-center text-light-on-surface dark:text-dark-on-surface shrink-0"
          >
            <span className="material-symbols-outlined text-[18px]">refresh</span>
          </button>
        </form>

        {/* Quick Bookmarks & Shield Test Bar */}
        <div className="flex items-center gap-gutter-xs overflow-x-auto pb-0.5">
          {BOOKMARKS.map((bm) => (
            <button
              key={bm.label}
              type="button"
              onClick={() => navigateTo(bm.url, true)}
              className="inline-flex items-center gap-1 px-2.5 py-1 rounded bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant text-light-on-surface dark:text-dark-on-surface font-body text-[11px] whitespace-nowrap shrink-0 hover:border-light-primary dark:hover:border-dark-primary"
            >
              <span className="material-symbols-outlined text-[14px] text-light-primary dark:text-dark-primary">
                {bm.icon}
              </span>
              <span>{bm.label}</span>
            </button>
          ))}
          <button
            type="button"
            onClick={() => navigateTo('shopee://product/redirect-test', false)}
            className="inline-flex items-center gap-1 px-2.5 py-1 rounded bg-light-warning-container/60 dark:bg-dark-warning-container/40 border border-light-warning/30 text-light-on-warning-container dark:text-dark-on-warning-container font-body text-[11px] whitespace-nowrap shrink-0"
          >
            <span className="material-symbols-outlined text-[14px]">phonelink_lock</span>
            <span>Uji Blokir Redirect</span>
          </button>
          {nativeAvailable && (
            <button
              type="button"
              onClick={handleOpenNativeWebView}
              className="inline-flex items-center gap-1 px-2.5 py-1 rounded bg-light-primary-container dark:bg-dark-primary-container text-light-on-primary-container dark:text-dark-on-primary-container font-label text-[11px] whitespace-nowrap shrink-0"
            >
              <span className="material-symbols-outlined text-[14px]">open_in_browser</span>
              <span>Native WebView</span>
            </button>
          )}
        </div>
      </div>

      {/* Shield Status Telemetry Strip */}
      <div className="px-page-margin py-1.5 bg-light-surface-container dark:bg-dark-surface-container border-b border-light-outline-variant dark:border-dark-outline-variant flex items-center justify-between gap-2 text-[11px] font-mono text-light-on-surface-variant dark:text-dark-on-surface-variant tabular-nums">
        <div className="flex items-center gap-2 truncate">
          <span>Iklan diblokir: {activeTab?.blockedAds || 0}</span>
          <span aria-hidden="true">·</span>
          <span>Pop-up: {activeTab?.blockedPopups || 0}</span>
          <span aria-hidden="true">·</span>
          <span>App Intent: {activeTab?.blockedRedirects || 0}</span>
        </div>
        <span className="shrink-0 text-light-primary dark:text-dark-primary">
          Media: {activeTab?.detectedMedia.length || 0}
        </span>
      </div>

      {/* Main Browser Viewport */}
      <main className="flex-1 flex flex-col relative min-h-[420px]">
        {activeTab?.isYoutube && activeTab.youtubeVideoId ? (
          <div className="flex-1 p-page-margin flex flex-col gap-gutter-md">
            {/* YouTube Ad-Free Stage */}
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
                <div className="flex items-center gap-gutter-xs shrink-0">
                  <button
                    type="button"
                    onClick={() =>
                      setYoutubeSession((prev) => ({
                        ...prev,
                        active: true,
                        mode: 'pip',
                      }))
                    }
                    className="inline-flex items-center gap-1 px-gutter-sm py-1 rounded bg-light-surface-container-low dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant font-label text-[11px] text-light-primary dark:text-dark-primary hover:border-light-primary whitespace-nowrap"
                  >
                    <span className="material-symbols-outlined text-[15px]">picture_in_picture_alt</span>
                    <span>Minimize (PiP)</span>
                  </button>
                  <button
                    type="button"
                    onClick={() =>
                      setYoutubeSession((prev) => ({
                        ...prev,
                        active: true,
                        mode: 'island',
                      }))
                    }
                    className="inline-flex items-center gap-1 px-gutter-sm py-1 rounded bg-zinc-900 text-white font-label text-[11px] whitespace-nowrap hover:bg-zinc-800"
                  >
                    <span className="material-symbols-outlined text-[15px]">graphic_eq</span>
                    <span>Dynamic Island</span>
                  </button>
                </div>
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
                    {youtubeSession.mode === 'pip' ? 'picture_in_picture_alt' : 'graphic_eq'}
                  </span>
                  <p className="font-title text-title-md text-light-on-surface dark:text-dark-on-surface">
                    {youtubeSession.mode === 'pip'
                      ? 'Video diputar di Floating Mini-Player (PiP)'
                      : 'Audio/Video diputar di Dynamic Island'}
                  </p>
                  <p className="font-body text-body-sm text-light-on-surface-variant dark:text-dark-on-surface-variant">
                    Anda bebas berpindah tab atau ke modul lain sambil pemutar terus berjalan.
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
                <div className="flex items-center gap-gutter-xs shrink-0">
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
            </div>

            {/* Up-Next Suggested Playlist */}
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
        ) : isDirectVideo && activeTab ? (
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
                className="w-full aspect-video bg-black"
              />
            </div>
          </div>
        ) : (
          <div className="flex-1 flex flex-col relative bg-white dark:bg-dark-surface-container-lowest">
            {activeTab?.loading && (
              <div className="h-1 w-full bg-light-primary-container dark:bg-dark-secondary-container overflow-hidden">
                <div className="h-full w-1/3 bg-light-primary dark:bg-dark-primary animate-pulse" />
              </div>
            )}
            <iframe
              key={`${activeTab?.id}_${iframeRefreshKey}_${adShieldEnabled ? '1' : '0'}`}
              src={proxyIframeSrc}
              title={activeTab?.title || 'Smart Browser Content'}
              sandbox="allow-scripts allow-forms allow-same-origin"
              className="flex-1 w-full min-h-[480px] border-0 bg-white"
            />
          </div>
        )}

        {/* Floating Detected Video Sniffer Button */}
        {(activeTab?.detectedMedia.length || 0) > 0 && (
          <div className="sticky bottom-4 self-end px-page-margin pb-2 z-20 pointer-events-none">
            <button
              type="button"
              onClick={handleOpenDownloadModal}
              className="pointer-events-auto inline-flex items-center gap-2 px-4 py-3 rounded-full bg-light-primary dark:bg-dark-primary text-light-on-primary dark:text-dark-on-primary font-label text-label-lg shadow-xl hover:opacity-95 active:scale-[0.98] transition-all whitespace-nowrap"
            >
              <span className="material-symbols-outlined text-[20px]">download</span>
              <span>
                Unduh Video ({activeTab?.detectedMedia.length})
              </span>
            </button>
          </div>
        )}
      </main>

      {/* Lightweight Blocked Intent / Action Toast */}
      {toastMsg && (
        <div
          role="status"
          aria-live="polite"
          className="fixed bottom-16 left-1/2 -translate-x-1/2 z-50 px-4 py-2 rounded-full bg-zinc-900 dark:bg-zinc-100 text-white dark:text-zinc-900 font-body text-body-sm shadow-xl flex items-center gap-2 whitespace-nowrap max-w-[92vw] truncate"
        >
          <span className="material-symbols-outlined text-[16px] text-amber-400 dark:text-amber-600 shrink-0">
            shield
          </span>
          <span className="truncate">{toastMsg}</span>
        </div>
      )}

      {/* Tab Manager Sheet */}
      {tabsOpen && (
        <div className="fixed inset-0 z-50 flex items-end sm:items-center justify-center bg-black/60 p-0 sm:p-4 backdrop-blur-xs">
          <div className="w-full max-w-[440px] max-h-[80vh] overflow-y-auto rounded-t-2xl sm:rounded-md bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant dark:border-dark-outline-variant p-gutter-lg flex flex-col gap-gutter-md">
            <div className="flex items-center justify-between border-b border-light-outline-variant dark:border-dark-outline-variant pb-3">
              <h2 className="font-headline text-headline-md text-light-on-surface dark:text-dark-on-surface">
                Tab Manager ({tabs.length})
              </h2>
              <div className="flex items-center gap-gutter-xs">
                <button
                  type="button"
                  onClick={() => handleNewTab()}
                  className="inline-flex items-center gap-1 px-gutter-sm py-1.5 rounded bg-light-primary dark:bg-dark-primary text-light-on-primary dark:text-dark-on-primary font-label text-label-sm"
                >
                  <span className="material-symbols-outlined text-[16px]">add</span>
                  <span>Tab Baru</span>
                </button>
                <button
                  type="button"
                  onClick={() => setTabsOpen(false)}
                  aria-label="Tutup tab manager"
                  className="w-9 h-9 rounded bg-light-surface-container dark:bg-dark-surface-container inline-flex items-center justify-center"
                >
                  <span className="material-symbols-outlined text-[18px]">close</span>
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
                      onClick={() => {
                        setActiveTabId(t.id);
                        setTabsOpen(false);
                      }}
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
                        className="w-8 h-8 rounded inline-flex items-center justify-center text-light-on-surface-variant hover:text-light-error"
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

      {/* Video Sniffer -> Download Manager Resolution Picker */}
      {downloadModalOpen && activeTab && (
        <div className="fixed inset-0 z-50 flex items-end sm:items-center justify-center bg-black/60 p-0 sm:p-4 backdrop-blur-xs">
          <div className="w-full max-w-[440px] max-h-[85vh] overflow-y-auto rounded-t-2xl sm:rounded-md bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant dark:border-dark-outline-variant p-gutter-lg flex flex-col gap-gutter-md">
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
                className="w-9 h-9 rounded bg-light-surface-container dark:bg-dark-surface-container inline-flex items-center justify-center"
              >
                <span className="material-symbols-outlined text-[18px]">close</span>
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
