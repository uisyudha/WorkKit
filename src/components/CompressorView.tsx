import React, { useRef, useState } from 'react';
import { TopBar } from './TopBar';
import { AppLogEntry, RecentTaskSummary, VideoMetadata, WorkKitSettings } from '../types';
import { formatBytes, readVideoMetadata, transcodeVideoInBrowser } from '../utils/media';
import {
  notifyBackgroundFinish,
  notifyBackgroundStart,
  notifyBackgroundUpdate,
  pickNativeFilesAsWebFiles,
  saveBlobToNativeDirectory,
} from '../utils/nativeBridge';

interface CompressorViewProps {
  onBack: () => void;
  settings: WorkKitSettings;
  onTaskStateChange: (running: boolean) => void;
  onAddLog: (module: AppLogEntry['module'], message: string, level?: AppLogEntry['level']) => void;
  onUpdateRecentTask: (summary: RecentTaskSummary) => void;
}

export const CompressorView: React.FC<CompressorViewProps> = ({
  onBack,
  settings,
  onTaskStateChange,
  onAddLog,
  onUpdateRecentTask,
}) => {
  const galleryInputRef = useRef<HTMLInputElement | null>(null);
  const filesInputRef = useRef<HTMLInputElement | null>(null);
  const [video, setVideo] = useState<VideoMetadata | null>(null);
  const [qualityPreserving, setQualityPreserving] = useState(true);
  const [processing, setProcessing] = useState(false);
  const [progress, setProgress] = useState(0);
  const [outputUrl, setOutputUrl] = useState<string | null>(null);
  const [outputFilename, setOutputFilename] = useState('compressed.webm');
  const [outputSizeBytes, setOutputSizeBytes] = useState<number | null>(null);
  const [savedPublicPath, setSavedPublicPath] = useState<string | null>(null);
  const [errorMsg, setErrorMsg] = useState<string | null>(null);

  const handleFileSelected = async (file: File) => {
    setErrorMsg(null);
    setOutputUrl(null);
    setOutputSizeBytes(null);
    setSavedPublicPath(null);
    setProgress(0);
    try {
      const meta = await readVideoMetadata(file);
      setVideo(meta);
      onAddLog(
        'Compressor',
        `Loaded ${meta.name} (${meta.width}x${meta.height}, ${formatBytes(meta.sizeBytes)})`,
        'info'
      );
    } catch (err) {
      const msg = err instanceof Error ? err.message : 'Unable to read video file';
      setErrorMsg(msg);
      onAddLog('Compressor', msg, 'error');
    }
  };

  const handlePickFromFiles = async () => {
    setErrorMsg(null);
    try {
      const picked = await pickNativeFilesAsWebFiles(false);
      if (picked !== null) {
        if (picked[0]) {
          await handleFileSelected(picked[0]);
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

  const estimatedBytes = video
    ? Math.round(video.sizeBytes * (qualityPreserving ? 0.42 : 0.25))
    : null;
  const savedPct = qualityPreserving ? 58 : 75;

  const handleStartCompression = async () => {
    if (!video || processing) return;
    setProcessing(true);
    setProgress(0);
    setOutputUrl(null);
    setSavedPublicPath(null);
    setErrorMsg(null);
    onTaskStateChange(true);
    onUpdateRecentTask({ label: `Compressing ${video.name}`, status: 'running' });

    const bgTitle = `Mengonversi ${video.name}`;
    let lastBgPct = -1;
    void notifyBackgroundStart(bgTitle, 'Menyiapkan kompresi video...', 'convert', 0);

    const targetWidth = qualityPreserving ? video.width : Math.max(2, Math.round((video.width * 0.75) / 2) * 2);
    const targetHeight = qualityPreserving ? video.height : Math.max(2, Math.round((video.height * 0.75) / 2) * 2);
    const bitrateBps = qualityPreserving ? 1_600_000 : 850_000;

    try {
      const { blob, mimeType } = await transcodeVideoInBrowser({
        sourceUrl: video.objectUrl,
        targetWidth,
        targetHeight,
        videoBitsPerSecond: bitrateBps,
        onProgress: (pct) => {
          setProgress(pct);
          if (pct !== lastBgPct) {
            lastBgPct = pct;
            void notifyBackgroundUpdate(bgTitle, `${pct}% • Berjalan di background`, 'convert', pct);
          }
        },
      });

      const ext = mimeType.includes('mp4') ? 'mp4' : 'webm';
      const baseName = video.name.replace(/\.[^.]+$/, '');
      const outName = `${baseName}_hevc.${ext}`;

      setOutputUrl(URL.createObjectURL(blob));
      setOutputFilename(outName);
      setOutputSizeBytes(blob.size);
      const sizeStr = formatBytes(blob.size);

      void notifyBackgroundUpdate(bgTitle, 'Menyimpan hasil ke folder output...', 'convert', 99);
      const nativeSaved = await saveBlobToNativeDirectory(
        blob,
        outName,
        mimeType,
        settings.videoOutputDir
      );
      if (nativeSaved) {
        setSavedPublicPath(nativeSaved);
      }

      const logTarget = nativeSaved || settings.videoOutputDir;
      void notifyBackgroundFinish('Konversi Video Selesai', nativeSaved || outName, true);
      onAddLog('Compressor', `Compressed ${video.name} -> ${sizeStr} (${logTarget})`, 'success');
      onUpdateRecentTask({
        label: `Video compressed`,
        sizeLabel: sizeStr,
        status: 'success',
      });
    } catch (err) {
      const msg = err instanceof Error ? err.message : 'Compression failed';
      void notifyBackgroundFinish('Konversi Video Gagal', msg, false);
      setErrorMsg(msg);
      onAddLog('Compressor', msg, 'error');
      onUpdateRecentTask({ label: 'Compression failed', status: 'error' });
    } finally {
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
            HEVC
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
              <div className="flex items-center gap-gutter-sm">
                <span className="font-mono text-mono-sm text-light-on-surface-variant dark:text-dark-on-surface-variant tabular-nums">
                  {video ? formatBytes(video.sizeBytes) : '0 MB'}
                </span>
                <span className="text-light-outline-variant dark:text-dark-outline-variant" aria-hidden="true">
                  •
                </span>
                <span className="font-mono text-mono-sm text-light-primary dark:text-dark-primary tabular-nums">
                  {video ? `${video.height}p ${video.codecLabel}` : 'Select clip'}
                </span>
              </div>
            </div>
          </article>
        </section>

        {/* Zone 2: Optimization Mode Toggle */}
        <section aria-label="Compression mode" className="flex flex-col gap-gutter-sm">
          <article className="bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant dark:border-dark-outline-variant rounded-md p-gutter-lg flex flex-col gap-gutter-sm">
            <div className="flex items-center justify-between gap-gutter-md">
              <span className="font-title text-title-md text-light-on-surface dark:text-dark-on-surface">
                Quality-Preserving Optimization
              </span>
              <button
                type="button"
                role="switch"
                aria-checked={qualityPreserving}
                aria-label="Quality-Preserving Optimization"
                onClick={() => setQualityPreserving((prev) => !prev)}
                className={`relative inline-flex h-6 w-11 shrink-0 cursor-pointer rounded-full border p-0.5 transition-colors duration-100 ${
                  qualityPreserving
                    ? 'bg-light-primary dark:bg-dark-primary border-light-primary dark:border-dark-primary'
                    : 'bg-light-surface-container-high dark:bg-dark-surface-container-high border-light-outline-variant dark:border-dark-outline-variant'
                }`}
              >
                <span
                  className={`inline-block h-4 w-4 rounded-full bg-light-surface-container-lowest dark:bg-dark-on-primary transition-transform duration-100 ${
                    qualityPreserving ? 'translate-x-5' : 'translate-x-0'
                  }`}
                />
              </button>
            </div>
            <p className="font-body text-body-sm text-light-on-surface-variant dark:text-dark-on-surface-variant text-pretty">
              Uses hardware H.265 (HEVC) encoding to keep visual clarity sharp while significantly reducing file size.
            </p>
          </article>

          {/* Estimated Output Card */}
          <article className="bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant dark:border-dark-outline-variant rounded-md p-gutter-lg flex items-center justify-between gap-gutter-sm">
            <div className="flex flex-col gap-gutter-xs">
              <span className="font-label text-label-sm uppercase text-light-on-surface-variant dark:text-dark-on-surface-variant">
                Estimated Output
              </span>
              <span className="font-mono text-mono-md text-light-primary dark:text-dark-primary tabular-nums">
                {outputSizeBytes !== null && video
                  ? `Done: ${formatBytes(outputSizeBytes)}`
                  : estimatedBytes !== null
                    ? `Est. ~${formatBytes(estimatedBytes)} • Save ~${savedPct}%`
                    : `Save ~${savedPct}% with HEVC`}
              </span>
            </div>
            <span
              role="status"
              className="inline-flex items-center px-gutter-sm py-0.5 rounded-full bg-light-secondary-container dark:bg-dark-secondary-container text-light-on-secondary-container dark:text-dark-on-secondary-container font-label text-label-sm"
            >
              {qualityPreserving ? 'Balanced' : 'Compact'}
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
