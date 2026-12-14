import React, { useCallback, useEffect, useRef, useState } from 'react';
import { App as CapacitorApp } from '@capacitor/app';
import { Capacitor } from '@capacitor/core';
import {
  ActiveTaskMap,
  AppLogEntry,
  CompressorSessionState,
  EditorSessionState,
  HomeTab,
  MediaQueueItem,
  RecentTaskSummary,
  ToolId,
  VideoGrabItem,
  WorkKitSettings,
} from './types';
import { formatBytes, mergeVideosInBrowser, transcodeVideoInBrowser } from './utils/media';
import {
  isNativeBridgeAvailable,
  runNativeVideoTransform,
  WorkKitNative,
} from './utils/nativeBridge';
import { loadSettings, saveSettings } from './utils/storage';
import { DashboardGrid } from './components/DashboardGrid';
import { VideoGrabView } from './components/VideoGrabView';
import { CompressorView } from './components/CompressorView';
import { EditorExportParams, EditorView } from './components/EditorView';
import { HealthApiView } from './components/HealthApiView';
import { SettingsModal } from './components/SettingsModal';

interface NavHistoryState {
  __workbenchNav: true;
  activeTool: ToolId | null;
  homeTab: HomeTab;
  settingsOpen: boolean;
}

export function App() {
  const [activeTool, setActiveTool] = useState<ToolId | null>(null);
  const [homeTab, setHomeTab] = useState<HomeTab>('tools');
  const [settingsOpen, setSettingsOpen] = useState(false);
  const [settingsSatuSehatEnv, setSettingsSatuSehatEnv] = useState<'staging' | 'production'>('production');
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
    'health-api': false,
  });

  const compressorTaskIdRef = useRef<string | null>(null);
  compressorTaskIdRef.current = compressorSession.activeTaskId;

  const editorTaskIdRef = useRef<string | null>(null);
  editorTaskIdRef.current = editorSession.activeTaskId;

  const editorAbortRef = useRef<AbortController | null>(null);

  const videoGrabQueueRef = useRef<VideoGrabItem[]>(videoGrabQueue);
  videoGrabQueueRef.current = videoGrabQueue;

  const navRef = useRef({ activeTool, homeTab, settingsOpen });
  navRef.current = { activeTool, homeTab, settingsOpen };

  const lastBackPressRef = useRef<number>(0);
  const exitTimerRef = useRef<number | null>(null);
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
      if (current.homeTab !== 'tools') {
        setHomeTab('tools');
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

  // Sync browser history on Web / mobile browser
  useEffect(() => {
    if (isNative) return;

    const initial: NavHistoryState = {
      __workbenchNav: true,
      activeTool: null,
      homeTab: 'tools',
      settingsOpen: false,
    };
    window.history.replaceState(initial, '');

    const onPopState = (event: PopStateEvent) => {
      const state = event.state as Partial<NavHistoryState> | null;
      if (state && state.__workbenchNav) {
        setSettingsOpen(Boolean(state.settingsOpen));
        setActiveTool(state.activeTool ?? null);
        setHomeTab(state.homeTab ?? 'tools');
      } else {
        setSettingsOpen(false);
        setActiveTool(null);
        setHomeTab('tools');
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
      stepBackState(true);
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
  }, [isNative, stepBackState]);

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
    pushWebHistory({ activeTool: tool, homeTab, settingsOpen: false });
    setActiveTool(tool);
  };

  const handleChangeTab = (tab: HomeTab) => {
    const prevTab = navRef.current.homeTab;
    if (tab === prevTab) return;
    if (tab !== 'tools' && prevTab === 'tools') {
      pushWebHistory({ activeTool: null, homeTab: tab, settingsOpen: false });
    } else {
      pushWebHistory({ activeTool: null, homeTab: tab, settingsOpen: false }, true);
    }
    setHomeTab(tab);
  };

  const handleOpenSettings = (ssEnvOverride?: 'staging' | 'production') => {
    if (ssEnvOverride) {
      setSettingsSatuSehatEnv(ssEnvOverride);
    }
    pushWebHistory({ activeTool, homeTab, settingsOpen: true });
    setSettingsOpen(true);
  };

  const handleBackFromUI = useCallback(() => {
    if (!isNative) {
      const state = window.history.state as Partial<NavHistoryState> | null;
      if (
        state?.__workbenchNav &&
        (state.settingsOpen || state.activeTool !== null || state.homeTab !== 'tools')
      ) {
        window.history.back();
        return;
      }
    }
    stepBackState(false);
  }, [isNative, stepBackState]);

  // In-app left-to-right edge swipe-back gesture (for browser & inner-edge swipes)
  const canNavigateBack = settingsOpen || activeTool !== null || homeTab !== 'tools';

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
          recentTask={recentTask}
          queue={videoGrabQueue}
          mediaQueue={mediaQueue}
          onCancelQueueTask={handleCancelVideoGrabTask}
          onCancelMediaTask={handleCancelMediaTask}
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
          }}
          logs={logs}
          onClearLogs={() => setLogs([])}
        />
      )}

      {activeTool === 'videograb' && (
        <VideoGrabView
          onBack={handleBackFromUI}
          settings={settings}
          queue={videoGrabQueue}
          setQueue={setVideoGrabQueue}
          onCancelTask={handleCancelVideoGrabTask}
          onTaskStateChange={(running) => setTaskRunning('videograb', running)}
          onAddLog={addLog}
          onUpdateRecentTask={setRecentTask}
        />
      )}

      {activeTool === 'compressor' && (
        <CompressorView
          onBack={handleBackFromUI}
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
          settings={settings}
          onUpdateSettings={handleSaveSettings}
          onOpenSettings={handleOpenSettings}
          onTaskStateChange={(running) => setTaskRunning('health-api', running)}
          onAddLog={addLog}
          onUpdateRecentTask={setRecentTask}
        />
      )}

      {settingsOpen && (
        <SettingsModal
          settings={settings}
          initialSatuSehatEnv={settingsSatuSehatEnv}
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
