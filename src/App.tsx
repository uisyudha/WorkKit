import React, { useState } from 'react';
import { ActiveTaskMap, ToolId, VideoGrabItem, WorkKitSettings } from './types';
import { loadSettings, saveSettings } from './utils/storage';
import { DashboardGrid } from './components/DashboardGrid';
import { VideoGrabView } from './components/VideoGrabView';
import { CompressorView } from './components/CompressorView';
import { EditorView } from './components/EditorView';
import { HealthApiView } from './components/HealthApiView';
import { SettingsModal } from './components/SettingsModal';

export function App() {
  const [activeTool, setActiveTool] = useState<ToolId | null>(null);
  const [settingsOpen, setSettingsOpen] = useState(false);
  const [settings, setSettings] = useState<WorkKitSettings>(() => loadSettings());
  const [videoGrabQueue, setVideoGrabQueue] = useState<VideoGrabItem[]>([]);
  const [activeTasks, setActiveTasks] = useState<ActiveTaskMap>({
    videograb: false,
    compressor: false,
    editor: false,
    'health-api': false,
  });

  const setTaskRunning = (tool: ToolId, running: boolean) => {
    setActiveTasks((prev) => ({ ...prev, [tool]: running }));
  };

  const handleSaveSettings = (next: WorkKitSettings) => {
    setSettings(next);
    saveSettings(next);
  };

  return (
    <div className="min-h-screen bg-[#0F1115] text-[#F3F4F6]">
      {activeTool === null && (
        <DashboardGrid
          onSelectTool={setActiveTool}
          onOpenSettings={() => setSettingsOpen(true)}
          activeTasks={activeTasks}
        />
      )}

      {activeTool === 'videograb' && (
        <VideoGrabView
          onBack={() => setActiveTool(null)}
          settings={settings}
          queue={videoGrabQueue}
          setQueue={setVideoGrabQueue}
          onTaskStateChange={(running) => setTaskRunning('videograb', running)}
        />
      )}

      {activeTool === 'compressor' && (
        <CompressorView
          onBack={() => setActiveTool(null)}
          settings={settings}
          onTaskStateChange={(running) => setTaskRunning('compressor', running)}
        />
      )}

      {activeTool === 'editor' && (
        <EditorView
          onBack={() => setActiveTool(null)}
          settings={settings}
          onTaskStateChange={(running) => setTaskRunning('editor', running)}
        />
      )}

      {activeTool === 'health-api' && (
        <HealthApiView
          onBack={() => setActiveTool(null)}
          settings={settings}
          onOpenSettings={() => setSettingsOpen(true)}
          onTaskStateChange={(running) => setTaskRunning('health-api', running)}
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
