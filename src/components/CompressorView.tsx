import React, { useMemo, useRef } from 'react';
import { TopBar } from './TopBar';
import {
  AppLogEntry,
  CompressorCodecOption,
  CompressorPresetOption,
  CompressorResolutionOption,
  CompressorSessionState,
  CompressorSpeedOption,
  VideoMetadata,
  WorkKitSettings,
} from '../types';
import {
  formatBytes,
  readVideoMetadata,
} from '../utils/media';
import {
  isNativeBridgeAvailable,
  pickNativeFilesMetadata,
  pickNativeGalleryMetadata,
  resolveNativePickedVideoMetadata,
} from '../utils/nativeBridge';

interface CompressorViewProps {
  onBack: () => void;
  isDark?: boolean;
  onToggleTheme?: () => void;
  settings: WorkKitSettings;
  session: CompressorSessionState;
  setSession: React.Dispatch<React.SetStateAction<CompressorSessionState>>;
  onStartCompression: (params: {
    targetWidth: number;
    targetHeight: number;
    videoBitrate: number;
    audioBitrate: number;
    estimatedBytes: number | null;
  }) => void | Promise<void>;
  onAddLog: (module: AppLogEntry['module'], message: string, level?: AppLogEntry['level']) => void;
}

const RESOLUTION_OPTIONS: Array<{ id: CompressorResolutionOption; label: string }> = [
  { id: 'original', label: 'Original' },
  { id: '720', label: '720p' },
  { id: '480', label: '480p' },
  { id: '360', label: '360p' },
];

const COMPRESSION_PRESETS: Array<{
  id: CompressorPresetOption;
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
  isDark,
  onToggleTheme,
  session,
  setSession,
  onStartCompression,
  onAddLog,
}) => {
  const nativeAvailable = isNativeBridgeAvailable();
  const galleryInputRef = useRef<HTMLInputElement | null>(null);
  const filesInputRef = useRef<HTMLInputElement | null>(null);

  const {
    video,
    resolution,
    preset,
    customTargetMb,
    videoCodec,
    speedMode,
    processing,
    progress,
    outputUrl,
    outputFilename,
    outputSizeBytes,
    savedPublicPath,
    errorMsg,
  } = session;

  const setResolution = (next: CompressorResolutionOption) =>
    setSession((prev) => ({ ...prev, resolution: next }));
  const setPreset = (next: CompressorPresetOption) =>
    setSession((prev) => ({ ...prev, preset: next }));
  const setCustomTargetMb = (next: string) =>
    setSession((prev) => ({ ...prev, customTargetMb: next }));
  const setVideoCodec = (next: CompressorCodecOption) =>
    setSession((prev) => ({ ...prev, videoCodec: next }));
  const setSpeedMode = (next: CompressorSpeedOption) =>
    setSession((prev) => ({ ...prev, speedMode: next }));

  const applySelectedMetadata = (meta: VideoMetadata) => {
    const defaultCustomMb = Math.max(1, Math.round((meta.sizeBytes / (1024 * 1024)) * 0.33));
    const shortSide = Math.min(meta.width, meta.height);
    setSession((prev) => ({
      ...prev,
      video: meta,
      customTargetMb: String(defaultCustomMb),
      resolution: prev.resolution !== 'original' && shortSide <= Number(prev.resolution) ? 'original' : prev.resolution,
      outputUrl: null,
      outputSizeBytes: null,
      savedPublicPath: null,
      encoderInfo: null,
      errorMsg: null,
      progress: 0,
    }));

    onAddLog(
      'Compressor',
      `Loaded ${meta.name} (${meta.width}x${meta.height}, ${formatBytes(meta.sizeBytes)})`,
      'info'
    );
  };

  const handleFileSelected = async (file: File) => {
    setSession((prev) => ({
      ...prev,
      errorMsg: null,
      outputUrl: null,
      outputSizeBytes: null,
      savedPublicPath: null,
      progress: 0,
    }));
    try {
      const meta = await readVideoMetadata(file);
      applySelectedMetadata(meta);
    } catch (err) {
      const msg = err instanceof Error ? err.message : 'Unable to read video file';
      setSession((prev) => ({ ...prev, errorMsg: msg }));
      onAddLog('Compressor', msg, 'error');
    }
  };

  const handlePickFromFiles = async () => {
    setSession((prev) => ({ ...prev, errorMsg: null }));
    try {
      const picked = await pickNativeFilesMetadata(false);
      if (picked !== null) {
        const first = picked[0];
        if (first) {
          const meta = await resolveNativePickedVideoMetadata(first);
          applySelectedMetadata(meta);
        }
        return;
      }
    } catch (err) {
      const msg = err instanceof Error ? err.message : 'Failed to open file manager';
      setSession((prev) => ({ ...prev, errorMsg: msg }));
      onAddLog('Compressor', msg, 'error');
      return;
    }
    filesInputRef.current?.click();
  };

  const handlePickFromGallery = async () => {
    setSession((prev) => ({ ...prev, errorMsg: null }));
    try {
      const picked = await pickNativeGalleryMetadata(false);
      if (picked !== null) {
        const first = picked[0];
        if (first) {
          const meta = await resolveNativePickedVideoMetadata(first);
          applySelectedMetadata(meta);
        }
        return;
      }
    } catch (err) {
      const msg = err instanceof Error ? err.message : 'Failed to open gallery';
      setSession((prev) => ({ ...prev, errorMsg: msg }));
      onAddLog('Compressor', msg, 'error');
      return;
    }
    galleryInputRef.current?.click();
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

  const handleStartCompression = () => {
    if (!video || processing) return;
    void onStartCompression({
      targetWidth: targetDims.width,
      targetHeight: targetDims.height,
      videoBitrate: compressionPlan.videoBitrate,
      audioBitrate: compressionPlan.audioBitrate,
      estimatedBytes: compressionPlan.estimatedBytes,
    });
  };

  return (
    <div className="min-h-screen w-full max-w-[480px] sm:max-w-2xl mx-auto flex flex-col bg-light-surface dark:bg-dark-surface sm:border-x sm:border-light-outline-variant/60 dark:sm:border-dark-outline-variant/60 transition-colors duration-200">
      <TopBar
        title="Video Compressor"
        onBack={onBack}
        isDark={isDark}
        onToggleTheme={onToggleTheme}
        rightSlot={
          <span className="px-gutter-sm py-1 rounded-full bg-light-secondary-container dark:bg-dark-secondary-container text-light-on-secondary-container dark:text-dark-on-secondary-container font-label text-label-sm whitespace-nowrap">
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

      <main className="flex-1 px-page-margin py-gutter-lg flex flex-col gap-gutter-lg pb-6">
        {/* Step 1: Source Picker Buttons + Selected Media Card */}
        <section aria-label="Source selection" className="flex flex-col gap-gutter-sm">
          <span className="font-label text-label-sm uppercase text-light-on-surface-variant dark:text-dark-on-surface-variant">
            1. Sumber Video
          </span>
          <div className="grid grid-cols-2 gap-gutter-md">
            <button
              type="button"
              onClick={() => void handlePickFromGallery()}
              className="inline-flex items-center justify-center gap-gutter-xs min-h-[44px] px-gutter-sm rounded-md bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant dark:border-dark-outline-variant text-light-on-surface dark:text-dark-on-surface font-label text-label-lg hover:border-light-primary dark:hover:border-dark-primary active:scale-[0.98] focus-visible:outline focus-visible:outline-2 focus-visible:outline-light-primary dark:focus-visible:outline-dark-primary transition-all duration-100"
            >
              <span
                className="material-symbols-outlined text-[18px] text-light-primary dark:text-dark-primary shrink-0"
                aria-hidden="true"
              >
                photo_library
              </span>
              <span className="truncate">Galeri</span>
            </button>

            <button
              type="button"
              onClick={() => void handlePickFromFiles()}
              className="inline-flex items-center justify-center gap-gutter-xs min-h-[44px] px-gutter-sm rounded-md bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant dark:border-dark-outline-variant text-light-on-surface dark:text-dark-on-surface font-label text-label-lg hover:border-light-primary dark:hover:border-dark-primary active:scale-[0.98] focus-visible:outline focus-visible:outline-2 focus-visible:outline-light-primary dark:focus-visible:outline-dark-primary transition-all duration-100"
            >
              <span
                className="material-symbols-outlined text-[18px] text-light-primary dark:text-dark-primary shrink-0"
                aria-hidden="true"
              >
                folder_open
              </span>
              <span className="truncate">Berkas</span>
            </button>
          </div>

          <article className="bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant dark:border-dark-outline-variant rounded-md p-gutter-md flex items-center gap-gutter-md">
            {video?.thumbnailUrl ? (
              <img
                src={video.thumbnailUrl}
                alt={`Thumbnail preview of ${video.name}`}
                className="w-24 h-16 object-cover rounded-md border border-light-outline-variant dark:border-dark-outline-variant shrink-0"
              />
            ) : (
              <div className="w-24 h-16 rounded-md border border-light-outline-variant dark:border-dark-outline-variant bg-light-surface-container dark:bg-dark-surface-container flex items-center justify-center text-light-on-surface-variant dark:text-dark-on-surface-variant shrink-0">
                <span className="material-symbols-outlined text-[24px]">videocam</span>
              </div>
            )}

            <div className="flex flex-col gap-gutter-xs min-w-0">
              <h2 className="font-title text-title-md text-light-on-surface dark:text-dark-on-surface truncate">
                {video ? video.name : 'No video selected'}
              </h2>
              <div className="flex flex-wrap items-center gap-x-gutter-sm gap-y-0.5">
                <span className="font-body text-body-sm text-light-on-surface-variant dark:text-dark-on-surface-variant tabular-nums">
                  {video ? formatBytes(video.sizeBytes) : '0 MB'}
                </span>
                <span className="text-light-outline-variant dark:text-dark-outline-variant" aria-hidden="true">
                  •
                </span>
                <span className="font-body text-body-sm text-light-primary dark:text-dark-primary tabular-nums">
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

        {/* Step 2: Resolution & Compression Options */}
        <section aria-label="Compression options" className="flex flex-col gap-gutter-md">
          <span className="font-label text-label-sm uppercase text-light-on-surface-variant dark:text-dark-on-surface-variant">
            2. Pengaturan Kualitas
          </span>

          {/* Output Resolution Selector */}
          <article className="bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant dark:border-dark-outline-variant rounded-md p-gutter-lg flex flex-col gap-gutter-sm">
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
              className="grid grid-cols-4 gap-gutter-xs p-1 rounded-md bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant"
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
                    className={`min-h-[40px] px-1.5 py-1 rounded font-label text-label-sm transition-colors duration-100 disabled:opacity-35 disabled:cursor-not-allowed ${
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
          <article className="bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant dark:border-dark-outline-variant rounded-md p-gutter-lg flex flex-col gap-gutter-sm">
            <div className="flex items-center justify-between gap-2">
              <span className="font-title text-title-md text-light-on-surface dark:text-dark-on-surface">
                Compression Target
              </span>
              {nativeAvailable && (
                <div
                  role="group"
                  aria-label="Video codec"
                  className="inline-flex items-center p-0.5 rounded-full bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant"
                >
                  {(['hevc', 'h264'] as const).map((codec) => {
                    const active = videoCodec === codec;
                    return (
                      <button
                        key={codec}
                        type="button"
                        aria-pressed={active}
                        onClick={() => setVideoCodec(codec)}
                        className={`min-h-[32px] px-2.5 rounded-full font-mono text-[11px] transition-colors ${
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
                    className={`min-h-[48px] px-1.5 py-1.5 rounded-md border flex flex-col items-center justify-center transition-colors duration-100 ${
                      selected
                        ? 'bg-light-primary-container dark:bg-dark-primary-container border-light-primary dark:border-dark-primary text-light-on-primary-container dark:text-dark-on-primary-container'
                        : 'bg-light-surface-container dark:bg-dark-surface-container border-light-outline-variant dark:border-dark-outline-variant text-light-on-surface-variant dark:text-dark-on-surface-variant hover:border-light-primary dark:hover:border-dark-primary hover:text-light-on-surface dark:hover:text-dark-on-surface'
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
                  className="w-28 min-h-[40px] px-gutter-sm rounded-md bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant font-mono text-mono-sm text-right text-light-on-surface dark:text-dark-on-surface tabular-nums focus:border-light-primary dark:focus:border-dark-primary focus:outline-none"
                />
              </label>
            )}

            {nativeAvailable && (
              <div className="flex flex-col gap-1 pt-0.5">
                <span className="font-label text-label-sm uppercase text-light-on-surface-variant dark:text-dark-on-surface-variant">
                  Encoding Speed
                </span>
                <div
                  role="radiogroup"
                  aria-label="Encoding speed"
                  className="grid grid-cols-3 gap-gutter-xs p-1 rounded-md bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant"
                >
                  {(
                    [
                      { id: 'fast', label: 'Auto HW' },
                      { id: 'balanced', label: 'Fast CPU' },
                      { id: 'quality', label: 'Quality' },
                    ] as Array<{ id: CompressorSpeedOption; label: string }>
                  ).map((opt) => {
                    const active = speedMode === opt.id;
                    return (
                      <button
                        key={opt.id}
                        type="button"
                        role="radio"
                        aria-checked={active}
                        onClick={() => setSpeedMode(opt.id)}
                        className={`min-h-[38px] px-1.5 py-1 rounded font-label text-[11px] transition-colors duration-100 ${
                          active
                            ? 'bg-light-primary-container dark:bg-dark-primary-container text-light-on-primary-container dark:text-dark-on-primary-container'
                            : 'text-light-on-surface-variant dark:text-dark-on-surface-variant hover:text-light-on-surface dark:hover:text-dark-on-surface'
                        }`}
                      >
                        {opt.label}
                      </button>
                    );
                  })}
                </div>
              </div>
            )}

            <p className="font-body text-body-sm text-light-on-surface-variant dark:text-dark-on-surface-variant text-pretty">
              {videoCodec === 'hevc' && nativeAvailable
                ? 'H.265 (HEVC) lebih hemat detail di bitrate rendah, namun encoding CPU lebih berat. Mode Auto HW memakai encoder hardware bila bitrate sesuai, atau beralih ke FFmpeg cepat.'
                : 'H.264 adalah pilihan tercepat (hingga 5× lebih cepat dari H.265 CPU) dengan ukuran target MB yang tetap presisi dan kompatibel di semua perangkat.'}
            </p>

            {showResolutionTip && (
              <p className="rounded-md bg-light-warning-container/60 dark:bg-dark-warning-container/30 px-gutter-sm py-1.5 font-body text-[12px] text-light-on-warning-container dark:text-dark-warning">
                Bitrate target cukup ketat untuk resolusi {sourceShortSide}p. Jika encoder hardware HP mengabaikan bitrate rendah, sistem otomatis beralih ke FFmpeg cepat. Turunkan ke 720p atau 480p untuk hasil lebih cepat &amp; tajam.
              </p>
            )}
          </article>

          {/* Estimated Output & Progress Card */}
          <article className="bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant dark:border-dark-outline-variant rounded-md p-gutter-lg flex flex-col gap-gutter-md">
            <div className="flex items-center justify-between gap-gutter-sm">
              <div className="flex flex-col gap-1 min-w-0">
                <span className="font-label text-label-sm uppercase text-light-on-surface-variant dark:text-dark-on-surface-variant">
                  Perkiraan Hasil
                </span>
                <span className="font-title text-title-md text-light-primary dark:text-dark-primary tabular-nums truncate">
                  {outputSizeBytes !== null && video
                    ? `Selesai: ${formatBytes(outputSizeBytes)}${actualSavedPct !== null ? ` (-${actualSavedPct}%)` : ''}`
                    : compressionPlan.estimatedBytes !== null
                      ? `~${formatBytes(compressionPlan.estimatedBytes)} · Hemat ${compressionPlan.savedPct}%`
                      : `Hemat ~${compressionPlan.savedPct}% (MP4)`}
                </span>
              </div>
              <span
                role="status"
                className="inline-flex items-center px-gutter-sm py-1 rounded-full bg-light-success-container dark:bg-dark-success-container text-light-on-success-container dark:text-dark-on-success-container font-mono text-mono-sm tabular-nums shrink-0"
              >
                {formatBitrateMbps(compressionPlan.videoBitrate)}
              </span>
            </div>

            {processing && (
              <div className="flex flex-col gap-gutter-xs pt-gutter-sm border-t border-light-outline-variant dark:border-dark-outline-variant">
                <div className="flex items-center justify-between">
                  <span className="font-body text-body-sm text-light-on-surface dark:text-dark-on-surface">
                    Memproses video...
                  </span>
                  <span className="font-mono text-mono-sm text-light-primary dark:text-dark-primary tabular-nums">
                    {progress}%
                  </span>
                </div>
                <div className="w-full h-2.5 rounded-full bg-light-surface-container-high dark:bg-dark-surface-container-high overflow-hidden">
                  <div
                    className="h-full bg-light-primary dark:bg-dark-primary rounded-full transition-all duration-150"
                    style={{ width: `${progress}%` }}
                  />
                </div>
              </div>
            )}
          </article>

          {errorMsg && (
            <p className="rounded-md bg-light-error-container dark:bg-dark-error-container px-gutter-md py-gutter-sm font-mono text-mono-sm text-light-on-error-container dark:text-dark-on-error-container">
              {errorMsg}
            </p>
          )}

          {savedPublicPath ? (
            <div className="w-full inline-flex items-center justify-center gap-gutter-sm min-h-[44px] px-gutter-lg py-gutter-sm rounded-md bg-light-success-container dark:bg-dark-success-container text-light-on-success-container dark:text-dark-on-success-container font-mono text-mono-sm text-center break-all">
              <span className="material-symbols-outlined text-[18px] shrink-0">check_circle</span>
              <span>Saved to {savedPublicPath}</span>
            </div>
          ) : (
            outputUrl && (
              <a
                href={outputUrl}
                download={outputFilename}
                className="w-full inline-flex items-center justify-center gap-gutter-sm min-h-[44px] px-gutter-lg py-gutter-sm rounded-md bg-light-success-container dark:bg-dark-success-container text-light-on-success-container dark:text-dark-on-success-container font-label text-label-lg"
              >
                <span className="material-symbols-outlined text-[18px]">download</span>
                <span>Save {outputFilename}</span>
              </a>
            )
          )}
        </section>
      </main>

      {/* Thumb-Friendly Sticky Bottom Action */}
      <div className="sticky bottom-0 z-20 px-4 sm:px-5 pt-3 pb-[max(0.75rem,env(safe-area-inset-bottom))] bg-light-surface-container-low/95 dark:bg-dark-surface-container-low/95 backdrop-blur-md border-t border-light-outline-variant dark:border-dark-outline-variant shrink-0">
        <button
          type="button"
          disabled={!video || processing}
          onClick={handleStartCompression}
          className="w-full inline-flex items-center justify-center gap-gutter-sm min-h-[48px] px-gutter-lg rounded-xl bg-light-primary dark:bg-dark-primary text-light-on-primary dark:text-dark-on-primary font-label text-label-lg hover:opacity-90 active:scale-[0.99] disabled:opacity-40 focus-visible:outline focus-visible:outline-2 focus-visible:outline-light-primary dark:focus-visible:outline-dark-primary transition-all duration-100"
        >
          <span className="material-symbols-outlined text-[20px]" aria-hidden="true">
            compress
          </span>
          <span>{processing ? `Compressing (${progress}%)` : 'Start Compression'}</span>
        </button>
      </div>
    </div>
  );
};
