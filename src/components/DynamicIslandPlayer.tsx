import React from 'react';
import { YouTubePlayerSession } from '../types';

interface DynamicIslandPlayerProps {
  session: YouTubePlayerSession;
  onTogglePlay: () => void;
  onNext: () => void;
  onExpand: () => void;
  onShowPip: () => void;
  onClose: () => void;
}

export const DynamicIslandPlayer: React.FC<DynamicIslandPlayerProps> = ({
  session,
  onTogglePlay,
  onNext,
  onExpand,
  onShowPip,
  onClose,
}) => {
  if (!session.active || session.mode === 'inline') return null;

  const hasNext = session.playlist.length > 0;

  return (
    <div
      role="region"
      aria-label="Dynamic Island YouTube Controller"
      className="fixed top-2 left-1/2 -translate-x-1/2 z-[60] max-w-[calc(100vw-24px)]"
    >
      <div className="flex items-center gap-2 pl-1.5 pr-1.5 py-1 rounded-full bg-zinc-950 text-white border border-white/15 shadow-2xl backdrop-blur-md">
        {/* Thumbnail + Equalizer */}
        <button
          type="button"
          onClick={session.mode === 'island' ? onShowPip : onExpand}
          title={session.mode === 'island' ? 'Tampilkan Mini-Player (PiP)' : 'Buka layar penuh'}
          className="flex items-center gap-2 min-w-0 text-left group"
        >
          <div className="relative w-7 h-7 rounded-full overflow-hidden bg-zinc-800 shrink-0 border border-white/15">
            {session.thumbnailUrl ? (
              <img
                src={session.thumbnailUrl}
                alt={session.title}
                referrerPolicy="no-referrer"
                className="w-full h-full object-cover"
              />
            ) : (
              <span className="material-symbols-outlined text-[16px] text-cyan-400 flex items-center justify-center w-full h-full">
                smart_display
              </span>
            )}
          </div>

          <div className="flex flex-col min-w-0 max-w-[130px] sm:max-w-[180px]">
            <span className="text-[11px] font-medium text-white truncate leading-tight">
              {session.title || 'YouTube Background'}
            </span>
            <span className="text-[10px] text-zinc-400 truncate leading-tight">
              {session.channel || 'Ad-Free Playback'}
            </span>
          </div>
        </button>

        {/* Animated Equalizer Bars */}
        <div
          aria-hidden="true"
          className="flex items-end gap-[2px] h-3.5 px-1 shrink-0"
        >
          <span
            className={`w-[2.5px] rounded-full bg-cyan-400 transition-transform duration-150 ${
              session.isPlaying ? 'h-3 animate-[bounce_0.75s_ease-in-out_infinite]' : 'h-1.5 opacity-60'
            }`}
          />
          <span
            className={`w-[2.5px] rounded-full bg-sky-300 transition-transform duration-150 ${
              session.isPlaying ? 'h-3.5 animate-[bounce_0.55s_ease-in-out_infinite_0.15s]' : 'h-2 opacity-60'
            }`}
          />
          <span
            className={`w-[2.5px] rounded-full bg-cyan-400 transition-transform duration-150 ${
              session.isPlaying ? 'h-2.5 animate-[bounce_0.85s_ease-in-out_infinite_0.3s]' : 'h-1 opacity-60'
            }`}
          />
        </div>

        {/* Transport Actions */}
        <div className="flex items-center gap-0.5 shrink-0">
          <button
            type="button"
            onClick={onTogglePlay}
            aria-label={session.isPlaying ? 'Pause' : 'Play'}
            className="w-7 h-7 rounded-full inline-flex items-center justify-center bg-white/10 hover:bg-white/20 text-white transition-colors"
          >
            <span className="material-symbols-outlined text-[16px]">
              {session.isPlaying ? 'pause' : 'play_arrow'}
            </span>
          </button>

          {hasNext && (
            <button
              type="button"
              onClick={onNext}
              aria-label="Next video"
              className="w-7 h-7 rounded-full inline-flex items-center justify-center hover:bg-white/15 text-zinc-200 transition-colors"
            >
              <span className="material-symbols-outlined text-[16px]">skip_next</span>
            </button>
          )}

          <button
            type="button"
            onClick={onExpand}
            aria-label="Expand player"
            title="Expand"
            className="w-7 h-7 rounded-full inline-flex items-center justify-center hover:bg-white/15 text-cyan-300 transition-colors"
          >
            <span className="material-symbols-outlined text-[16px]">open_in_full</span>
          </button>

          <button
            type="button"
            onClick={onClose}
            aria-label="Close player"
            title="Tutup"
            className="w-6 h-6 rounded-full inline-flex items-center justify-center hover:bg-white/15 text-zinc-400 hover:text-white transition-colors"
          >
            <span className="material-symbols-outlined text-[14px]">close</span>
          </button>
        </div>
      </div>
    </div>
  );
};
