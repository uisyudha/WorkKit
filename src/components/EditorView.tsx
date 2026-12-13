import React, { useEffect, useRef, useState } from 'react';
import { App as CapacitorApp } from '@capacitor/app';
import { TopBar } from './TopBar';
import { AppLogEntry, MediaQueueItem, RecentTaskSummary, VideoMetadata, WorkKitSettings } from '../types';
import {
  extractTimelineFrames,
  formatBytes,
  formatTimestamp,
  mergeVideosInBrowser,
  readVideoMetadata,
  readVideoMetadataFromSource,
  transcodeVideoInBrowser,
} from '../utils/media';
import {
  isNativeBridgeAvailable,
  pickNativeFilesMetadata,
  runNativeVideoTransform,
  WorkKitNative,
} from '../utils/nativeBridge';

interface EditorClip extends VideoMetadata {
  uid: string;
  startSec: number;
  endSec: number;
  frames: string[];
}

interface EditorViewProps {
  onBack: () => void;
  settings: WorkKitSettings;
  onTaskStateChange: (running: boolean) => void;
  onAddLog: (module: AppLogEntry['module'], message: string, level?: AppLogEntry['level']) => void;
  onUpdateRecentTask: (summary: RecentTaskSummary) => void;
  onUpsertMediaQueue?: (item: MediaQueueItem) => void;
  onUpdateMediaQueue?: (id: string, patch: Partial<MediaQueueItem>) => void;
}

function shortTime(sec: number): string {
  if (!Number.isFinite(sec) || sec < 0) return '00:00';
  const m = Math.floor(sec / 60);
  const s = Math.floor(sec % 60);
  return `${String(m).padStart(2, '0')}:${String(s).padStart(2, '0')}`;
}

function shortTimeDec(sec: number): string {
  if (!Number.isFinite(sec) || sec < 0) return '00:00.0';
  const m = Math.floor(sec / 60);
  const s = Math.floor(sec % 60);
  const d = Math.floor((sec % 1) * 10);
  return `${String(m).padStart(2, '0')}:${String(s).padStart(2, '0')}.${d}`;
}

export const EditorView: React.FC<EditorViewProps> = ({
  onBack,
  settings,
  onTaskStateChange,
  onAddLog,
  onUpdateRecentTask,
  onUpsertMediaQueue,
  onUpdateMediaQueue,
}) => {
  const galleryInputRef = useRef<HTMLInputElement | null>(null);
  const filesInputRef = useRef<HTMLInputElement | null>(null);
  const videoElRef = useRef<HTMLVideoElement | null>(null);
  const timelineRef = useRef<HTMLDivElement | null>(null);

  const [clips, setClips] = useState<EditorClip[]>([]);
  const [selectedIndex, setSelectedIndex] = useState(0);
  const [currentSec, setCurrentSec] = useState(0);
  const [isPlaying, setIsPlaying] = useState(false);
  const [draggingHandle, setDraggingHandle] = useState<'left' | 'right' | null>(null);

  const [processing, setProcessing] = useState(false);
  const [progress, setProgress] = useState(0);
  const [outputUrl, setOutputUrl] = useState<string | null>(null);
  const [outputFilename, setOutputFilename] = useState('edited_video.mp4');
  const [savedPublicPath, setSavedPublicPath] = useState<string | null>(null);
  const [errorMsg, setErrorMsg] = useState<string | null>(null);
  const activeTaskIdRef = useRef<string | null>(null);

  const safeIndex = clips.length > 0 ? Math.min(selectedIndex, clips.length - 1) : 0;
  const activeClip = clips[safeIndex] || null;

  useEffect(() => {
    if (!isNativeBridgeAvailable()) return;
    const handlePromise = CapacitorApp.addListener('appStateChange', ({ isActive }) => {
      if (!isActive || !activeTaskIdRef.current) return;
      const tid = activeTaskIdRef.current;
      void WorkKitNative.getDownloadTaskState({ taskId: tid }).then((snap) => {
        if (!snap.found) return;
        if (snap.status === 'downloading') {
          if (typeof snap.progress === 'number') setProgress(snap.progress);
        } else if (snap.status === 'success') {
          activeTaskIdRef.current = null;
          setProgress(100);
          if (snap.publicPath) setSavedPublicPath(snap.publicPath);
          if (snap.filename) setOutputFilename(snap.filename);
          setProcessing(false);
          onTaskStateChange(false);
        } else if (snap.status === 'failed') {
          activeTaskIdRef.current = null;
          setErrorMsg(snap.error || 'Export failed');
          setProcessing(false);
          onTaskStateChange(false);
        }
      }).catch(() => {});
    });
    return () => {
      void handlePromise.then((h) => h.remove());
    };
  }, [onTaskStateChange]);

  useEffect(() => {
    if (!isNativeBridgeAvailable() || !processing) return;
    const tid = activeTaskIdRef.current;
    if (!tid) return;
    const timer = window.setInterval(() => {
      void WorkKitNative.getDownloadTaskState({ taskId: tid })
        .then((snap) => {
          if (!snap.found || snap.status !== 'downloading' || typeof snap.progress !== 'number') return;
          const pct = Math.max(0, Math.min(99, snap.progress));
          setProgress((prev) => Math.max(prev, pct));
          onUpdateMediaQueue?.(tid, { progress: pct });
        })
        .catch(() => {});
    }, 750);
    return () => window.clearInterval(timer);
  }, [onUpdateMediaQueue, processing]);

  // Lazily extract thumbnail strip when user selects a clip whose frames aren't loaded yet
  useEffect(() => {
    if (!activeClip || activeClip.frames.length > 0) return;
    let cancelled = false;
    const targetUid = activeClip.uid;
    void extractTimelineFrames(activeClip.objectUrl, activeClip.durationSec, 8).then((thumbs) => {
      if (cancelled || thumbs.length === 0) return;
      setClips((prev) => prev.map((c) => (c.uid === targetUid ? { ...c, frames: thumbs } : c)));
    });
    return () => {
      cancelled = true;
    };
  }, [activeClip]);

  const appendLoadedClips = async (loaded: VideoMetadata[]) => {
    if (loaded.length === 0) return;
    const newEditorClips: EditorClip[] = loaded.map((meta, idx) => ({
      ...meta,
      uid: `clip_${Date.now()}_${idx}_${Math.random().toString(36).slice(2, 6)}`,
      startSec: 0,
      endSec: meta.durationSec,
      frames: [],
    }));

    const nextIndex = clips.length === 0 ? 0 : clips.length;
    setClips((prev) => [...prev, ...newEditorClips]);
    setSelectedIndex(nextIndex);
    setCurrentSec(0);
    setIsPlaying(false);
    onAddLog('Editor', `Added ${newEditorClips.length} clip(s) to timeline`, 'info');
  };

  const handleAddFiles = async (fileList: FileList) => {
    setErrorMsg(null);
    setOutputUrl(null);
    setSavedPublicPath(null);
    const loaded: VideoMetadata[] = [];
    for (const file of Array.from(fileList)) {
      try {
        const meta = await readVideoMetadata(file);
        loaded.push(meta);
      } catch (err) {
        onAddLog('Editor', `Skipped ${file.name}: ${err instanceof Error ? err.message : 'invalid'}`, 'warning');
      }
    }
    await appendLoadedClips(loaded);
  };

  const handlePickFromFiles = async () => {
    setErrorMsg(null);
    try {
      const picked = await pickNativeFilesMetadata(true);
      if (picked !== null) {
        if (picked.length > 0) {
          setOutputUrl(null);
          setSavedPublicPath(null);
          const loaded: VideoMetadata[] = [];
          for (const item of picked) {
            try {
              const meta = await readVideoMetadataFromSource({
                objectUrl: item.objectUrl,
                name: item.name,
                sizeBytes: item.size,
                mimeType: item.mimeType,
                nativePath: item.path,
              });
              loaded.push(meta);
            } catch (err) {
              onAddLog('Editor', `Skipped ${item.name}: ${err instanceof Error ? err.message : 'invalid'}`, 'warning');
            }
          }
          await appendLoadedClips(loaded);
        }
        return;
      }
    } catch (err) {
      const msg = err instanceof Error ? err.message : 'Failed to open file manager';
      setErrorMsg(msg);
      onAddLog('Editor', msg, 'error');
      return;
    }
    filesInputRef.current?.click();
  };

  const updateActiveTrim = (nextStart: number, nextEnd: number) => {
    if (!activeClip) return;
    const minSpan = Math.min(0.3, activeClip.durationSec * 0.5);
    const clampedStart = Math.max(0, Math.min(nextStart, nextEnd - minSpan));
    const clampedEnd = Math.min(activeClip.durationSec, Math.max(nextEnd, clampedStart + minSpan));
    const targetUid = activeClip.uid;
    setClips((prev) =>
      prev.map((c) => (c.uid === targetUid ? { ...c, startSec: clampedStart, endSec: clampedEnd } : c))
    );
  };

  const handleTimelinePointerMove = (e: React.PointerEvent<HTMLDivElement>) => {
    if (!draggingHandle || !timelineRef.current || !activeClip) return;
    const rect = timelineRef.current.getBoundingClientRect();
    const ratio = Math.max(0, Math.min(1, (e.clientX - rect.left) / rect.width));
    const sec = ratio * activeClip.durationSec;

    if (draggingHandle === 'left') {
      updateActiveTrim(sec, activeClip.endSec);
      if (videoElRef.current) {
        videoElRef.current.currentTime = Math.max(0, Math.min(sec, activeClip.endSec - 0.3));
      }
    } else {
      updateActiveTrim(activeClip.startSec, sec);
      if (videoElRef.current) {
        videoElRef.current.currentTime = Math.min(activeClip.durationSec, Math.max(sec, activeClip.startSec + 0.3));
      }
    }
  };

  const selectClipAt = (idx: number) => {
    if (videoElRef.current) {
      videoElRef.current.pause();
    }
    setIsPlaying(false);
    setSelectedIndex(idx);
    const clip = clips[idx];
    setCurrentSec(clip ? clip.startSec : 0);
  };

  const moveClip = (idx: number, delta: -1 | 1) => {
    const target = idx + delta;
    if (target < 0 || target >= clips.length) return;
    setClips((prev) => {
      const next = [...prev];
      const [moved] = next.splice(idx, 1);
      next.splice(target, 0, moved);
      return next;
    });
    if (safeIndex === idx) {
      setSelectedIndex(target);
    } else if (safeIndex === target) {
      setSelectedIndex(idx);
    }
  };

  const duplicateClip = (idx: number) => {
    const src = clips[idx];
    if (!src) return;
    const copy: EditorClip = {
      ...src,
      uid: `clip_${Date.now()}_${Math.random().toString(36).slice(2, 6)}`,
    };
    setClips((prev) => {
      const next = [...prev];
      next.splice(idx + 1, 0, copy);
      return next;
    });
    setSelectedIndex(idx + 1);
    onAddLog('Editor', `Duplicated ${src.name} to cut an extra segment`, 'info');
  };

  const removeClip = (idx: number) => {
    if (clips.length === 1) {
      setClips([]);
      setSelectedIndex(0);
      setCurrentSec(0);
      setIsPlaying(false);
      return;
    }
    setClips((prev) => prev.filter((_, i) => i !== idx));
    if (safeIndex >= idx && safeIndex > 0) {
      setSelectedIndex(safeIndex - 1);
    }
  };

  const togglePlay = () => {
    const v = videoElRef.current;
    if (!v || !activeClip) return;
    if (v.paused) {
      if (v.currentTime < activeClip.startSec || v.currentTime >= activeClip.endSec - 0.05) {
        v.currentTime = activeClip.startSec;
      }
      void v.play();
      setIsPlaying(true);
    } else {
      v.pause();
      setIsPlaying(false);
    }
  };

  const handleExport = async () => {
    if (clips.length === 0 || processing) return;
    const primary = clips[0];
    const isMerge = clips.length >= 2;
    const anyTrimmed = clips.some((c) => c.startSec > 0.05 || c.endSec < c.durationSec - 0.05);

    setProcessing(true);
    setProgress(0);
    setOutputUrl(null);
    setSavedPublicPath(null);
    setErrorMsg(null);
    onTaskStateChange(true);

    const taskLabel = isMerge
      ? anyTrimmed
        ? `Trim & merging ${clips.length} clips`
        : `Merging ${clips.length} clips`
      : `Trimming ${primary.name}`;
    onUpdateRecentTask({ label: taskLabel, status: 'running' });

    const bgTitle = isMerge ? `Menggabungkan ${clips.length} Video` : `Memotong ${primary.name}`;
    const evenTargetW = Math.max(144, Math.round(primary.width / 2) * 2);
    const evenTargetH = Math.max(144, Math.round(primary.height / 2) * 2);
    const queueId = `ed_${Date.now()}_${Math.random().toString(36).slice(2, 6)}`;
    const prefix = isMerge ? 'merge' : 'trim';
    const initialOutName = `workbench_${prefix}_${Date.now()}.mp4`;

    onUpsertMediaQueue?.({
      id: queueId,
      tool: 'editor',
      filename: initialOutName,
      detailLabel: isMerge ? `Merge ${clips.length} clips` : 'Trim clip',
      progress: 0,
      sizeLabel: formatBytes(primary.sizeBytes),
      status: 'running',
      createdAt: new Date().toLocaleTimeString('en-US', { hour12: false }),
    });

    try {
      if (isNativeBridgeAvailable()) {
        const outName = initialOutName;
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

        activeTaskIdRef.current = queueId;
        const res = await runNativeVideoTransform({
          taskId: queueId,
          clips: transformClips,
          targetWidth: isMerge ? evenTargetW : 0,
          targetHeight: isMerge ? evenTargetH : 0,
          bitrate: 3_000_000,
          filename: outName,
          targetDir: settings.videoOutputDir,
          title: bgTitle,
          onProgress: (pct) => {
            setProgress((prev) => Math.max(prev, pct));
            onUpdateMediaQueue?.(queueId, { progress: pct });
          },
          onClipStaged: (idx, nativePath) => {
            setClips((prev) => prev.map((c, i) => (i === idx ? { ...c, nativePath } : c)));
          },
        });

        activeTaskIdRef.current = null;
        setProgress(100);
        setOutputFilename(res.filename);
        setSavedPublicPath(res.publicPath);
        const sizeLabel = formatBytes(res.sizeBytes);
        onUpdateMediaQueue?.(queueId, {
          filename: res.filename,
          progress: 100,
          sizeLabel,
          status: 'success',
          publicPath: res.publicPath,
        });

        onAddLog('Editor', `Exported ${res.filename} (${sizeLabel}) -> ${res.publicPath}`, 'success');
        onUpdateRecentTask({
          label: isMerge ? 'Clips trimmed & merged (MP4)' : 'Video trimmed (MP4)',
          sizeLabel,
          status: 'success',
        });
      } else {
        const result = isMerge
          ? await mergeVideosInBrowser({
              clips,
              targetWidth: primary.width,
              targetHeight: primary.height,
              onProgress: (pct) => {
                setProgress(pct);
                onUpdateMediaQueue?.(queueId, { progress: pct });
              },
            })
          : await transcodeVideoInBrowser({
              sourceUrl: primary.objectUrl,
              startSec: primary.startSec,
              endSec: primary.endSec,
              targetWidth: primary.width,
              targetHeight: primary.height,
              videoBitsPerSecond: 3_000_000,
              onProgress: (pct) => {
                setProgress(pct);
                onUpdateMediaQueue?.(queueId, { progress: pct });
              },
            });

        const ext = result.mimeType.includes('mp4') ? 'mp4' : 'webm';
        const outName = `workbench_${prefix}_${Date.now()}.${ext}`;
        const objUrl = URL.createObjectURL(result.blob);
        setOutputUrl(objUrl);
        setOutputFilename(outName);
        const sizeLabel = formatBytes(result.blob.size);
        onUpdateMediaQueue?.(queueId, {
          filename: outName,
          progress: 100,
          sizeLabel,
          status: 'success',
          downloadUrl: objUrl,
        });

        onAddLog('Editor', `Exported ${outName} (${sizeLabel}) -> ${settings.videoOutputDir}`, 'success');
        onUpdateRecentTask({
          label: isMerge ? 'Clips trimmed & merged' : 'Video trimmed',
          sizeLabel,
          status: 'success',
        });
      }
    } catch (err) {
      activeTaskIdRef.current = null;
      const msg = err instanceof Error ? err.message : 'Export failed';
      setErrorMsg(msg);
      onUpdateMediaQueue?.(queueId, { status: 'failed', errorMessage: msg });
      onAddLog('Editor', msg, 'error');
      onUpdateRecentTask({ label: 'Video export failed', status: 'error' });
    } finally {
      activeTaskIdRef.current = null;
      setProcessing(false);
      onTaskStateChange(false);
    }
  };

  const totalOutDuration = clips.reduce((acc, c) => acc + Math.max(0, c.endSec - c.startSec), 0);
  const activeTrimDuration = activeClip ? Math.max(0, activeClip.endSec - activeClip.startSec) : 0;
  const activeTrimmed = activeClip
    ? activeClip.startSec > 0.05 || activeClip.endSec < activeClip.durationSec - 0.05
    : false;
  const leftPct = activeClip ? (activeClip.startSec / activeClip.durationSec) * 100 : 0;
  const rightPct = activeClip ? (activeClip.endSec / activeClip.durationSec) * 100 : 100;

  return (
    <div className="min-h-screen max-w-[420px] mx-auto flex flex-col bg-light-surface dark:bg-dark-surface sm:border-x sm:border-light-outline-variant/60 dark:sm:border-dark-outline-variant/60 transition-colors duration-200">
      <TopBar
        title="Video Editor"
        onBack={onBack}
        rightSlot={
          <span className="font-mono text-mono-sm text-light-on-surface-variant dark:text-dark-on-surface-variant tabular-nums">
            {activeClip ? `${activeClip.height}p • MP4` : 'MP4'}
          </span>
        }
      />

      <input
        ref={galleryInputRef}
        type="file"
        accept="video/*"
        multiple
        className="hidden"
        onChange={(e) => {
          if (e.target.files) void handleAddFiles(e.target.files);
          e.target.value = '';
        }}
      />

      <input
        ref={filesInputRef}
        type="file"
        accept=".mp4,.mkv,.webm,.mov,.avi,.m4v,.3gp,application/octet-stream"
        multiple
        className="hidden"
        onChange={(e) => {
          if (e.target.files) void handleAddFiles(e.target.files);
          e.target.value = '';
        }}
      />

      <main className="flex-1 px-page-margin py-gutter-lg flex flex-col gap-gutter-lg">
        {/* Zone 1: 16:9 Active Clip Preview Player */}
        <section aria-label="Video preview player" className="flex flex-col gap-gutter-sm">
          <div className="relative aspect-video w-full rounded-md overflow-hidden bg-light-surface-container-highest dark:bg-dark-surface-container-lowest border border-light-outline-variant dark:border-dark-outline-variant">
            {activeClip ? (
              <video
                key={activeClip.uid}
                ref={videoElRef}
                src={activeClip.objectUrl}
                className="w-full h-full object-contain bg-black"
                onLoadedMetadata={() => {
                  const v = videoElRef.current;
                  if (v && activeClip.startSec > 0.05) {
                    v.currentTime = activeClip.startSec;
                    setCurrentSec(activeClip.startSec);
                  }
                }}
                onTimeUpdate={() => {
                  const v = videoElRef.current;
                  if (!v || !activeClip) return;
                  setCurrentSec(v.currentTime);
                  if (v.currentTime >= activeClip.endSec) {
                    v.pause();
                    setIsPlaying(false);
                  }
                }}
                onEnded={() => setIsPlaying(false)}
              />
            ) : (
              <div className="w-full h-full flex flex-col items-center justify-center gap-gutter-xs text-light-on-surface-variant dark:text-dark-on-surface-variant">
                <span className="material-symbols-outlined text-[32px]">movie_edit</span>
                <span className="font-mono text-mono-sm">Add clips below to trim & merge</span>
              </div>
            )}

            {activeClip && (
              <div className="absolute top-2 left-2 right-2 flex items-center justify-between gap-2 pointer-events-none">
                <span className="px-2 py-0.5 rounded bg-black/70 text-white font-mono text-[11px] truncate max-w-[72%]">
                  #{safeIndex + 1} {activeClip.name}
                </span>
                {activeTrimmed && (
                  <span className="px-2 py-0.5 rounded bg-light-primary text-light-on-primary font-mono text-[10px] shrink-0">
                    Trimmed
                  </span>
                )}
              </div>
            )}

            {activeClip && (
              <div className="absolute inset-0 flex items-center justify-center bg-black/15">
                <button
                  type="button"
                  onClick={togglePlay}
                  aria-label="Play or pause video"
                  className="w-12 h-12 rounded-full bg-light-surface-container-low/95 dark:bg-dark-surface-container-low/90 border border-light-outline-variant dark:border-dark-outline-variant text-light-primary dark:text-dark-primary flex items-center justify-center hover:border-light-primary dark:hover:border-dark-primary transition-colors duration-100"
                >
                  <span
                    className="material-symbols-outlined text-[26px]"
                    style={{ fontVariationSettings: "'FILL' 1" }}
                  >
                    {isPlaying ? 'pause' : 'play_arrow'}
                  </span>
                </button>
              </div>
            )}

            <div className="absolute bottom-0 inset-x-0 px-gutter-md py-gutter-xs bg-light-surface-container-low/90 dark:bg-dark-surface-container-lowest/85 border-t border-light-outline-variant dark:border-dark-outline-variant flex items-center justify-between">
              <span className="font-mono text-mono-sm text-light-on-surface dark:text-dark-on-surface tabular-nums">
                {activeClip
                  ? `${shortTime(currentSec)} / ${shortTime(activeClip.durationSec)}`
                  : '00:00 / 00:00'}
              </span>
              <span className="font-mono text-mono-sm text-light-primary dark:text-dark-primary tabular-nums">
                {activeClip ? `Cut: ${shortTimeDec(activeTrimDuration)}` : 'Trim & Merge'}
              </span>
            </div>
          </div>
        </section>

        {/* Zone 2: Selected Clip Trim Scrubber */}
        <section aria-label="Clip trim timeline" className="flex flex-col gap-gutter-sm">
          <div className="flex items-center justify-between">
            <span className="font-label text-label-sm uppercase text-light-on-surface-variant dark:text-dark-on-surface-variant">
              {activeClip ? `Trim Clip #${safeIndex + 1}` : 'Clip Trim Range'}
            </span>
            {activeClip && activeTrimmed && (
              <button
                type="button"
                onClick={() => updateActiveTrim(0, activeClip.durationSec)}
                className="font-mono text-mono-sm text-light-primary dark:text-dark-primary hover:underline"
              >
                Reset Cut
              </button>
            )}
          </div>

          <div
            ref={timelineRef}
            data-no-swipe-back="true"
            onPointerMove={handleTimelinePointerMove}
            onPointerUp={() => setDraggingHandle(null)}
            onPointerLeave={() => setDraggingHandle(null)}
            className="relative bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant rounded-md p-gutter-xs flex items-stretch gap-gutter-xs h-16 overflow-hidden select-none touch-none"
          >
            <div className="relative flex-1 flex overflow-hidden rounded-sm">
              {activeClip && activeClip.frames.length > 0 ? (
                activeClip.frames.map((src, i) => (
                  <img key={i} src={src} alt="" draggable={false} className="h-full flex-1 object-cover" />
                ))
              ) : (
                <div className="w-full h-full flex items-center justify-center font-mono text-mono-sm text-light-on-surface-variant dark:text-dark-on-surface-variant">
                  {activeClip ? 'Generating frames...' : 'Select or add a clip to trim'}
                </div>
              )}

              {activeClip && (
                <>
                  <div
                    className="pointer-events-none absolute inset-y-0 left-0 bg-black/55"
                    style={{ width: `${leftPct}%` }}
                  />
                  <div
                    className="pointer-events-none absolute inset-y-0 right-0 bg-black/55"
                    style={{ width: `${100 - rightPct}%` }}
                  />
                  <div
                    role="slider"
                    aria-label="Start trim handle"
                    aria-valuenow={Math.round(activeClip.startSec)}
                    onPointerDown={(e) => {
                      e.currentTarget.setPointerCapture(e.pointerId);
                      setDraggingHandle('left');
                    }}
                    style={{ left: `calc(${leftPct}% - 6px)` }}
                    className="absolute inset-y-0 z-10 w-3 rounded-sm bg-light-primary dark:bg-dark-primary flex items-center justify-center cursor-ew-resize"
                  >
                    <span className="w-0.5 h-5 bg-light-surface-container-lowest dark:bg-dark-on-primary rounded-full" />
                  </div>
                  <div
                    role="slider"
                    aria-label="End trim handle"
                    aria-valuenow={Math.round(activeClip.endSec)}
                    onPointerDown={(e) => {
                      e.currentTarget.setPointerCapture(e.pointerId);
                      setDraggingHandle('right');
                    }}
                    style={{ left: `calc(${rightPct}% - 6px)` }}
                    className="absolute inset-y-0 z-10 w-3 rounded-sm bg-light-primary dark:bg-dark-primary flex items-center justify-center cursor-ew-resize"
                  >
                    <span className="w-0.5 h-5 bg-light-surface-container-lowest dark:bg-dark-on-primary rounded-full" />
                  </div>
                </>
              )}
            </div>
          </div>

          {activeClip && (
            <div className="grid grid-cols-2 gap-gutter-sm">
              <div className="flex items-center justify-between px-gutter-sm py-1.5 rounded bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant dark:border-dark-outline-variant">
                <button
                  type="button"
                  onClick={() => updateActiveTrim(activeClip.startSec - 0.5, activeClip.endSec)}
                  className="px-1.5 py-0.5 rounded font-mono text-mono-sm text-light-on-surface-variant dark:text-dark-on-surface-variant hover:bg-light-surface-container dark:hover:bg-dark-surface-container"
                  aria-label="Move start 0.5s earlier"
                >
                  -0.5s
                </button>
                <span className="font-mono text-mono-sm text-light-on-surface dark:text-dark-on-surface tabular-nums">
                  In {shortTimeDec(activeClip.startSec)}
                </span>
                <button
                  type="button"
                  onClick={() => updateActiveTrim(activeClip.startSec + 0.5, activeClip.endSec)}
                  className="px-1.5 py-0.5 rounded font-mono text-mono-sm text-light-on-surface-variant dark:text-dark-on-surface-variant hover:bg-light-surface-container dark:hover:bg-dark-surface-container"
                  aria-label="Move start 0.5s later"
                >
                  +0.5s
                </button>
              </div>

              <div className="flex items-center justify-between px-gutter-sm py-1.5 rounded bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant dark:border-dark-outline-variant">
                <button
                  type="button"
                  onClick={() => updateActiveTrim(activeClip.startSec, activeClip.endSec - 0.5)}
                  className="px-1.5 py-0.5 rounded font-mono text-mono-sm text-light-on-surface-variant dark:text-dark-on-surface-variant hover:bg-light-surface-container dark:hover:bg-dark-surface-container"
                  aria-label="Move end 0.5s earlier"
                >
                  -0.5s
                </button>
                <span className="font-mono text-mono-sm text-light-on-surface dark:text-dark-on-surface tabular-nums">
                  Out {shortTimeDec(activeClip.endSec)}
                </span>
                <button
                  type="button"
                  onClick={() => updateActiveTrim(activeClip.startSec, activeClip.endSec + 0.5)}
                  className="px-1.5 py-0.5 rounded font-mono text-mono-sm text-light-on-surface-variant dark:text-dark-on-surface-variant hover:bg-light-surface-container dark:hover:bg-dark-surface-container"
                  aria-label="Move end 0.5s later"
                >
                  +0.5s
                </button>
              </div>
            </div>
          )}
        </section>

        {/* Zone 3: Clip Sequence (Trimmed clips merged in order) */}
        <section aria-label="Clip sequence" className="flex flex-col gap-gutter-sm">
          <div className="flex items-center justify-between">
            <span className="font-label text-label-sm uppercase text-light-on-surface-variant dark:text-dark-on-surface-variant">
              Clip Sequence ({clips.length})
            </span>
            <span className="font-mono text-mono-sm text-light-primary dark:text-dark-primary tabular-nums">
              Total Out: {formatTimestamp(totalOutDuration).slice(3, 8)}
            </span>
          </div>

          {clips.length > 0 && (
            <div className="flex flex-col gap-gutter-xs max-h-48 overflow-y-auto pr-0.5">
              {clips.map((c, idx) => {
                const isSelected = idx === safeIndex;
                const cutDur = Math.max(0, c.endSec - c.startSec);
                const isCut = c.startSec > 0.05 || c.endSec < c.durationSec - 0.05;
                return (
                  <div
                    key={c.uid}
                    onClick={() => selectClipAt(idx)}
                    role="button"
                    tabIndex={0}
                    onKeyDown={(e) => {
                      if (e.key === 'Enter' || e.key === ' ') {
                        e.preventDefault();
                        selectClipAt(idx);
                      }
                    }}
                    className={`rounded-md px-gutter-sm py-2 border flex items-center justify-between gap-2 cursor-pointer transition-colors duration-100 ${
                      isSelected
                        ? 'bg-light-secondary-container dark:bg-dark-secondary-container border-light-primary dark:border-dark-primary'
                        : 'bg-light-surface-container-low dark:bg-dark-surface-container-low border-light-outline-variant dark:border-dark-outline-variant hover:bg-light-surface-container dark:hover:bg-dark-surface-container'
                    }`}
                  >
                    <div className="min-w-0 flex-1 flex flex-col gap-0.5">
                      <div className="flex items-center gap-1.5">
                        <span className="font-mono text-mono-sm font-semibold text-light-primary dark:text-dark-primary shrink-0">
                          #{idx + 1}
                        </span>
                        <span className="font-mono text-mono-sm text-light-on-surface dark:text-dark-on-surface truncate">
                          {c.name}
                        </span>
                      </div>
                      <span className="font-mono text-[11px] text-light-on-surface-variant dark:text-dark-on-surface-variant tabular-nums">
                        {shortTime(c.startSec)} – {shortTime(c.endSec)} ({shortTimeDec(cutDur)})
                        {isCut ? ' • Trimmed' : ''}
                      </span>
                    </div>

                    <div
                      className="flex items-center gap-0.5 shrink-0"
                      onClick={(e) => e.stopPropagation()}
                    >
                      <button
                        type="button"
                        disabled={idx === 0}
                        onClick={() => moveClip(idx, -1)}
                        aria-label={`Move clip ${idx + 1} up`}
                        className="p-1 rounded text-light-on-surface-variant dark:text-dark-on-surface-variant hover:text-light-primary dark:hover:text-dark-primary disabled:opacity-25"
                      >
                        <span className="material-symbols-outlined text-[16px]">arrow_upward</span>
                      </button>
                      <button
                        type="button"
                        disabled={idx === clips.length - 1}
                        onClick={() => moveClip(idx, 1)}
                        aria-label={`Move clip ${idx + 1} down`}
                        className="p-1 rounded text-light-on-surface-variant dark:text-dark-on-surface-variant hover:text-light-primary dark:hover:text-dark-primary disabled:opacity-25"
                      >
                        <span className="material-symbols-outlined text-[16px]">arrow_downward</span>
                      </button>
                      <button
                        type="button"
                        onClick={() => duplicateClip(idx)}
                        aria-label={`Duplicate clip ${idx + 1}`}
                        className="p-1 rounded text-light-on-surface-variant dark:text-dark-on-surface-variant hover:text-light-primary dark:hover:text-dark-primary"
                      >
                        <span className="material-symbols-outlined text-[16px]">content_copy</span>
                      </button>
                      <button
                        type="button"
                        onClick={() => removeClip(idx)}
                        aria-label={`Remove clip ${idx + 1}`}
                        className="p-1 rounded text-light-on-surface-variant dark:text-dark-on-surface-variant hover:text-light-error dark:hover:text-dark-error"
                      >
                        <span className="material-symbols-outlined text-[16px]">close</span>
                      </button>
                    </div>
                  </div>
                );
              })}
            </div>
          )}

          {/* Add Clip from Gallery / File Manager */}
          <div className="grid grid-cols-2 gap-gutter-md">
            <button
              type="button"
              onClick={() => galleryInputRef.current?.click()}
              className="inline-flex items-center justify-center gap-gutter-xs min-h-[44px] px-gutter-xs py-gutter-sm rounded bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant dark:border-dark-outline-variant text-light-on-surface dark:text-dark-on-surface font-label text-label-lg hover:bg-light-surface-container dark:hover:bg-dark-surface-container focus-visible:outline focus-visible:outline-2 focus-visible:outline-light-primary dark:focus-visible:outline-dark-primary transition-colors duration-100"
            >
              <span
                className="material-symbols-outlined text-[18px] text-light-primary dark:text-dark-primary shrink-0"
                aria-hidden="true"
              >
                photo_library
              </span>
              <span className="truncate">Add Gallery</span>
            </button>

            <button
              type="button"
              onClick={() => void handlePickFromFiles()}
              className="inline-flex items-center justify-center gap-gutter-xs min-h-[44px] px-gutter-xs py-gutter-sm rounded bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant dark:border-dark-outline-variant text-light-on-surface dark:text-dark-on-surface font-label text-label-lg hover:bg-light-surface-container dark:hover:bg-dark-surface-container focus-visible:outline focus-visible:outline-2 focus-visible:outline-light-primary dark:focus-visible:outline-dark-primary transition-colors duration-100"
            >
              <span
                className="material-symbols-outlined text-[18px] text-light-primary dark:text-dark-primary shrink-0"
                aria-hidden="true"
              >
                folder_open
              </span>
              <span className="truncate">Add from Files</span>
            </button>
          </div>

          {processing && (
            <div className="bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant dark:border-dark-outline-variant rounded-md p-gutter-md flex flex-col gap-gutter-sm">
              <div className="flex justify-between font-mono text-mono-sm">
                <span className="text-light-on-surface dark:text-dark-on-surface">
                  {clips.length >= 2 ? 'Trimming & Merging MP4...' : 'Exporting MP4...'}
                </span>
                <span className="text-light-primary dark:text-dark-primary tabular-nums">{progress}%</span>
              </div>
              <div className="w-full h-2 rounded-full bg-light-surface-container-high dark:bg-dark-surface-container-high overflow-hidden">
                <div
                  className="h-full bg-light-primary dark:bg-dark-primary rounded-full transition-all duration-150"
                  style={{ width: `${progress}%` }}
                />
              </div>
            </div>
          )}

          {errorMsg && (
            <p className="rounded bg-light-error-container dark:bg-dark-error-container px-gutter-md py-gutter-sm font-mono text-mono-sm text-light-on-error-container dark:text-dark-on-error-container">
              {errorMsg}
            </p>
          )}
        </section>

        {/* Zone 4: Export Video Action */}
        <section className="mt-auto pt-gutter-sm flex flex-col gap-gutter-sm">
          {savedPublicPath ? (
            <div className="w-full inline-flex items-center justify-center gap-gutter-sm min-h-[44px] px-gutter-lg py-gutter-sm rounded bg-light-success-container dark:bg-dark-success-container text-light-on-success-container dark:text-dark-on-success-container font-mono text-mono-sm text-center break-all">
              <span className="material-symbols-outlined text-[18px] shrink-0">check_circle</span>
              <span>Saved to {savedPublicPath}</span>
            </div>
          ) : (
            outputUrl && (
              <a
                href={outputUrl}
                download={outputFilename}
                className="w-full inline-flex items-center justify-center gap-gutter-sm min-h-[44px] px-gutter-lg py-gutter-sm rounded bg-light-success-container dark:bg-dark-success-container text-light-on-success-container dark:text-dark-on-success-container font-label text-label-lg"
              >
                <span className="material-symbols-outlined text-[18px]">download</span>
                <span>Save {outputFilename}</span>
              </a>
            )
          )}

          <button
            type="button"
            disabled={processing || clips.length === 0}
            onClick={handleExport}
            className="w-full inline-flex items-center justify-center gap-gutter-sm min-h-[48px] px-gutter-lg py-gutter-md rounded bg-light-primary dark:bg-dark-primary text-light-on-primary dark:text-dark-on-primary font-label text-label-lg hover:opacity-90 active:opacity-80 disabled:opacity-40 focus-visible:outline focus-visible:outline-2 focus-visible:outline-light-primary dark:focus-visible:outline-dark-primary transition-colors duration-100"
          >
            <span className="material-symbols-outlined text-[20px]" aria-hidden="true">
              movie
            </span>
            <span>
              {processing
                ? `Exporting (${progress}%)`
                : clips.length >= 2
                  ? `Trim & Merge ${clips.length} Clips`
                  : 'Export MP4'}
            </span>
          </button>
        </section>
      </main>
    </div>
  );
};
