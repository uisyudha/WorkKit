import React, { useRef, useState } from 'react';
import {
  Scissors,
  Layers,
  Upload,
  Play,
  Pause,
  Download,
  Loader2,
  GripVertical,
  ArrowUp,
  ArrowDown,
  Trash2,
  CheckCircle2,
  AlertTriangle,
} from 'lucide-react';
import { TopBar } from './TopBar';
import { VideoMetadata, WorkKitSettings } from '../types';
import {
  extractTimelineFrames,
  formatBytes,
  formatTimestamp,
  mergeVideosInBrowser,
  readVideoMetadata,
  transcodeVideoInBrowser,
} from '../utils/media';

interface EditorViewProps {
  onBack: () => void;
  settings: WorkKitSettings;
  onTaskStateChange: (running: boolean) => void;
}

export const EditorView: React.FC<EditorViewProps> = ({
  onBack,
  settings,
  onTaskStateChange,
}) => {
  const [mode, setMode] = useState<'trim' | 'merge'>('trim');

  // Trim state
  const trimInputRef = useRef<HTMLInputElement | null>(null);
  const videoElRef = useRef<HTMLVideoElement | null>(null);
  const timelineRef = useRef<HTMLDivElement | null>(null);
  const [trimVideo, setTrimVideo] = useState<VideoMetadata | null>(null);
  const [frames, setFrames] = useState<string[]>([]);
  const [startSec, setStartSec] = useState(0);
  const [endSec, setEndSec] = useState(10);
  const [fastTrim, setFastTrim] = useState(true);
  const [isPlaying, setIsPlaying] = useState(false);
  const [draggingHandle, setDraggingHandle] = useState<'left' | 'right' | null>(null);

  // Merge state
  const mergeInputRef = useRef<HTMLInputElement | null>(null);
  const [clips, setClips] = useState<VideoMetadata[]>([]);
  const [draggedIdx, setDraggedIdx] = useState<number | null>(null);
  const [mergeResolution, setMergeResolution] = useState<'match' | '720p' | '1080p'>('match');

  // Shared export state
  const [processing, setProcessing] = useState(false);
  const [progress, setProgress] = useState(0);
  const [outputUrl, setOutputUrl] = useState<string | null>(null);
  const [outputFilename, setOutputFilename] = useState('edited.webm');
  const [outputSize, setOutputSize] = useState<number | null>(null);
  const [errorMsg, setErrorMsg] = useState<string | null>(null);
  const [logs, setLogs] = useState<string[]>(['[Editor] Select Trim or Merge mode to begin.']);

  const appendLog = (msg: string) => {
    const time = new Date().toLocaleTimeString('en-US', { hour12: false });
    setLogs((prev) => [`[${time}] ${msg}`, ...prev].slice(0, 20));
  };

  const handleLoadTrimFile = async (file: File) => {
    setErrorMsg(null);
    setOutputUrl(null);
    try {
      const meta = await readVideoMetadata(file);
      setTrimVideo(meta);
      setStartSec(0);
      setEndSec(meta.durationSec);
      appendLog(`Loaded trim source "${meta.name}" (${formatTimestamp(meta.durationSec)})`);
      const thumbs = await extractTimelineFrames(meta.objectUrl, meta.durationSec, 10);
      setFrames(thumbs);
    } catch (err) {
      setErrorMsg(err instanceof Error ? err.message : 'Failed to load video');
    }
  };

  const handleTimelinePointerMove = (e: React.PointerEvent<HTMLDivElement>) => {
    if (!draggingHandle || !timelineRef.current || !trimVideo) return;
    const rect = timelineRef.current.getBoundingClientRect();
    const ratio = Math.max(0, Math.min(1, (e.clientX - rect.left) / rect.width));
    const sec = ratio * trimVideo.durationSec;

    if (draggingHandle === 'left') {
      const nextStart = Math.min(sec, endSec - 0.3);
      setStartSec(Math.max(0, nextStart));
      if (videoElRef.current) videoElRef.current.currentTime = Math.max(0, nextStart);
    } else {
      const nextEnd = Math.max(sec, startSec + 0.3);
      setEndSec(Math.min(trimVideo.durationSec, nextEnd));
    }
  };

  const handleExportTrim = async () => {
    if (!trimVideo || processing) return;
    setProcessing(true);
    setProgress(0);
    setOutputUrl(null);
    setErrorMsg(null);
    onTaskStateChange(true);
    appendLog(
      `Trimming ${formatTimestamp(startSec)} -> ${formatTimestamp(endSec)} (${
        fastTrim ? 'Fast Trim' : 'Re-encode'
      })`
    );

    try {
      const { blob, mimeType } = await transcodeVideoInBrowser({
        sourceUrl: trimVideo.objectUrl,
        startSec,
        endSec,
        targetWidth: trimVideo.width,
        targetHeight: trimVideo.height,
        videoBitsPerSecond: fastTrim ? 3_500_000 : 2_200_000,
        onProgress: (pct) => setProgress(pct),
      });

      const ext = mimeType.includes('mp4') ? 'mp4' : 'webm';
      const base = trimVideo.name.replace(/\.[^.]+$/, '');
      const name = `${base}_trim.${ext}`;
      setOutputUrl(URL.createObjectURL(blob));
      setOutputFilename(name);
      setOutputSize(blob.size);
      appendLog(`Trim exported: ${name} (${formatBytes(blob.size)}) -> ${settings.videoOutputDir}`);
    } catch (err) {
      const msg = err instanceof Error ? err.message : 'Trim failed';
      setErrorMsg(msg);
      appendLog(`Trim error: ${msg}`);
    } finally {
      setProcessing(false);
      onTaskStateChange(false);
    }
  };

  const handleAddMergeClips = async (fileList: FileList) => {
    setErrorMsg(null);
    const loaded: VideoMetadata[] = [];
    for (const file of Array.from(fileList)) {
      try {
        const meta = await readVideoMetadata(file);
        loaded.push(meta);
      } catch (err) {
        appendLog(`Skipped ${file.name}: ${err instanceof Error ? err.message : 'invalid video'}`);
      }
    }
    if (loaded.length > 0) {
      setClips((prev) => [...prev, ...loaded]);
      appendLog(`Added ${loaded.length} clip(s) to merge timeline.`);
    }
  };

  const moveClip = (from: number, to: number) => {
    if (to < 0 || to >= clips.length) return;
    setClips((prev) => {
      const copy = [...prev];
      const [moved] = copy.splice(from, 1);
      copy.splice(to, 0, moved);
      return copy;
    });
  };

  const handleExportMerge = async () => {
    if (clips.length < 2 || processing) return;
    setProcessing(true);
    setProgress(0);
    setOutputUrl(null);
    setErrorMsg(null);
    onTaskStateChange(true);

    const first = clips[0];
    const targetWidth =
      mergeResolution === '1080p' ? 1920 : mergeResolution === '720p' ? 1280 : first.width;
    const targetHeight =
      mergeResolution === '1080p' ? 1080 : mergeResolution === '720p' ? 720 : first.height;

    appendLog(
      `Merging ${clips.length} clips at normalized ${targetWidth}x${targetHeight}...`
    );

    try {
      const { blob, mimeType } = await mergeVideosInBrowser({
        clips,
        targetWidth,
        targetHeight,
        onProgress: (pct) => setProgress(pct),
      });

      const ext = mimeType.includes('mp4') ? 'mp4' : 'webm';
      const name = `workkit_merged_${Date.now()}.${ext}`;
      setOutputUrl(URL.createObjectURL(blob));
      setOutputFilename(name);
      setOutputSize(blob.size);
      appendLog(`Merged ${clips.length} clips -> ${name} (${formatBytes(blob.size)})`);
    } catch (err) {
      const msg = err instanceof Error ? err.message : 'Merge failed';
      setErrorMsg(msg);
      appendLog(`Merge error: ${msg}`);
    } finally {
      setProcessing(false);
      onTaskStateChange(false);
    }
  };

  const leftPct = trimVideo ? (startSec / trimVideo.durationSec) * 100 : 0;
  const rightPct = trimVideo ? (endSec / trimVideo.durationSec) * 100 : 100;

  return (
    <div className="mx-auto flex min-h-screen w-full max-w-4xl flex-col bg-[#0F1115]">
      <TopBar
        title="Video Editor"
        subtitle="TRIM & MERGE WORKSPACE"
        onBack={onBack}
        onReset={() => {
          setTrimVideo(null);
          setFrames([]);
          setClips([]);
          setOutputUrl(null);
          setErrorMsg(null);
          setProgress(0);
          setLogs(['[Editor] Workspace reset.']);
        }}
        rightSlot={
          <div className="flex rounded-lg border border-[#2D323B] bg-[#181B20] p-0.5">
            <button
              type="button"
              onClick={() => {
                setMode('trim');
                setOutputUrl(null);
              }}
              className={`flex items-center gap-1.5 rounded-md px-3 py-1 text-[12px] font-medium transition-colors ${
                mode === 'trim' ? 'bg-[#3B82F6] text-white' : 'text-[#9CA3AF] hover:text-[#F3F4F6]'
              }`}
            >
              <Scissors className="h-3.5 w-3.5" />
              Trim
            </button>
            <button
              type="button"
              onClick={() => {
                setMode('merge');
                setOutputUrl(null);
              }}
              className={`flex items-center gap-1.5 rounded-md px-3 py-1 text-[12px] font-medium transition-colors ${
                mode === 'merge' ? 'bg-[#3B82F6] text-white' : 'text-[#9CA3AF] hover:text-[#F3F4F6]'
              }`}
            >
              <Layers className="h-3.5 w-3.5" />
              Merge
            </button>
          </div>
        }
      />

      <div className="flex flex-1 flex-col gap-4 p-4 sm:p-6">
        {mode === 'trim' ? (
          <>
            {/* ZONE 1: Trim Player & Input */}
            <section className="rounded-[12px] border border-[#2D323B] bg-[#181B20] p-4">
              <div className="mb-2 flex items-center justify-between">
                <span className="text-[12px] font-bold uppercase tracking-[0.08em] text-[#9CA3AF]">
                  1. Video Player & Source
                </span>
                <button
                  type="button"
                  onClick={() => trimInputRef.current?.click()}
                  className="font-mono text-[11px] text-[#3B82F6] hover:underline"
                >
                  {trimVideo ? 'Replace Video' : 'Select Video'}
                </button>
              </div>

              <input
                ref={trimInputRef}
                type="file"
                accept="video/*"
                className="hidden"
                onChange={(e) => {
                  const f = e.target.files?.[0];
                  if (f) void handleLoadTrimFile(f);
                }}
              />

              {trimVideo ? (
                <div className="space-y-3">
                  <div className="relative overflow-hidden rounded-lg border border-[#2D323B] bg-black">
                    <video
                      ref={videoElRef}
                      src={trimVideo.objectUrl}
                      className="mx-auto max-h-60 w-full object-contain"
                      onTimeUpdate={() => {
                        if (videoElRef.current && videoElRef.current.currentTime >= endSec) {
                          videoElRef.current.pause();
                          setIsPlaying(false);
                        }
                      }}
                      onEnded={() => setIsPlaying(false)}
                    />
                  </div>
                  <div className="flex items-center justify-between">
                    <button
                      type="button"
                      onClick={() => {
                        const v = videoElRef.current;
                        if (!v) return;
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
                      }}
                      className="flex items-center gap-1.5 rounded-lg border border-[#2D323B] bg-[#0F1115] px-3 py-1.5 text-[12px] font-medium text-[#F3F4F6] hover:border-[#3B82F6]"
                    >
                      {isPlaying ? <Pause className="h-3.5 w-3.5" /> : <Play className="h-3.5 w-3.5" />}
                      {isPlaying ? 'Pause' : 'Play Selection'}
                    </button>
                    <span className="truncate font-mono text-[11px] text-[#9CA3AF]">
                      {trimVideo.name} · {trimVideo.width}x{trimVideo.height}
                    </span>
                  </div>
                </div>
              ) : (
                <button
                  type="button"
                  onClick={() => trimInputRef.current?.click()}
                  className="flex w-full items-center justify-center gap-2 rounded-lg border border-dashed border-[#2D323B] bg-[#0F1115] py-8 text-[13px] text-[#9CA3AF] hover:border-[#3B82F6] hover:text-[#F3F4F6]"
                >
                  <Upload className="h-4 w-4" />
                  Choose a video to trim
                </button>
              )}
            </section>

            {/* ZONE 2: Timeline Trim Component (DESIGN.md Section 5.2: 56px height, 12px crisp white handles) */}
            <section className="rounded-[12px] border border-[#2D323B] bg-[#181B20] p-4">
              <div className="mb-3 flex flex-wrap items-center justify-between gap-2">
                <span className="text-[12px] font-bold uppercase tracking-[0.08em] text-[#9CA3AF]">
                  2. Timeline Trim Range
                </span>
                <span className="font-mono text-[12px] text-[#F3F4F6]">
                  {formatTimestamp(startSec)} → {formatTimestamp(endSec)}{' '}
                  <span className="text-[#3B82F6]">(Δ {formatTimestamp(endSec - startSec)})</span>
                </span>
              </div>

              <div
                ref={timelineRef}
                onPointerMove={handleTimelinePointerMove}
                onPointerUp={() => setDraggingHandle(null)}
                onPointerLeave={() => setDraggingHandle(null)}
                className="relative h-[56px] w-full select-none overflow-hidden rounded-lg border border-[#2D323B] bg-[#0F1115] touch-none"
              >
                {/* Frame strip */}
                <div className="flex h-full w-full">
                  {frames.length > 0 ? (
                    frames.map((src, idx) => (
                      <img
                        key={idx}
                        src={src}
                        alt=""
                        draggable={false}
                        className="h-full flex-1 object-cover opacity-80"
                      />
                    ))
                  ) : (
                    <div className="flex h-full w-full items-center justify-center font-mono text-[11px] text-[#9CA3AF]/60">
                      {trimVideo ? 'Generating thumbnail strip...' : 'Timeline strip inactive'}
                    </div>
                  )}
                </div>

                {/* Dimmed outside regions */}
                <div
                  className="pointer-events-none absolute inset-y-0 left-0 bg-black/65"
                  style={{ width: `${leftPct}%` }}
                />
                <div
                  className="pointer-events-none absolute inset-y-0 right-0 bg-black/65"
                  style={{ width: `${100 - rightPct}%` }}
                />

                {/* Active trim bracket */}
                {trimVideo && (
                  <div
                    className="pointer-events-none absolute inset-y-0 border-y-2 border-[#3B82F6]"
                    style={{ left: `${leftPct}%`, right: `${100 - rightPct}%` }}
                  />
                )}

                {/* Left Handle (12px crisp white) */}
                {trimVideo && (
                  <div
                    role="slider"
                    aria-label="Trim start handle"
                    aria-valuenow={startSec}
                    onPointerDown={(e) => {
                      e.currentTarget.setPointerCapture(e.pointerId);
                      setDraggingHandle('left');
                    }}
                    style={{ left: `calc(${leftPct}% - 6px)` }}
                    className="absolute inset-y-0 z-10 flex w-[12px] cursor-ew-resize items-center justify-center rounded-l bg-white shadow"
                  >
                    <div className="h-5 w-0.5 bg-[#0F1115]" />
                  </div>
                )}

                {/* Right Handle (12px crisp white) */}
                {trimVideo && (
                  <div
                    role="slider"
                    aria-label="Trim end handle"
                    aria-valuenow={endSec}
                    onPointerDown={(e) => {
                      e.currentTarget.setPointerCapture(e.pointerId);
                      setDraggingHandle('right');
                    }}
                    style={{ left: `calc(${rightPct}% - 6px)` }}
                    className="absolute inset-y-0 z-10 flex w-[12px] cursor-ew-resize items-center justify-center rounded-r bg-white shadow"
                  >
                    <div className="h-5 w-0.5 bg-[#0F1115]" />
                  </div>
                )}
              </div>

              <div className="mt-3 flex items-center justify-between rounded-lg border border-[#2D323B] bg-[#0F1115] px-3 py-2">
                <div>
                  <span className="text-[13px] font-medium text-[#F3F4F6]">Fast Trim Mode</span>
                  <p className="font-mono text-[11px] text-[#9CA3AF]">
                    High-bitrate pass to minimize quality loss
                  </p>
                </div>
                <input
                  type="checkbox"
                  checked={fastTrim}
                  onChange={(e) => setFastTrim(e.target.checked)}
                  className="h-4 w-4 accent-[#3B82F6]"
                />
              </div>
            </section>
          </>
        ) : (
          <>
            {/* ZONE 1: Merge Multi-Clip Input */}
            <section className="rounded-[12px] border border-[#2D323B] bg-[#181B20] p-4">
              <div className="mb-2 flex items-center justify-between">
                <span className="text-[12px] font-bold uppercase tracking-[0.08em] text-[#9CA3AF]">
                  1. Add Video Clips ({clips.length})
                </span>
                <span className="font-mono text-[11px] text-[#9CA3AF]">MIN 2 CLIPS</span>
              </div>

              <input
                ref={mergeInputRef}
                type="file"
                accept="video/*"
                multiple
                className="hidden"
                onChange={(e) => {
                  if (e.target.files) void handleAddMergeClips(e.target.files);
                }}
              />

              <button
                type="button"
                onClick={() => mergeInputRef.current?.click()}
                className="flex w-full items-center justify-center gap-2 rounded-lg border border-dashed border-[#2D323B] bg-[#0F1115] py-5 text-[13px] text-[#9CA3AF] hover:border-[#3B82F6] hover:text-[#F3F4F6]"
              >
                <Upload className="h-4 w-4" />
                Select 2 or more clips to append
              </button>
            </section>

            {/* ZONE 2: Clip Sequence & Aspect Ratio Normalization */}
            <section className="rounded-[12px] border border-[#2D323B] bg-[#181B20] p-4">
              <div className="mb-3 flex flex-wrap items-center justify-between gap-2">
                <span className="text-[12px] font-bold uppercase tracking-[0.08em] text-[#9CA3AF]">
                  2. Clip Order & Auto-Normalize
                </span>
                <select
                  value={mergeResolution}
                  onChange={(e) =>
                    setMergeResolution(e.target.value as 'match' | '720p' | '1080p')
                  }
                  className="h-8 rounded border border-[#2D323B] bg-[#0F1115] px-2 font-mono text-[11px] text-[#F3F4F6]"
                >
                  <option value="match">Auto-Fit Clip #1 Aspect</option>
                  <option value="720p">Normalize 1280x720 (HD)</option>
                  <option value="1080p">Normalize 1920x1080 (FHD)</option>
                </select>
              </div>

              {clips.length === 0 ? (
                <div className="rounded-lg border border-[#2D323B] bg-[#0F1115] p-5 text-center font-mono text-[12px] text-[#9CA3AF]">
                  Drag & drop clips here to reorder sequence.
                </div>
              ) : (
                <div className="space-y-2">
                  {clips.map((clip, idx) => (
                    <div
                      key={`${clip.name}_${idx}`}
                      draggable
                      onDragStart={() => setDraggedIdx(idx)}
                      onDragOver={(e) => e.preventDefault()}
                      onDrop={() => {
                        if (draggedIdx !== null && draggedIdx !== idx) {
                          moveClip(draggedIdx, idx);
                        }
                        setDraggedIdx(null);
                      }}
                      className="flex items-center justify-between gap-2 rounded-lg border border-[#2D323B] bg-[#0F1115] px-3 py-2"
                    >
                      <div className="flex min-w-0 items-center gap-2.5">
                        <GripVertical className="h-4 w-4 shrink-0 cursor-grab text-[#9CA3AF]" />
                        <span className="font-mono text-[11px] text-[#3B82F6]">#{idx + 1}</span>
                        <div className="min-w-0">
                          <p className="truncate text-[13px] font-medium text-[#F3F4F6]">
                            {clip.name}
                          </p>
                          <p className="font-mono text-[11px] text-[#9CA3AF]">
                            {clip.width}x{clip.height} · {formatTimestamp(clip.durationSec)}
                          </p>
                        </div>
                      </div>

                      <div className="flex shrink-0 items-center gap-1">
                        <button
                          type="button"
                          disabled={idx === 0}
                          onClick={() => moveClip(idx, idx - 1)}
                          className="rounded p-1 text-[#9CA3AF] hover:bg-[#22262E] hover:text-[#F3F4F6] disabled:opacity-30"
                        >
                          <ArrowUp className="h-3.5 w-3.5" />
                        </button>
                        <button
                          type="button"
                          disabled={idx === clips.length - 1}
                          onClick={() => moveClip(idx, idx + 1)}
                          className="rounded p-1 text-[#9CA3AF] hover:bg-[#22262E] hover:text-[#F3F4F6] disabled:opacity-30"
                        >
                          <ArrowDown className="h-3.5 w-3.5" />
                        </button>
                        <button
                          type="button"
                          onClick={() => setClips((prev) => prev.filter((_, i) => i !== idx))}
                          className="rounded p-1 text-[#9CA3AF] hover:bg-[#22262E] hover:text-[#EF4444]"
                        >
                          <Trash2 className="h-3.5 w-3.5" />
                        </button>
                      </div>
                    </div>
                  ))}
                </div>
              )}
            </section>
          </>
        )}

        {/* ZONE 3: Primary Action & Output Log */}
        <section className="flex flex-1 flex-col gap-3 rounded-[12px] border border-[#2D323B] bg-[#181B20] p-4">
          <button
            type="button"
            disabled={processing || (mode === 'trim' ? !trimVideo : clips.length < 2)}
            onClick={mode === 'trim' ? handleExportTrim : handleExportMerge}
            className="flex h-12 w-full items-center justify-center gap-2 rounded-[8px] bg-[#3B82F6] text-[14px] font-medium text-white transition-colors hover:bg-[#2563EB] disabled:cursor-not-allowed disabled:opacity-40"
          >
            {processing ? (
              <>
                <Loader2 className="h-4 w-4 animate-spin" />
                Rendering ({progress}%)
              </>
            ) : mode === 'trim' ? (
              <>
                <Scissors className="h-4 w-4" />
                Export Trimmed Clip
              </>
            ) : (
              <>
                <Layers className="h-4 w-4" />
                Merge {clips.length} Clips
              </>
            )}
          </button>

          {processing && (
            <div className="h-2 w-full overflow-hidden rounded-full bg-[#0F1115]">
              <div
                className="h-full bg-[#F59E0B] transition-all duration-150"
                style={{ width: `${progress}%` }}
              />
            </div>
          )}

          {errorMsg && (
            <div className="flex items-center gap-2 rounded-lg border border-[#EF4444]/40 bg-[#EF4444]/10 p-3 font-mono text-[12px] text-[#EF4444]">
              <AlertTriangle className="h-4 w-4 shrink-0" />
              <span>{errorMsg}</span>
            </div>
          )}

          {outputUrl && (
            <div className="flex flex-wrap items-center justify-between gap-3 rounded-lg border border-[#10B981]/40 bg-[#10B981]/10 p-3">
              <div className="flex items-center gap-2">
                <CheckCircle2 className="h-5 w-5 text-[#10B981]" />
                <div>
                  <p className="text-[13px] font-medium text-[#F3F4F6]">{outputFilename}</p>
                  <p className="font-mono text-[11px] text-[#10B981]">
                    {outputSize ? formatBytes(outputSize) : 'Ready'}
                  </p>
                </div>
              </div>
              <a
                href={outputUrl}
                download={outputFilename}
                className="flex items-center gap-1.5 rounded-lg bg-[#10B981] px-3 py-2 font-mono text-[12px] font-medium text-[#0F1115] hover:bg-[#059669]"
              >
                <Download className="h-3.5 w-3.5" />
                Save File
              </a>
            </div>
          )}

          <div className="mt-auto">
            <span className="mb-1.5 block text-[12px] font-bold uppercase tracking-[0.08em] text-[#9CA3AF]">
              Render Log
            </span>
            <div className="max-h-28 overflow-y-auto rounded-lg border border-[#2D323B] bg-[#0F1115] p-2.5 font-mono text-[11px] leading-relaxed text-[#9CA3AF]">
              {logs.map((line, i) => (
                <div key={i} className="truncate">
                  {line}
                </div>
              ))}
            </div>
          </div>
        </section>
      </div>
    </div>
  );
};
