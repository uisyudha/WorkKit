import React from 'react';
import { ArrowLeft, RotateCcw } from 'lucide-react';

interface TopBarProps {
  title: string;
  subtitle?: string;
  onBack: () => void;
  onReset?: () => void;
  rightSlot?: React.ReactNode;
}

export const TopBar: React.FC<TopBarProps> = ({ title, subtitle, onBack, onReset, rightSlot }) => {
  return (
    <header className="sticky top-0 z-20 flex h-14 items-center justify-between border-b border-[#2D323B] bg-[#0F1115]/95 px-4 backdrop-blur-sm">
      <div className="flex items-center gap-3">
        <button
          type="button"
          onClick={onBack}
          aria-label="Back to Dashboard"
          className="flex h-9 w-9 items-center justify-center rounded-lg border border-[#2D323B] bg-[#181B20] text-[#F3F4F6] transition-colors hover:border-[#3B82F6] hover:bg-[#22262E]"
        >
          <ArrowLeft className="h-4 w-4" />
        </button>
        <div>
          <h1 className="text-[20px] font-semibold leading-tight tracking-[-0.015em] text-[#F3F4F6]">
            {title}
          </h1>
          {subtitle && (
            <p className="font-mono text-[11px] text-[#9CA3AF]">{subtitle}</p>
          )}
        </div>
      </div>

      <div className="flex items-center gap-2">
        {rightSlot}
        {onReset && (
          <button
            type="button"
            onClick={onReset}
            title="Reset workspace"
            className="flex h-9 items-center gap-1.5 rounded-lg border border-[#2D323B] bg-[#181B20] px-3 text-[13px] font-medium text-[#9CA3AF] transition-colors hover:border-[#3D434F] hover:bg-[#22262E] hover:text-[#F3F4F6]"
          >
            <RotateCcw className="h-3.5 w-3.5" />
            <span className="hidden sm:inline">Reset</span>
          </button>
        )}
      </div>
    </header>
  );
};
