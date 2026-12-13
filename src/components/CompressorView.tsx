import React, { useEffect, useMemo, useRef, useState } from 'react';
import { App as CapacitorApp } from '@capacitor/app';
import { TopBar } from './TopBar';
import { AppLogEntry, RecentTaskSummary, VideoMetadata, WorkKitSettings } from '../types';
import {
  formatBytes,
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

interface CompressorViewProps {
  onBack: () => void;
  settings: WorkKitSettings;
  onTaskStateChange: (running: boolean) => void;
  onAddLog: (module: AppLogEntry['module'], message: string, level?: AppLogEntry['level']) => void;
  onUpdateRecentTask: (summary: RecentTaskSummary) => void;
}

type ResolutionOption = 'original' | '720' | '480' | '360';
type CompressionPreset = 'balanced' | 'compact' | 'ultra' | 'custom';
type VideoCodecOption = 'hevc' | 'h264';

const RESOLUTION_OPTIONS: Array<{ id: ResolutionOption; label: string }> = [
  { id: 'original', label: 'Original' },
  { id: '720', label: '720p' },
  { id: '480', label: '480p' },
  { id: '360', label: '360p' },
];

const COMPRESSION_PRESETS: Array<{
  id: CompressionPreset;
  label: string;
  sublabel: string;
  ratio: number;
}> = [
  { id: 'balanced', label: 'Balanced', sublabel: '~50%', ratio: 0.5 },
  { id: 'compact', label: 'Small', sublabel: '~33%', ratio: 0.33 },
  { id: 'ultra', label: 'Max', sublabel: '~20%', ratio: 0.2 },
  { id: 'custom', label: 'Custom', sublabel: 'MB', ratio: 0.33 },
];

function toEvenDim(value: number): number {
  return Math.max(144, Math.round(value / 2) * 2);
}

function formatDurationShort(seconds: number): string {
  if (!Number.isFinite(seconds) || seconds <= 0) return '0:00';
  const total = Math.round(seconds);
  const mins = Math.floor(total / 60);
  const secs = total % 60;
  return `${mins}:${String(secs).padStart(2, '0')}`;
}

function formatBitrateMbps(bps: number): string {
  if (bps >= 1_000_000) {
    return `${(bps / 1_000_000).toFixed(1)} Mbps`;
  }
  return `${Math.round(bps / 1000)} kbps`;
}

export const CompressorView: React.FC<CompressorViewProps> = ({
  onBack,
  settings,
  onTaskStateChange,
  onAddLog,
  onUpdateRecentTask,
}) => {
  const nativeAvailable = isNativeBridgeAvailable();
  const galleryInputRef = useRef<HTMLInputElement | null>(null);
  const filesInputRef = useRef<HTMLInputElement | null>(null);

  const [video, setVideo] = useState<VideoMetadata | null>(null);
  const [resolution, setResolution] = useState<ResolutionOption>('original');
  const [preset, setPreset] = useState<CompressionPreset>('compact');
  const [customTargetMb, setCustomTargetMb] = useState<string>('100');
  const [videoCodec, setVideoCodec] = useState<VideoCodecOption>(() =>
    nativeAvailable ? 'hevc' : 'h264'
  );

  const [processing, setProcessing] = useState(false);
  const [progress, setProgress] = useState(0);
  const [outputUrl, setOutputUrl] = useState<string | null>(null);
  const [outputFilename, setOutputFilename] = useState('compressed.mp4');
  const [outputSizeBytes, setOutputSizeBytes] = useState<number | null>(null);
  const [savedPublicPath, setSavedPublicPath] = useState<string | null>(null);
  const [errorMsg, setErrorMsg] = useState<string | null>(null);
  const activeTaskIdRef = useRef<string | null>(null);

  useEffect(() => {
    if (!nativeAvailable) return;
    const handlePromise = CapacitorApp.addListener('appStateChange', ({ isActive }) => {
      if (!isActive || !activeTaskIdRef.current) return;
      const tid = activeTaskIdRef.current;
      void WorkKitNative.getDownloadTaskState({ taskId: tid })
        .then((snap) => {
          if (!snap.found) return;
          if (snap.status === 'downloading') {
            if (typeof snap.progress === 'number') setProgress(snap.progress);
          } else if (snap.status === 'success') {
            activeTaskIdRef.current = null;
            setProgress(100);
            if (snap.publicPath) setSavedPublicPath(snap.publicPath);
            if (snap.filename) setOutputFilename(snap.filename);
            if (typeof snap.totalBytes === 'number' && snap.totalBytes > 0) {
              setOutputSizeBytes(snap.totalBytes);
            }
            if (snap.encoderInfo) {
              onAddLog('Compressor', `Encoder used: ${snap.encoderInfo}`, 'info');
            }
            setProcessing(false);
            onTaskStateChange(false);
          } else if (snap.status === 'failed') {
            activeTaskIdRef.current = null;
            setErrorMsg(snap.error || 'Compression failed');
            setProcessing(false);
            onTaskStateChange(false);
          }
        })
        .catch(() => {});
    });
    return () => {
      void handlePromise.then((h) => h.remove());
    };
  }, [nativeAvailable, onTaskStateChange]);

  const applySelectedMetadata = (meta: VideoMetadata) => {
    setVideo(meta);
    const defaultCustomMb = Math.max(1, Math.round((meta.sizeBytes / (1024 * 1024)) * 0.33));
    setCustomTargetMb(String(defaultCustomMb));

    const shortSide = Math.min(meta.width, meta.height);
    if (resolution !== 'original' && shortSide <= Number(resolution)) {
      setResolution('original');
    }

    onAddLog(
      'Compressor',
      `Loaded ${meta.name} (${meta.width}x${meta.height}, ${formatBytes(meta.sizeBytes)})`,
      'info'
    );
  };

  const handleFileSelected = async (file: File) => {
    setErrorMsg(null);
    setOutputUrl(null);
    setOutputSizeBytes(null);
    setSavedPublicPath(null);
    setProgress(0);
    try {
      const meta = await readVideoMetadata(file);
      applySelectedMetadata(meta);
    } catch (err) {
      const msg = err instanceof Error ? err.message : 'Unable to read video file';
      setErrorMsg(msg);
      onAddLog('Compressor', msg, 'error');
    }
  };

  const handlePickFromFiles = async () => {
    setErrorMsg(null);
    try {
      const picked = await pickNativeFilesMetadata(false);
      if (picked !== null) {
        const first = picked[0];
        if (first) {
          setOutputUrl(null);
          setOutputSizeBytes(null);
          setSavedPublicPath(null);
          setProgress(0);
          const meta = await readVideoMetadataFromSource({
            objectUrl: first.objectUrl,
            name: first.name,
            sizeBytes: first.size,
            mimeType: first.mimeType,
            nativePath: first.path,
          });
          applySelectedMetadata(meta);
        }
        return;
      }
    } catch (err) {
      const msg = err instanceof Error ? err.message : 'Failed to open file manager';
      setErrorMsg(msg);
      onAddLog('Compressor', msg, 'error');
      return;
    }
    filesInputRef.current?.click();
  };

  const sourceShortSide = video ? Math.min(video.width, video.height) : 1080;
  const sourceTotalBps = video
    ? Math.round((video.sizeBytes * 8) / Math.max(1, video.durationSec))
    : 0;

  const targetDims = useMemo(() => {
    if (!video) {
      return { width: 1920, height: 1080 };
    }
    const shortSide = Math.min(video.width, video.height);
    if (resolution === 'original' || shortSide <= Number(resolution)) {
      return {
        width: toEvenDim(video.width),
        height: toEvenDim(video.height),
      };
    }
    const scale = Number(resolution) / shortSide;
    return {
      width: toEvenDim(video.width * scale),
      height: toEvenDim(video.height * scale),
    };
  }, [video, resolution]);

  const compressionPlan = useMemo(() => {
    const presetMeta = COMPRESSION_PRESETS.find((p) => p.id === preset) ?? COMPRESSION_PRESETS[1];
    if (!video) {
      const pct = Math.round((1 - presetMeta.ratio) * 100);
      return {
        videoBitrate: preset === 'balanced' ? 1_600_000 : preset === 'ultra' ? 550_000 : 900_000,
        audioBitrate: preset === 'balanced' ? 128_000 : preset === 'ultra' ? 64_000 : 96_000,
        estimatedBytes: null as number | null,
        savedPct: pct,
      };
    }

    const duration = Math.max(1, video.durationSec);
    const parsedMb = Math.max(0.5, Number(customTargetMb) || 1);
    const desiredTotalBytes =
      preset === 'custom'
        ? Math.min(video.sizeBytes * 0.95, parsedMb * 1024 * 1024 * 0.96)
        : video.sizeBytes * presetMeta.ratio * 0.97;

    const desiredTotalBps = Math.max(200_000, Math.round((desiredTotalBytes * 8) / duration));
    const ratioVsSource = desiredTotalBytes / Math.max(1, video.sizeBytes);

    let audioBitrate = 96_000;
    if (preset === 'balanced' || (preset === 'custom' && ratioVsSource >= 0.45)) {
      audioBitrate = 128_000;
    } else if (preset === 'ultra' || (preset === 'custom' && ratioVsSource <= 0.25)) {
      audioBitrate = 64_000;
    }
    audioBitrate = Math.min(audioBitrate, Math.max(32_000, Math.round(desiredTotalBps * 0.25)));

    const videoBitrate = Math.max(140_000, Math.min(10_000_000, desiredTotalBps - audioBitrate));
    const estimatedBytes = Math.round(((videoBitrate + audioBitrate) / 8) * duration);
    const savedPct = Math.max(0, Math.min(95, Math.round((1 - estimatedBytes / video.sizeBytes) * 100)));

    return {
      videoBitrate,
      audioBitrate,
      estimatedBytes,
      savedPct,
    };
  }, [video, preset, customTargetMb]);

  const showResolutionTip =
    Boolean(video) &&
    resolution === 'original' &&
    sourceShortSide >= 1080 &&
    compressionPlan.videoBitrate < 900_000;

  const actualSavedPct =
    outputSizeBytes !== null && video && video.sizeBytes > 0
      ? Math.max(0, Math.round((1 - outputSizeBytes / video.sizeBytes) * 100))
      : null;

  const handleStartCompression = async () => {
    if (!video || processing) return;
    setProcessing(true);
    setProgress(0);
    setOutputUrl(null);
    setOutputSizeBytes(null);
    setSavedPublicPath(null);
    setErrorMsg(null);
    onTaskStateChange(true);
    onUpdateRecentTask({ label: `Compressing ${video.name}`, status: 'running' });

    const baseName = video.name.replace(/\.[^.]+$/, '');
    const resTag = resolution === 'original' ? 'orig' : `${resolution}p`;

    try {
      if (nativeAvailable) {
        const outName = `${baseName}_${resTag}_${videoCodec}.mp4`;
        const res = await runNativeVideoTransform({
          clips: [
            {
              name: video.name,
              file: video.file,
              nativePath: video.nativePath,
            },
          ],
          targetWidth: targetDims.width,
          targetHeight: targetDims.height,
          bitrate: compressionPlan.videoBitrate,
          audioBitrate: compressionPlan.audioBitrate,
          videoCodec,
          forceTranscode: true,
          filename: outName,
          targetDir: settings.videoOutputDir,
          title: `Mengompres ${video.name}`,
          onProgress: (pct) => setProgress(pct),
          onTaskId: (tid) => {
            activeTaskIdRef.current = tid;
          },
          onClipStaged: (_idx, nativePath) => {
            setVideo((prev) => (prev ? { ...prev, nativePath } : prev));
          },
        });

        activeTaskIdRef.current = null;
        setProgress(100);
        setOutputFilename(res.filename);
        setOutputSizeBytes(res.sizeBytes);
        setSavedPublicPath(res.publicPath);
        const sizeStr = formatBytes(res.sizeBytes);

        onAddLog(
          'Compressor',
          `Compressed ${video.name} (${targetDims.width}x${targetDims.height}, ${videoCodec.toUpperCase()}${res.encoderInfo ? `, ${res.encoderInfo}` : ''}) -> ${sizeStr} (${res.publicPath})`,
          'success'
        );
        onUpdateRecentTask({
          label: 'Video compressed (MP4)',
          sizeLabel: sizeStr,
          status: 'success',
        });
      } else {
        const { blob, mimeType } = await transcodeVideoInBrowser({
          sourceUrl: video.objectUrl,
          targetWidth: targetDims.width,
          targetHeight: targetDims.height,
          videoBitsPerSecond: compressionPlan.videoBitrate,
          onProgress: (pct) => setProgress(pct),
        });

        const ext = mimeType.includes('mp4') ? 'mp4' : 'webm';
        const outName = `${baseName}_${resTag}_compressed.${ext}`;
        setOutputUrl(URL.createObjectURL(blob));
        setOutputFilename(outName);
        setOutputSizeBytes(blob.size);
        const sizeStr = formatBytes(blob.size);

        onAddLog(
          'Compressor',
          `Compressed ${video.name} (${targetDims.width}x${targetDims.height}) -> ${sizeStr}`,
          'success'
        );
        onUpdateRecentTask({
          label: 'Video compressed',
          sizeLabel: sizeStr,
          status: 'success',
        });
      }
    } catch (err) {
      activeTaskIdRef.current = null;
      const msg = err instanceof Error ? err.message : 'Compression failed';
      setErrorMsg(msg);
      onAddLog('Compressor', msg, 'error');
      onUpdateRecentTask({ label: 'Compression failed', status: 'error' });
    } finally {
      activeTaskIdRef.current = null;
      setProcessing(false);
      onTaskStateChange(false);
    }
  };

  return (
    <div className="min-h-screen max-w-[420px] mx-auto flex flex-col bg-light-surface dark:bg-dark-surface sm:border-x sm:border-light-outline-variant/60 dark:sm:border-dark-outline-variant/60 transition-colors duration-200">
      <TopBar
        title="Video Compressor"
        onBack={onBack}
        rightSlot={
          <span className="font-mono text-mono-sm text-light-on-surface-variant dark:text-dark-on-surface-variant">
            {nativeAvailable ? videoCodec.toUpperCase() : 'MP4'}
          </span>
        }
      />

      <input
        ref={galleryInputRef}
        type="file"
        accept="video/*"
        className="hidden"
        onChange={(e) => {
          const f = e.target.files?.[0];
          if (f) void handleFileSelected(f);
          e.target.value = '';
        }}
      />

      <input
        ref={filesInputRef}
        type="file"
        accept=".mp4,.mkv,.webm,.mov,.avi,.m4v,.3gp,application/octet-stream"
        className="hidden"
        onChange={(e) => {
          const f = e.target.files?.[0];
          if (f) void handleFileSelected(f);
          e.target.value = '';
        }}
      />

      <main className="flex-1 px-page-margin py-gutter-lg flex flex-col gap-gutter-lg">
        {/* Zone 1: Source Picker Buttons */}
        <section aria-label="Source selection" className="flex flex-col gap-gutter-sm">
          <span className="font-label text-label-sm uppercase text-light-on-surface-variant dark:text-dark-on-surface-variant">
            Source Video
          </span>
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
              <span className="truncate">Pick from Gallery</span>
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
              <span className="truncate">Pick from Files</span>
            </button>
          </div>
        </section>

        {/* Selected File Card */}
        <section aria-label="Selected file">
          <article className="bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant dark:border-dark-outline-variant rounded-md p-gutter-md flex items-center gap-gutter-md">
            {video?.thumbnailUrl ? (
              <img
                src={video.thumbnailUrl}
                alt={`Thumbnail preview of ${video.name}`}
                className="w-24 h-16 object-cover rounded border border-light-outline-variant dark:border-dark-outline-variant shrink-0"
              />
            ) : (
              <div className="w-24 h-16 rounded border border-light-outline-variant dark:border-dark-outline-variant bg-light-surface-container dark:bg-dark-surface-container flex items-center justify-center text-light-on-surface-variant dark:text-dark-on-surface-variant shrink-0">
                <span className="material-symbols-outlined text-[24px]">videocam</span>
              </div>
            )}

            <div className="flex flex-col gap-gutter-xs min-w-0">
              <h2 className="font-mono text-mono-md text-light-on-surface dark:text-dark-on-surface truncate">
                {video ? video.name : 'No video selected'}
              </h2>
              <div className="flex flex-wrap items-center gap-x-gutter-sm gap-y-0.5">
                <span className="font-mono text-mono-sm text-light-on-surface-variant dark:text-dark-on-surface-variant tabular-nums">
                  {video ? formatBytes(video.sizeBytes) : '0 MB'}
                </span>
                <span className="text-light-outline-variant dark:text-dark-outline-variant" aria-hidden="true">
                  •
                </span>
                <span className="font-mono text-mono-sm text-light-primary dark:text-dark-primary tabular-nums">
                  {video ? `${video.width}×${video.height}` : 'Select clip'}
                </span>
                {video && (
                  <>
                    <span className="text-light-outline-variant dark:text-dark-outline-variant" aria-hidden="true">
                      •
                    </span>
                    <span className="font-mono text-mono-sm text-light-on-surface-variant dark:text-dark-on-surface-variant tabular-nums">
                      {formatDurationShort(video.durationSec)} · {formatBitrateMbps(sourceTotalBps)}
                    </span>
                  </>
                )}
              </div>
            </div>
          </article>
        </section>

        {/* Zone 2: Resolution & Compression Options */}
        <section aria-label="Compression options" className="flex flex-col gap-gutter-md">
          {/* Output Resolution Selector */}
          <article className="bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant dark:border-dark-outline-variant rounded-md p-gutter-md flex flex-col gap-gutter-sm">
            <div className="flex items-center justify-between gap-2">
              <span className="font-title text-title-md text-light-on-surface dark:text-dark-on-surface">
                Output Resolution
              </span>
              <span className="font-mono text-mono-sm text-light-primary dark:text-dark-primary tabular-nums">
                {video ? `${targetDims.width}×${targetDims.height}` : 'Original'}
              </span>
            </div>

            <div
              role="radiogroup"
              aria-label="Output resolution"
              className="grid grid-cols-4 gap-gutter-xs p-gutter-xs rounded bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant"
            >
              {RESOLUTION_OPTIONS.map((opt) => {
                const isOriginal = opt.id === 'original';
                const disabled = !isOriginal && Boolean(video) && sourceShortSide <= Number(opt.id);
                const selected = resolution === opt.id;
                return (
                  <button
                    key={opt.id}
                    type="button"
                    role="radio"
                    aria-checked={selected}
                    disabled={disabled}
                    onClick={() => setResolution(opt.id)}
                    className={`min-h-[36px] px-1.5 py-1 rounded-sm font-label text-label-sm transition-colors duration-100 disabled:opacity-35 disabled:cursor-not-allowed ${
                      selected
                        ? 'bg-light-primary-container dark:bg-dark-primary-container text-light-on-primary-container dark:text-dark-on-primary-container'
                        : 'text-light-on-surface-variant dark:text-dark-on-surface-variant hover:text-light-on-surface dark:hover:text-dark-on-surface'
                    }`}
                  >
                    {opt.label}
                  </button>
                );
              })}
            </div>

            <p className="font-body text-body-sm text-light-on-surface-variant dark:text-dark-on-surface-variant">
              {resolution === 'original'
                ? 'Menjaga resolusi asli video sambil menekan bitrate untuk mengecilkan ukuran file.'
                : `Menurunkan resolusi ke ${resolution}p (rasio aspek tetap terjaga) agar hasil tetap tajam di bitrate rendah.`}
            </p>
          </article>

          {/* Compression Level & Codec */}
          <article className="bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant dark:border-dark-outline-variant rounded-md p-gutter-md flex flex-col gap-gutter-sm">
            <div className="flex items-center justify-between gap-2">
              <span className="font-title text-title-md text-light-on-surface dark:text-dark-on-surface">
                Compression Target
              </span>
              {nativeAvailable && (
                <div
                  role="group"
                  aria-label="Video codec"
                  className="inline-flex items-center p-0.5 rounded bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant"
                >
                  {(['hevc', 'h264'] as const).map((codec) => {
                    const active = videoCodec === codec;
                    return (
                      <button
                        key={codec}
                        type="button"
                        aria-pressed={active}
                        onClick={() => setVideoCodec(codec)}
                        className={`px-2 py-0.5 rounded-sm font-mono text-[11px] transition-colors ${
                          active
                            ? 'bg-light-primary-container dark:bg-dark-primary-container text-light-on-primary-container dark:text-dark-on-primary-container'
                            : 'text-light-on-surface-variant dark:text-dark-on-surface-variant'
                        }`}
                      >
                        {codec === 'hevc' ? 'H.265' : 'H.264'}
                      </button>
                    );
                  })}
                </div>
              )}
            </div>

            <div
              role="radiogroup"
              aria-label="Compression level"
              className="grid grid-cols-4 gap-gutter-xs"
            >
              {COMPRESSION_PRESETS.map((p) => {
                const selected = preset === p.id;
                return (
                  <button
                    key={p.id}
                    type="button"
                    role="radio"
                    aria-checked={selected}
                    onClick={() => setPreset(p.id)}
                    className={`min-h-[48px] px-1.5 py-1.5 rounded border flex flex-col items-center justify-center transition-colors duration-100 ${
                      selected
                        ? 'bg-light-primary-container dark:bg-dark-primary-container border-light-primary dark:border-dark-primary text-light-on-primary-container dark:text-dark-on-primary-container'
                        : 'bg-light-surface-container dark:bg-dark-surface-container border-light-outline-variant dark:border-dark-outline-variant text-light-on-surface-variant dark:text-dark-on-surface-variant hover:text-light-on-surface dark:hover:text-dark-on-surface'
                    }`}
                  >
                    <span className="font-label text-[12px] leading-tight">{p.label}</span>
                    <span className="font-mono text-[11px] opacity-80 tabular-nums">{p.sublabel}</span>
                  </button>
                );
              })}
            </div>

            {preset === 'custom' && (
              <label className="flex items-center justify-between gap-gutter-sm pt-1">
                <span className="font-body text-body-sm text-light-on-surface-variant dark:text-dark-on-surface-variant">
                  Target Ukuran (MB)
                </span>
                <input
                  type="number"
                  min={1}
                  step={1}
                  inputMode="numeric"
                  value={customTargetMb}
                  onChange={(e) => setCustomTargetMb(e.target.value)}
                  className="w-28 min-h-[36px] px-gutter-sm rounded bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant font-mono text-mono-sm text-right text-light-on-surface dark:text-dark-on-surface tabular-nums focus:border-light-primary dark:focus:border-dark-primary focus:outline-none"
                />
              </label>
            )}

            <p className="font-body text-body-sm text-light-on-surface-variant dark:text-dark-on-surface-variant text-pretty">
              {videoCodec === 'hevc' && nativeAvailable
                ? 'H.265 (HEVC) menghasilkan ukuran ~35–45% lebih hemat daripada H.264 dengan ketajaman lebih baik (otomatis beralih ke H.264 bila perangkat tidak mendukung).'
                : 'Menggunakan encoder H.264 + AAC dengan bitrate target dinamis sesuai durasi video agar ukuran file turun drastis.'}
            </p>

            {showResolutionTip && (
              <p className="rounded bg-light-warning-container/60 dark:bg-dark-warning-container/30 px-gutter-sm py-1.5 font-body text-[12px] text-light-on-warning-container dark:text-dark-warning">
                Bitrate target cukup ketat untuk resolusi {sourceShortSide}p. Bila encoder hardware HP mengabaikan bitrate rendah, sistem otomatis beralih ke encoder software presisi (lebih lama). Turunkan ke 720p atau 480p untuk hasil cepat &amp; lebih tajam.
              </p>
            )}
          </article>

          {/* Estimated Output Card */}
          <article className="bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant dark:border-dark-outline-variant rounded-md p-gutter-md flex items-center justify-between gap-gutter-sm">
            <div className="flex flex-col gap-gutter-xs min-w-0">
              <span className="font-label text-label-sm uppercase text-light-on-surface-variant dark:text-dark-on-surface-variant">
                Estimated Output
              </span>
              <span className="font-mono text-mono-md text-light-primary dark:text-dark-primary tabular-nums truncate">
                {outputSizeBytes !== null && video
                  ? `Done: ${formatBytes(outputSizeBytes)}${actualSavedPct !== null ? ` (-${actualSavedPct}%)` : ''}`
                  : compressionPlan.estimatedBytes !== null
                    ? `Est. ~${formatBytes(compressionPlan.estimatedBytes)} • Save ~${compressionPlan.savedPct}%`
                    : `Save ~${compressionPlan.savedPct}% as MP4`}
              </span>
            </div>
            <span
              role="status"
              className="inline-flex items-center px-gutter-sm py-0.5 rounded-full bg-light-secondary-container dark:bg-dark-secondary-container text-light-on-secondary-container dark:text-dark-on-secondary-container font-mono text-[11px] tabular-nums shrink-0"
            >
              {formatBitrateMbps(compressionPlan.videoBitrate)}
            </span>
          </article>

          {processing && (
            <div className="bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant dark:border-dark-outline-variant rounded-md p-gutter-md flex flex-col gap-gutter-sm">
              <div className="flex justify-between font-mono text-mono-sm">
                <span className="text-light-on-surface dark:text-dark-on-surface">Encoding...</span>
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

        {/* Zone 3: Primary Action */}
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
            disabled={!video || processing}
            onClick={handleStartCompression}
            className="w-full inline-flex items-center justify-center gap-gutter-sm min-h-[48px] px-gutter-lg py-gutter-md rounded bg-light-primary dark:bg-dark-primary text-light-on-primary dark:text-dark-on-primary font-label text-label-lg hover:opacity-90 active:opacity-80 disabled:opacity-40 focus-visible:outline focus-visible:outline-2 focus-visible:outline-light-primary dark:focus-visible:outline-dark-primary transition-colors duration-100"
          >
            <span className="material-symbols-outlined text-[20px]" aria-hidden="true">
              compress
            </span>
            <span>{processing ? `Compressing (${progress}%)` : 'Start Compression'}</span>
          </button>
        </section>
      </main>
    </div>
  );
};
