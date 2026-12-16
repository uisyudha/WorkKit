import React, { useEffect, useMemo, useRef, useState } from 'react';
import { TopBar } from './TopBar';
import {
  AppLogEntry,
  CompressorCodecOption,
  EditorBitrateMode,
  EditorClip,
  EditorResolutionOption,
  EditorSessionState,
  EditorSpeedOption,
  VideoMetadata,
  WorkKitSettings,
} from '../types';
import {
  extractTimelineFrames,
  extractTimelineFramesWindow,
  formatBytes,
  readVideoMetadata,
} from '../utils/media';
import {
  isNativeBridgeAvailable,
  NativePickedFile,
  pickNativeFilesMetadata,
  pickNativeGalleryMetadata,
  resolveNativePickedVideoMetadata,
} from '../utils/nativeBridge';

export interface EditorExportParams {
  targetWidth: number;
  targetHeight: number;
  videoBitrate: number;
  audioBitrate: number;
  estimatedBytes: number;
}

interface EditorViewProps {
  onBack: () => void;
  settings: WorkKitSettings;
  session: EditorSessionState;
  setSession: React.Dispatch<React.SetStateAction<EditorSessionState>>;
  onStartExport: (params: EditorExportParams) => void | Promise<void>;
  onCancelExport: () => void;
  onAddLog: (module: AppLogEntry['module'], message: string, level?: AppLogEntry['level']) => void;
  isDark?: boolean;
  onToggleTheme?: () => void;
}

interface HistorySnapshot {
  clips: EditorClip[];
  selectedIndex: number;
}

const RESOLUTION_PRESETS: Array<{ id: EditorResolutionOption; label: string }> = [
  { id: 'original', label: 'Original' },
  { id: '1080', label: '1080p' },
  { id: '720', label: '720p' },
  { id: '480', label: '480p' },
  { id: '360', label: '360p' },
  { id: 'custom', label: 'Custom' },
];

const CUSTOM_DIM_QUICK_PRESETS: Array<{ label: string; w: number; h: number }> = [
  { label: '1080p HD', w: 1920, h: 1080 },
  { label: '9:16 Reels', w: 1080, h: 1920 },
  { label: '720p HD', w: 1280, h: 720 },
  { label: 'Square', w: 1080, h: 1080 },
];

const BITRATE_MODES: Array<{ id: EditorBitrateMode; label: string }> = [
  { id: 'auto', label: 'Auto' },
  { id: 'target-size', label: 'Target MB' },
  { id: 'custom-bitrate', label: 'Bitrate' },
];

function toEvenDim(value: number): number {
  return Math.max(144, Math.round(value / 2) * 2);
}

function shortTime(sec: number): string {
  if (!Number.isFinite(sec) || sec < 0) return '00:00';
  const mins = Math.floor(sec / 60);
  const secs = Math.floor(sec % 60);
  return `${String(mins).padStart(2, '0')}:${String(secs).padStart(2, '0')}`;
}

function shortTimeDec(sec: number): string {
  if (!Number.isFinite(sec) || sec < 0) return '00:00.0';
  const mins = Math.floor(sec / 60);
  const secs = Math.floor(sec % 60);
  const dec = Math.floor((sec % 1) * 10);
  return `${String(mins).padStart(2, '0')}:${String(secs).padStart(2, '0')}.${dec}`;
}

function shortTimeMs(sec: number): string {
  if (!Number.isFinite(sec) || sec < 0) return '00:00.00';
  const mins = Math.floor(sec / 60);
  const secs = Math.floor(sec % 60);
  const cs = Math.floor((sec % 1) * 100);
  return `${String(mins).padStart(2, '0')}:${String(secs).padStart(2, '0')}.${String(cs).padStart(2, '0')}`;
}

function formatBitrate(bps: number): string {
  if (bps >= 1_000_000) {
    return `${(bps / 1_000_000).toFixed(2)} Mbps`;
  }
  return `${Math.round(bps / 1000)} kbps`;
}

function defaultBitrateForResolution(shortSide: number): number {
  if (shortSide >= 2160) return 12_000_000;
  if (shortSide >= 1440) return 8_000_000;
  if (shortSide >= 1080) return 4_500_000;
  if (shortSide >= 720) return 2_500_000;
  if (shortSide >= 480) return 1_200_000;
  return 750_000;
}

export const EditorView: React.FC<EditorViewProps> = ({
  onBack,
  session,
  setSession,
  onStartExport,
  onCancelExport,
  onAddLog,
  isDark,
  onToggleTheme,
}) => {
  const nativeAvailable = isNativeBridgeAvailable();
  const galleryInputRef = useRef<HTMLInputElement | null>(null);
  const filesInputRef = useRef<HTMLInputElement | null>(null);
  const videoElRef = useRef<HTMLVideoElement | null>(null);
  const trimTrackRef = useRef<HTMLDivElement | null>(null);

  const pendingSeekRef = useRef<number | null>(null);
  const desiredVideoTimeRef = useRef<number | null>(null);
  const autoContinuePlayRef = useRef(false);
  const preDragSnapshotRef = useRef<HistorySnapshot | null>(null);

  const [currentSec, setCurrentSec] = useState(0);
  const [isPlaying, setIsPlaying] = useState(false);
  const [draggingHandle, setDraggingHandle] = useState<'left' | 'right' | 'playhead' | null>(null);
  const [scrubZoom, setScrubZoom] = useState<'full' | '10s' | '3s'>('full');
  const [zoomAnchorSec, setZoomAnchorSec] = useState(0);
  const [zoomFrames, setZoomFrames] = useState<string[]>([]);
  const [reorderOpen, setReorderOpen] = useState(false);

  const [historyPast, setHistoryPast] = useState<HistorySnapshot[]>([]);
  const [historyFuture, setHistoryFuture] = useState<HistorySnapshot[]>([]);

  const {
    clips,
    selectedIndex,
    resolution,
    customWidth,
    customHeight,
    bitrateMode,
    customTargetMb,
    customBitrateKbps,
    videoCodec,
    speedMode,
    processing,
    progress,
    outputUrl,
    outputFilename,
    outputSizeBytes,
    savedPublicPath,
    encoderInfo,
    errorMsg,
  } = session;

  const safeIndex = clips.length > 0 ? Math.min(selectedIndex, clips.length - 1) : 0;
  const activeClip = clips[safeIndex] || null;

  const pushHistorySnapshot = (snapClips = clips, snapIdx = safeIndex) => {
    setHistoryPast((prev) => [...prev.slice(-24), { clips: snapClips, selectedIndex: snapIdx }]);
    setHistoryFuture([]);
  };

  const handleUndo = () => {
    if (historyPast.length === 0 || processing) return;
    const prevSnap = historyPast[historyPast.length - 1];
    setHistoryFuture((f) => [...f, { clips, selectedIndex: safeIndex }]);
    setHistoryPast((p) => p.slice(0, -1));
    setSession((prev) => ({
      ...prev,
      clips: prevSnap.clips,
      selectedIndex: prevSnap.selectedIndex,
    }));
    const targetClip = prevSnap.clips[prevSnap.selectedIndex];
    setCurrentSec(targetClip ? targetClip.startSec : 0);
    setIsPlaying(false);
  };

  const handleRedo = () => {
    if (historyFuture.length === 0 || processing) return;
    const nextSnap = historyFuture[historyFuture.length - 1];
    setHistoryPast((p) => [...p.slice(-24), { clips, selectedIndex: safeIndex }]);
    setHistoryFuture((f) => f.slice(0, -1));
    setSession((prev) => ({
      ...prev,
      clips: nextSnap.clips,
      selectedIndex: nextSnap.selectedIndex,
    }));
    const targetClip = nextSnap.clips[nextSnap.selectedIndex];
    setCurrentSec(targetClip ? targetClip.startSec : 0);
    setIsPlaying(false);
  };

  // Keep local preview playhead clamped and reset zoom window when active clip changes
  useEffect(() => {
    desiredVideoTimeRef.current = null;
    setScrubZoom('full');
    setZoomFrames([]);
    if (!activeClip) {
      setCurrentSec(0);
      setIsPlaying(false);
      return;
    }
    setZoomAnchorSec(activeClip.startSec);
    if (currentSec < activeClip.startSec || currentSec > activeClip.endSec) {
      setCurrentSec(activeClip.startSec);
    }
  }, [activeClip?.uid]);

  // Compute precision scrub window ([0..dur] for full, or zoomed 10s / 3s window around anchor)
  const scrubWindow = useMemo(() => {
    if (!activeClip) {
      return { start: 0, end: 1 };
    }
    const dur = Math.max(0.1, activeClip.durationSec);
    if (scrubZoom === 'full') {
      return { start: 0, end: dur };
    }
    const span = scrubZoom === '3s' ? 3 : 10;
    if (dur <= span) {
      return { start: 0, end: dur };
    }
    const half = span / 2;
    const start = Math.max(0, Math.min(dur - span, zoomAnchorSec - half));
    return { start, end: start + span };
  }, [activeClip, scrubZoom, zoomAnchorSec]);

  // Lazily extract 12 thumbnail frames for any clip that doesn't have base frames yet
  useEffect(() => {
    const missing = clips.find((c) => c.frames.length === 0);
    if (!missing) return;
    let cancelled = false;
    void extractTimelineFrames(missing.objectUrl, missing.durationSec, 12).then((thumbs) => {
      if (cancelled || thumbs.length === 0) return;
      setSession((prev) => ({
        ...prev,
        clips: prev.clips.map((c) =>
          c.uid === missing.uid
            ? { ...c, frames: thumbs, thumbnailUrl: c.thumbnailUrl || thumbs[0] }
            : c
        ),
      }));
    });
    return () => {
      cancelled = true;
    };
  }, [clips, setSession]);

  // Extract detailed frames specifically across the zoomed window when 10s or 3s zoom is active
  useEffect(() => {
    if (!activeClip || scrubZoom === 'full') {
      setZoomFrames([]);
      return;
    }
    let cancelled = false;
    const timer = window.setTimeout(() => {
      void extractTimelineFramesWindow(
        activeClip.objectUrl,
        scrubWindow.start,
        scrubWindow.end,
        12,
        () => cancelled
      ).then((thumbs) => {
        if (!cancelled && thumbs.length > 0) {
          setZoomFrames(thumbs);
        }
      });
    }, 90);
    return () => {
      cancelled = true;
      window.clearTimeout(timer);
    };
  }, [activeClip?.uid, activeClip?.objectUrl, scrubWindow.end, scrubWindow.start, scrubZoom]);

  // Compute the clip with the highest pixel resolution among ALL loaded clips
  const highestClipMeta = useMemo(() => {
    if (clips.length === 0) {
      return { width: 1920, height: 1080, index: 0, mixed: false };
    }
    let bestIdx = 0;
    let bestPixels = clips[0].width * clips[0].height;
    let anyDiff = false;
    for (let i = 1; i < clips.length; i++) {
      const c = clips[i];
      if (c.width !== clips[0].width || c.height !== clips[0].height) {
        anyDiff = true;
      }
      const px = c.width * c.height;
      if (px > bestPixels) {
        bestPixels = px;
        bestIdx = i;
      }
    }
    return {
      width: clips[bestIdx].width,
      height: clips[bestIdx].height,
      index: bestIdx,
      mixed: anyDiff,
    };
  }, [clips]);

  // Resolve target export dimensions
  const targetDims = useMemo(() => {
    const maxW = highestClipMeta.width;
    const maxH = highestClipMeta.height;
    const maxShort = Math.max(144, Math.min(maxW, maxH));

    if (resolution === 'original') {
      return {
        width: toEvenDim(maxW),
        height: toEvenDim(maxH),
      };
    }

    if (resolution === 'custom') {
      const parsedW = Number(customWidth);
      const parsedH = Number(customHeight);
      return {
        width: toEvenDim(Number.isFinite(parsedW) && parsedW >= 144 ? parsedW : maxW),
        height: toEvenDim(Number.isFinite(parsedH) && parsedH >= 144 ? parsedH : maxH),
      };
    }

    const presetShort = Number(resolution);
    const scale = presetShort / maxShort;
    return {
      width: toEvenDim(maxW * scale),
      height: toEvenDim(maxH * scale),
    };
  }, [customHeight, customWidth, highestClipMeta.height, highestClipMeta.width, resolution]);

  const totalOutDuration = useMemo(
    () => clips.reduce((acc, c) => acc + Math.max(0, c.endSec - c.startSec), 0),
    [clips]
  );

  // Compute global playhead position across the merged timeline
  const timelineOffsets = useMemo(() => {
    let acc = 0;
    return clips.map((c) => {
      const span = Math.max(0, c.endSec - c.startSec);
      const startOffset = acc;
      acc += span;
      return { startOffset, span };
    });
  }, [clips]);

  const globalTimelineSec = useMemo(() => {
    if (!activeClip || timelineOffsets.length === 0) return 0;
    const offset = timelineOffsets[safeIndex]?.startOffset ?? 0;
    const local = Math.max(0, Math.min(currentSec - activeClip.startSec, activeClip.endSec - activeClip.startSec));
    return offset + local;
  }, [activeClip, currentSec, safeIndex, timelineOffsets]);

  // Export Bitrate & Estimated Output File Size Plan
  const exportPlan = useMemo(() => {
    const duration = Math.max(0.5, totalOutDuration);
    const targetShort = Math.min(targetDims.width, targetDims.height);

    // Estimate source average total bitrate across clips
    const totalSrcBytes = clips.reduce((sum, c) => {
      const ratio = c.durationSec > 0 ? Math.max(0, c.endSec - c.startSec) / c.durationSec : 1;
      return sum + c.sizeBytes * ratio;
    }, 0);
    const estSourceBps =
      clips.length > 0 ? Math.round((totalSrcBytes * 8) / duration) : defaultBitrateForResolution(targetShort);

    if (bitrateMode === 'target-size') {
      const parsedMb = Math.max(0.5, Number(customTargetMb) || 1);
      const desiredTotalBytes = parsedMb * 1024 * 1024 * 0.96;
      const desiredTotalBps = Math.max(180_000, Math.round((desiredTotalBytes * 8) / duration));
      const audioBitrate = Math.min(
        desiredTotalBps <= 450_000 ? 64_000 : 128_000,
        Math.max(32_000, Math.round(desiredTotalBps * 0.22))
      );
      const videoBitrate = Math.max(120_000, Math.min(25_000_000, desiredTotalBps - audioBitrate));
      const estimatedBytes = Math.round(((videoBitrate + audioBitrate) / 8) * duration);
      return { videoBitrate, audioBitrate, estimatedBytes, estSourceBps };
    }

    if (bitrateMode === 'custom-bitrate') {
      const parsedKbps = Math.max(120, Math.min(35_000, Number(customBitrateKbps) || 2500));
      const videoBitrate = Math.round(parsedKbps * 1000);
      const audioBitrate = videoBitrate < 700_000 ? 64_000 : videoBitrate < 1_400_000 ? 96_000 : 128_000;
      const estimatedBytes = Math.round(((videoBitrate + audioBitrate) / 8) * duration);
      return { videoBitrate, audioBitrate, estimatedBytes, estSourceBps };
    }

    // Auto mode: match resolution baseline or keep close to source bitrate without bloating
    const resDefaultBps = defaultBitrateForResolution(targetShort);
    const videoBitrate =
      clips.length > 0
        ? Math.max(400_000, Math.min(18_000_000, Math.max(resDefaultBps * 0.75, Math.min(resDefaultBps * 1.4, estSourceBps * 0.95))))
        : resDefaultBps;
    const audioBitrate = 128_000;
    const estimatedBytes = Math.round(((videoBitrate + audioBitrate) / 8) * duration);
    return { videoBitrate: Math.round(videoBitrate), audioBitrate, estimatedBytes, estSourceBps };
  }, [bitrateMode, clips, customBitrateKbps, customTargetMb, targetDims.height, targetDims.width, totalOutDuration]);

  const appendLoadedClips = (loaded: VideoMetadata[]) => {
    if (loaded.length === 0) return;
    pushHistorySnapshot();
    const newEditorClips: EditorClip[] = loaded.map((meta, idx) => ({
      ...meta,
      uid: `clip_${Date.now()}_${idx}_${Math.random().toString(36).slice(2, 6)}`,
      startSec: 0,
      endSec: meta.durationSec,
      frames: [],
    }));

    const nextIndex = clips.length === 0 ? 0 : clips.length;
    const allNextClips = [...clips, ...newEditorClips];

    // Seed custom resolution inputs on first load from highest clip
    let bestW = allNextClips[0].width;
    let bestH = allNextClips[0].height;
    let bestPx = bestW * bestH;
    for (const c of allNextClips) {
      if (c.width * c.height > bestPx) {
        bestPx = c.width * c.height;
        bestW = c.width;
        bestH = c.height;
      }
    }

    setSession((prev) => ({
      ...prev,
      clips: allNextClips,
      selectedIndex: nextIndex,
      customWidth: prev.clips.length === 0 ? String(toEvenDim(bestW)) : prev.customWidth,
      customHeight: prev.clips.length === 0 ? String(toEvenDim(bestH)) : prev.customHeight,
      outputUrl: null,
      outputSizeBytes: null,
      savedPublicPath: null,
      encoderInfo: null,
      errorMsg: null,
    }));
    setCurrentSec(0);
    setIsPlaying(false);
    onAddLog('Editor', `Added ${newEditorClips.length} clip(s) to timeline`, 'info');
  };

  const handleAddFiles = async (fileList: FileList) => {
    setSession((prev) => ({ ...prev, errorMsg: null, outputUrl: null, savedPublicPath: null }));
    const loaded: VideoMetadata[] = [];
    for (const file of Array.from(fileList)) {
      try {
        const meta = await readVideoMetadata(file);
        loaded.push(meta);
      } catch (err) {
        onAddLog('Editor', `Skipped ${file.name}: ${err instanceof Error ? err.message : 'invalid'}`, 'warning');
      }
    }
    appendLoadedClips(loaded);
  };

  const loadPickedNativeClips = async (picked: Array<NativePickedFile & { objectUrl: string }>) => {
    if (picked.length === 0) return;
    setSession((prev) => ({ ...prev, outputUrl: null, savedPublicPath: null }));
    const loaded: VideoMetadata[] = [];
    let firstError: string | null = null;
    for (const item of picked) {
      try {
        const meta = await resolveNativePickedVideoMetadata(item);
        loaded.push(meta);
      } catch (err) {
        const msg = err instanceof Error ? err.message : 'invalid';
        if (!firstError) {
          firstError = msg;
        }
        onAddLog('Editor', `Skipped ${item.name}: ${msg}`, 'warning');
      }
    }
    if (loaded.length === 0 && firstError) {
      setSession((prev) => ({ ...prev, errorMsg: firstError }));
    }
    appendLoadedClips(loaded);
  };

  const handlePickFromGallery = async () => {
    setSession((prev) => ({ ...prev, errorMsg: null }));
    try {
      const picked = await pickNativeGalleryMetadata(true);
      if (picked !== null) {
        await loadPickedNativeClips(picked);
        return;
      }
    } catch (err) {
      const msg = err instanceof Error ? err.message : 'Failed to open gallery';
      setSession((prev) => ({ ...prev, errorMsg: msg }));
      onAddLog('Editor', msg, 'error');
      return;
    }
    galleryInputRef.current?.click();
  };

  const handlePickFromFiles = async () => {
    setSession((prev) => ({ ...prev, errorMsg: null }));
    try {
      const picked = await pickNativeFilesMetadata(true);
      if (picked !== null) {
        await loadPickedNativeClips(picked);
        return;
      }
    } catch (err) {
      const msg = err instanceof Error ? err.message : 'Failed to open file manager';
      setSession((prev) => ({ ...prev, errorMsg: msg }));
      onAddLog('Editor', msg, 'error');
      return;
    }
    filesInputRef.current?.click();
  };

  const handleQuickAddFromTimeline = () => {
    void handlePickFromGallery();
  };

  const seekPreviewVideo = (sec: number) => {
    const v = videoElRef.current;
    if (!v || !activeClip) return;
    const clamped = Math.max(0, Math.min(sec, activeClip.durationSec));
    if (!v.paused) {
      autoContinuePlayRef.current = false;
      v.pause();
      setIsPlaying(false);
    }
    if (v.seeking) {
      desiredVideoTimeRef.current = clamped;
    } else {
      desiredVideoTimeRef.current = null;
      v.currentTime = clamped;
    }
  };

  const stepPlayheadBy = (deltaSec: number) => {
    if (!activeClip) return;
    const nextSec = Math.max(0, Math.min(activeClip.durationSec, currentSec + deltaSec));
    setCurrentSec(nextSec);
    seekPreviewVideo(nextSec);
    if (scrubZoom !== 'full' && (nextSec < scrubWindow.start || nextSec > scrubWindow.end)) {
      setZoomAnchorSec(nextSec);
    }
  };

  const applyClipTrim = (nextStart: number, nextEnd: number, recordHistory: boolean) => {
    if (!activeClip) return;
    const minSpan = Math.min(0.3, activeClip.durationSec * 0.5);
    const clampedStart = Math.max(0, Math.min(nextStart, nextEnd - minSpan));
    const clampedEnd = Math.min(activeClip.durationSec, Math.max(nextEnd, clampedStart + minSpan));
    if (recordHistory) {
      pushHistorySnapshot();
    }
    const targetUid = activeClip.uid;
    setSession((prev) => ({
      ...prev,
      clips: prev.clips.map((c) =>
        c.uid === targetUid ? { ...c, startSec: clampedStart, endSec: clampedEnd } : c
      ),
    }));
  };

  const handleTimelinePointerMove = (e: React.PointerEvent<HTMLDivElement>) => {
    if (!draggingHandle || !trimTrackRef.current || !activeClip) return;
    const rect = trimTrackRef.current.getBoundingClientRect();
    const ratio = Math.max(0, Math.min(1, (e.clientX - rect.left) / Math.max(1, rect.width)));
    const windowSpan = Math.max(0.1, scrubWindow.end - scrubWindow.start);
    const sec = Math.max(0, Math.min(activeClip.durationSec, scrubWindow.start + ratio * windowSpan));

    if (draggingHandle === 'playhead') {
      setCurrentSec(sec);
      seekPreviewVideo(sec);
    } else if (draggingHandle === 'left') {
      applyClipTrim(sec, activeClip.endSec, false);
      const targetTime = Math.max(0, Math.min(sec, activeClip.endSec - 0.3));
      setCurrentSec(targetTime);
      seekPreviewVideo(targetTime);
    } else {
      applyClipTrim(activeClip.startSec, sec, false);
      const targetTime = Math.min(activeClip.durationSec, Math.max(sec, activeClip.startSec + 0.3));
      setCurrentSec(targetTime);
      seekPreviewVideo(targetTime);
    }
  };

  const finishHandleDrag = () => {
    if ((draggingHandle === 'left' || draggingHandle === 'right') && preDragSnapshotRef.current) {
      const oldClip = preDragSnapshotRef.current.clips[preDragSnapshotRef.current.selectedIndex];
      const curClip = clips[safeIndex];
      if (oldClip && curClip && (oldClip.startSec !== curClip.startSec || oldClip.endSec !== curClip.endSec)) {
        setHistoryPast((p) => [...p.slice(-24), preDragSnapshotRef.current!]);
        setHistoryFuture([]);
      }
    }
    preDragSnapshotRef.current = null;
    setDraggingHandle(null);
  };

  const selectClipAt = (idx: number) => {
    if (videoElRef.current) {
      videoElRef.current.pause();
    }
    autoContinuePlayRef.current = false;
    setIsPlaying(false);
    const clip = clips[idx];
    pendingSeekRef.current = clip ? clip.startSec : 0;
    setCurrentSec(clip ? clip.startSec : 0);
    setSession((prev) => ({ ...prev, selectedIndex: idx }));
  };

  const handleSeekGlobalTimeline = (targetGlobalSec: number) => {
    if (clips.length === 0) return;
    for (let i = 0; i < clips.length; i++) {
      const { startOffset, span } = timelineOffsets[i];
      if (targetGlobalSec <= startOffset + span || i === clips.length - 1) {
        const localOffset = Math.max(0, Math.min(span, targetGlobalSec - startOffset));
        const localTime = clips[i].startSec + localOffset;
        setCurrentSec(localTime);
        if (i !== safeIndex) {
          pendingSeekRef.current = localTime;
          setSession((prev) => ({ ...prev, selectedIndex: i }));
        } else {
          seekPreviewVideo(localTime);
        }
        return;
      }
    }
  };

  const splitActiveClip = () => {
    if (!activeClip) return;
    const span = activeClip.endSec - activeClip.startSec;
    if (span < 0.7) {
      onAddLog('Editor', 'Clip terlalu pendek untuk dibagi menjadi 2 bagian.', 'warning');
      return;
    }
    const splitPoint =
      currentSec > activeClip.startSec + 0.3 && currentSec < activeClip.endSec - 0.3
        ? currentSec
        : activeClip.startSec + span / 2;

    pushHistorySnapshot();
    const firstPart: EditorClip = {
      ...activeClip,
      endSec: splitPoint,
    };
    const secondPart: EditorClip = {
      ...activeClip,
      uid: `clip_${Date.now()}_${Math.random().toString(36).slice(2, 6)}`,
      startSec: splitPoint,
    };

    const nextClips = [...clips];
    nextClips.splice(safeIndex, 1, firstPart, secondPart);
    pendingSeekRef.current = splitPoint;
    setCurrentSec(splitPoint);
    setIsPlaying(false);
    setSession((prev) => ({
      ...prev,
      clips: nextClips,
      selectedIndex: safeIndex + 1,
    }));
    onAddLog('Editor', `Split #${safeIndex + 1} ${activeClip.name} at ${shortTimeDec(splitPoint)}`, 'info');
  };

  const moveClip = (idx: number, delta: -1 | 1) => {
    const target = idx + delta;
    if (target < 0 || target >= clips.length) return;
    pushHistorySnapshot();
    const next = [...clips];
    const [moved] = next.splice(idx, 1);
    next.splice(target, 0, moved);
    const nextSelected = safeIndex === idx ? target : safeIndex === target ? idx : safeIndex;
    setSession((prev) => ({
      ...prev,
      clips: next,
      selectedIndex: nextSelected,
    }));
  };

  const duplicateClip = (idx: number) => {
    const src = clips[idx];
    if (!src) return;
    pushHistorySnapshot();
    const copy: EditorClip = {
      ...src,
      uid: `clip_${Date.now()}_${Math.random().toString(36).slice(2, 6)}`,
    };
    const next = [...clips];
    next.splice(idx + 1, 0, copy);
    setSession((prev) => ({
      ...prev,
      clips: next,
      selectedIndex: idx + 1,
    }));
    onAddLog('Editor', `Duplicated ${src.name}`, 'info');
  };

  const removeClip = (idx: number) => {
    if (clips.length === 0) return;
    pushHistorySnapshot();
    if (clips.length === 1) {
      setSession((prev) => ({ ...prev, clips: [], selectedIndex: 0 }));
      setCurrentSec(0);
      setIsPlaying(false);
      setReorderOpen(false);
      return;
    }
    const next = clips.filter((_, i) => i !== idx);
    const nextSelected = safeIndex >= idx && safeIndex > 0 ? safeIndex - 1 : Math.min(safeIndex, next.length - 1);
    setSession((prev) => ({
      ...prev,
      clips: next,
      selectedIndex: nextSelected,
    }));
    const targetClip = next[nextSelected];
    setCurrentSec(targetClip ? targetClip.startSec : 0);
    setIsPlaying(false);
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
      autoContinuePlayRef.current = false;
      v.pause();
      setIsPlaying(false);
    }
  };

  const activeTrimDuration = activeClip ? Math.max(0, activeClip.endSec - activeClip.startSec) : 0;
  const activeTrimmed = activeClip
    ? activeClip.startSec > 0.05 || activeClip.endSec < activeClip.durationSec - 0.05
    : false;
  const windowSpan = Math.max(0.1, scrubWindow.end - scrubWindow.start);
  const leftPct = activeClip ? ((activeClip.startSec - scrubWindow.start) / windowSpan) * 100 : 0;
  const rightPct = activeClip ? ((activeClip.endSec - scrubWindow.start) / windowSpan) * 100 : 100;
  const playheadPct = activeClip
    ? Math.max(0, Math.min(100, ((currentSec - scrubWindow.start) / windowSpan) * 100))
    : 0;
  const currentFrameNumber = Math.max(1, Math.round(currentSec * 30) + 1);
  const displayedFrames =
    activeClip && scrubZoom !== 'full' && zoomFrames.length > 0
      ? zoomFrames
      : activeClip?.frames ?? [];

  const headerResolutionBadge =
    clips.length === 0
      ? 'MP4'
      : resolution === 'custom'
        ? `${targetDims.width}×${targetDims.height} • MP4`
        : `${Math.min(targetDims.width, targetDims.height)}p • MP4`;

  return (
    <div className="min-h-screen w-full max-w-[460px] lg:max-w-5xl mx-auto flex flex-col bg-light-surface dark:bg-dark-surface sm:border-x sm:border-light-outline-variant/60 dark:sm:border-dark-outline-variant/60 transition-colors duration-200">
      <TopBar
        title="Video Editor"
        onBack={onBack}
        isDark={isDark}
        onToggleTheme={onToggleTheme}
        rightSlot={
          <span className="px-gutter-sm py-1 rounded-full bg-light-secondary-container dark:bg-dark-secondary-container text-light-on-secondary-container dark:text-dark-on-secondary-container font-label text-label-sm tabular-nums whitespace-nowrap">
            {headerResolutionBadge}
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

      <main className="flex-1 px-page-margin py-gutter-md pb-24 lg:pb-gutter-lg flex flex-col gap-gutter-lg lg:grid lg:grid-cols-[1.2fr_1fr] lg:gap-gutter-xl lg:items-start">
        {/* Left Column (Preview + Transport + Filmstrip Timeline + Selected Clip Tools) */}
        <div className="flex flex-col gap-gutter-md min-w-0">
          {/* Zone 1: 16:9 Video Preview + Interactive Seek Bar */}
          <section aria-label="Video preview player" className="flex flex-col gap-gutter-sm">
            <div className="relative aspect-video w-full rounded-md overflow-hidden bg-light-surface-container-highest dark:bg-dark-surface-container-lowest border border-light-outline-variant dark:border-dark-outline-variant">
              {activeClip ? (
                <video
                  key={activeClip.uid}
                  ref={videoElRef}
                  src={activeClip.objectUrl}
                  playsInline
                  onClick={togglePlay}
                  className="w-full h-full object-contain bg-black cursor-pointer"
                  onLoadedMetadata={() => {
                    const v = videoElRef.current;
                    if (!v) return;
                    const seekTo =
                      pendingSeekRef.current !== null
                        ? pendingSeekRef.current
                        : activeClip.startSec;
                    pendingSeekRef.current = null;
                    v.currentTime = Math.max(0, Math.min(seekTo, activeClip.durationSec));
                    setCurrentSec(v.currentTime);
                    if (autoContinuePlayRef.current) {
                      autoContinuePlayRef.current = false;
                      void v.play().catch(() => setIsPlaying(false));
                      setIsPlaying(true);
                    }
                  }}
                  onSeeked={() => {
                    const v = videoElRef.current;
                    if (!v) return;
                    if (desiredVideoTimeRef.current !== null) {
                      const nextSec = desiredVideoTimeRef.current;
                      desiredVideoTimeRef.current = null;
                      v.currentTime = nextSec;
                    }
                  }}
                  onTimeUpdate={() => {
                    const v = videoElRef.current;
                    if (!v || !activeClip) return;
                    if (!draggingHandle) {
                      setCurrentSec(v.currentTime);
                    }
                    if (!v.paused && v.currentTime >= activeClip.endSec - 0.04) {
                      v.pause();
                      if (safeIndex < clips.length - 1) {
                        autoContinuePlayRef.current = true;
                        const nextClip = clips[safeIndex + 1];
                        pendingSeekRef.current = nextClip.startSec;
                        setSession((prev) => ({ ...prev, selectedIndex: safeIndex + 1 }));
                      } else {
                        setIsPlaying(false);
                      }
                    }
                  }}
                  onEnded={() => {
                    if (safeIndex < clips.length - 1) {
                      autoContinuePlayRef.current = true;
                      const nextClip = clips[safeIndex + 1];
                      pendingSeekRef.current = nextClip.startSec;
                      setSession((prev) => ({ ...prev, selectedIndex: safeIndex + 1 }));
                    } else {
                      setIsPlaying(false);
                    }
                  }}
                />
              ) : (
                <button
                  type="button"
                  onClick={() => void handlePickFromGallery()}
                  className="w-full h-full flex flex-col items-center justify-center gap-gutter-xs text-light-on-surface-variant dark:text-dark-on-surface-variant hover:text-light-primary dark:hover:text-dark-primary transition-colors"
                >
                  <span className="material-symbols-outlined text-[32px]">movie_edit</span>
                  <span className="font-label text-label-lg">Tambahkan klip video</span>
                  <span className="font-mono text-mono-sm opacity-80">Ketuk untuk pilih dari galeri</span>
                </button>
              )}

              {activeClip && (
                <div className="absolute top-gutter-sm left-gutter-sm px-gutter-sm py-1 rounded-full bg-light-surface-container-low/95 dark:bg-dark-surface-container-lowest/90 border border-light-outline-variant dark:border-dark-outline-variant max-w-[78%] pointer-events-none">
                  <span className="font-label text-label-sm text-light-on-surface dark:text-dark-on-surface tabular-nums block truncate">
                    #{safeIndex + 1} {activeClip.name}
                  </span>
                </div>
              )}

              {activeClip && !isPlaying && (
                <div className="absolute inset-0 flex items-center justify-center bg-light-on-surface/15 dark:bg-dark-surface-container-lowest/30 pointer-events-none">
                  <button
                    type="button"
                    onClick={togglePlay}
                    aria-label="Play or pause video"
                    className="pointer-events-auto w-12 h-12 rounded-full bg-light-surface-container-low/95 dark:bg-dark-surface-container-low/90 border border-light-outline-variant dark:border-dark-outline-variant text-light-primary dark:text-dark-primary flex items-center justify-center hover:border-light-primary dark:hover:border-dark-primary active:scale-95 transition-all duration-100"
                  >
                    <span
                      className="material-symbols-outlined text-[26px]"
                      style={{ fontVariationSettings: "'FILL' 1" }}
                    >
                      play_arrow
                    </span>
                  </button>
                </div>
              )}
            </div>

            {/* Transport & Preview Seek Bar */}
            <div className="bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant dark:border-dark-outline-variant rounded-md px-gutter-md py-gutter-sm flex flex-col gap-gutter-xs">
              <div className="flex items-center justify-between gap-gutter-sm">
                <button
                  type="button"
                  disabled={!activeClip}
                  onClick={togglePlay}
                  aria-label="Play from current position"
                  className="inline-flex items-center justify-center w-11 h-11 rounded-md bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant text-light-primary dark:text-dark-primary hover:border-light-primary dark:hover:border-dark-primary disabled:opacity-40 transition-colors duration-100 shrink-0"
                >
                  <span
                    className="material-symbols-outlined text-[20px]"
                    style={{ fontVariationSettings: "'FILL' 1" }}
                  >
                    {isPlaying ? 'pause' : 'play_arrow'}
                  </span>
                </button>

                <div className="flex items-center gap-gutter-xs font-mono text-mono-sm tabular-nums">
                  <span className="text-light-primary dark:text-dark-primary">
                    {shortTime(globalTimelineSec)}
                  </span>
                  <span className="text-light-on-surface-variant dark:text-dark-on-surface-variant">/</span>
                  <span className="text-light-on-surface dark:text-dark-on-surface">
                    {shortTime(totalOutDuration)}
                  </span>
                </div>

                <div className="flex items-center gap-gutter-xs shrink-0">
                  <button
                    type="button"
                    disabled={historyPast.length === 0 || processing}
                    onClick={handleUndo}
                    aria-label="Undo edit"
                    className="inline-flex items-center justify-center w-11 h-11 rounded-md bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant text-light-on-surface-variant dark:text-dark-on-surface-variant hover:text-light-on-surface dark:hover:text-dark-on-surface disabled:opacity-35 transition-colors duration-100"
                  >
                    <span className="material-symbols-outlined text-[20px]">undo</span>
                  </button>
                  <button
                    type="button"
                    disabled={historyFuture.length === 0 || processing}
                    onClick={handleRedo}
                    aria-label="Redo edit"
                    className="inline-flex items-center justify-center w-11 h-11 rounded-md bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant text-light-on-surface-variant dark:text-dark-on-surface-variant hover:text-light-on-surface dark:hover:text-dark-on-surface disabled:opacity-35 transition-colors duration-100"
                  >
                    <span className="material-symbols-outlined text-[20px]">redo</span>
                  </button>
                </div>
              </div>

              {/* Interactive Global Timeline Seek Scrubber */}
              <div className="flex items-center gap-gutter-sm py-1" data-no-swipe-back="true">
                <input
                  type="range"
                  min={0}
                  max={Math.max(0.1, totalOutDuration)}
                  step={0.033}
                  disabled={!activeClip}
                  value={Math.min(totalOutDuration, globalTimelineSec)}
                  onChange={(e) => handleSeekGlobalTimeline(Number(e.target.value))}
                  aria-label="Seek video preview"
                  className="w-full h-2 rounded-full appearance-none bg-light-surface-container-high dark:bg-dark-surface-container-high accent-light-primary dark:accent-dark-primary cursor-pointer disabled:opacity-40"
                />
              </div>
            </div>
          </section>

          {/* Zone 2: Continuous Multi-Clip Filmstrip Timeline + Selected Clip Actions */}
          <section aria-label="Multi-clip timeline" className="flex flex-col gap-gutter-sm">
            <div className="flex items-center justify-between">
              <span className="font-label text-label-sm uppercase text-light-on-surface-variant dark:text-dark-on-surface-variant">
                Timeline • {clips.length} {clips.length === 1 ? 'Clip' : 'Clips'}
              </span>
              <span className="font-mono text-mono-sm text-light-primary dark:text-dark-primary tabular-nums">
                Total: {shortTime(totalOutDuration)}
              </span>
            </div>

            {/* Continuous Horizontal Filmstrip */}
            <div
              data-no-swipe-back="true"
              className="relative bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant rounded-md p-gutter-xs flex items-stretch gap-gutter-xs overflow-x-auto no-scrollbar"
            >
              {clips.map((c, idx) => {
                const isSelected = idx === safeIndex;
                const cutDur = Math.max(0, c.endSec - c.startSec);
                const cardWidth = Math.max(100, Math.min(168, Math.round(cutDur * 2.4 + 84)));
                const thumb = c.frames[0] || c.thumbnailUrl;
                return (
                  <div
                    key={c.uid}
                    role="button"
                    tabIndex={0}
                    onClick={() => selectClipAt(idx)}
                    onKeyDown={(e) => {
                      if (e.key === 'Enter' || e.key === ' ') {
                        e.preventDefault();
                        selectClipAt(idx);
                      }
                    }}
                    style={{ width: `${cardWidth}px` }}
                    className={`shrink-0 h-16 rounded-md flex items-stretch overflow-hidden cursor-pointer transition-colors ${
                      isSelected
                        ? 'border-2 border-light-primary dark:border-dark-primary bg-light-surface-container-low dark:bg-dark-surface-container-low'
                        : 'border border-light-outline-variant dark:border-dark-outline-variant bg-light-surface-container-low dark:bg-dark-surface-container-low'
                    }`}
                  >
                    {isSelected && (
                      <div className="w-2.5 bg-light-primary dark:bg-dark-primary flex items-center justify-center shrink-0">
                        <span className="w-0.5 h-5 bg-light-on-primary dark:bg-dark-on-primary rounded-full" />
                      </div>
                    )}
                    <div className="relative flex-1 min-w-0 bg-black/40">
                      {thumb ? (
                        <img
                          src={thumb}
                          alt={`Clip ${idx + 1} thumbnail`}
                          draggable={false}
                          className={`w-full h-full object-cover ${isSelected ? 'opacity-90' : 'opacity-65'}`}
                        />
                      ) : (
                        <div className="w-full h-full flex items-center justify-center bg-light-surface-container-high dark:bg-dark-surface-container-high text-light-on-surface-variant dark:text-dark-on-surface-variant">
                          <span className="material-symbols-outlined text-[18px]">movie</span>
                        </div>
                      )}
                      <div className="absolute top-0.5 right-0.5 px-1 rounded bg-black/65 font-mono text-[10px] text-white/90 tabular-nums">
                        {Math.min(c.width, c.height)}p
                      </div>
                      <div className="absolute inset-x-0 bottom-0 px-gutter-xs py-0.5 bg-light-surface-container-low/90 dark:bg-dark-surface-container-lowest/90 flex items-center justify-between">
                        <span className="font-mono text-mono-sm text-light-on-surface dark:text-dark-on-surface tabular-nums">
                          #{idx + 1}
                        </span>
                        <span
                          className={`font-mono text-mono-sm tabular-nums ${
                            isSelected
                              ? 'text-light-primary dark:text-dark-primary'
                              : 'text-light-on-surface-variant dark:text-dark-on-surface-variant'
                          }`}
                        >
                          {shortTime(cutDur)}
                        </span>
                      </div>
                    </div>
                    {isSelected && (
                      <div className="w-2.5 bg-light-primary dark:bg-dark-primary flex items-center justify-center shrink-0">
                        <span className="w-0.5 h-5 bg-light-on-primary dark:bg-dark-on-primary rounded-full" />
                      </div>
                    )}
                  </div>
                );
              })}

              <button
                type="button"
                disabled={processing}
                onClick={handleQuickAddFromTimeline}
                aria-label="Add multiple clips"
                className="shrink-0 w-16 h-16 rounded-md bg-light-surface-container-low dark:bg-dark-surface-container-low border border-dashed border-light-primary dark:border-dark-primary text-light-primary dark:text-dark-primary flex flex-col items-center justify-center gap-0.5 hover:bg-light-primary-container dark:hover:bg-dark-secondary-container disabled:opacity-40 transition-colors duration-100"
              >
                <span className="material-symbols-outlined text-[22px]" aria-hidden="true">
                  add
                </span>
                <span className="font-label text-label-sm">Add</span>
              </button>
            </div>

            {/* Selected Clip Quick Actions & Precision Trim Bar */}
            <article className="bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant dark:border-dark-outline-variant rounded-md p-gutter-md flex flex-col gap-gutter-sm">
              <div className="flex items-center justify-between gap-gutter-sm">
                <span className="font-label text-label-sm uppercase text-light-on-surface-variant dark:text-dark-on-surface-variant truncate">
                  {activeClip
                    ? `Selected • #${safeIndex + 1} (${activeClip.width}×${activeClip.height})`
                    : 'Selected Clip'}
                </span>
                <span className="font-mono text-mono-sm text-light-primary dark:text-dark-primary tabular-nums shrink-0">
                  {activeClip
                    ? `${shortTimeDec(activeClip.startSec)} – ${shortTimeDec(activeClip.endSec)}`
                    : '00:00.0 – 00:00.0'}
                </span>
              </div>

              {/* Quick Clip Tool Strip (Split, Reorder, Duplicate, Remove) */}
              <div className="grid grid-cols-4 gap-gutter-xs">
                <button
                  type="button"
                  disabled={!activeClip || processing || activeTrimDuration < 0.7}
                  onClick={splitActiveClip}
                  className="min-h-[52px] flex flex-col items-center justify-center gap-1 py-gutter-xs rounded-md bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant text-light-on-surface dark:text-dark-on-surface hover:border-light-primary dark:hover:border-dark-primary disabled:opacity-40 transition-colors duration-100"
                >
                  <span
                    className="material-symbols-outlined text-[18px] text-light-primary dark:text-dark-primary"
                    aria-hidden="true"
                  >
                    content_cut
                  </span>
                  <span className="font-label text-label-sm">Split</span>
                </button>

                <button
                  type="button"
                  disabled={clips.length < 2 || processing}
                  onClick={() => setReorderOpen((v) => !v)}
                  className={`min-h-[52px] flex flex-col items-center justify-center gap-1 py-gutter-xs rounded-md border disabled:opacity-40 transition-colors duration-100 ${
                    reorderOpen && clips.length >= 2
                      ? 'bg-light-secondary-container dark:bg-dark-secondary-container border-light-primary dark:border-dark-primary text-light-on-secondary-container dark:text-dark-on-secondary-container'
                      : 'bg-light-surface-container dark:bg-dark-surface-container border-light-outline-variant dark:border-dark-outline-variant text-light-on-surface dark:text-dark-on-surface hover:border-light-primary dark:hover:border-dark-primary'
                  }`}
                >
                  <span
                    className="material-symbols-outlined text-[18px] text-light-primary dark:text-dark-primary"
                    aria-hidden="true"
                  >
                    swap_horiz
                  </span>
                  <span className="font-label text-label-sm">Reorder</span>
                </button>

                <button
                  type="button"
                  disabled={!activeClip || processing}
                  onClick={() => duplicateClip(safeIndex)}
                  className="min-h-[52px] flex flex-col items-center justify-center gap-1 py-gutter-xs rounded-md bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant text-light-on-surface dark:text-dark-on-surface hover:border-light-primary dark:hover:border-dark-primary disabled:opacity-40 transition-colors duration-100"
                >
                  <span
                    className="material-symbols-outlined text-[18px] text-light-primary dark:text-dark-primary"
                    aria-hidden="true"
                  >
                    content_copy
                  </span>
                  <span className="font-label text-label-sm">Duplicate</span>
                </button>

                <button
                  type="button"
                  disabled={!activeClip || processing}
                  onClick={() => removeClip(safeIndex)}
                  className="min-h-[52px] flex flex-col items-center justify-center gap-1 py-gutter-xs rounded-md bg-light-error-container dark:bg-dark-error-container border border-light-outline-variant dark:border-dark-outline-variant text-light-on-error-container dark:text-dark-on-error-container hover:border-light-error dark:hover:border-dark-error disabled:opacity-40 transition-colors duration-100"
                >
                  <span className="material-symbols-outlined text-[18px]" aria-hidden="true">
                    delete
                  </span>
                  <span className="font-label text-label-sm">Remove</span>
                </button>
              </div>

              {/* Inline Reorder Controls when Reorder is toggled */}
              {reorderOpen && clips.length >= 2 && (
                <div className="flex items-center justify-between gap-gutter-sm p-gutter-xs rounded bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant">
                  <button
                    type="button"
                    disabled={safeIndex === 0 || processing}
                    onClick={() => moveClip(safeIndex, -1)}
                    className="min-h-[40px] px-3 rounded bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant dark:border-dark-outline-variant font-label text-label-sm text-light-on-surface dark:text-dark-on-surface inline-flex items-center gap-1 disabled:opacity-35"
                  >
                    <span className="material-symbols-outlined text-[16px]">arrow_back</span>
                    <span>Geser Kiri</span>
                  </button>
                  <span className="font-mono text-mono-sm text-light-on-surface-variant dark:text-dark-on-surface-variant tabular-nums">
                    Posisi #{safeIndex + 1} / {clips.length}
                  </span>
                  <button
                    type="button"
                    disabled={safeIndex === clips.length - 1 || processing}
                    onClick={() => moveClip(safeIndex, 1)}
                    className="min-h-[40px] px-3 rounded bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant dark:border-dark-outline-variant font-label text-label-sm text-light-on-surface dark:text-dark-on-surface inline-flex items-center gap-1 disabled:opacity-35"
                  >
                    <span>Geser Kanan</span>
                    <span className="material-symbols-outlined text-[16px]">arrow_forward</span>
                  </button>
                </div>
              )}

              {/* Precision Frame Scrubber, Zoom Window & Trim Handles */}
              {activeClip && (
                <div className="flex flex-col gap-gutter-xs pt-2 border-t border-light-outline-variant/50 dark:border-dark-outline-variant/50">
                  <div className="flex items-center justify-between gap-gutter-xs flex-wrap">
                    <div className="flex items-center gap-2 min-w-0">
                      <span className="font-mono text-[11px] font-semibold text-light-primary dark:text-dark-primary tabular-nums">
                        F{currentFrameNumber} • {shortTimeMs(currentSec)}
                      </span>
                      <span className="font-mono text-[11px] text-light-on-surface-variant dark:text-dark-on-surface-variant tabular-nums">
                        Cut {shortTimeDec(activeTrimDuration)}
                      </span>
                    </div>

                    <div className="flex items-center gap-1 shrink-0">
                      {activeTrimmed && (
                        <button
                          type="button"
                          onClick={() => applyClipTrim(0, activeClip.durationSec, true)}
                          className="mr-1 font-mono text-[11px] text-light-primary dark:text-dark-primary hover:underline"
                        >
                          Reset
                        </button>
                      )}
                      {(['full', '10s', '3s'] as const).map((zMode) => {
                        const active = scrubZoom === zMode;
                        const disabled =
                          zMode !== 'full' && activeClip.durationSec <= (zMode === '3s' ? 3 : 10);
                        return (
                          <button
                            key={zMode}
                            type="button"
                            disabled={disabled}
                            onClick={() => {
                              setZoomAnchorSec(currentSec);
                              setScrubZoom(zMode);
                            }}
                            className={`min-h-[28px] px-2 rounded border font-mono text-[10px] uppercase transition-colors disabled:opacity-35 ${
                              active
                                ? 'bg-light-secondary-container dark:bg-dark-secondary-container border-light-primary dark:border-dark-primary text-light-on-secondary-container dark:text-dark-on-secondary-container'
                                : 'bg-light-surface-container dark:bg-dark-surface-container border-light-outline-variant dark:border-dark-outline-variant text-light-on-surface-variant dark:text-dark-on-surface-variant'
                            }`}
                          >
                            {zMode === 'full' ? '1×' : zMode}
                          </button>
                        );
                      })}
                    </div>
                  </div>

                  {scrubZoom !== 'full' && (
                    <div className="flex items-center justify-between gap-2 font-mono text-[10px] text-light-on-surface-variant dark:text-dark-on-surface-variant tabular-nums">
                      <button
                        type="button"
                        disabled={scrubWindow.start <= 0.05}
                        onClick={() => {
                          const span = scrubZoom === '3s' ? 3 : 10;
                          setZoomAnchorSec((a) => Math.max(0, a - span * 0.65));
                        }}
                        className="px-2 py-0.5 rounded bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant disabled:opacity-35"
                      >
                        ◀ Geser
                      </button>
                      <span>
                        Window {shortTimeMs(scrubWindow.start)} – {shortTimeMs(scrubWindow.end)}
                      </span>
                      <button
                        type="button"
                        disabled={scrubWindow.end >= activeClip.durationSec - 0.05}
                        onClick={() => {
                          const span = scrubZoom === '3s' ? 3 : 10;
                          setZoomAnchorSec((a) => Math.min(activeClip.durationSec, a + span * 0.65));
                        }}
                        className="px-2 py-0.5 rounded bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant disabled:opacity-35"
                      >
                        Geser ▶
                      </button>
                    </div>
                  )}

                  {/* Draggable Frame Filmstrip with Live Playhead Needle & In/Out Handles */}
                  <div
                    ref={trimTrackRef}
                    data-no-swipe-back="true"
                    onPointerDown={(e) => {
                      const rect = e.currentTarget.getBoundingClientRect();
                      const ratio = Math.max(0, Math.min(1, (e.clientX - rect.left) / Math.max(1, rect.width)));
                      const sec = Math.max(
                        0,
                        Math.min(activeClip.durationSec, scrubWindow.start + ratio * windowSpan)
                      );
                      e.currentTarget.setPointerCapture(e.pointerId);
                      setDraggingHandle('playhead');
                      setCurrentSec(sec);
                      seekPreviewVideo(sec);
                    }}
                    onPointerMove={handleTimelinePointerMove}
                    onPointerUp={finishHandleDrag}
                    onPointerCancel={finishHandleDrag}
                    className="relative h-16 rounded-sm overflow-hidden bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant select-none touch-none flex cursor-ew-resize"
                  >
                    {displayedFrames.length > 0 ? (
                      displayedFrames.map((src, i) => (
                        <img
                          key={i}
                          src={src}
                          alt=""
                          draggable={false}
                          className="h-full flex-1 min-w-0 object-cover"
                        />
                      ))
                    ) : (
                      <div className="w-full h-full flex items-center justify-center font-mono text-[11px] text-light-on-surface-variant dark:text-dark-on-surface-variant">
                        Memuat frame video...
                      </div>
                    )}

                    {/* Dim trimmed-out areas within the visible window */}
                    {leftPct > 0 && (
                      <div
                        className="pointer-events-none absolute inset-y-0 left-0 bg-black/60"
                        style={{ width: `${Math.min(100, leftPct)}%` }}
                      />
                    )}
                    {rightPct < 100 && (
                      <div
                        className="pointer-events-none absolute inset-y-0 right-0 bg-black/60"
                        style={{ width: `${Math.max(0, Math.min(100, 100 - rightPct))}%` }}
                      />
                    )}

                    {/* Live Playhead Needle */}
                    <div
                      aria-hidden="true"
                      style={{ left: `${playheadPct}%` }}
                      className="pointer-events-none absolute inset-y-0 z-20 -translate-x-1/2 flex flex-col items-center"
                    >
                      <span className="w-2.5 h-2.5 rounded-full bg-white border-2 border-light-primary dark:border-dark-primary shadow" />
                      <span className="w-0.5 flex-1 bg-white shadow-[0_0_0_1px_rgba(0,0,0,0.75)]" />
                    </div>

                    {/* Start Trim Handle */}
                    {leftPct >= -3 && leftPct <= 103 && (
                      <div
                        role="slider"
                        aria-label="Start trim handle"
                        aria-valuenow={Math.round(activeClip.startSec)}
                        onPointerDown={(e) => {
                          e.stopPropagation();
                          e.currentTarget.setPointerCapture(e.pointerId);
                          preDragSnapshotRef.current = { clips, selectedIndex: safeIndex };
                          setDraggingHandle('left');
                        }}
                        style={{ left: `calc(${Math.max(0, Math.min(100, leftPct))}% - 7px)` }}
                        className="absolute inset-y-0 z-30 w-3.5 rounded-sm bg-light-primary dark:bg-dark-primary flex items-center justify-center cursor-ew-resize"
                      >
                        <span className="w-0.5 h-6 bg-light-on-primary dark:bg-dark-on-primary rounded-full" />
                      </div>
                    )}

                    {/* End Trim Handle */}
                    {rightPct >= -3 && rightPct <= 103 && (
                      <div
                        role="slider"
                        aria-label="End trim handle"
                        aria-valuenow={Math.round(activeClip.endSec)}
                        onPointerDown={(e) => {
                          e.stopPropagation();
                          e.currentTarget.setPointerCapture(e.pointerId);
                          preDragSnapshotRef.current = { clips, selectedIndex: safeIndex };
                          setDraggingHandle('right');
                        }}
                        style={{ left: `calc(${Math.max(0, Math.min(100, rightPct))}% - 7px)` }}
                        className="absolute inset-y-0 z-30 w-3.5 rounded-sm bg-light-primary dark:bg-dark-primary flex items-center justify-center cursor-ew-resize"
                      >
                        <span className="w-0.5 h-6 bg-light-on-primary dark:bg-dark-on-primary rounded-full" />
                      </div>
                    )}
                  </div>

                  {/* Dedicated Precision Slider Under Frame Strip (finger never blocks thumbnails) */}
                  <div className="flex flex-col gap-0.5 pt-0.5" data-no-swipe-back="true">
                    <input
                      type="range"
                      min={scrubWindow.start}
                      max={scrubWindow.end}
                      step={0.01}
                      value={Math.max(scrubWindow.start, Math.min(scrubWindow.end, currentSec))}
                      onChange={(e) => {
                        const sec = Number(e.target.value);
                        setCurrentSec(sec);
                        seekPreviewVideo(sec);
                      }}
                      aria-label="Precision frame scrubber slider"
                      className="w-full h-2.5 rounded-full appearance-none bg-light-surface-container-high dark:bg-dark-surface-container-high accent-light-primary dark:accent-dark-primary cursor-pointer"
                    />
                  </div>

                  {/* Frame-by-Frame Step & Mark In/Out Controls */}
                  <div className="grid grid-cols-6 gap-1">
                    <button
                      type="button"
                      onClick={() => stepPlayheadBy(-0.1)}
                      className="min-h-[38px] rounded bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant font-mono text-[11px] text-light-on-surface-variant dark:text-dark-on-surface-variant hover:text-light-on-surface dark:hover:text-dark-on-surface"
                      aria-label="Mundur 0.1 detik"
                    >
                      -0.1s
                    </button>
                    <button
                      type="button"
                      onClick={() => stepPlayheadBy(-1 / 30)}
                      className="min-h-[38px] rounded bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant font-mono text-[11px] font-semibold text-light-primary dark:text-dark-primary"
                      aria-label="Mundur 1 frame"
                    >
                      ◀ 1f
                    </button>
                    <button
                      type="button"
                      onClick={() => applyClipTrim(currentSec, activeClip.endSec, true)}
                      className="min-h-[38px] rounded bg-light-secondary-container dark:bg-dark-secondary-container border border-light-outline-variant dark:border-dark-outline-variant font-mono text-[10px] font-semibold text-light-on-secondary-container dark:text-dark-on-secondary-container"
                      aria-label="Set In pada frame ini"
                    >
                      Set In
                    </button>
                    <button
                      type="button"
                      onClick={() => applyClipTrim(activeClip.startSec, currentSec, true)}
                      className="min-h-[38px] rounded bg-light-secondary-container dark:bg-dark-secondary-container border border-light-outline-variant dark:border-dark-outline-variant font-mono text-[10px] font-semibold text-light-on-secondary-container dark:text-dark-on-secondary-container"
                      aria-label="Set Out pada frame ini"
                    >
                      Set Out
                    </button>
                    <button
                      type="button"
                      onClick={() => stepPlayheadBy(1 / 30)}
                      className="min-h-[38px] rounded bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant font-mono text-[11px] font-semibold text-light-primary dark:text-dark-primary"
                      aria-label="Maju 1 frame"
                    >
                      1f ▶
                    </button>
                    <button
                      type="button"
                      onClick={() => stepPlayheadBy(0.1)}
                      className="min-h-[38px] rounded bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant font-mono text-[11px] text-light-on-surface-variant dark:text-dark-on-surface-variant hover:text-light-on-surface dark:hover:text-dark-on-surface"
                      aria-label="Maju 0.1 detik"
                    >
                      +0.1s
                    </button>
                  </div>

                  {/* Quick -0.5s / +0.5s Trim Boundary Nudge */}
                  <div className="grid grid-cols-2 gap-gutter-xs">
                    <div className="flex items-center justify-between px-1.5 py-1 rounded bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant">
                      <button
                        type="button"
                        onClick={() => applyClipTrim(activeClip.startSec - 0.5, activeClip.endSec, true)}
                        className="min-h-[34px] px-2 rounded font-mono text-mono-sm text-light-on-surface-variant dark:text-dark-on-surface-variant hover:bg-light-surface-container-low dark:hover:bg-dark-surface-container-low"
                        aria-label="Move start 0.5s earlier"
                      >
                        -0.5s
                      </button>
                      <span className="font-mono text-[11px] text-light-on-surface dark:text-dark-on-surface tabular-nums">
                        In {shortTimeDec(activeClip.startSec)}
                      </span>
                      <button
                        type="button"
                        onClick={() => applyClipTrim(activeClip.startSec + 0.5, activeClip.endSec, true)}
                        className="min-h-[34px] px-2 rounded font-mono text-mono-sm text-light-on-surface-variant dark:text-dark-on-surface-variant hover:bg-light-surface-container-low dark:hover:bg-dark-surface-container-low"
                        aria-label="Move start 0.5s later"
                      >
                        +0.5s
                      </button>
                    </div>

                    <div className="flex items-center justify-between px-1.5 py-1 rounded bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant">
                      <button
                        type="button"
                        onClick={() => applyClipTrim(activeClip.startSec, activeClip.endSec - 0.5, true)}
                        className="min-h-[34px] px-2 rounded font-mono text-mono-sm text-light-on-surface-variant dark:text-dark-on-surface-variant hover:bg-light-surface-container-low dark:hover:bg-dark-surface-container-low"
                        aria-label="Move end 0.5s earlier"
                      >
                        -0.5s
                      </button>
                      <span className="font-mono text-[11px] text-light-on-surface dark:text-dark-on-surface tabular-nums">
                        Out {shortTimeDec(activeClip.endSec)}
                      </span>
                      <button
                        type="button"
                        onClick={() => applyClipTrim(activeClip.startSec, activeClip.endSec + 0.5, true)}
                        className="min-h-[34px] px-2 rounded font-mono text-mono-sm text-light-on-surface-variant dark:text-dark-on-surface-variant hover:bg-light-surface-container-low dark:hover:bg-dark-surface-container-low"
                        aria-label="Move end 0.5s later"
                      >
                        +0.5s
                      </button>
                    </div>
                  </div>
                </div>
              )}
            </article>
          </section>
        </div>

        {/* Right Column (Export Settings: Resolution + Custom Bitrate/Size + Multi-Add + Export CTA) */}
        <div className="flex flex-col gap-gutter-md min-w-0">
          {/* Zone 3: Export Settings */}
          <section
            aria-label="Export settings"
            className="bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant dark:border-dark-outline-variant rounded-md p-gutter-md flex flex-col gap-gutter-md"
          >
            <div className="flex items-center justify-between gap-gutter-sm">
              <span className="font-label text-label-sm uppercase text-light-on-surface-variant dark:text-dark-on-surface-variant">
                Export Settings
              </span>
              <span className="font-mono text-mono-sm text-light-primary dark:text-dark-primary tabular-nums">
                {targetDims.width}×{targetDims.height}
              </span>
            </div>

            {/* Output Resolution */}
            <div className="flex flex-col gap-gutter-xs">
              <div className="flex items-center justify-between gap-gutter-sm">
                <span className="font-label text-label-sm text-light-on-surface dark:text-dark-on-surface">
                  Resolusi Export
                </span>
                {clips.length > 0 && resolution === 'original' && (
                  <span className="font-mono text-[11px] text-light-on-surface-variant dark:text-dark-on-surface-variant tabular-nums">
                    Tertinggi: #{highestClipMeta.index + 1} ({highestClipMeta.width}×{highestClipMeta.height})
                  </span>
                )}
              </div>

              <div className="grid grid-cols-3 gap-gutter-xs">
                {RESOLUTION_PRESETS.map((opt) => {
                  const active = resolution === opt.id;
                  const extraLabel =
                    opt.id === 'original' && clips.length > 0
                      ? ` (${Math.min(highestClipMeta.width, highestClipMeta.height)}p)`
                      : '';
                  return (
                    <button
                      key={opt.id}
                      type="button"
                      disabled={processing}
                      onClick={() =>
                        setSession((prev) => ({
                          ...prev,
                          resolution: opt.id,
                          speedMode: opt.id !== 'original' && prev.speedMode === 'copy' ? 'fast' : prev.speedMode,
                        }))
                      }
                      className={`min-h-[42px] px-2 py-1.5 rounded border font-label text-label-sm transition-colors duration-100 ${
                        active
                          ? 'bg-light-secondary-container dark:bg-dark-secondary-container border-light-primary dark:border-dark-primary text-light-on-secondary-container dark:text-dark-on-secondary-container'
                          : 'bg-light-surface-container dark:bg-dark-surface-container border-light-outline-variant dark:border-dark-outline-variant text-light-on-surface-variant dark:text-dark-on-surface-variant hover:text-light-on-surface dark:hover:text-dark-on-surface'
                      }`}
                    >
                      {opt.label}
                      {extraLabel}
                    </button>
                  );
                })}
              </div>

              {resolution === 'original' && clips.length > 0 && highestClipMeta.mixed && (
                <p className="font-mono text-[11px] text-light-on-surface-variant dark:text-dark-on-surface-variant">
                  Original otomatis memakai resolusi tertinggi ({highestClipMeta.width}×{highestClipMeta.height}) agar klip HD tetap tajam.
                </p>
              )}

              {resolution === 'custom' && (
                <div className="flex flex-col gap-gutter-xs pt-1">
                  <div className="grid grid-cols-[1fr_auto_1fr] items-center gap-gutter-xs">
                    <label className="flex flex-col gap-1">
                      <span className="font-mono text-[11px] text-light-on-surface-variant dark:text-dark-on-surface-variant">
                        Lebar (px)
                      </span>
                      <input
                        type="number"
                        min={144}
                        max={3840}
                        step={2}
                        disabled={processing}
                        value={customWidth}
                        onChange={(e) =>
                          setSession((prev) => ({ ...prev, customWidth: e.target.value }))
                        }
                        className="w-full min-h-[42px] px-2.5 rounded bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant font-mono text-mono-sm text-light-on-surface dark:text-dark-on-surface"
                      />
                    </label>
                    <button
                      type="button"
                      disabled={processing}
                      aria-label="Swap width and height"
                      onClick={() =>
                        setSession((prev) => ({
                          ...prev,
                          customWidth: prev.customHeight,
                          customHeight: prev.customWidth,
                        }))
                      }
                      className="mt-4 min-w-[40px] min-h-[40px] rounded bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant text-light-primary dark:text-dark-primary flex items-center justify-center"
                    >
                      <span className="material-symbols-outlined text-[18px]">swap_horiz</span>
                    </button>
                    <label className="flex flex-col gap-1">
                      <span className="font-mono text-[11px] text-light-on-surface-variant dark:text-dark-on-surface-variant">
                        Tinggi (px)
                      </span>
                      <input
                        type="number"
                        min={144}
                        max={3840}
                        step={2}
                        disabled={processing}
                        value={customHeight}
                        onChange={(e) =>
                          setSession((prev) => ({ ...prev, customHeight: e.target.value }))
                        }
                        className="w-full min-h-[42px] px-2.5 rounded bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant font-mono text-mono-sm text-light-on-surface dark:text-dark-on-surface"
                      />
                    </label>
                  </div>

                  <div className="grid grid-cols-4 gap-1">
                    {CUSTOM_DIM_QUICK_PRESETS.map((p) => (
                      <button
                        key={p.label}
                        type="button"
                        disabled={processing}
                        onClick={() =>
                          setSession((prev) => ({
                            ...prev,
                            customWidth: String(p.w),
                            customHeight: String(p.h),
                          }))
                        }
                        className="min-h-[34px] px-1.5 rounded bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant font-mono text-[10px] text-light-on-surface-variant dark:text-dark-on-surface-variant hover:text-light-primary dark:hover:text-dark-primary"
                      >
                        {p.label}
                      </button>
                    ))}
                  </div>
                </div>
              )}
            </div>

            {/* Bitrate & Target File Size Mode */}
            <div className="flex flex-col gap-gutter-xs pt-2 border-t border-light-outline-variant/60 dark:border-dark-outline-variant/60">
              <span className="font-label text-label-sm text-light-on-surface dark:text-dark-on-surface">
                Bitrate &amp; Ukuran File Target
              </span>

              <div className="grid grid-cols-3 gap-gutter-xs">
                {BITRATE_MODES.map((m) => {
                  const active = bitrateMode === m.id;
                  return (
                    <button
                      key={m.id}
                      type="button"
                      disabled={processing}
                      onClick={() =>
                        setSession((prev) => ({
                          ...prev,
                          bitrateMode: m.id,
                          speedMode: m.id !== 'auto' && prev.speedMode === 'copy' ? 'fast' : prev.speedMode,
                        }))
                      }
                      className={`min-h-[42px] px-2 py-1.5 rounded border font-label text-label-sm transition-colors duration-100 ${
                        active
                          ? 'bg-light-secondary-container dark:bg-dark-secondary-container border-light-primary dark:border-dark-primary text-light-on-secondary-container dark:text-dark-on-secondary-container'
                          : 'bg-light-surface-container dark:bg-dark-surface-container border-light-outline-variant dark:border-dark-outline-variant text-light-on-surface-variant dark:text-dark-on-surface-variant hover:text-light-on-surface dark:hover:text-dark-on-surface'
                      }`}
                    >
                      {m.label}
                    </button>
                  );
                })}
              </div>

              {bitrateMode === 'target-size' && (
                <div className="flex flex-col gap-gutter-xs pt-1">
                  <div className="flex items-center gap-gutter-sm">
                    <label className="flex-1 flex items-center justify-between gap-2 px-3 min-h-[44px] rounded bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant">
                      <span className="font-mono text-mono-sm text-light-on-surface-variant dark:text-dark-on-surface-variant">
                        Target Size
                      </span>
                      <div className="flex items-center gap-1.5">
                        <input
                          type="number"
                          min={1}
                          step="1"
                          disabled={processing}
                          value={customTargetMb}
                          onChange={(e) =>
                            setSession((prev) => ({ ...prev, customTargetMb: e.target.value }))
                          }
                          className="w-20 text-right bg-transparent font-mono text-mono-md text-light-on-surface dark:text-dark-on-surface focus:outline-none"
                        />
                        <span className="font-mono text-mono-sm text-light-primary dark:text-dark-primary">
                          MB
                        </span>
                      </div>
                    </label>
                  </div>
                  <p className="font-mono text-[11px] text-light-on-surface-variant dark:text-dark-on-surface-variant tabular-nums">
                    Kalkulasi bitrate: {formatBitrate(exportPlan.videoBitrate)} video +{' '}
                    {Math.round(exportPlan.audioBitrate / 1000)} kbps audio
                  </p>
                </div>
              )}

              {bitrateMode === 'custom-bitrate' && (
                <div className="flex flex-col gap-gutter-xs pt-1" data-no-swipe-back="true">
                  <div className="flex items-center justify-between gap-2 px-3 min-h-[44px] rounded bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant">
                    <span className="font-mono text-mono-sm text-light-on-surface-variant dark:text-dark-on-surface-variant">
                      Video Bitrate
                    </span>
                    <div className="flex items-center gap-1.5">
                      <input
                        type="number"
                        min={120}
                        max={35000}
                        step={50}
                        disabled={processing}
                        value={customBitrateKbps}
                        onChange={(e) =>
                          setSession((prev) => ({ ...prev, customBitrateKbps: e.target.value }))
                        }
                        className="w-24 text-right bg-transparent font-mono text-mono-md text-light-on-surface dark:text-dark-on-surface focus:outline-none"
                      />
                      <span className="font-mono text-mono-sm text-light-primary dark:text-dark-primary">
                        kbps
                      </span>
                    </div>
                  </div>
                  <input
                    type="range"
                    min={200}
                    max={15000}
                    step={100}
                    disabled={processing}
                    value={Math.max(200, Math.min(15000, Number(customBitrateKbps) || 2500))}
                    onChange={(e) =>
                      setSession((prev) => ({ ...prev, customBitrateKbps: e.target.value }))
                    }
                    aria-label="Custom video bitrate slider"
                    className="w-full h-2 rounded-full appearance-none bg-light-surface-container-high dark:bg-dark-surface-container-high accent-light-primary dark:accent-dark-primary cursor-pointer"
                  />
                  <div className="flex justify-between font-mono text-[11px] text-light-on-surface-variant dark:text-dark-on-surface-variant tabular-nums">
                    <span>200 kbps</span>
                    <span>{formatBitrate(exportPlan.videoBitrate)}</span>
                    <span>15 Mbps</span>
                  </div>
                </div>
              )}

              {/* Encoding Speed & Video Codec on Android APK */}
              {nativeAvailable && (
                <>
                  <div className="flex flex-col gap-gutter-xs pt-2 border-t border-light-outline-variant/60 dark:border-dark-outline-variant/60">
                    <div className="flex items-center justify-between gap-2">
                      <span className="font-label text-label-sm text-light-on-surface dark:text-dark-on-surface">
                        Kecepatan Export
                      </span>
                      <span className="font-mono text-[10px] text-light-on-surface-variant dark:text-dark-on-surface-variant">
                        {speedMode === 'copy'
                          ? 'Lossless Tanpa Re-encode'
                          : speedMode === 'fast'
                            ? 'Hardware + Fast Fallback'
                            : speedMode === 'balanced'
                              ? 'FFmpeg CPU Cepat'
                              : 'Efisiensi Detail'}
                      </span>
                    </div>

                    <div
                      role="radiogroup"
                      aria-label="Kecepatan export video"
                      className="grid grid-cols-4 gap-1 p-1 rounded bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant"
                    >
                      {(
                        [
                          { id: 'fast', label: 'Auto HW', disabled: false },
                          { id: 'balanced', label: 'Fast CPU', disabled: false },
                          { id: 'quality', label: 'Quality', disabled: false },
                          {
                            id: 'copy',
                            label: 'Instant',
                            disabled: resolution !== 'original' || bitrateMode !== 'auto',
                          },
                        ] as Array<{ id: EditorSpeedOption; label: string; disabled: boolean }>
                      ).map((opt) => {
                        const active = speedMode === opt.id;
                        const isDisabled = processing || opt.disabled;
                        return (
                          <button
                            key={opt.id}
                            type="button"
                            role="radio"
                            aria-checked={active}
                            disabled={isDisabled}
                            onClick={() => setSession((prev) => ({ ...prev, speedMode: opt.id }))}
                            className={`min-h-[38px] px-1.5 py-1 rounded-sm font-label text-[11px] transition-colors duration-100 disabled:opacity-40 ${
                              active
                                ? 'bg-light-secondary-container dark:bg-dark-secondary-container border border-light-primary dark:border-dark-primary text-light-on-secondary-container dark:text-dark-on-secondary-container'
                                : 'text-light-on-surface-variant dark:text-dark-on-surface-variant hover:text-light-on-surface dark:hover:text-dark-on-surface'
                            }`}
                          >
                            {opt.label}
                          </button>
                        );
                      })}
                    </div>

                    <p className="font-mono text-[11px] text-light-on-surface-variant dark:text-dark-on-surface-variant">
                      {speedMode === 'copy'
                        ? 'Instant memotong/menggabungkan tanpa re-encode (hitungan detik). Jika resolusi atau codec antar klip berbeda, otomatis beralih ke Auto HW.'
                        : speedMode === 'fast'
                          ? 'Auto HW menguji encoder hardware (5×–10× lebih cepat) untuk trim & merge, lalu beralih ke FFmpeg cepat bila diperlukan.'
                          : speedMode === 'balanced'
                            ? 'Fast CPU menjalankan FFmpeg berkecepatan tinggi dengan kontrol ukuran & bitrate yang konsisten.'
                            : 'Quality mempertahankan detail gambar lebih baik di bitrate ketat (proses lebih lambat).'}
                    </p>
                  </div>

                  <div className="flex items-center justify-between gap-gutter-sm pt-1">
                    <span className="font-mono text-mono-sm text-light-on-surface-variant dark:text-dark-on-surface-variant">
                      Codec Encoder
                    </span>
                    <div className="flex items-center gap-1">
                      {(['h264', 'hevc'] as CompressorCodecOption[]).map((codec) => {
                        const active = videoCodec === codec;
                        const isCopy = speedMode === 'copy';
                        return (
                          <button
                            key={codec}
                            type="button"
                            disabled={processing || isCopy}
                            onClick={() => setSession((prev) => ({ ...prev, videoCodec: codec }))}
                            className={`min-h-[36px] px-3 rounded border font-mono text-[11px] uppercase transition-colors disabled:opacity-45 ${
                              active
                                ? 'bg-light-secondary-container dark:bg-dark-secondary-container border-light-primary dark:border-dark-primary text-light-on-secondary-container dark:text-dark-on-secondary-container'
                                : 'bg-light-surface-container dark:bg-dark-surface-container border-light-outline-variant dark:border-dark-outline-variant text-light-on-surface-variant dark:text-dark-on-surface-variant'
                            }`}
                          >
                            {codec === 'hevc' ? 'H.265 (HEVC)' : 'H.264'}
                          </button>
                        );
                      })}
                    </div>
                  </div>
                </>
              )}

              {/* Live Output Estimate */}
              <div className="rounded bg-light-surface-container dark:bg-dark-surface-container px-3 py-2 flex items-center justify-between gap-2 font-mono text-mono-sm tabular-nums">
                <span className="text-light-on-surface-variant dark:text-dark-on-surface-variant truncate">
                  {speedMode === 'copy'
                    ? `${targetDims.width}×${targetDims.height} • Lossless Copy`
                    : `${targetDims.width}×${targetDims.height} • ${formatBitrate(exportPlan.videoBitrate)}`}
                </span>
                <span className="text-light-primary dark:text-dark-primary shrink-0">
                  {speedMode === 'copy' && clips.length > 0
                    ? 'As Source'
                    : clips.length > 0
                      ? `Est. ${formatBytes(exportPlan.estimatedBytes)}`
                      : 'Est. --'}
                </span>
              </div>
            </div>
          </section>

          {/* Zone 4: Multi-Add & Export Actions */}
          <section className="flex flex-col gap-gutter-sm">
            <div className="hidden lg:grid grid-cols-2 gap-gutter-sm">
              <button
                type="button"
                disabled={processing}
                onClick={() => void handlePickFromGallery()}
                className="inline-flex items-center justify-center gap-gutter-xs min-h-[44px] px-gutter-sm py-gutter-sm rounded-md bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant dark:border-dark-outline-variant text-light-on-surface dark:text-dark-on-surface font-label text-label-lg hover:border-light-primary dark:hover:border-dark-primary disabled:opacity-40 transition-colors duration-100"
              >
                <span
                  className="material-symbols-outlined text-[18px] text-light-primary dark:text-dark-primary shrink-0"
                  aria-hidden="true"
                >
                  library_add
                </span>
                <span className="truncate">Add Clips</span>
              </button>

              <button
                type="button"
                disabled={processing}
                onClick={() => void handlePickFromFiles()}
                className="inline-flex items-center justify-center gap-gutter-xs min-h-[44px] px-gutter-sm py-gutter-sm rounded-md bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant dark:border-dark-outline-variant text-light-on-surface dark:text-dark-on-surface font-label text-label-lg hover:border-light-primary dark:hover:border-dark-primary disabled:opacity-40 transition-colors duration-100"
              >
                <span
                  className="material-symbols-outlined text-[18px] text-light-primary dark:text-dark-primary shrink-0"
                  aria-hidden="true"
                >
                  folder_open
                </span>
                <span className="truncate">From Files</span>
              </button>
            </div>

            {processing && (
              <div className="bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant dark:border-dark-outline-variant rounded-md p-gutter-md flex flex-col gap-gutter-sm">
                <div className="flex items-center justify-between gap-2 font-mono text-mono-sm">
                  <span className="text-light-on-surface dark:text-dark-on-surface">
                    {clips.length >= 2 ? 'Trimming & Merging MP4...' : 'Exporting MP4...'}
                  </span>
                  <div className="flex items-center gap-3">
                    <span className="text-light-primary dark:text-dark-primary tabular-nums">
                      {progress}%
                    </span>
                    <button
                      type="button"
                      onClick={onCancelExport}
                      className="font-label text-label-sm text-light-error dark:text-dark-error hover:underline"
                    >
                      Batalkan
                    </button>
                  </div>
                </div>
                <div className="w-full h-2.5 rounded-full bg-light-surface-container-high dark:bg-dark-surface-container-high overflow-hidden">
                  <div
                    className="h-full bg-light-primary dark:bg-dark-primary rounded-full transition-all duration-150"
                    style={{ width: `${progress}%` }}
                  />
                </div>
              </div>
            )}

            {errorMsg && (
              <p className="rounded-md bg-light-error-container dark:bg-dark-error-container px-gutter-md py-gutter-sm font-mono text-mono-sm text-light-on-error-container dark:text-dark-on-error-container">
                {errorMsg}
              </p>
            )}

            {savedPublicPath ? (
              <div className="w-full flex flex-col gap-1 px-gutter-md py-gutter-sm rounded-md bg-light-success-container dark:bg-dark-success-container text-light-on-success-container dark:text-dark-on-success-container font-mono text-mono-sm">
                <div className="flex items-center gap-gutter-xs">
                  <span className="material-symbols-outlined text-[18px] shrink-0">check_circle</span>
                  <span className="break-all">
                    Saved{outputSizeBytes ? ` (${formatBytes(outputSizeBytes)})` : ''}: {savedPublicPath}
                  </span>
                </div>
                {encoderInfo && <span className="text-[11px] opacity-85">Encoder: {encoderInfo}</span>}
              </div>
            ) : (
              outputUrl && (
                <a
                  href={outputUrl}
                  download={outputFilename}
                  className="w-full inline-flex items-center justify-center gap-gutter-sm min-h-[44px] px-gutter-lg py-gutter-sm rounded-md bg-light-success-container dark:bg-dark-success-container text-light-on-success-container dark:text-dark-on-success-container font-label text-label-lg"
                >
                  <span className="material-symbols-outlined text-[18px]">download</span>
                  <span>
                    Save {outputFilename}
                    {outputSizeBytes ? ` (${formatBytes(outputSizeBytes)})` : ''}
                  </span>
                </a>
              )
            )}

            <button
              type="button"
              disabled={processing || clips.length === 0}
              onClick={() =>
                void onStartExport({
                  targetWidth: targetDims.width,
                  targetHeight: targetDims.height,
                  videoBitrate: exportPlan.videoBitrate,
                  audioBitrate: exportPlan.audioBitrate,
                  estimatedBytes: exportPlan.estimatedBytes,
                })
              }
              className="hidden lg:inline-flex w-full items-center justify-center gap-gutter-sm min-h-[48px] px-gutter-lg py-gutter-md rounded-md bg-light-primary dark:bg-dark-primary text-light-on-primary dark:text-dark-on-primary font-label text-label-lg hover:opacity-90 active:opacity-80 disabled:opacity-40 focus-visible:outline focus-visible:outline-2 focus-visible:outline-light-primary dark:focus-visible:outline-dark-primary transition-colors duration-100"
            >
              <span className="material-symbols-outlined text-[20px]" aria-hidden="true">
                movie
              </span>
              <span>
                {processing
                  ? `Exporting (${progress}%)`
                  : clips.length >= 2
                    ? `Export Video (${clips.length} Clips)`
                    : 'Export Video'}
              </span>
            </button>
          </section>
        </div>
      </main>

      {/* Mobile Thumb-Friendly Sticky Bottom Action Bar */}
      <div className="lg:hidden sticky bottom-0 z-20 px-4 sm:px-5 pt-3 pb-[max(0.75rem,env(safe-area-inset-bottom))] bg-light-surface-container-low/95 dark:bg-dark-surface-container-low/95 backdrop-blur-md border-t border-light-outline-variant dark:border-dark-outline-variant flex items-center gap-2">
        <button
          type="button"
          disabled={processing}
          onClick={() => void handlePickFromGallery()}
          className="inline-flex items-center justify-center gap-1.5 min-h-[48px] px-gutter-md rounded-md bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant dark:border-dark-outline-variant text-light-on-surface dark:text-dark-on-surface font-label text-label-lg hover:border-light-primary dark:hover:border-dark-primary disabled:opacity-40 transition-colors duration-100 shrink-0"
        >
          <span
            className="material-symbols-outlined text-[20px] text-light-primary dark:text-dark-primary"
            aria-hidden="true"
          >
            library_add
          </span>
          <span className="whitespace-nowrap">Add Clips</span>
        </button>

        <button
          type="button"
          disabled={processing}
          onClick={() => void handlePickFromFiles()}
          aria-label="From Files"
          title="From Files"
          className="inline-flex items-center justify-center w-12 h-12 rounded-md bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant dark:border-dark-outline-variant text-light-primary dark:text-dark-primary hover:border-light-primary dark:hover:border-dark-primary disabled:opacity-40 transition-colors duration-100 shrink-0"
        >
          <span className="material-symbols-outlined text-[20px]" aria-hidden="true">
            folder_open
          </span>
        </button>

        <button
          type="button"
          disabled={processing || clips.length === 0}
          onClick={() =>
            void onStartExport({
              targetWidth: targetDims.width,
              targetHeight: targetDims.height,
              videoBitrate: exportPlan.videoBitrate,
              audioBitrate: exportPlan.audioBitrate,
              estimatedBytes: exportPlan.estimatedBytes,
            })
          }
          className="flex-1 min-w-0 inline-flex items-center justify-center gap-gutter-xs min-h-[48px] px-gutter-md rounded-md bg-light-primary dark:bg-dark-primary text-light-on-primary dark:text-dark-on-primary font-label text-label-lg hover:opacity-90 active:scale-[0.99] disabled:opacity-40 focus-visible:outline focus-visible:outline-2 focus-visible:outline-light-primary dark:focus-visible:outline-dark-primary transition-all duration-100"
        >
          <span className="material-symbols-outlined text-[20px] shrink-0" aria-hidden="true">
            movie
          </span>
          <span className="truncate">
            {processing
              ? `Exporting (${progress}%)`
              : clips.length >= 2
                ? `Export (${clips.length})`
                : 'Export Video'}
          </span>
        </button>
      </div>
    </div>
  );
};
