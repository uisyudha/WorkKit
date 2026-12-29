import React, { useCallback, useEffect, useRef, useState } from 'react';
import { App as CapacitorApp } from '@capacitor/app';
import { Capacitor } from '@capacitor/core';
import {
  ActiveTaskMap,
  AppLogEntry,
  BrowserTabItem,
  CompressorSessionState,
  DownloadManagerItem,
  DownloadManagerSettings,
  EditorSessionState,
  HomeTab,
  MediaQueueItem,
  RecentTaskSummary,
  ToolId,
  TorrentMetaInfo,
  VideoGrabItem,
  WorkKitSettings,
  YouTubePlayerSession,
} from './types';
import { formatBytes, mergeVideosInBrowser, transcodeVideoInBrowser } from './utils/media';
import {
  isNativeBridgeAvailable,
  runNativeVideoTransform,
  saveBlobToNativeDirectory,
  WorkKitNative,
} from './utils/nativeBridge';
import {
  loadDownloadQueue,
  loadDownloadSettings,
  loadSettings,
  saveDownloadQueue,
  saveDownloadSettings,
  saveSettings,
} from './utils/storage';
import {
  clearTaskChunks,
  isWifiConnectionAvailable,
  runResumableRangeDownload,
} from './utils/downloadEngine';
import {
  detectMediaKind,
  isYouTubeUrl,
  loadDefaultSearchEngine,
  normalizeBrowserInput,
} from './utils/adShield';
import { extractDomainDisplay } from './utils/quickAccess';
import { DashboardGrid } from './components/DashboardGrid';
import { VideoGrabView } from './components/VideoGrabView';
import { CompressorView } from './components/CompressorView';
import { EditorExportParams, EditorView } from './components/EditorView';
import { HealthApiView } from './components/HealthApiView';
import {
  PendingBrowserCommand,
  SmartBrowserDownloadPayload,
  SmartBrowserView,
} from './components/SmartBrowserView';
import { DownloadManagerView } from './components/DownloadManagerView';
import { ImageConverterView } from './components/ImageConverterView';
import { YouTubeMiniPlayer } from './components/YouTubeMiniPlayer';
import { SettingsModal } from './components/SettingsModal';

interface NavHistoryState {
  __workbenchNav: true;
  activeTool: ToolId | null;
  homeTab: HomeTab;
  settingsOpen: boolean;
}

export function App() {
  const [activeTool, setActiveTool] = useState<ToolId | null>(null);
  const [homeTab, setHomeTab] = useState<HomeTab>('browser');
  const [hasBrowserSessionStarted, setHasBrowserSessionStarted] = useState(false);
  const [pendingBrowserCommand, setPendingBrowserCommand] = useState<PendingBrowserCommand | null>(null);
  const [settingsOpen, setSettingsOpen] = useState(false);
  const [settingsSatuSehatEnv, setSettingsSatuSehatEnv] = useState<'staging' | 'production'>('production');
  const [settingsBpjsEnv, setSettingsBpjsEnv] = useState<'dev' | 'production'>('production');
  const [exitToastVisible, setExitToastVisible] = useState(false);
  const [swipeOffset, setSwipeOffset] = useState(0);

  const [isDark, setIsDark] = useState(() => {
    try {
      return localStorage.getItem('workkit_theme') === 'dark';
    } catch {
      return false;
    }
  });
  const [settings, setSettings] = useState<WorkKitSettings>(() => loadSettings());
  const [videoGrabQueue, setVideoGrabQueue] = useState<VideoGrabItem[]>([]);
  const [mediaQueue, setMediaQueue] = useState<MediaQueueItem[]>([]);
  const [compressorSession, setCompressorSession] = useState<CompressorSessionState>(() => ({
    video: null,
    resolution: 'original',
    preset: 'compact',
    customTargetMb: '100',
    videoCodec: 'h264',
    speedMode: 'fast',
    processing: false,
    progress: 0,
    activeTaskId: null,
    outputUrl: null,
    outputFilename: 'compressed.mp4',
    outputSizeBytes: null,
    savedPublicPath: null,
    encoderInfo: null,
    errorMsg: null,
  }));
  const [editorSession, setEditorSession] = useState<EditorSessionState>(() => ({
    clips: [],
    selectedIndex: 0,
    resolution: 'original',
    customWidth: '1920',
    customHeight: '1080',
    bitrateMode: 'auto',
    customTargetMb: '50',
    customBitrateKbps: '2500',
    videoCodec: 'h264',
    speedMode: 'fast',
    processing: false,
    progress: 0,
    activeTaskId: null,
    outputUrl: null,
    outputFilename: 'edited_video.mp4',
    outputSizeBytes: null,
    savedPublicPath: null,
    encoderInfo: null,
    errorMsg: null,
  }));
  const [logs, setLogs] = useState<AppLogEntry[]>([
    {
      id: 'init',
      module: 'System',
      message: 'WorkBench local workspace initialized.',
      level: 'info',
      timestamp: new Date().toLocaleTimeString('en-US', { hour12: false }),
    },
  ]);
  const [recentTask, setRecentTask] = useState<RecentTaskSummary>({
    label: 'Workspace ready',
    status: 'success',
  });
  const [activeTasks, setActiveTasks] = useState<ActiveTaskMap>({
    videograb: false,
    compressor: false,
    editor: false,
    'image-converter': false,
    'health-api': false,
    'smart-browser': false,
    'download-manager': false,
  });

  const [browserTabs, setBrowserTabs] = useState<BrowserTabItem[]>(() => [
    {
      id: 'tab_home',
      title: 'Google',
      url: 'https://www.google.com',
      history: ['https://www.google.com'],
      historyIndex: 0,
      loading: false,
      isYoutube: false,
      youtubeVideoId: null,
      blockedAds: 0,
      blockedPopups: 0,
      blockedRedirects: 0,
      detectedMedia: [],
    },
  ]);
  const [activeBrowserTabId, setActiveBrowserTabId] = useState<string>('tab_home');
  const [adShieldEnabled, setAdShieldEnabled] = useState<boolean>(true);
  const [youtubeSession, setYoutubeSession] = useState<YouTubePlayerSession>({
    active: false,
    mode: 'inline',
    videoId: '',
    title: '',
    channel: '',
    thumbnailUrl: '',
    url: '',
    isPlaying: false,
    currentTimeSec: 0,
    durationSec: 0,
    playlist: [],
    playlistIndex: 0,
  });

  const [downloadQueue, setDownloadQueue] = useState<DownloadManagerItem[]>(() => loadDownloadQueue());
  const [dlSettings, setDlSettings] = useState<DownloadManagerSettings>(() => loadDownloadSettings());
  const [wifiAvailable, setWifiAvailable] = useState<boolean>(() => isWifiConnectionAvailable());

  const compressorTaskIdRef = useRef<string | null>(null);
  compressorTaskIdRef.current = compressorSession.activeTaskId;

  const editorTaskIdRef = useRef<string | null>(null);
  editorTaskIdRef.current = editorSession.activeTaskId;

  const editorAbortRef = useRef<AbortController | null>(null);
  const dlAbortControllersRef = useRef<Map<string, AbortController>>(new Map());
  const dlUserIntentRef = useRef<Map<string, 'pause' | 'cancel'>>(new Map());
  const inFlightDownloadsRef = useRef<Set<string>>(new Set());

  const downloadQueueRef = useRef<DownloadManagerItem[]>(downloadQueue);
  downloadQueueRef.current = downloadQueue;

  const dlSettingsRef = useRef<DownloadManagerSettings>(dlSettings);
  dlSettingsRef.current = dlSettings;

  const videoGrabQueueRef = useRef<VideoGrabItem[]>(videoGrabQueue);
  videoGrabQueueRef.current = videoGrabQueue;

  const navRef = useRef({ activeTool, homeTab, settingsOpen });
  navRef.current = { activeTool, homeTab, settingsOpen };

  const lastBackPressRef = useRef<number>(0);
  const exitTimerRef = useRef<number | null>(null);
  const smartBrowserBackHandlerRef = useRef<(() => Promise<boolean>) | null>(null);
  const touchSwipeRef = useRef<{
    startX: number;
    startY: number;
    tracking: boolean;
  } | null>(null);

  const isNative = Capacitor.isNativePlatform();

  useEffect(() => {
    document.documentElement.classList.toggle('dark', isDark);
    try {
      localStorage.setItem('workkit_theme', isDark ? 'dark' : 'light');
    } catch {
      // Ignore storage failures
    }
  }, [isDark]);

  const showExitPrompt = useCallback(() => {
    setExitToastVisible(true);
    if (exitTimerRef.current !== null) {
      window.clearTimeout(exitTimerRef.current);
    }
    exitTimerRef.current = window.setTimeout(() => {
      setExitToastVisible(false);
      exitTimerRef.current = null;
    }, 2000);
  }, []);

  const stepBackState = useCallback(
    (allowNativeExit: boolean) => {
      const current = navRef.current;

      if (current.settingsOpen) {
        setSettingsOpen(false);
        return true;
      }
      if (current.activeTool !== null) {
        setActiveTool(null);
        return true;
      }
      if (current.homeTab !== 'browser') {
        setHomeTab('browser');
        return true;
      }

      if (allowNativeExit && isNative) {
        const now = Date.now();
        if (now - lastBackPressRef.current < 2000) {
          void CapacitorApp.exitApp();
        } else {
          lastBackPressRef.current = now;
          showExitPrompt();
        }
      }
      return false;
    },
    [isNative, showExitPrompt]
  );

  const registerSmartBrowserBackHandler = useCallback(
    (handler: (() => Promise<boolean>) | null) => {
      smartBrowserBackHandlerRef.current = handler;
    },
    []
  );

  const handleSystemOrSwipeBack = useCallback(
    async (allowNativeExit: boolean) => {
      const current = navRef.current;
      if (current.settingsOpen) {
        setSettingsOpen(false);
        return;
      }
      if (current.activeTool === 'smart-browser' && smartBrowserBackHandlerRef.current) {
        try {
          const consumed = await smartBrowserBackHandlerRef.current();
          if (consumed) return;
        } catch {
          // fallback to standard stepBackState
        }
      }
      stepBackState(allowNativeExit);
    },
    [stepBackState]
  );

  // Sync browser history on Web / mobile browser
  useEffect(() => {
    if (isNative) return;

    const initial: NavHistoryState = {
      __workbenchNav: true,
      activeTool: null,
      homeTab: 'browser',
      settingsOpen: false,
    };
    window.history.replaceState(initial, '');

    const onPopState = (event: PopStateEvent) => {
      const state = event.state as Partial<NavHistoryState> | null;
      if (state && state.__workbenchNav) {
        setSettingsOpen(Boolean(state.settingsOpen));
        setActiveTool(state.activeTool ?? null);
        setHomeTab(state.homeTab ?? 'browser');
      } else {
        setSettingsOpen(false);
        setActiveTool(null);
        setHomeTab('browser');
      }
    };

    window.addEventListener('popstate', onPopState);
    return () => window.removeEventListener('popstate', onPopState);
  }, [isNative]);

  // Handle Android hardware back button & system left/right edge back gesture in Capacitor APK
  useEffect(() => {
    if (!isNative) return;

    let removed = false;
    let listenerHandle: { remove: () => Promise<void> } | null = null;

    void CapacitorApp.addListener('backButton', () => {
      void handleSystemOrSwipeBack(true);
    }).then((handle) => {
      if (removed) {
        void handle.remove();
      } else {
        listenerHandle = handle;
      }
    });

    return () => {
      removed = true;
      if (listenerHandle) {
        void listenerHandle.remove();
      }
      if (exitTimerRef.current !== null) {
        window.clearTimeout(exitTimerRef.current);
      }
    };
  }, [handleSystemOrSwipeBack, isNative]);

  const pushWebHistory = (next: Omit<NavHistoryState, '__workbenchNav'>, replace = false) => {
    if (isNative) return;
    const payload: NavHistoryState = { __workbenchNav: true, ...next };
    if (replace) {
      window.history.replaceState(payload, '');
    } else {
      window.history.pushState(payload, '');
    }
  };

  const handleSelectTool = (tool: ToolId) => {
    if (tool === 'smart-browser') {
      setHasBrowserSessionStarted(true);
    }
    pushWebHistory({ activeTool: tool, homeTab, settingsOpen: false });
    setActiveTool(tool);
  };

  const handleOpenActiveBrowser = () => {
    setHasBrowserSessionStarted(true);
    pushWebHistory({ activeTool: 'smart-browser', homeTab, settingsOpen: false });
    setActiveTool('smart-browser');
  };

  const handleSubmitBrowserUrl = (rawInput: string) => {
    const trimmed = rawInput.trim();
    if (!trimmed) return;
    if (!hasBrowserSessionStarted) {
      const isPrivacyStored =
        typeof window !== 'undefined' &&
        window.localStorage.getItem('workkit_smart_browser_privacy_v1') === '1';
      const normalized = normalizeBrowserInput(trimmed, {
        privacyMode: isPrivacyStored,
        searchEngine: loadDefaultSearchEngine(),
      });
      const targetTabId = activeBrowserTabId || browserTabs[0]?.id || 'tab_home';
      const domainLabel = extractDomainDisplay(normalized);
      setBrowserTabs((prev) =>
        prev.map((tab) =>
          tab.id === targetTabId
            ? {
                ...tab,
                title: domainLabel || tab.title,
                url: normalized,
                history: [normalized],
                historyIndex: 0,
                canGoBack: false,
                canGoForward: false,
                isYoutube: isYouTubeUrl(normalized),
                youtubeVideoId: null,
              }
            : tab
        )
      );
      setHasBrowserSessionStarted(true);
    } else {
      setPendingBrowserCommand({ action: 'navigate', url: trimmed, nonce: Date.now() });
    }
    pushWebHistory({ activeTool: 'smart-browser', homeTab, settingsOpen: false });
    setActiveTool('smart-browser');
  };

  const handleRefreshBrowserFromHome = () => {
    if (!hasBrowserSessionStarted) return;
    setPendingBrowserCommand({ action: 'refresh', nonce: Date.now() });
    pushWebHistory({ activeTool: 'smart-browser', homeTab, settingsOpen: false });
    setActiveTool('smart-browser');
  };

  const handlePendingBrowserCommandConsumed = useCallback(() => {
    setPendingBrowserCommand(null);
  }, []);

  const handleChangeTab = (tab: HomeTab) => {
    const prevTab = navRef.current.homeTab;
    if (tab === prevTab) return;
    if (tab !== 'browser' && prevTab === 'browser') {
      pushWebHistory({ activeTool: null, homeTab: tab, settingsOpen: false });
    } else {
      pushWebHistory({ activeTool: null, homeTab: tab, settingsOpen: false }, true);
    }
    setHomeTab(tab);
  };

  const handleOpenSettings = (
    ssEnvOverride?: 'staging' | 'production',
    bpjsEnvOverride?: 'dev' | 'production'
  ) => {
    if (ssEnvOverride) {
      setSettingsSatuSehatEnv(ssEnvOverride);
    }
    if (bpjsEnvOverride) {
      setSettingsBpjsEnv(bpjsEnvOverride);
    }
    pushWebHistory({ activeTool, homeTab, settingsOpen: true });
    setSettingsOpen(true);
  };

  const handleBackFromUI = useCallback(() => {
    if (!isNative) {
      const state = window.history.state as Partial<NavHistoryState> | null;
      if (
        state?.__workbenchNav &&
        (state.settingsOpen || state.activeTool !== null || state.homeTab !== 'browser')
      ) {
        window.history.back();
        return;
      }
    }
    stepBackState(false);
  }, [isNative, stepBackState]);

  // In-app left-to-right edge swipe-back gesture (for browser & inner-edge swipes)
  const canNavigateBack = settingsOpen || activeTool !== null || homeTab !== 'browser';

  const handleTouchStart = (e: React.TouchEvent<HTMLDivElement>) => {
    if (!canNavigateBack || e.touches.length !== 1) return;
    const target = e.target as HTMLElement | null;
    if (target?.closest('[data-no-swipe-back="true"], input, textarea, select')) return;

    const touch = e.touches[0];
    if (touch.clientX <= 44) {
      touchSwipeRef.current = {
        startX: touch.clientX,
        startY: touch.clientY,
        tracking: true,
      };
    }
  };

  const handleTouchMove = (e: React.TouchEvent<HTMLDivElement>) => {
    const gesture = touchSwipeRef.current;
    if (!gesture || !gesture.tracking || e.touches.length !== 1) return;

    const touch = e.touches[0];
    const dx = touch.clientX - gesture.startX;
    const dy = Math.abs(touch.clientY - gesture.startY);

    if (dy > 24 && dx < dy * 1.3) {
      touchSwipeRef.current = null;
      setSwipeOffset(0);
      return;
    }

    if (dx > 10 && dx > dy * 1.3) {
      setSwipeOffset(Math.min(84, dx));
    }
  };

  const handleTouchEnd = () => {
    const gesture = touchSwipeRef.current;
    touchSwipeRef.current = null;
    if (gesture && swipeOffset >= 64) {
      setSwipeOffset(0);
      if (navRef.current.activeTool === 'smart-browser' && smartBrowserBackHandlerRef.current) {
        void handleSystemOrSwipeBack(false);
        return;
      }
      handleBackFromUI();
      return;
    }
    setSwipeOffset(0);
  };

  const handleTouchCancel = () => {
    touchSwipeRef.current = null;
    setSwipeOffset(0);
  };

  const setTaskRunning = useCallback((tool: ToolId, running: boolean) => {
    setActiveTasks((prev) => ({ ...prev, [tool]: running }));
  }, []);

  const addLog = useCallback(
    (module: AppLogEntry['module'], message: string, level: AppLogEntry['level'] = 'info') => {
      setLogs((prev) =>
        [
          {
            id: `${Date.now()}_${Math.random().toString(36).slice(2, 6)}`,
            module,
            message,
            level,
            timestamp: new Date().toLocaleTimeString('en-US', { hour12: false }),
          },
          ...prev,
        ].slice(0, 60)
      );
    },
    []
  );

  const upsertMediaQueueItem = useCallback((item: MediaQueueItem) => {
    setMediaQueue((prev) => {
      const idx = prev.findIndex((x) => x.id === item.id);
      if (idx >= 0) {
        const next = [...prev];
        next[idx] = { ...next[idx], ...item };
        return next;
      }
      return [item, ...prev].slice(0, 30);
    });
  }, []);

  const updateMediaQueueItem = useCallback((id: string, patch: Partial<MediaQueueItem>) => {
    setMediaQueue((prev) =>
      prev.map((x) => {
        if (x.id !== id) return x;
        const nextProgress =
          typeof patch.progress === 'number' && (patch.status ?? x.status) === 'running'
            ? Math.max(x.progress, patch.progress)
            : patch.progress;
        return {
          ...x,
          ...patch,
          ...(typeof nextProgress === 'number' ? { progress: nextProgress } : {}),
        };
      })
    );
  }, []);

  const syncCompressorSnapshot = useCallback(
    (tid: string) => {
      void WorkKitNative.getDownloadTaskState({ taskId: tid })
        .then((snap) => {
          if (!snap.found) return;
          if (snap.status === 'downloading') {
            if (typeof snap.progress === 'number') {
              const nextPct = Math.max(0, Math.min(99, snap.progress));
              setCompressorSession((prev) => ({
                ...prev,
                progress: Math.max(prev.progress, nextPct),
              }));
              setMediaQueue((prev) =>
                prev.map((x) =>
                  x.id === tid ? { ...x, progress: Math.max(x.progress, nextPct) } : x
                )
              );
            }
          } else if (snap.status === 'success') {
            const sizeStr =
              typeof snap.totalBytes === 'number' && snap.totalBytes > 0
                ? formatBytes(snap.totalBytes)
                : '';
            setCompressorSession((prev) => ({
              ...prev,
              processing: false,
              activeTaskId: null,
              progress: 100,
              savedPublicPath: snap.publicPath || prev.savedPublicPath,
              outputFilename: snap.filename || prev.outputFilename,
              outputSizeBytes:
                typeof snap.totalBytes === 'number' && snap.totalBytes > 0
                  ? snap.totalBytes
                  : prev.outputSizeBytes,
              encoderInfo: snap.encoderInfo || prev.encoderInfo,
            }));
            updateMediaQueueItem(tid, {
              progress: 100,
              status: 'success',
              publicPath: snap.publicPath,
              sizeLabel: sizeStr || 'Completed',
            });
            setTaskRunning('compressor', false);
            if (snap.encoderInfo) {
              addLog('Compressor', `Encoder used: ${snap.encoderInfo}`, 'info');
            }
          } else if (snap.status === 'failed') {
            const errText = snap.error || 'Compression failed';
            setCompressorSession((prev) => ({
              ...prev,
              processing: false,
              activeTaskId: null,
              errorMsg: errText,
            }));
            updateMediaQueueItem(tid, { status: 'failed', errorMessage: errText });
            setTaskRunning('compressor', false);
          }
        })
        .catch(() => {});
    },
    [addLog, setTaskRunning, updateMediaQueueItem]
  );

  const syncEditorSnapshot = useCallback(
    (tid: string) => {
      void WorkKitNative.getDownloadTaskState({ taskId: tid })
        .then((snap) => {
          if (!snap.found) return;
          if (snap.status === 'downloading') {
            if (typeof snap.progress === 'number') {
              const nextPct = Math.max(0, Math.min(99, snap.progress));
              setEditorSession((prev) => ({
                ...prev,
                progress: Math.max(prev.progress, nextPct),
              }));
              setMediaQueue((prev) =>
                prev.map((x) =>
                  x.id === tid ? { ...x, progress: Math.max(x.progress, nextPct) } : x
                )
              );
            }
          } else if (snap.status === 'success') {
            const sizeStr =
              typeof snap.totalBytes === 'number' && snap.totalBytes > 0
                ? formatBytes(snap.totalBytes)
                : '';
            setEditorSession((prev) => ({
              ...prev,
              processing: false,
              activeTaskId: null,
              progress: 100,
              savedPublicPath: snap.publicPath || prev.savedPublicPath,
              outputFilename: snap.filename || prev.outputFilename,
              outputSizeBytes:
                typeof snap.totalBytes === 'number' && snap.totalBytes > 0
                  ? snap.totalBytes
                  : prev.outputSizeBytes,
              encoderInfo: snap.encoderInfo || prev.encoderInfo,
            }));
            updateMediaQueueItem(tid, {
              progress: 100,
              status: 'success',
              publicPath: snap.publicPath,
              sizeLabel: sizeStr || 'Completed',
            });
            setTaskRunning('editor', false);
            if (snap.encoderInfo) {
              addLog('Editor', `Encoder used: ${snap.encoderInfo}`, 'info');
            }
          } else if (snap.status === 'failed') {
            const errText = snap.error || 'Export failed';
            setEditorSession((prev) => ({
              ...prev,
              processing: false,
              activeTaskId: null,
              errorMsg: errText,
            }));
            updateMediaQueueItem(tid, { status: 'failed', errorMessage: errText });
            setTaskRunning('editor', false);
          }
        })
        .catch(() => {});
    },
    [addLog, setTaskRunning, updateMediaQueueItem]
  );

  const syncAllActiveVideoGrabDownloads = useCallback(() => {
    if (!isNativeBridgeAvailable()) return;
    const runningItems = videoGrabQueueRef.current.filter((item) => item.status === 'downloading');
    for (const item of runningItems) {
      void WorkKitNative.getDownloadTaskState({ taskId: item.id })
        .then((snap) => {
          if (!snap.found) return;
          if (snap.status === 'downloading') {
            setVideoGrabQueue((prev) =>
              prev.map((q) => {
                if (q.id !== item.id || q.status !== 'downloading') return q;
                const nextPct =
                  typeof snap.progress === 'number'
                    ? Math.max(q.progress, Math.min(99, snap.progress))
                    : q.progress;
                const nextSize =
                  typeof snap.downloadedBytes === 'number' && snap.downloadedBytes > 0
                    ? formatBytes(snap.downloadedBytes)
                    : q.sizeLabel;
                if (nextPct === q.progress && nextSize === q.sizeLabel) return q;
                return { ...q, progress: nextPct, sizeLabel: nextSize };
              })
            );
          } else if (snap.status === 'success') {
            const finalSize = formatBytes(snap.totalBytes || snap.downloadedBytes || 0);
            const localWebUrl = snap.filePath ? Capacitor.convertFileSrc(snap.filePath) : undefined;
            const prevItem = videoGrabQueueRef.current.find((x) => x.id === item.id);
            const alreadyDone = prevItem?.status === 'success';
            setVideoGrabQueue((prev) =>
              prev.map((q) =>
                q.id === item.id
                  ? {
                      ...q,
                      title: snap.title || q.title,
                      filename: snap.filename || q.filename,
                      progress: 100,
                      status: 'success',
                      sizeLabel: `${finalSize} • ${snap.publicPath || ''}`.replace(/ • $/, ''),
                      downloadUrl: localWebUrl || q.downloadUrl,
                    }
                  : q
              )
            );
            if (!alreadyDone) {
              addLog('VideoGrab', `Saved to ${snap.publicPath || snap.filename || item.filename} (${finalSize})`, 'success');
              setRecentTask({
                label: snap.filename || item.filename,
                sizeLabel: finalSize,
                status: 'success',
              });
            }
          } else if (snap.status === 'failed') {
            const msg = snap.error || 'Download failed';
            const cancelled = msg === 'Dibatalkan oleh pengguna';
            const prevItem = videoGrabQueueRef.current.find((x) => x.id === item.id);
            const alreadyFailed = prevItem?.status === 'failed';
            setVideoGrabQueue((prev) =>
              prev.map((q) =>
                q.id === item.id
                  ? {
                      ...q,
                      progress: 0,
                      status: 'failed',
                      sizeLabel: cancelled ? 'Dibatalkan' : 'Failed',
                      errorMessage: msg,
                    }
                  : q
              )
            );
            if (!alreadyFailed) {
              addLog('VideoGrab', cancelled ? `Cancelled: ${item.filename}` : `yt-dlp error: ${msg}`, cancelled ? 'warning' : 'error');
              setRecentTask({ label: cancelled ? 'Download cancelled' : 'Extraction failed', status: 'error' });
            }
          }
        })
        .catch(() => {});
    }
  }, [addLog]);

  // Automatically keep activeTasks.videograb synced with active items in videoGrabQueue
  const hasRunningVideoGrab = videoGrabQueue.some(
    (q) => q.status === 'downloading' || q.status === 'queued'
  );
  useEffect(() => {
    setTaskRunning('videograb', hasRunningVideoGrab);
  }, [hasRunningVideoGrab, setTaskRunning]);

  // Global listener for native videograbProgress events (stays active across all tabs & screens)
  useEffect(() => {
    if (!isNativeBridgeAvailable()) return;
    let mounted = true;
    let progressHandle: { remove: () => Promise<void> } | null = null;

    void WorkKitNative.addListener('videograbProgress', ({ taskId, progress, downloadedBytes }) => {
      if (!mounted) return;
      setVideoGrabQueue((prev) =>
        prev.map((q) => {
          if (q.id !== taskId || q.status !== 'downloading') return q;
          const nextPct = Math.max(q.progress, Math.min(99, progress));
          const nextSize = downloadedBytes > 0 ? formatBytes(downloadedBytes) : q.sizeLabel;
          if (nextPct === q.progress && nextSize === q.sizeLabel) return q;
          return { ...q, progress: nextPct, sizeLabel: nextSize };
        })
      );
    }).then((h) => {
      if (mounted) {
        progressHandle = h;
      } else {
        void h.remove();
      }
    });

    return () => {
      mounted = false;
      if (progressHandle) {
        void progressHandle.remove();
      }
    };
  }, []);

  // Keep native compressor, editor & VideoGrab progress synced after minimize/resume
  useEffect(() => {
    if (!isNativeBridgeAvailable()) return;
    let removed = false;
    let handle: { remove: () => Promise<void> } | null = null;

    void CapacitorApp.addListener('appStateChange', ({ isActive }) => {
      if (!isActive) return;
      if (compressorTaskIdRef.current) {
        syncCompressorSnapshot(compressorTaskIdRef.current);
      }
      if (editorTaskIdRef.current) {
        syncEditorSnapshot(editorTaskIdRef.current);
      }
      syncAllActiveVideoGrabDownloads();
    }).then((h) => {
      if (removed) {
        void h.remove();
      } else {
        handle = h;
      }
    });

    return () => {
      removed = true;
      if (handle) {
        void handle.remove();
      }
    };
  }, [syncAllActiveVideoGrabDownloads, syncCompressorSnapshot, syncEditorSnapshot]);

  // Periodic poll fallback while active native compression runs so Queue tab never freezes at 0%
  useEffect(() => {
    if (!isNativeBridgeAvailable()) return;
    const tid = compressorSession.activeTaskId;
    if (!compressorSession.processing || !tid) return;

    const timer = window.setInterval(() => {
      syncCompressorSnapshot(tid);
    }, 750);

    return () => {
      window.clearInterval(timer);
    };
  }, [compressorSession.activeTaskId, compressorSession.processing, syncCompressorSnapshot]);

  // Periodic poll fallback while active native editor export runs
  useEffect(() => {
    if (!isNativeBridgeAvailable()) return;
    const tid = editorSession.activeTaskId;
    if (!editorSession.processing || !tid) return;

    const timer = window.setInterval(() => {
      syncEditorSnapshot(tid);
    }, 750);

    return () => {
      window.clearInterval(timer);
    };
  }, [editorSession.activeTaskId, editorSession.processing, syncEditorSnapshot]);

  // Periodic poll fallback while active native VideoGrab downloads run so Queue tab stays synced
  useEffect(() => {
    if (!isNativeBridgeAvailable() || !hasRunningVideoGrab) return;

    const timer = window.setInterval(() => {
      syncAllActiveVideoGrabDownloads();
    }, 750);

    return () => {
      window.clearInterval(timer);
    };
  }, [hasRunningVideoGrab, syncAllActiveVideoGrabDownloads]);

  const handleCancelVideoGrabTask = useCallback(
    (taskId: string) => {
      if (isNativeBridgeAvailable()) {
        void WorkKitNative.cancelTask({ taskId }).catch(() => {});
      }
      const target = videoGrabQueueRef.current.find((x) => x.id === taskId);
      setVideoGrabQueue((prev) =>
        prev.map((q) =>
          q.id === taskId
            ? {
                ...q,
                progress: 0,
                status: 'failed',
                sizeLabel: 'Dibatalkan',
                errorMessage: 'Dibatalkan oleh pengguna',
              }
            : q
        )
      );
      if (target) {
        addLog('VideoGrab', `Cancelled: ${target.filename}`, 'warning');
      }
      setRecentTask({ label: 'Download cancelled', status: 'error' });
    },
    [addLog]
  );

  const handleCancelMediaTask = useCallback(
    (taskId: string) => {
      if (isNativeBridgeAvailable()) {
        void WorkKitNative.cancelTask({ taskId }).catch(() => {});
      }
      if (editorTaskIdRef.current === taskId && editorAbortRef.current) {
        editorAbortRef.current.abort();
      }
      updateMediaQueueItem(taskId, {
        progress: 0,
        status: 'failed',
        sizeLabel: 'Dibatalkan',
        errorMessage: 'Dibatalkan oleh pengguna',
      });
      if (compressorTaskIdRef.current === taskId) {
        setCompressorSession((prev) => ({
          ...prev,
          processing: false,
          activeTaskId: null,
          progress: 0,
          errorMsg: 'Dibatalkan oleh pengguna',
        }));
        setTaskRunning('compressor', false);
      }
      if (editorTaskIdRef.current === taskId) {
        setEditorSession((prev) => ({
          ...prev,
          processing: false,
          activeTaskId: null,
          progress: 0,
          errorMsg: 'Dibatalkan oleh pengguna',
        }));
        setTaskRunning('editor', false);
      }
      addLog('System', `Cancelled task ${taskId}`, 'warning');
    },
    [addLog, setTaskRunning, updateMediaQueueItem]
  );

  const handleStartCompression = useCallback(
    async (params: {
      targetWidth: number;
      targetHeight: number;
      videoBitrate: number;
      audioBitrate: number;
      estimatedBytes: number | null;
    }) => {
      const video = compressorSession.video;
      if (!video || compressorSession.processing) return;

      const nativeAvailable = isNativeBridgeAvailable();
      const baseName = video.name.replace(/\.[^.]+$/, '');
      const resTag = compressorSession.resolution === 'original' ? 'orig' : `${compressorSession.resolution}p`;
      const outName = nativeAvailable
        ? `${baseName}_${resTag}_${compressorSession.videoCodec}.mp4`
        : `${baseName}_${resTag}_compressed.mp4`;
      const taskId = `cmp_${Date.now()}_${Math.random().toString(36).slice(2, 6)}`;

      setCompressorSession((prev) => ({
        ...prev,
        processing: true,
        activeTaskId: taskId,
        progress: 1,
        outputUrl: null,
        outputSizeBytes: null,
        savedPublicPath: null,
        encoderInfo: null,
        errorMsg: null,
      }));
      setTaskRunning('compressor', true);
      setRecentTask({ label: `Compressing ${video.name}`, status: 'running' });

      const estLabel = params.estimatedBytes
        ? `Target ~${formatBytes(params.estimatedBytes)}`
        : formatBytes(video.sizeBytes);
      const detailLabel = `${params.targetWidth}×${params.targetHeight} • ${compressorSession.videoCodec.toUpperCase()}`;

      upsertMediaQueueItem({
        id: taskId,
        tool: 'compressor',
        filename: outName,
        detailLabel,
        progress: 1,
        sizeLabel: estLabel,
        status: 'running',
        createdAt: new Date().toLocaleTimeString('en-US', { hour12: false }),
      });

      try {
        if (nativeAvailable) {
          const res = await runNativeVideoTransform({
            taskId,
            clips: [
              {
                name: video.name,
                file: video.file,
                nativePath: video.nativePath,
              },
            ],
            targetWidth: params.targetWidth,
            targetHeight: params.targetHeight,
            bitrate: params.videoBitrate,
            audioBitrate: params.audioBitrate,
            videoCodec: compressorSession.videoCodec,
            speedMode: compressorSession.speedMode,
            forceTranscode: true,
            filename: outName,
            targetDir: settings.videoOutputDir,
            title: `Mengompres ${video.name}`,
            onProgress: (pct) => {
              setCompressorSession((prev) => ({
                ...prev,
                progress: Math.max(prev.progress, pct),
              }));
              setMediaQueue((prev) =>
                prev.map((x) =>
                  x.id === taskId ? { ...x, progress: Math.max(x.progress, pct) } : x
                )
              );
            },
            onClipStaged: (_idx, nativePath) => {
              setCompressorSession((prev) => ({
                ...prev,
                video: prev.video ? { ...prev.video, nativePath } : prev.video,
              }));
            },
          });

          const sizeStr = formatBytes(res.sizeBytes);
          setCompressorSession((prev) => ({
            ...prev,
            processing: false,
            activeTaskId: null,
            progress: 100,
            outputFilename: res.filename,
            outputSizeBytes: res.sizeBytes,
            savedPublicPath: res.publicPath,
            encoderInfo: res.encoderInfo || null,
          }));
          updateMediaQueueItem(taskId, {
            filename: res.filename,
            progress: 100,
            sizeLabel: sizeStr,
            status: 'success',
            publicPath: res.publicPath,
          });
          addLog(
            'Compressor',
            `Compressed ${video.name} (${params.targetWidth}x${params.targetHeight}, ${compressorSession.videoCodec.toUpperCase()}${res.encoderInfo ? `, ${res.encoderInfo}` : ''}) -> ${sizeStr} (${res.publicPath})`,
            'success'
          );
          setRecentTask({
            label: 'Video compressed (MP4)',
            sizeLabel: sizeStr,
            status: 'success',
          });
        } else {
          const { blob, mimeType } = await transcodeVideoInBrowser({
            sourceUrl: video.objectUrl,
            targetWidth: params.targetWidth,
            targetHeight: params.targetHeight,
            videoBitsPerSecond: params.videoBitrate,
            onProgress: (pct) => {
              setCompressorSession((prev) => ({ ...prev, progress: pct }));
              updateMediaQueueItem(taskId, { progress: pct });
            },
          });

          const ext = mimeType.includes('mp4') ? 'mp4' : 'webm';
          const webOutName = `${baseName}_${resTag}_compressed.${ext}`;
          const objUrl = URL.createObjectURL(blob);
          const sizeStr = formatBytes(blob.size);

          setCompressorSession((prev) => ({
            ...prev,
            processing: false,
            activeTaskId: null,
            progress: 100,
            outputUrl: objUrl,
            outputFilename: webOutName,
            outputSizeBytes: blob.size,
          }));
          updateMediaQueueItem(taskId, {
            filename: webOutName,
            progress: 100,
            sizeLabel: sizeStr,
            status: 'success',
            downloadUrl: objUrl,
          });
          addLog(
            'Compressor',
            `Compressed ${video.name} (${params.targetWidth}x${params.targetHeight}) -> ${sizeStr}`,
            'success'
          );
          setRecentTask({
            label: 'Video compressed',
            sizeLabel: sizeStr,
            status: 'success',
          });
        }
      } catch (err) {
        const msg = err instanceof Error ? err.message : 'Compression failed';
        setCompressorSession((prev) => ({
          ...prev,
          processing: false,
          activeTaskId: null,
          errorMsg: msg,
        }));
        updateMediaQueueItem(taskId, {
          status: 'failed',
          errorMessage: msg,
        });
        addLog('Compressor', msg, 'error');
        setRecentTask({ label: 'Compression failed', status: 'error' });
      } finally {
        setCompressorSession((prev) => ({
          ...prev,
          processing: false,
          activeTaskId: null,
        }));
        setTaskRunning('compressor', false);
      }
    },
    [
      addLog,
      compressorSession.video,
      compressorSession.processing,
      compressorSession.resolution,
      compressorSession.videoCodec,
      compressorSession.speedMode,
      setTaskRunning,
      settings.videoOutputDir,
      updateMediaQueueItem,
      upsertMediaQueueItem,
    ]
  );

  const handleStartEditorExport = useCallback(
    async (params: EditorExportParams) => {
      const clips = editorSession.clips;
      if (clips.length === 0 || editorSession.processing) return;

      const primary = clips[0];
      const isMerge = clips.length >= 2;
      const anyTrimmed = clips.some((c) => c.startSec > 0.05 || c.endSec < c.durationSec - 0.05);
      const nativeAvailable = isNativeBridgeAvailable();
      const prefix = isMerge ? 'merge' : 'edit';
      const initialOutName = `workbench_${prefix}_${Date.now()}.mp4`;
      const queueId = `ed_${Date.now()}_${Math.random().toString(36).slice(2, 6)}`;

      const taskLabel = isMerge
        ? anyTrimmed
          ? `Trim & merging ${clips.length} clips`
          : `Merging ${clips.length} clips`
        : `Exporting ${primary.name}`;
      const bgTitle = isMerge ? `Menggabungkan ${clips.length} Video` : `Mengekspor ${primary.name}`;

      setEditorSession((prev) => ({
        ...prev,
        processing: true,
        activeTaskId: queueId,
        progress: 1,
        outputUrl: null,
        outputSizeBytes: null,
        savedPublicPath: null,
        encoderInfo: null,
        errorMsg: null,
      }));
      setTaskRunning('editor', true);
      setRecentTask({ label: taskLabel, status: 'running' });

      const detailLabel = `${params.targetWidth}×${params.targetHeight} • ${Math.round(params.videoBitrate / 1000)} kbps`;
      upsertMediaQueueItem({
        id: queueId,
        tool: 'editor',
        filename: initialOutName,
        detailLabel,
        progress: 1,
        sizeLabel: `Est. ${formatBytes(params.estimatedBytes)}`,
        status: 'running',
        createdAt: new Date().toLocaleTimeString('en-US', { hour12: false }),
      });

      const abortController = new AbortController();
      editorAbortRef.current = abortController;

      try {
        if (nativeAvailable) {
          const transformClips = clips.map((c) => {
            const isClipTrimmed = c.startSec > 0.05 || c.endSec < c.durationSec - 0.05;
            if (!isClipTrimmed) {
              return {
                name: c.name,
                file: c.file,
                nativePath: c.nativePath,
              };
            }
            const startMs = Math.max(0, Math.round(c.startSec * 1000));
            const endMs = Math.max(startMs + 200, Math.round(c.endSec * 1000));
            return {
              name: c.name,
              file: c.file,
              nativePath: c.nativePath,
              startMs,
              endMs,
            };
          });

          const res = await runNativeVideoTransform({
            taskId: queueId,
            clips: transformClips,
            targetWidth: params.targetWidth,
            targetHeight: params.targetHeight,
            bitrate: params.videoBitrate,
            audioBitrate: params.audioBitrate,
            videoCodec: editorSession.videoCodec,
            speedMode: editorSession.speedMode,
            forceTranscode: true,
            filename: initialOutName,
            targetDir: settings.videoOutputDir,
            title: bgTitle,
            onProgress: (pct) => {
              setEditorSession((prev) => ({
                ...prev,
                progress: Math.max(prev.progress, pct),
              }));
              setMediaQueue((prev) =>
                prev.map((x) =>
                  x.id === queueId ? { ...x, progress: Math.max(x.progress, pct) } : x
                )
              );
            },
            onClipStaged: (idx, nativePath) => {
              setEditorSession((prev) => ({
                ...prev,
                clips: prev.clips.map((c, i) => (i === idx ? { ...c, nativePath } : c)),
              }));
            },
          });

          const sizeLabel = formatBytes(res.sizeBytes);
          setEditorSession((prev) => ({
            ...prev,
            processing: false,
            activeTaskId: null,
            progress: 100,
            outputFilename: res.filename,
            outputSizeBytes: res.sizeBytes,
            savedPublicPath: res.publicPath,
            encoderInfo: res.encoderInfo || null,
          }));
          updateMediaQueueItem(queueId, {
            filename: res.filename,
            progress: 100,
            sizeLabel,
            status: 'success',
            publicPath: res.publicPath,
          });
          addLog(
            'Editor',
            `Exported ${res.filename} (${params.targetWidth}x${params.targetHeight}${res.encoderInfo ? `, ${res.encoderInfo}` : ''}) -> ${sizeLabel} (${res.publicPath})`,
            'success'
          );
          setRecentTask({
            label: isMerge ? 'Clips trimmed & merged (MP4)' : 'Video exported (MP4)',
            sizeLabel,
            status: 'success',
          });
        } else {
          const result = isMerge
            ? await mergeVideosInBrowser({
                clips,
                targetWidth: params.targetWidth,
                targetHeight: params.targetHeight,
                videoBitsPerSecond: params.videoBitrate,
                signal: abortController.signal,
                onProgress: (pct) => {
                  setEditorSession((prev) => ({ ...prev, progress: pct }));
                  updateMediaQueueItem(queueId, { progress: pct });
                },
              })
            : await transcodeVideoInBrowser({
                sourceUrl: primary.objectUrl,
                startSec: primary.startSec,
                endSec: primary.endSec,
                targetWidth: params.targetWidth,
                targetHeight: params.targetHeight,
                videoBitsPerSecond: params.videoBitrate,
                signal: abortController.signal,
                onProgress: (pct) => {
                  setEditorSession((prev) => ({ ...prev, progress: pct }));
                  updateMediaQueueItem(queueId, { progress: pct });
                },
              });

          const ext = result.mimeType.includes('mp4') ? 'mp4' : 'webm';
          const outName = `workbench_${prefix}_${Date.now()}.${ext}`;
          const objUrl = URL.createObjectURL(result.blob);
          const sizeLabel = formatBytes(result.blob.size);

          setEditorSession((prev) => ({
            ...prev,
            processing: false,
            activeTaskId: null,
            progress: 100,
            outputUrl: objUrl,
            outputFilename: outName,
            outputSizeBytes: result.blob.size,
          }));
          updateMediaQueueItem(queueId, {
            filename: outName,
            progress: 100,
            sizeLabel,
            status: 'success',
            downloadUrl: objUrl,
          });
          addLog(
            'Editor',
            `Exported ${outName} (${params.targetWidth}x${params.targetHeight}, ${Math.round(params.videoBitrate / 1000)} kbps) -> ${sizeLabel}`,
            'success'
          );
          setRecentTask({
            label: isMerge ? 'Clips trimmed & merged' : 'Video exported',
            sizeLabel,
            status: 'success',
          });
        }
      } catch (err) {
        const msg = err instanceof Error ? err.message : 'Export failed';
        const cancelled = msg === 'Dibatalkan oleh pengguna' || msg === 'Operation cancelled by user.';
        setEditorSession((prev) => ({
          ...prev,
          processing: false,
          activeTaskId: null,
          progress: 0,
          errorMsg: msg,
        }));
        updateMediaQueueItem(queueId, {
          status: 'failed',
          sizeLabel: cancelled ? 'Dibatalkan' : 'Failed',
          errorMessage: msg,
        });
        addLog('Editor', msg, cancelled ? 'warning' : 'error');
        setRecentTask({
          label: cancelled ? 'Video export cancelled' : 'Video export failed',
          status: 'error',
        });
      } finally {
        if (editorAbortRef.current === abortController) {
          editorAbortRef.current = null;
        }
        setEditorSession((prev) => ({
          ...prev,
          processing: false,
          activeTaskId: null,
        }));
        setTaskRunning('editor', false);
      }
    },
    [
      addLog,
      editorSession.clips,
      editorSession.processing,
      editorSession.speedMode,
      editorSession.videoCodec,
      setTaskRunning,
      settings.videoOutputDir,
      updateMediaQueueItem,
      upsertMediaQueueItem,
    ]
  );

  const handleSaveSettings = (next: WorkKitSettings) => {
    setSettings(next);
    saveSettings(next);
    addLog('System', 'Settings saved to local storage.', 'success');
  };

  // Persist Download Manager queue & settings
  useEffect(() => {
    saveDownloadQueue(downloadQueue);
  }, [downloadQueue]);

  useEffect(() => {
    saveDownloadSettings(dlSettings);
  }, [dlSettings]);

  // Network Wi-Fi change monitor
  useEffect(() => {
    const syncConn = () => setWifiAvailable(isWifiConnectionAvailable());
    const navConn = (navigator as Navigator & { connection?: EventTarget }).connection;
    window.addEventListener('online', syncConn);
    window.addEventListener('offline', syncConn);
    navConn?.addEventListener?.('change', syncConn);
    return () => {
      window.removeEventListener('online', syncConn);
      window.removeEventListener('offline', syncConn);
      navConn?.removeEventListener?.('change', syncConn);
    };
  }, []);

  // Keep activeTasks badges updated for Smart Browser & Download Manager
  useEffect(() => {
    setTaskRunning('smart-browser', Boolean(youtubeSession.active && youtubeSession.isPlaying));
  }, [youtubeSession.active, youtubeSession.isPlaying, setTaskRunning]);

  const hasActiveDownloads = downloadQueue.some(
    (d) => d.status === 'downloading' || d.status === 'connecting' || d.status === 'queued'
  );
  useEffect(() => {
    setTaskRunning('download-manager', hasActiveDownloads);
  }, [hasActiveDownloads, setTaskRunning]);

  const executeDownloadTask = useCallback(
    async (task: DownloadManagerItem) => {
      const id = task.id;
      if (inFlightDownloadsRef.current.has(id)) return;
      inFlightDownloadsRef.current.add(id);

      const controller = new AbortController();
      dlAbortControllersRef.current.set(id, controller);
      dlUserIntentRef.current.delete(id);

      const apiBase = settings.apiBaseUrl ? settings.apiBaseUrl.trim().replace(/\/+$/, '') : '';
      const activeDlSettings = dlSettingsRef.current;

      const updateTask = (patch: Partial<DownloadManagerItem>) => {
        setDownloadQueue((prev) => prev.map((d) => (d.id === id ? { ...d, ...patch } : d)));
      };

      updateTask({ status: 'connecting', errorMessage: undefined });

      try {
        // 1. Torrent / Magnet execution path
        if (task.source === 'torrent' || task.torrent) {
          const torrent = task.torrent;
          if (!torrent) {
            throw new Error('Metadata torrent tidak lengkap');
          }

          let liveSeeds = torrent.seeds || 0;
          let livePeers = torrent.peers || 0;
          const trackers = torrent.trackers.slice(0, 4);

          if (trackers.length > 0 && !controller.signal.aborted) {
            try {
              const inspectResp = await fetch(`${apiBase}/api/downloads/torrent/inspect`, {
                method: 'POST',
                headers: { 'Content-Type': 'application/json' },
                signal: controller.signal,
                body: JSON.stringify({
                  infoHash: torrent.infoHash,
                  trackers,
                }),
              });
              if (inspectResp.ok) {
                const tData = (await inspectResp.json()) as {
                  totalSeeds?: number;
                  totalPeers?: number;
                };
                if (typeof tData.totalSeeds === 'number') liveSeeds = tData.totalSeeds;
                if (typeof tData.totalPeers === 'number') livePeers = tData.totalPeers;
              }
            } catch {
              // Tracker probe best-effort
            }
          }

          if (controller.signal.aborted) {
            updateTask({ status: 'paused', speedBps: 0, etaSec: null });
            return;
          }

          // If torrent contains an HTTP WebSeed (BEP-19), stream via Multi-Thread Resumable Range Downloader
          const primaryWebSeed = torrent.webSeeds?.[0];
          if (primaryWebSeed) {
            updateTask({
              status: 'downloading',
              torrent: { ...torrent, seeds: liveSeeds, peers: livePeers, uploadSpeedBps: 0 },
            });

            await runResumableRangeDownload(
              id,
              primaryWebSeed,
              task.totalBytes,
              task.mimeType,
              true,
              apiBase,
              controller.signal,
              {
                onProgress: (downloadedBytes, totalBytes, speedBps, etaSec) => {
                  const pct =
                    totalBytes > 0
                      ? Math.min(99, Math.round((downloadedBytes / totalBytes) * 100))
                      : 0;
                  setDownloadQueue((prev) =>
                    prev.map((d) =>
                      d.id === id
                        ? {
                            ...d,
                            status: 'downloading',
                            downloadedBytes,
                            totalBytes: totalBytes || d.totalBytes,
                            progress: pct,
                            speedBps,
                            etaSec,
                            torrent: d.torrent
                              ? {
                                  ...d.torrent,
                                  seeds: liveSeeds,
                                  peers: livePeers,
                                  uploadSpeedBps: Math.round(speedBps * 0.08),
                                }
                              : d.torrent,
                          }
                        : d
                    )
                  );
                },
                onComplete: async (blobUrl, finalBytes) => {
                  let publicPath: string | undefined;
                  if (isNativeBridgeAvailable()) {
                    try {
                      const resp = await fetch(blobUrl);
                      const blob = await resp.blob();
                      const saved = await saveBlobToNativeDirectory(
                        blob,
                        task.filename,
                        task.mimeType || 'application/octet-stream',
                        activeDlSettings.targetDir
                      );
                      if (saved) publicPath = saved;
                    } catch {
                      // keep blob url fallback
                    }
                  }
                  await clearTaskChunks(id);
                  updateTask({
                    status: 'completed',
                    progress: 100,
                    downloadedBytes: finalBytes,
                    totalBytes: finalBytes || task.totalBytes,
                    speedBps: 0,
                    etaSec: 0,
                    downloadUrl: blobUrl,
                    publicPath,
                  });
                  addLog('Download Manager', `Torrent WebSeed selesai: ${task.filename}`, 'success');
                  setRecentTask({
                    label: `Downloaded ${task.filename}`,
                    sizeLabel: formatBytes(finalBytes),
                    status: 'success',
                  });
                },
                onPaused: (downloadedBytes) => {
                  const intent = dlUserIntentRef.current.get(id);
                  updateTask({
                    status: intent === 'cancel' ? 'cancelled' : 'paused',
                    downloadedBytes,
                    speedBps: 0,
                    etaSec: null,
                  });
                },
                onError: (errMsg) => {
                  updateTask({
                    status: 'failed',
                    speedBps: 0,
                    etaSec: null,
                    errorMessage: errMsg,
                  });
                  addLog('Download Manager', `Torrent gagal (${task.filename}): ${errMsg}`, 'error');
                },
              }
            );
            return;
          }

          // Pure P2P swarm without WebSeed (browser sandbox lacks raw BitTorrent UDP/TCP sockets)
          const swarmNote =
            liveSeeds > 0 || livePeers > 0
              ? `Swarm aktif (${liveSeeds} seeds · ${livePeers} peers). Browser tidak mendukung socket TCP/UDP P2P mentah; tambahkan HTTP WebSeed atau gunakan client P2P eksternal.`
              : 'Tracker tidak mengembalikan peer HTTP WebSeed. Browser sandbox hanya dapat mengunduh torrent ber-WebSeed (ws=).';
          updateTask({
            status: 'paused',
            speedBps: 0,
            etaSec: null,
            torrent: { ...torrent, seeds: liveSeeds, peers: livePeers, uploadSpeedBps: 0 },
            errorMessage: swarmNote,
          });
          addLog('Download Manager', `Torrent terhubung ke tracker: ${task.filename} (${liveSeeds} seeds)`, 'info');
          return;
        }

        // 2. Smart Browser / HLS (.m3u8) / YouTube stream via native on-device extractor on Android APK
        const isYtOrHls = isYouTubeUrl(task.url) || detectMediaKind(task.url, task.mimeType) === 'm3u8';
        if (isYtOrHls) {
          if (isNativeBridgeAvailable()) {
            updateTask({ status: 'downloading' });
            const mode = task.formatMode === 'mp3' ? 'mp3' : 'mp4';
            let lastTime = performance.now();
            let lastBytes = 0;

            const handle = await WorkKitNative.addListener('videograbProgress', (ev) => {
              if (ev.taskId !== id) return;
              const now = performance.now();
              const dt = Math.max(0.25, (now - lastTime) / 1000);
              const delta = Math.max(0, ev.downloadedBytes - lastBytes);
              const speedBps = delta > 0 ? Math.round(delta / dt) : 0;
              if (delta > 0) {
                lastTime = now;
                lastBytes = ev.downloadedBytes;
              }
              const etaSec =
                speedBps > 0 && ev.totalBytes > ev.downloadedBytes
                  ? (ev.totalBytes - ev.downloadedBytes) / speedBps
                  : null;
              setDownloadQueue((prev) =>
                prev.map((d) =>
                  d.id === id
                    ? {
                        ...d,
                        status: 'downloading',
                        progress: Math.max(d.progress, Math.min(99, ev.progress)),
                        downloadedBytes: ev.downloadedBytes || d.downloadedBytes,
                        totalBytes: ev.totalBytes || d.totalBytes,
                        speedBps: speedBps || d.speedBps,
                        etaSec,
                      }
                    : d
                )
              );
            });

            try {
              const res = await WorkKitNative.downloadMedia({
                url: task.url,
                mode,
                quality: task.qualityLabel || (mode === 'mp3' ? '192kbps MP3' : '720p'),
                taskId: id,
                targetDir: mode === 'mp3' ? settings.audioOutputDir : activeDlSettings.targetDir,
                title: task.title || task.filename,
                convertToMp3: mode === 'mp3',
                audioBitrate: 192,
              });
              const localWebUrl = Capacitor.convertFileSrc(res.filePath);
              updateTask({
                status: 'completed',
                progress: 100,
                filename: res.filename || task.filename,
                downloadedBytes: res.sizeBytes,
                totalBytes: res.sizeBytes,
                speedBps: 0,
                etaSec: 0,
                publicPath: res.publicPath,
                downloadUrl: localWebUrl,
              });
              addLog('Download Manager', `Selesai: ${res.publicPath || res.filename}`, 'success');
              setRecentTask({
                label: res.filename,
                sizeLabel: formatBytes(res.sizeBytes),
                status: 'success',
              });
            } finally {
              await handle.remove();
            }
            return;
          }

          throw new Error(
            'Stream YouTube / HLS (.m3u8) memerlukan Android APK (on-device yt-dlp & FFmpeg) atau URL MP4/file langsung.'
          );
        }

        // 3. Direct HTTP/HTTPS & Smart Browser MP4/WebM/File -> Multi-Thread Resumable Range Engine
        updateTask({ status: 'downloading' });
        await runResumableRangeDownload(
          id,
          task.url,
          task.totalBytes,
          task.mimeType,
          task.supportsRange,
          apiBase,
          controller.signal,
          {
            onProgress: (downloadedBytes, totalBytes, speedBps, etaSec) => {
              const pct =
                totalBytes > 0
                  ? Math.min(99, Math.round((downloadedBytes / totalBytes) * 100))
                  : 0;
              setDownloadQueue((prev) =>
                prev.map((d) =>
                  d.id === id
                    ? {
                        ...d,
                        status: 'downloading',
                        downloadedBytes,
                        totalBytes: totalBytes || d.totalBytes,
                        progress: pct,
                        speedBps,
                        etaSec,
                      }
                    : d
                )
              );
            },
            onComplete: async (blobUrl, finalBytes) => {
              let publicPath: string | undefined;
              if (isNativeBridgeAvailable()) {
                try {
                  const resp = await fetch(blobUrl);
                  const blob = await resp.blob();
                  const saved = await saveBlobToNativeDirectory(
                    blob,
                    task.filename,
                    task.mimeType || 'application/octet-stream',
                    activeDlSettings.targetDir
                  );
                  if (saved) publicPath = saved;
                } catch {
                  // Fallback to blob url
                }
              }
              await clearTaskChunks(id);
              updateTask({
                status: 'completed',
                progress: 100,
                downloadedBytes: finalBytes,
                totalBytes: finalBytes || task.totalBytes,
                speedBps: 0,
                etaSec: 0,
                downloadUrl: blobUrl,
                publicPath,
              });
              addLog('Download Manager', `Selesai: ${task.filename} (${formatBytes(finalBytes)})`, 'success');
              setRecentTask({
                label: `Downloaded ${task.filename}`,
                sizeLabel: formatBytes(finalBytes),
                status: 'success',
              });
            },
            onPaused: (downloadedBytes) => {
              const intent = dlUserIntentRef.current.get(id);
              updateTask({
                status: intent === 'cancel' ? 'cancelled' : 'paused',
                downloadedBytes,
                speedBps: 0,
                etaSec: null,
              });
            },
            onError: (errMsg) => {
              updateTask({
                status: 'failed',
                speedBps: 0,
                etaSec: null,
                errorMessage: errMsg,
              });
              addLog('Download Manager', `Gagal (${task.filename}): ${errMsg}`, 'error');
              setRecentTask({ label: 'Download failed', status: 'error' });
            },
          }
        );
      } catch (err) {
        const intent = dlUserIntentRef.current.get(id);
        if (controller.signal.aborted || intent) {
          updateTask({
            status: intent === 'cancel' ? 'cancelled' : 'paused',
            speedBps: 0,
            etaSec: null,
          });
        } else {
          const msg = err instanceof Error ? err.message : 'Download error';
          updateTask({
            status: 'failed',
            speedBps: 0,
            etaSec: null,
            errorMessage: msg,
          });
          addLog('Download Manager', msg, 'error');
        }
      } finally {
        inFlightDownloadsRef.current.delete(id);
        dlAbortControllersRef.current.delete(id);
      }
    },
    [addLog, settings.apiBaseUrl, settings.audioOutputDir]
  );

  // Queue scheduler respecting maxConcurrent & wifiOnly
  useEffect(() => {
    if (dlSettings.wifiOnly && !wifiAvailable) {
      // Pause new queued items as 'waiting-wifi'
      const hasQueued = downloadQueue.some((d) => !d.linkedVideoGrabId && d.status === 'queued');
      if (hasQueued) {
        setDownloadQueue((prev) =>
          prev.map((d) =>
            !d.linkedVideoGrabId && d.status === 'queued'
              ? {
                  ...d,
                  status: 'waiting-wifi',
                  errorMessage: 'Menunggu koneksi Wi-Fi (Mode Hemat Data aktif)',
                }
              : d
          )
        );
      }
      return;
    }

    // Re-queue 'waiting-wifi' items once Wi-Fi becomes available or wifiOnly toggled off
    const hasWaitingWifi = downloadQueue.some(
      (d) => !d.linkedVideoGrabId && d.status === 'waiting-wifi'
    );
    if (hasWaitingWifi) {
      setDownloadQueue((prev) =>
        prev.map((d) =>
          !d.linkedVideoGrabId && d.status === 'waiting-wifi'
            ? { ...d, status: 'queued', errorMessage: undefined }
            : d
        )
      );
      return;
    }

    const activeCount = downloadQueue.filter(
      (d) => !d.linkedVideoGrabId && (d.status === 'downloading' || d.status === 'connecting')
    ).length;

    const availableSlots = Math.max(0, dlSettings.maxConcurrent - activeCount);
    if (availableSlots <= 0) return;

    const nextBatch = downloadQueue
      .filter(
        (d) =>
          !d.linkedVideoGrabId &&
          d.status === 'queued' &&
          !inFlightDownloadsRef.current.has(d.id)
      )
      .slice(0, availableSlots);

    for (const item of nextBatch) {
      void executeDownloadTask(item);
    }
  }, [downloadQueue, dlSettings.maxConcurrent, dlSettings.wifiOnly, wifiAvailable, executeDownloadTask]);

  const handleAddDirectDownload = useCallback(
    (params: {
      url: string;
      filename: string;
      mimeType: string;
      totalBytes: number;
      supportsRange: boolean;
      source: 'direct' | 'browser' | 'videograb';
      qualityLabel?: string;
      formatMode?: 'mp4' | 'mp3' | 'file';
    }) => {
      const id = `dl_${Date.now()}_${Math.random().toString(36).slice(2, 6)}`;
      const item: DownloadManagerItem = {
        id,
        url: params.url,
        filename: params.filename,
        title: params.filename,
        mimeType: params.mimeType || 'application/octet-stream',
        source: params.source,
        status: 'queued',
        progress: 0,
        downloadedBytes: 0,
        totalBytes: params.totalBytes || 0,
        speedBps: 0,
        etaSec: null,
        supportsRange: params.supportsRange,
        targetDir: dlSettingsRef.current.targetDir,
        qualityLabel: params.qualityLabel,
        formatMode: params.formatMode,
        createdAt: new Date().toLocaleTimeString('en-US', { hour12: false }),
      };
      setDownloadQueue((prev) => [item, ...prev]);
      addLog('Download Manager', `Ditambahkan ke antrean: ${params.filename}`, 'info');
      setRecentTask({ label: `Queued ${params.filename}`, status: 'running' });
    },
    [addLog]
  );

  const handleAddTorrentDownload = useCallback(
    (torrent: TorrentMetaInfo) => {
      const id = `tor_${Date.now()}_${Math.random().toString(36).slice(2, 6)}`;
      const selectedFiles = torrent.files.filter((f) => f.selected);
      const selectedSize =
        selectedFiles.reduce((acc, f) => acc + f.sizeBytes, 0) || torrent.totalBytes;

      const item: DownloadManagerItem = {
        id,
        url: torrent.magnetUri || `magnet:?xt=urn:btih:${torrent.infoHash}`,
        filename: torrent.name || `torrent_${torrent.infoHash.slice(0, 8)}`,
        title: torrent.name,
        mimeType: 'application/x-bittorrent',
        source: 'torrent',
        status: 'queued',
        progress: 0,
        downloadedBytes: 0,
        totalBytes: selectedSize,
        speedBps: 0,
        etaSec: null,
        supportsRange: Boolean(torrent.webSeeds?.length),
        targetDir: dlSettingsRef.current.targetDir,
        createdAt: new Date().toLocaleTimeString('en-US', { hour12: false }),
        torrent,
      };
      setDownloadQueue((prev) => [item, ...prev]);
      addLog('Download Manager', `Torrent ditambahkan: ${torrent.name} (${torrent.infoHash.slice(0, 8)})`, 'info');
      setRecentTask({ label: `Torrent: ${torrent.name}`, status: 'running' });
    },
    [addLog]
  );

  const handleEnqueueBrowserDownload = useCallback(
    (payload: SmartBrowserDownloadPayload) => {
      handleAddDirectDownload({
        url: payload.url,
        filename: payload.filename,
        mimeType: payload.mimeType,
        totalBytes: 0,
        supportsRange: false,
        source: 'browser',
        qualityLabel: payload.qualityLabel,
        formatMode: payload.formatMode,
      });
    },
    [handleAddDirectDownload]
  );

  const handlePauseDownload = useCallback(
    (id: string) => {
      const target = downloadQueueRef.current.find((d) => d.id === id);
      if (target?.linkedVideoGrabId) {
        handleCancelVideoGrabTask(target.linkedVideoGrabId);
        return;
      }
      dlUserIntentRef.current.set(id, 'pause');
      const ctrl = dlAbortControllersRef.current.get(id);
      if (ctrl) {
        ctrl.abort();
      }
      if (isNativeBridgeAvailable()) {
        void WorkKitNative.cancelTask({ taskId: id }).catch(() => {});
      }
      setDownloadQueue((prev) =>
        prev.map((d) =>
          d.id === id ? { ...d, status: 'paused', speedBps: 0, etaSec: null } : d
        )
      );
      addLog('Download Manager', `Dijeda: ${target?.filename || id}`, 'info');
    },
    [addLog, handleCancelVideoGrabTask]
  );

  const handleResumeDownload = useCallback(
    (id: string) => {
      dlUserIntentRef.current.delete(id);
      setDownloadQueue((prev) =>
        prev.map((d) =>
          d.id === id
            ? {
                ...d,
                status: 'queued',
                errorMessage: undefined,
                speedBps: 0,
                etaSec: null,
              }
            : d
        )
      );
    },
    []
  );

  const handleCancelDownload = useCallback(
    (id: string) => {
      const target = downloadQueueRef.current.find((d) => d.id === id);
      if (target?.linkedVideoGrabId) {
        handleCancelVideoGrabTask(target.linkedVideoGrabId);
      }
      dlUserIntentRef.current.set(id, 'cancel');
      const ctrl = dlAbortControllersRef.current.get(id);
      if (ctrl) {
        ctrl.abort();
      }
      if (isNativeBridgeAvailable()) {
        void WorkKitNative.cancelTask({ taskId: id }).catch(() => {});
      }
      void clearTaskChunks(id);
      setDownloadQueue((prev) =>
        prev.map((d) =>
          d.id === id
            ? {
                ...d,
                status: 'cancelled',
                progress: 0,
                speedBps: 0,
                etaSec: null,
                errorMessage: 'Dibatalkan oleh pengguna',
              }
            : d
        )
      );
      addLog('Download Manager', `Dibatalkan: ${target?.filename || id}`, 'warning');
    },
    [addLog, handleCancelVideoGrabTask]
  );

  const handleRemoveDownload = useCallback((id: string) => {
    dlUserIntentRef.current.set(id, 'cancel');
    const ctrl = dlAbortControllersRef.current.get(id);
    if (ctrl) {
      ctrl.abort();
    }
    void clearTaskChunks(id);
    setDownloadQueue((prev) => prev.filter((d) => d.id !== id));
  }, []);

  const handleClearFinishedDownloads = useCallback(() => {
    const activeSet = new Set(['downloading', 'connecting', 'queued', 'paused', 'waiting-wifi']);
    setDownloadQueue((prev) => prev.filter((d) => activeSet.has(d.status)));
  }, []);

  const handleSyncVideoGrabToDownloadManager = useCallback(
    (event: {
      id: string;
      action: 'start' | 'progress' | 'complete' | 'error';
      item?: VideoGrabItem;
      progress?: number;
      downloadedBytes?: number;
      totalBytes?: number;
      publicPath?: string;
      downloadUrl?: string;
      errorMessage?: string;
    }) => {
      const dlId = `vg_${event.id}`;
      setDownloadQueue((prev) => {
        if (event.action === 'start' && event.item) {
          const vg = event.item;
          const nextItem: DownloadManagerItem = {
            id: dlId,
            url: vg.url,
            filename: vg.filename,
            title: vg.title,
            mimeType: vg.format.startsWith('mp3') ? 'audio/mpeg' : 'video/mp4',
            source: 'videograb',
            status: 'downloading',
            progress: vg.progress,
            downloadedBytes: 0,
            totalBytes: event.totalBytes || 0,
            speedBps: 0,
            etaSec: null,
            supportsRange: false,
            targetDir: vg.format.startsWith('mp3')
              ? settings.audioOutputDir
              : settings.videoOutputDir,
            qualityLabel: vg.quality,
            formatMode: vg.format.startsWith('mp3') ? 'mp3' : 'mp4',
            createdAt: vg.createdAt,
            linkedVideoGrabId: vg.id,
          };
          return [nextItem, ...prev.filter((d) => d.id !== dlId)];
        }
        return prev.map((d) => {
          if (d.id !== dlId) return d;
          if (event.action === 'progress') {
            return {
              ...d,
              status: 'downloading',
              progress: typeof event.progress === 'number' ? Math.max(d.progress, event.progress) : d.progress,
              downloadedBytes:
                typeof event.downloadedBytes === 'number' ? event.downloadedBytes : d.downloadedBytes,
              totalBytes: typeof event.totalBytes === 'number' && event.totalBytes > 0 ? event.totalBytes : d.totalBytes,
            };
          }
          if (event.action === 'complete') {
            return {
              ...d,
              status: 'completed',
              progress: 100,
              downloadedBytes: event.downloadedBytes ?? d.totalBytes ?? d.downloadedBytes,
              totalBytes: event.totalBytes ?? d.totalBytes,
              speedBps: 0,
              etaSec: 0,
              publicPath: event.publicPath ?? d.publicPath,
              downloadUrl: event.downloadUrl ?? d.downloadUrl,
            };
          }
          return {
            ...d,
            status: event.errorMessage === 'Dibatalkan oleh pengguna' ? 'cancelled' : 'failed',
            speedBps: 0,
            etaSec: null,
            errorMessage: event.errorMessage,
          };
        });
      });
    },
    [settings.audioOutputDir, settings.videoOutputDir]
  );

  // Sync VideoGrab native progress/status changes into linked DownloadManager items
  useEffect(() => {
    setDownloadQueue((prev) => {
      let changed = false;
      const next = prev.map((dl) => {
        if (!dl.linkedVideoGrabId) return dl;
        const vg = videoGrabQueue.find((v) => v.id === dl.linkedVideoGrabId);
        if (!vg) return dl;
        const mappedStatus: DownloadManagerItem['status'] =
          vg.status === 'success'
            ? 'completed'
            : vg.status === 'failed'
              ? vg.errorMessage === 'Dibatalkan oleh pengguna'
                ? 'cancelled'
                : 'failed'
              : vg.status === 'queued'
                ? 'queued'
                : 'downloading';
        if (
          dl.status === mappedStatus &&
          dl.progress === vg.progress &&
          dl.downloadUrl === vg.downloadUrl
        ) {
          return dl;
        }
        changed = true;
        return {
          ...dl,
          status: mappedStatus,
          progress: vg.progress,
          downloadUrl: vg.downloadUrl || dl.downloadUrl,
          errorMessage: vg.errorMessage,
        };
      });
      return changed ? next : prev;
    });
  }, [videoGrabQueue]);

  // YouTube Ad-Free, PiP & Dynamic Island controls
  const handleToggleYouTubePlay = useCallback(() => {
    setYoutubeSession((prev) => ({ ...prev, isPlaying: !prev.isPlaying }));
  }, []);

  const handleNextYouTubeTrack = useCallback(() => {
    setYoutubeSession((prev) => {
      if (!prev.playlist || prev.playlist.length === 0) return prev;
      const nextIdx = (prev.playlistIndex + 1) % prev.playlist.length;
      const track = prev.playlist[nextIdx];
      return {
        ...prev,
        videoId: track.videoId,
        title: track.title,
        channel: track.channel,
        thumbnailUrl: track.thumbnailUrl,
        url: `https://www.youtube.com/watch?v=${track.videoId}`,
        isPlaying: true,
        playlistIndex: nextIdx,
      };
    });
  }, []);

  const handleExpandYouTube = useCallback(() => {
    setYoutubeSession((prev) => ({ ...prev, mode: 'inline' }));
    if (activeTool !== 'smart-browser') {
      handleSelectTool('smart-browser');
    }
  }, [activeTool]);

  const handleCloseYouTube = useCallback(() => {
    setYoutubeSession((prev) => ({ ...prev, active: false, isPlaying: false, mode: 'inline' }));
  }, []);

  const activeBrowserTab =
    browserTabs.find((t) => t.id === activeBrowserTabId) ?? browserTabs[0];

  const activeDownloadProgress = downloadQueue.find(
    (d) => d.status === 'downloading' || d.status === 'connecting'
  )?.progress;

  return (
    <div
      onTouchStart={handleTouchStart}
      onTouchMove={handleTouchMove}
      onTouchEnd={handleTouchEnd}
      onTouchCancel={handleTouchCancel}
      className="relative min-h-screen bg-light-surface dark:bg-dark-surface text-light-on-surface dark:text-dark-on-surface"
    >
      {swipeOffset > 12 && canNavigateBack && (
        <div
          aria-hidden="true"
          className="fixed left-0 top-1/2 -translate-y-1/2 z-50 pointer-events-none flex items-center justify-center w-9 h-9 rounded-full bg-light-primary dark:bg-dark-primary text-light-on-primary dark:text-dark-on-primary shadow-md transition-opacity"
          style={{
            transform: `translate(${Math.min(28, swipeOffset * 0.35 - 12)}px, -50%)`,
            opacity: Math.min(1, swipeOffset / 64),
          }}
        >
          <span className="material-symbols-outlined text-[20px]">arrow_back</span>
        </div>
      )}

      {activeTool === null && (
        <DashboardGrid
          activeTab={homeTab}
          onChangeTab={handleChangeTab}
          onSelectTool={handleSelectTool}
          onOpenSettings={() => handleOpenSettings()}
          isDark={isDark}
          onToggleTheme={() => setIsDark((d) => !d)}
          activeTasks={activeTasks}
          compressorProgress={compressorSession.processing ? compressorSession.progress : undefined}
          editorProgress={editorSession.processing ? editorSession.progress : undefined}
          videoGrabProgress={
            videoGrabQueue.find((q) => q.status === 'downloading')?.progress
          }
          downloadManagerProgress={activeDownloadProgress}
          recentTask={recentTask}
          queue={videoGrabQueue}
          mediaQueue={mediaQueue}
          downloadQueue={downloadQueue}
          onCancelQueueTask={handleCancelVideoGrabTask}
          onCancelMediaTask={handleCancelMediaTask}
          onPauseDownloadTask={handlePauseDownload}
          onResumeDownloadTask={handleResumeDownload}
          onCancelDownloadTask={handleCancelDownload}
          onRemoveDownloadTask={handleRemoveDownload}
          onRemoveQueueTask={(id) =>
            setVideoGrabQueue((prev) => prev.filter((item) => item.id !== id))
          }
          onRemoveMediaTask={(id) =>
            setMediaQueue((prev) => prev.filter((item) => item.id !== id))
          }
          onClearQueue={() => {
            setVideoGrabQueue((prev) =>
              prev.filter((item) => item.status === 'downloading' || item.status === 'queued')
            );
            setMediaQueue((prev) => prev.filter((item) => item.status === 'running'));
            handleClearFinishedDownloads();
          }}
          logs={logs}
          onClearLogs={() => setLogs([])}
          adShieldEnabled={adShieldEnabled}
          onToggleAdShield={() => setAdShieldEnabled((prev) => !prev)}
          hasBrowserSession={hasBrowserSessionStarted}
          lastBrowserTitle={activeBrowserTab?.title}
          lastBrowserUrl={activeBrowserTab?.url}
          onSubmitBrowserUrl={handleSubmitBrowserUrl}
          onRefreshBrowser={handleRefreshBrowserFromHome}
          onOpenActiveBrowser={handleOpenActiveBrowser}
        />
      )}

      {activeTool === 'videograb' && (
        <VideoGrabView
          onBack={handleBackFromUI}
          isDark={isDark}
          onToggleTheme={() => setIsDark((d) => !d)}
          settings={settings}
          queue={videoGrabQueue}
          setQueue={setVideoGrabQueue}
          onCancelTask={handleCancelVideoGrabTask}
          onTaskStateChange={(running) => setTaskRunning('videograb', running)}
          onSyncDownloadItem={handleSyncVideoGrabToDownloadManager}
          onOpenDownloadManager={() => handleSelectTool('download-manager')}
          onAddLog={addLog}
          onUpdateRecentTask={setRecentTask}
        />
      )}

      {activeTool === 'compressor' && (
        <CompressorView
          onBack={handleBackFromUI}
          isDark={isDark}
          onToggleTheme={() => setIsDark((d) => !d)}
          settings={settings}
          session={compressorSession}
          setSession={setCompressorSession}
          onStartCompression={handleStartCompression}
          onAddLog={addLog}
        />
      )}

      {activeTool === 'editor' && (
        <EditorView
          onBack={handleBackFromUI}
          isDark={isDark}
          onToggleTheme={() => setIsDark((d) => !d)}
          settings={settings}
          session={editorSession}
          setSession={setEditorSession}
          onStartExport={handleStartEditorExport}
          onCancelExport={() => {
            if (editorSession.activeTaskId) {
              handleCancelMediaTask(editorSession.activeTaskId);
            }
          }}
          onAddLog={addLog}
        />
      )}

      {activeTool === 'health-api' && (
        <HealthApiView
          onBack={handleBackFromUI}
          isDark={isDark}
          onToggleTheme={() => setIsDark((d) => !d)}
          settings={settings}
          onUpdateSettings={handleSaveSettings}
          onOpenSettings={handleOpenSettings}
          onTaskStateChange={(running) => setTaskRunning('health-api', running)}
          onAddLog={addLog}
          onUpdateRecentTask={setRecentTask}
        />
      )}

      {hasBrowserSessionStarted && (
        <SmartBrowserView
          isActive={activeTool === 'smart-browser'}
          onBack={handleBackFromUI}
          isDark={isDark}
          onToggleTheme={() => setIsDark((d) => !d)}
          settings={settings}
          tabs={browserTabs}
          setTabs={setBrowserTabs}
          activeTabId={activeBrowserTabId}
          setActiveTabId={setActiveBrowserTabId}
          adShieldEnabled={adShieldEnabled}
          setAdShieldEnabled={setAdShieldEnabled}
          youtubeSession={youtubeSession}
          setYoutubeSession={setYoutubeSession}
          externalModalOpen={settingsOpen || exitToastVisible || activeTool !== 'smart-browser'}
          pendingBrowserCommand={pendingBrowserCommand}
          onPendingBrowserCommandConsumed={handlePendingBrowserCommandConsumed}
          registerBackHandler={registerSmartBrowserBackHandler}
          onSendToDownloadManager={handleEnqueueBrowserDownload}
          onAddLog={addLog}
        />
      )}

      {activeTool === 'image-converter' && (
        <ImageConverterView
          onBack={handleBackFromUI}
          isDark={isDark}
          onToggleTheme={() => setIsDark((d) => !d)}
          onTaskStateChange={(running) => setTaskRunning('image-converter', running)}
          onAddLog={addLog}
        />
      )}

      {activeTool === 'download-manager' && (
        <DownloadManagerView
          onBack={handleBackFromUI}
          isDark={isDark}
          onToggleTheme={() => setIsDark((d) => !d)}
          downloads={downloadQueue}
          dlSettings={dlSettings}
          onUpdateDlSettings={setDlSettings}
          onAddDirectDownload={handleAddDirectDownload}
          onAddTorrentDownload={handleAddTorrentDownload}
          onPauseDownload={handlePauseDownload}
          onResumeDownload={handleResumeDownload}
          onCancelDownload={handleCancelDownload}
          onRemoveDownload={handleRemoveDownload}
          onClearFinished={handleClearFinishedDownloads}
          apiBaseUrl={settings.apiBaseUrl}
        />
      )}

      {!isNativeBridgeAvailable() && (
        <YouTubeMiniPlayer
          session={youtubeSession}
          hiddenByInlineStage={
            activeTool === 'smart-browser' &&
            Boolean(activeBrowserTab?.isYoutube) &&
            youtubeSession.mode === 'inline'
          }
          onTogglePlay={handleToggleYouTubePlay}
          onNext={handleNextYouTubeTrack}
          onExpand={handleExpandYouTube}
          onClose={handleCloseYouTube}
        />
      )}

      {settingsOpen && (
        <SettingsModal
          settings={settings}
          initialSatuSehatEnv={settingsSatuSehatEnv}
          initialBpjsEnv={settingsBpjsEnv}
          onSave={handleSaveSettings}
          onClose={handleBackFromUI}
        />
      )}

      {exitToastVisible && (
        <div
          role="status"
          aria-live="polite"
          className="fixed bottom-16 left-1/2 -translate-x-1/2 z-50 px-4 py-2 rounded-full bg-light-on-surface dark:bg-dark-on-surface text-light-surface dark:text-dark-surface font-body text-body-sm shadow-lg whitespace-nowrap"
        >
          Press or swipe back again to exit
        </div>
      )}
    </div>
  );
}

export default App;
