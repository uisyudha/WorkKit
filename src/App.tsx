import React, { useCallback, useEffect, useRef, useState } from 'react';
import { App as CapacitorApp } from '@capacitor/app';
import { Capacitor } from '@capacitor/core';
import {
  ActiveTaskMap,
  AppLogEntry,
  HomeTab,
  RecentTaskSummary,
  ToolId,
  VideoGrabItem,
  WorkKitSettings,
} from './types';
import { loadSettings, saveSettings } from './utils/storage';
import { DashboardGrid } from './components/DashboardGrid';
import { VideoGrabView } from './components/VideoGrabView';
import { CompressorView } from './components/CompressorView';
import { EditorView } from './components/EditorView';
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

  const setTaskRunning = (tool: ToolId, running: boolean) => {
    setActiveTasks((prev) => ({ ...prev, [tool]: running }));
  };

  const addLog = (
    module: AppLogEntry['module'],
    message: string,
    level: AppLogEntry['level'] = 'info'
  ) => {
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
  };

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
          recentTask={recentTask}
          queue={videoGrabQueue}
          onClearQueue={() => setVideoGrabQueue([])}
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
          onTaskStateChange={(running) => setTaskRunning('videograb', running)}
          onAddLog={addLog}
          onUpdateRecentTask={setRecentTask}
        />
      )}

      {activeTool === 'compressor' && (
        <CompressorView
          onBack={handleBackFromUI}
          settings={settings}
          onTaskStateChange={(running) => setTaskRunning('compressor', running)}
          onAddLog={addLog}
          onUpdateRecentTask={setRecentTask}
        />
      )}

      {activeTool === 'editor' && (
        <EditorView
          onBack={handleBackFromUI}
          settings={settings}
          onTaskStateChange={(running) => setTaskRunning('editor', running)}
          onAddLog={addLog}
          onUpdateRecentTask={setRecentTask}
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
