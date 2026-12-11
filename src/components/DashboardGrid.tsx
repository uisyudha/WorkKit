import React from 'react';
import { Download, Minimize2, Scissors, Activity, Settings, ArrowUpRight } from 'lucide-react';
import { ActiveTaskMap, ToolId } from '../types';

interface DashboardGridProps {
  onSelectTool: (tool: ToolId) => void;
  onOpenSettings: () => void;
  activeTasks: ActiveTaskMap;
}

interface ToolCardDef {
  id: ToolId;
  title: string;
  description: string;
  meta: string;
  icon: React.ComponentType<{ className?: string }>;
}

const TOOLS: ToolCardDef[] = [
  {
    id: 'videograb',
    title: 'VideoGrab',
    description: 'URL to MP4 / MP3',
    meta: 'MEDIA DOWNLOADER',
    icon: Download,
  },
  {
    id: 'compressor',
    title: 'Compressor',
    description: 'Visually lossless shrink',
    meta: 'H.265 / CRF PRESETS',
    icon: Minimize2,
  },
  {
    id: 'editor',
    title: 'Video Editor',
    description: 'Fast trim & clip merge',
    meta: 'TIMELINE WORKSPACE',
    icon: Scissors,
  },
  {
    id: 'health-api',
    title: 'Health API',
    description: 'BPJS & SatuSehat client',
    meta: 'HMAC + LZ-STRING',
    icon: Activity,
  },
];

export const DashboardGrid: React.FC<DashboardGridProps> = ({
  onSelectTool,
  onOpenSettings,
  activeTasks,
}) => {
  return (
    <div className="mx-auto flex min-h-screen w-full max-w-4xl flex-col px-4 py-4 sm:px-6 sm:py-6">
      {/* Header: App name on left, Settings icon on right */}
      <header className="mb-6 flex items-center justify-between border-b border-[#2D323B] pb-4">
        <div className="flex items-center gap-3">
          <div className="flex h-9 w-9 items-center justify-center rounded-lg border border-[#2D323B] bg-[#181B20] font-mono text-sm font-bold text-[#3B82F6]">
            WK
          </div>
          <div>
            <h1 className="text-[20px] font-semibold tracking-[-0.015em] text-[#F3F4F6]">
              WorkKit
            </h1>
            <p className="font-mono text-[11px] uppercase tracking-[0.08em] text-[#9CA3AF]">
              Modular Utility Suite · v1.0.0
            </p>
          </div>
        </div>

        <button
          type="button"
          onClick={onOpenSettings}
          aria-label="Open Settings"
          className="flex h-9 w-9 items-center justify-center rounded-lg border border-[#2D323B] bg-[#181B20] text-[#9CA3AF] transition-colors hover:border-[#3B82F6] hover:bg-[#22262E] hover:text-[#F3F4F6]"
        >
          <Settings className="h-4 w-4" />
        </button>
      </header>

      {/* Section Header */}
      <div className="mb-3 flex items-center justify-between">
        <span className="text-[12px] font-bold uppercase tracking-[0.08em] text-[#9CA3AF]">
          Active Modules
        </span>
        <span className="font-mono text-[11px] text-[#9CA3AF]">
          {Object.values(activeTasks).filter(Boolean).length} RUNNING
        </span>
      </div>

      {/* 2-Column Bento Grid (12px gap) */}
      <main className="grid grid-cols-1 gap-3 sm:grid-cols-2">
        {TOOLS.map((tool) => {
          const Icon = tool.icon;
          const isRunning = activeTasks[tool.id];

          return (
            <button
              key={tool.id}
              type="button"
              onClick={() => onSelectTool(tool.id)}
              className="group relative flex flex-col justify-between rounded-[12px] border border-[#2D323B] bg-[#181B20] p-4 text-left transition-colors hover:border-[#3B82F6]/70 hover:bg-[#22262E] focus:outline-none focus:ring-1 focus:ring-[#3B82F6]"
            >
              {/* Top row: Monochromatic 24dp icon top-left, background task green dot top-right */}
              <div className="mb-5 flex items-start justify-between">
                <div className="flex h-10 w-10 items-center justify-center rounded-lg border border-[#2D323B] bg-[#0F1115] text-[#F3F4F6] transition-colors group-hover:border-[#3B82F6]/50 group-hover:text-[#3B82F6]">
                  <Icon className="h-6 w-6 stroke-[1.75]" />
                </div>

                <div className="flex items-center gap-2">
                  {isRunning && (
                    <span
                      title="Background task running"
                      className="flex items-center gap-1.5 rounded border border-[#10B981]/30 bg-[#10B981]/10 px-2 py-0.5 font-mono text-[10px] font-medium text-[#10B981]"
                    >
                      <span className="h-2 w-2 rounded-full bg-[#10B981] animate-pulse" />
                      ACTIVE
                    </span>
                  )}
                  <ArrowUpRight className="h-4 w-4 text-[#9CA3AF] opacity-60 transition-transform group-hover:translate-x-0.5 group-hover:-translate-y-0.5 group-hover:text-[#F3F4F6] group-hover:opacity-100" />
                </div>
              </div>

              {/* Bottom row: Tool title (max 2 words) & 1-line description */}
              <div>
                <p className="mb-1 font-mono text-[10px] uppercase tracking-[0.08em] text-[#9CA3AF]">
                  {tool.meta}
                </p>
                <h2 className="text-[16px] font-semibold tracking-tight text-[#F3F4F6]">
                  {tool.title}
                </h2>
                <p className="mt-0.5 text-[13px] text-[#9CA3AF]">{tool.description}</p>
              </div>
            </button>
          );
        })}
      </main>

      {/* Compact local storage & architecture footnote */}
      <footer className="mt-auto pt-8">
        <div className="flex flex-wrap items-center justify-between gap-2 border-t border-[#2D323B] pt-4 font-mono text-[11px] text-[#9CA3AF]">
          <span>LOCAL-FIRST PROCESSING · ZERO BLOAT</span>
          <span>DARK OLED · #0F1115</span>
        </div>
      </footer>
    </div>
  );
};
