import React, { useEffect, useRef, useState } from 'react';
import { App as CapacitorApp } from '@capacitor/app';
import { TopBar } from './TopBar';
import { AppLogEntry, RecentTaskSummary, VideoMetadata, WorkKitSettings } from '../types';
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

interface EditorViewProps {
  onBack: () => void;
  settings: WorkKitSettings;
  onTaskStateChange: (running: boolean) => void;
  onAddLog: (module: AppLogEntry['module'], message: string, level?: AppLogEntry['level']) => void;
  onUpdateRecentTask: (summary: RecentTaskSummary) => void;
}

function shortTime(sec: number): string {
  const m = Math.floor(sec / 60);
  const s = Math.floor(sec % 60);
  return `${String(m).padStart(2, '0')}:${String(s).padStart(2, '0')}`;
}

export const EditorView: React.FC<EditorViewProps> = ({
  onBack,
  settings,
  onTaskStateChange,
  onAddLog,
  onUpdateRecentTask,
}) => {
  const galleryInputRef = useRef<HTMLInputElement | null>(null);
  const filesInputRef = useRef<HTMLInputElement | null>(null);
  const videoElRef = useRef<HTMLVideoElement | null>(null);
  const timelineRef = useRef<HTMLDivElement | null>(null);

  const [mode, setMode] = useState<'trim' | 'merge'>('trim');
  const [clips, setClips] = useState<VideoMetadata[]>([]);
  const [frames, setFrames] = useState<string[]>([]);
  const [startSec, setStartSec] = useState(0);
  const [endSec, setEndSec] = useState(10);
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

  const primaryClip = clips[0] || null;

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

  const appendLoadedClips = async (loaded: VideoMetadata[]) => {
    if (loaded.length === 0) return;
    const updated = [...clips, ...loaded];
    setClips(updated);
    onAddLog('Editor', `Added ${loaded.length} clip(s) to timeline`, 'info');

    if (clips.length === 0 && loaded[0]) {
      setStartSec(0);
      setEndSec(loaded[0].durationSec);
      setCurrentSec(0);
      const thumbs = await extractTimelineFrames(loaded[0].objectUrl, loaded[0].durationSec, 8);
      setFrames(thumbs);
    }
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

  const handleTimelinePointerMove = (e: React.PointerEvent<HTMLDivElement>) => {
    if (!draggingHandle || !timelineRef.current || !primaryClip) return;
    const rect = timelineRef.current.getBoundingClientRect();
    const ratio = Math.max(0, Math.min(1, (e.clientX - rect.left) / rect.width));
    const sec = ratio * primaryClip.durationSec;

    if (draggingHandle === 'left') {
      const next = Math.min(sec, endSec - 0.3);
      setStartSec(Math.max(0, next));
      if (videoElRef.current) videoElRef.current.currentTime = Math.max(0, next);
    } else {
      const next = Math.max(sec, startSec + 0.3);
      setEndSec(Math.min(primaryClip.durationSec, next));
    }
  };

  const togglePlay = () => {
    const v = videoElRef.current;
    if (!v || !primaryClip) return;
    if (v.paused) {
      if (v.currentTime < startSec || v.currentTime >= endSec) {
        v.currentTime = startSec;
      }
      void v.play();
      setIsPlaying(true);
    } else {
      v.pause();
      setIsPlaying(false);
    }
  };

  const handleExport = async () => {
    if (!primaryClip || processing) return;
    setProcessing(true);
    setProgress(0);
    setOutputUrl(null);
    setSavedPublicPath(null);
    setErrorMsg(null);
    onTaskStateChange(true);
    const isMerge = mode === 'merge' && clips.length >= 2;
    const taskLabel = isMerge ? `Merging ${clips.length} clips` : `Trimming ${primaryClip.name}`;
    onUpdateRecentTask({
      label: taskLabel,
      status: 'running',
    });

    const bgTitle = isMerge ? `Menggabungkan ${clips.length} Video` : `Mengonversi ${primaryClip.name}`;

    try {
      if (isNativeBridgeAvailable()) {
        const outName = `workbench_${mode}_${Date.now()}.mp4`;
        const transformClips = isMerge
          ? clips.map((c) => ({
              name: c.name,
              file: c.file,
              nativePath: c.nativePath,
            }))
          : [
              {
                name: primaryClip.name,
                file: primaryClip.file,
                nativePath: primaryClip.nativePath,
                startMs: Math.max(0, Math.round(startSec * 1000)),
                endMs: Math.max(Math.round(startSec * 1000) + 200, Math.round(endSec * 1000)),
              },
            ];

        const res = await runNativeVideoTransform({
          clips: transformClips,
          targetHeight: isMerge ? Math.max(144, (Math.round(primaryClip.height / 2) * 2)) : 0,
          bitrate: 3_000_000,
          filename: outName,
          targetDir: settings.videoOutputDir,
          title: bgTitle,
          onProgress: (pct) => setProgress(pct),
          onTaskId: (tid) => {
            activeTaskIdRef.current = tid;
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

        onAddLog('Editor', `Exported ${res.filename} (${sizeLabel}) -> ${res.publicPath}`, 'success');
        onUpdateRecentTask({
          label: isMerge ? 'Clips merged (MP4)' : 'Video trimmed (MP4)',
          sizeLabel,
          status: 'success',
        });
      } else {
        const result = isMerge
          ? await mergeVideosInBrowser({
              clips,
              targetWidth: primaryClip.width,
              targetHeight: primaryClip.height,
              onProgress: (pct) => setProgress(pct),
            })
          : await transcodeVideoInBrowser({
              sourceUrl: primaryClip.objectUrl,
              startSec,
              endSec,
              targetWidth: primaryClip.width,
              targetHeight: primaryClip.height,
              videoBitsPerSecond: 3_000_000,
              onProgress: (pct) => setProgress(pct),
            });

        const ext = result.mimeType.includes('mp4') ? 'mp4' : 'webm';
        const outName = `workbench_${mode}_${Date.now()}.${ext}`;
        setOutputUrl(URL.createObjectURL(result.blob));
        setOutputFilename(outName);
        const sizeLabel = formatBytes(result.blob.size);

        onAddLog('Editor', `Exported ${outName} (${sizeLabel}) -> ${settings.videoOutputDir}`, 'success');
        onUpdateRecentTask({
          label: isMerge ? 'Clips merged' : 'Video trimmed',
          sizeLabel,
          status: 'success',
        });
      }
    } catch (err) {
      activeTaskIdRef.current = null;
      const msg = err instanceof Error ? err.message : 'Export failed';
      setErrorMsg(msg);
      onAddLog('Editor', msg, 'error');
      onUpdateRecentTask({ label: 'Video export failed', status: 'error' });
    } finally {
      activeTaskIdRef.current = null;
      setProcessing(false);
      onTaskStateChange(false);
    }
  };

  const totalOutDuration =
    mode === 'merge' && clips.length > 1
      ? clips.reduce((acc, c) => acc + c.durationSec, 0)
      : Math.max(0, endSec - startSec);

  const leftPct = primaryClip ? (startSec / primaryClip.durationSec) * 100 : 0;
  const rightPct = primaryClip ? (endSec / primaryClip.durationSec) * 100 : 100;

  return (
    <div className="min-h-screen max-w-[420px] mx-auto flex flex-col bg-light-surface dark:bg-dark-surface sm:border-x sm:border-light-outline-variant/60 dark:sm:border-dark-outline-variant/60 transition-colors duration-200">
      <TopBar
        title="Video Editor"
        onBack={onBack}
        rightSlot={
          <span className="font-mono text-mono-sm text-light-on-surface-variant dark:text-dark-on-surface-variant tabular-nums">
            {primaryClip ? `${primaryClip.height}p` : '1080p'}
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
        {/* Zone 1: 16:9 Video Preview Player */}
        <section aria-label="Video preview player" className="flex flex-col gap-gutter-sm">
          <div className="relative aspect-video w-full rounded-md overflow-hidden bg-light-surface-container-highest dark:bg-dark-surface-container-lowest border border-light-outline-variant dark:border-dark-outline-variant">
            {primaryClip ? (
              <video
                ref={videoElRef}
                src={primaryClip.objectUrl}
                className="w-full h-full object-contain bg-black"
                onTimeUpdate={() => {
                  const v = videoElRef.current;
                  if (!v) return;
                  setCurrentSec(v.currentTime);
                  if (mode === 'trim' && v.currentTime >= endSec) {
                    v.pause();
                    setIsPlaying(false);
                  }
                }}
                onEnded={() => setIsPlaying(false)}
              />
            ) : (
              <div className="w-full h-full flex flex-col items-center justify-center gap-gutter-xs text-light-on-surface-variant dark:text-dark-on-surface-variant">
                <span className="material-symbols-outlined text-[32px]">movie_edit</span>
                <span className="font-mono text-mono-sm">Tap + Add Clip to load video</span>
              </div>
            )}

            {/* Center Play/Pause Control */}
            {primaryClip && (
              <div className="absolute inset-0 flex items-center justify-center bg-black/20">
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

            {/* Bottom Timestamp Bar */}
            <div className="absolute bottom-0 inset-x-0 px-gutter-md py-gutter-xs bg-light-surface-container-low/90 dark:bg-dark-surface-container-lowest/85 border-t border-light-outline-variant dark:border-dark-outline-variant flex items-center justify-between">
              <span className="font-mono text-mono-sm text-light-on-surface dark:text-dark-on-surface tabular-nums">
                {primaryClip
                  ? `${shortTime(currentSec)} / ${shortTime(primaryClip.durationSec)}`
                  : '00:00 / 00:00'}
              </span>
              <span className="font-mono text-mono-sm text-light-primary dark:text-dark-primary">
                {mode === 'trim' ? 'Fast Trim' : `${clips.length} Clips`}
              </span>
            </div>
          </div>
        </section>

        {/* Zone 2: Mode Switch & Multi-Segment Timeline */}
        <section aria-label="Editor controls" className="flex flex-col gap-gutter-lg">
          {/* Mode Switch: Trim / Merge Clips */}
          <div
            role="tablist"
            aria-label="Editor mode"
            className="grid grid-cols-2 gap-gutter-xs p-gutter-xs rounded bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant"
          >
            <button
              type="button"
              role="tab"
              aria-selected={mode === 'trim'}
              onClick={() => setMode('trim')}
              className={`inline-flex items-center justify-center gap-gutter-xs min-h-[40px] px-gutter-sm py-gutter-xs rounded-sm font-label text-label-lg transition-colors duration-100 ${
                mode === 'trim'
                  ? 'bg-light-primary-container dark:bg-dark-primary-container text-light-on-primary-container dark:text-dark-on-primary-container'
                  : 'bg-transparent text-light-on-surface-variant dark:text-dark-on-surface-variant hover:text-light-on-surface dark:hover:text-dark-on-surface'
              }`}
            >
              <span className="material-symbols-outlined text-[18px]" aria-hidden="true">
                content_cut
              </span>
              <span>Trim</span>
            </button>
            <button
              type="button"
              role="tab"
              aria-selected={mode === 'merge'}
              onClick={() => setMode('merge')}
              className={`inline-flex items-center justify-center gap-gutter-xs min-h-[40px] px-gutter-sm py-gutter-xs rounded-sm font-label text-label-lg transition-colors duration-100 ${
                mode === 'merge'
                  ? 'bg-light-primary-container dark:bg-dark-primary-container text-light-on-primary-container dark:text-dark-on-primary-container'
                  : 'bg-transparent text-light-on-surface-variant dark:text-dark-on-surface-variant hover:text-light-on-surface dark:hover:text-dark-on-surface'
              }`}
            >
              <span className="material-symbols-outlined text-[18px]" aria-hidden="true">
                merge
              </span>
              <span>Merge Clips</span>
            </button>
          </div>

          {/* Multi-segment Timeline Bar */}
          <div className="flex flex-col gap-gutter-sm">
            <div className="flex items-center justify-between">
              <span className="font-label text-label-sm uppercase text-light-on-surface-variant dark:text-dark-on-surface-variant">
                Timeline
              </span>
              <span className="font-mono text-mono-sm text-light-primary dark:text-dark-primary tabular-nums">
                Out: {formatTimestamp(totalOutDuration).slice(3, 8)}
              </span>
            </div>

            <div
              ref={timelineRef}
              data-no-swipe-back="true"
              onPointerMove={handleTimelinePointerMove}
              onPointerUp={() => setDraggingHandle(null)}
              onPointerLeave={() => setDraggingHandle(null)}
              className="relative bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant rounded-md p-gutter-xs flex items-stretch gap-gutter-xs h-16 overflow-hidden select-none touch-none"
            >
              {mode === 'trim' ? (
                <>
                  {/* Frame strip */}
                  <div className="relative flex-1 flex overflow-hidden rounded-sm">
                    {frames.length > 0 ? (
                      frames.map((src, i) => (
                        <img key={i} src={src} alt="" draggable={false} className="h-full flex-1 object-cover" />
                      ))
                    ) : (
                      <div className="w-full h-full flex items-center justify-center font-mono text-mono-sm text-light-on-surface-variant dark:text-dark-on-surface-variant">
                        {primaryClip ? 'Generating frames...' : 'No clip loaded'}
                      </div>
                    )}

                    {primaryClip && (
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
                          aria-valuenow={Math.round(startSec)}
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
                          aria-valuenow={Math.round(endSec)}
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
                </>
              ) : (
                <div className="flex-1 flex gap-gutter-xs overflow-x-auto">
                  {clips.length === 0 ? (
                    <div className="w-full flex items-center justify-center font-mono text-mono-sm text-light-on-surface-variant dark:text-dark-on-surface-variant">
                      Add 2+ clips to merge
                    </div>
                  ) : (
                    clips.map((c, idx) => (
                      <div
                        key={`${c.name}_${idx}`}
                        className="min-w-[120px] flex-1 bg-light-secondary-container dark:bg-dark-secondary-container border border-light-primary dark:border-dark-primary rounded-sm px-gutter-sm flex items-center justify-between gap-1"
                      >
                        <span className="font-mono text-mono-sm text-light-on-secondary-container dark:text-dark-on-secondary-container truncate tabular-nums">
                          Clip {idx + 1} • {shortTime(c.durationSec)}
                        </span>
                        <button
                          type="button"
                          onClick={() => setClips((prev) => prev.filter((_, i) => i !== idx))}
                          aria-label={`Remove clip ${idx + 1}`}
                          className="text-light-on-surface-variant dark:text-dark-on-surface-variant hover:text-light-error dark:hover:text-dark-error"
                        >
                          <span className="material-symbols-outlined text-[14px]">close</span>
                        </button>
                      </div>
                    ))
                  )}
                </div>
              )}
            </div>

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
          </div>

          {processing && (
            <div className="w-full h-2 rounded-full bg-light-surface-container-high dark:bg-dark-surface-container-high overflow-hidden">
              <div
                className="h-full bg-light-primary dark:bg-dark-primary rounded-full transition-all duration-150"
                style={{ width: `${progress}%` }}
              />
            </div>
          )}

          {errorMsg && (
            <p className="rounded bg-light-error-container dark:bg-dark-error-container px-gutter-md py-gutter-sm font-mono text-mono-sm text-light-on-error-container dark:text-dark-on-error-container">
              {errorMsg}
            </p>
          )}
        </section>

        {/* Zone 3: Export Video Action */}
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
            disabled={processing || !primaryClip || (mode === 'merge' && clips.length < 2)}
            onClick={handleExport}
            className="w-full inline-flex items-center justify-center gap-gutter-sm min-h-[48px] px-gutter-lg py-gutter-md rounded bg-light-primary dark:bg-dark-primary text-light-on-primary dark:text-dark-on-primary font-label text-label-lg hover:opacity-90 active:opacity-80 disabled:opacity-40 focus-visible:outline focus-visible:outline-2 focus-visible:outline-light-primary dark:focus-visible:outline-dark-primary transition-colors duration-100"
          >
            <span className="material-symbols-outlined text-[20px]" aria-hidden="true">
              movie
            </span>
            <span>{processing ? `Exporting (${progress}%)` : 'Export Video'}</span>
          </button>
        </section>
      </main>
    </div>
  );
};
