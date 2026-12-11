import React, { useEffect, useState } from 'react';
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

export function App() {
  const [activeTool, setActiveTool] = useState<ToolId | null>(null);
  const [homeTab, setHomeTab] = useState<HomeTab>('tools');
  const [settingsOpen, setSettingsOpen] = useState(false);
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

  useEffect(() => {
    document.documentElement.classList.toggle('dark', isDark);
    try {
      localStorage.setItem('workkit_theme', isDark ? 'dark' : 'light');
    } catch {
      // Ignore storage failures
    }
  }, [isDark]);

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
    <div className="min-h-screen bg-light-surface dark:bg-dark-surface text-light-on-surface dark:text-dark-on-surface">
      {activeTool === null && (
        <DashboardGrid
          activeTab={homeTab}
          onChangeTab={setHomeTab}
          onSelectTool={setActiveTool}
          onOpenSettings={() => setSettingsOpen(true)}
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
          onBack={() => setActiveTool(null)}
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
          onBack={() => setActiveTool(null)}
          settings={settings}
          onTaskStateChange={(running) => setTaskRunning('compressor', running)}
          onAddLog={addLog}
          onUpdateRecentTask={setRecentTask}
        />
      )}

      {activeTool === 'editor' && (
        <EditorView
          onBack={() => setActiveTool(null)}
          settings={settings}
          onTaskStateChange={(running) => setTaskRunning('editor', running)}
          onAddLog={addLog}
          onUpdateRecentTask={setRecentTask}
        />
      )}

      {activeTool === 'health-api' && (
        <HealthApiView
          onBack={() => setActiveTool(null)}
          settings={settings}
          onOpenSettings={() => setSettingsOpen(true)}
          onTaskStateChange={(running) => setTaskRunning('health-api', running)}
          onAddLog={addLog}
          onUpdateRecentTask={setRecentTask}
        />
      )}

      {settingsOpen && (
        <SettingsModal
          settings={settings}
          onSave={handleSaveSettings}
          onClose={() => setSettingsOpen(false)}
        />
      )}
    </div>
  );
}

export default App;
