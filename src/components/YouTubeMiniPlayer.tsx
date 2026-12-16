import React, { useEffect, useRef, useState } from 'react';
import { YouTubePlayerSession } from '../types';

interface YouTubeMiniPlayerProps {
  session: YouTubePlayerSession;
  hiddenByInlineStage: boolean;
  onTogglePlay: () => void;
  onNext: () => void;
  onExpand: () => void;
  onMinimizeToIsland: () => void;
  onClose: () => void;
}

export const YouTubeMiniPlayer: React.FC<YouTubeMiniPlayerProps> = ({
  session,
  hiddenByInlineStage,
  onTogglePlay,
  onNext,
  onExpand,
  onMinimizeToIsland,
  onClose,
}) => {
  const iframeRef = useRef<HTMLIFrameElement | null>(null);
  const dragRef = useRef<{
    dragging: boolean;
    startX: number;
    startY: number;
    origRight: number;
    origBottom: number;
  } | null>(null);

  const [pos, setPos] = useState({ right: 14, bottom: 78 });

  useEffect(() => {
    if (!session.active || !iframeRef.current?.contentWindow) return;
    try {
      const cmd = session.isPlaying ? 'playVideo' : 'pauseVideo';
      iframeRef.current.contentWindow.postMessage(
        JSON.stringify({ event: 'command', func: cmd, args: [] }),
        '*'
      );
    } catch {
      // ignore cross-origin postMessage timing
    }
  }, [session.isPlaying, session.active, session.videoId]);

  useEffect(() => {
    if (!session.active) return;
    if ('mediaSession' in navigator) {
      try {
        navigator.mediaSession.metadata = new MediaMetadata({
          title: session.title || 'YouTube Ad-Free',
          artist: session.channel || 'WorkBench Smart Browser',
          artwork: session.thumbnailUrl
            ? [{ src: session.thumbnailUrl, sizes: '480x360', type: 'image/jpeg' }]
            : [],
        });
        navigator.mediaSession.playbackState = session.isPlaying ? 'playing' : 'paused';
        navigator.mediaSession.setActionHandler('play', onTogglePlay);
        navigator.mediaSession.setActionHandler('pause', onTogglePlay);
        if (session.playlist.length > 0) {
          navigator.mediaSession.setActionHandler('nexttrack', onNext);
        }
      } catch {
        // Ignore MediaSession unsupported handlers
      }
    }
  }, [session.active, session.title, session.channel, session.thumbnailUrl, session.isPlaying, session.playlist.length, onTogglePlay, onNext]);

  if (!session.active || !session.videoId) return null;

  const isPipVisible = session.mode === 'pip' && !hiddenByInlineStage;
  const isIslandOnly = session.mode === 'island' || hiddenByInlineStage;

  const handlePointerDown = (e: React.PointerEvent<HTMLDivElement>) => {
    if ((e.target as HTMLElement).closest('button')) return;
    dragRef.current = {
      dragging: true,
      startX: e.clientX,
      startY: e.clientY,
      origRight: pos.right,
      origBottom: pos.bottom,
    };
    e.currentTarget.setPointerCapture(e.pointerId);
  };

  const handlePointerMove = (e: React.PointerEvent<HTMLDivElement>) => {
    if (!dragRef.current?.dragging) return;
    const dx = e.clientX - dragRef.current.startX;
    const dy = e.clientY - dragRef.current.startY;
    const maxRight = Math.max(8, window.innerWidth - 260);
    const maxBottom = Math.max(16, window.innerHeight - 210);
    setPos({
      right: Math.min(maxRight, Math.max(8, dragRef.current.origRight - dx)),
      bottom: Math.min(maxBottom, Math.max(16, dragRef.current.origBottom - dy)),
    });
  };

  const handlePointerUp = () => {
    dragRef.current = null;
  };

  const embedSrc = `https://www.youtube-nocookie.com/embed/${encodeURIComponent(
    session.videoId
  )}?autoplay=1&rel=0&modestbranding=1&playsinline=1&enablejsapi=1`;

  return (
    <div
      aria-label="YouTube Floating Mini Player"
      style={
        isPipVisible
          ? { right: `${pos.right}px`, bottom: `${pos.bottom}px` }
          : undefined
      }
      className={
        isPipVisible
          ? 'fixed z-50 w-[248px] rounded-xl overflow-hidden bg-zinc-950 text-white border border-white/15 shadow-2xl select-none touch-none'
          : // Keep iframe mounted off-screen (1x1) during Dynamic Island background playback so audio continues smoothly
            'fixed -left-[9999px] -top-[9999px] w-px h-px overflow-hidden opacity-0 pointer-events-none'
      }
    >
      {/* Drag Handle Bar */}
      <div
        onPointerDown={handlePointerDown}
        onPointerMove={handlePointerMove}
        onPointerUp={handlePointerUp}
        className="flex items-center justify-between gap-1.5 px-2.5 py-1.5 bg-zinc-900/95 cursor-grab active:cursor-grabbing border-b border-white/10"
      >
        <div className="flex items-center gap-1.5 min-w-0">
          <span className="material-symbols-outlined text-[14px] text-cyan-400 shrink-0">
            drag_indicator
          </span>
          <span className="text-[11px] font-medium truncate text-zinc-100">
            {session.title || 'YouTube PiP'}
          </span>
        </div>
        <div className="flex items-center gap-0.5 shrink-0">
          <button
            type="button"
            onClick={onMinimizeToIsland}
            title="Sembunyikan ke Dynamic Island"
            aria-label="Minimize to Dynamic Island"
            className="w-6 h-6 rounded inline-flex items-center justify-center hover:bg-white/10 text-zinc-300"
          >
            <span className="material-symbols-outlined text-[15px]">picture_in_picture_alt</span>
          </button>
          <button
            type="button"
            onClick={onExpand}
            title="Kembali ke Smart Browser"
            aria-label="Expand to Smart Browser"
            className="w-6 h-6 rounded inline-flex items-center justify-center hover:bg-white/10 text-cyan-300"
          >
            <span className="material-symbols-outlined text-[15px]">open_in_full</span>
          </button>
          <button
            type="button"
            onClick={onClose}
            title="Tutup pemutar"
            aria-label="Close mini player"
            className="w-6 h-6 rounded inline-flex items-center justify-center hover:bg-white/10 text-zinc-400 hover:text-white"
          >
            <span className="material-symbols-outlined text-[15px]">close</span>
          </button>
        </div>
      </div>

      {/* Video Frame (kept mounted even in island mode for background audio) */}
      <div className={isIslandOnly ? 'w-1 h-1' : 'relative w-full aspect-video bg-black'}>
        <iframe
          ref={iframeRef}
          src={embedSrc}
          title={session.title || 'YouTube Player'}
          allow="accelerometer; autoplay; clipboard-write; encrypted-media; gyroscope; picture-in-picture"
          allowFullScreen
          className="w-full h-full border-0"
        />
      </div>

      {/* Bottom Mini Controls */}
      {isPipVisible && (
        <div className="flex items-center justify-between gap-2 px-2.5 py-1.5 bg-zinc-900/95 border-t border-white/10">
          <span className="text-[10px] text-zinc-400 truncate">
            {session.channel || 'Ad-Free · Background Ready'}
          </span>
          <div className="flex items-center gap-1 shrink-0">
            <button
              type="button"
              onClick={onTogglePlay}
              className="inline-flex items-center justify-center w-7 h-7 rounded-full bg-cyan-500 text-zinc-950 hover:bg-cyan-400 transition-colors"
              aria-label={session.isPlaying ? 'Pause' : 'Play'}
            >
              <span className="material-symbols-outlined text-[16px]">
                {session.isPlaying ? 'pause' : 'play_arrow'}
              </span>
            </button>
            {session.playlist.length > 0 && (
              <button
                type="button"
                onClick={onNext}
                className="inline-flex items-center justify-center w-7 h-7 rounded-full bg-white/10 hover:bg-white/20 text-white transition-colors"
                aria-label="Next video"
              >
                <span className="material-symbols-outlined text-[16px]">skip_next</span>
              </button>
            )}
          </div>
        </div>
      )}
    </div>
  );
};
