import React, { useState } from 'react';
import { TopBar } from './TopBar';
import { AppLogEntry, RecentTaskSummary, VideoGrabItem, WorkKitSettings } from '../types';
import { formatBytes } from '../utils/media';

interface VideoGrabViewProps {
  onBack: () => void;
  settings: WorkKitSettings;
  queue: VideoGrabItem[];
  setQueue: React.Dispatch<React.SetStateAction<VideoGrabItem[]>>;
  onTaskStateChange: (running: boolean) => void;
  onAddLog: (module: AppLogEntry['module'], message: string, level?: AppLogEntry['level']) => void;
  onUpdateRecentTask: (summary: RecentTaskSummary) => void;
}

const SAMPLE_DIRECT_URL = 'https://interactive-examples.mdn.mozilla.net/media/cc0-videos/flower.mp4';

export const VideoGrabView: React.FC<VideoGrabViewProps> = ({
  onBack,
  settings,
  queue,
  setQueue,
  onTaskStateChange,
  onAddLog,
  onUpdateRecentTask,
}) => {
  const [urlInput, setUrlInput] = useState('');
  const [formatTab, setFormatTab] = useState<'mp4' | 'mp3'>('mp3');
  const [quality, setQuality] = useState<string>('320kbps MP3');
  const [busy, setBusy] = useState(false);

  const qualityOptions =
    formatTab === 'mp4'
      ? ['1080p', '720p', 'Original']
      : ['128kbps MP3', '192kbps MP3', '320kbps MP3'];

  const handleFormatSwitch = (next: 'mp4' | 'mp3') => {
    setFormatTab(next);
    setQuality(next === 'mp4' ? '1080p' : '320kbps MP3');
  };

  const handlePaste = async () => {
    try {
      const text = await navigator.clipboard.readText();
      if (text) {
        setUrlInput(text.trim());
        onAddLog('VideoGrab', `Pasted URL from clipboard`, 'info');
        return;
      }
    } catch {
      // Clipboard fallback
    }
    setUrlInput(SAMPLE_DIRECT_URL);
    onAddLog('VideoGrab', `Loaded sample direct MP4 URL`, 'info');
  };

  const handleDownload = async () => {
    const cleaned = urlInput.trim();
    if (!cleaned || busy) return;

    setBusy(true);
    onTaskStateChange(true);
    onUpdateRecentTask({ label: 'Inspecting media stream', status: 'running' });

    const id = `${Date.now()}_${Math.random().toString(36).slice(2, 6)}`;
    const selectedFmt =
      formatTab === 'mp3'
        ? quality.includes('192')
          ? 'mp3-192'
          : 'mp3-320'
        : 'mp4';

    try {
      const inspectResp = await fetch('/api/videograb/inspect', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ url: cleaned }),
      });

      const inspectData = await inspectResp.json();
      if (!inspectResp.ok) {
        throw new Error(inspectData.error || `HTTP ${inspectResp.status}`);
      }

      const ext = formatTab === 'mp3' ? 'mp3' : 'mp4';
      const baseFilename = (inspectData.filename || 'workkit_media').replace(/\.[^.]+$/, '');
      const outFilename = `${baseFilename}.${ext}`;

      const item: VideoGrabItem = {
        id,
        url: cleaned,
        title: inspectData.title || outFilename,
        sourceType: inspectData.sourceType,
        format: selectedFmt,
        quality,
        progress: 12,
        sizeLabel: inspectData.contentLength ? formatBytes(inspectData.contentLength) : 'Est. 5.8 MB',
        status: 'downloading',
        filename: outFilename,
        createdAt: new Date().toLocaleTimeString('en-US', { hour12: false }),
      };

      setQueue((prev) => [item, ...prev]);
      onAddLog('VideoGrab', `Queued ${outFilename} (${quality})`, 'info');

      if (inspectData.sourceType === 'direct' || inspectData.directDownloadable) {
        const proxyUrl = `/api/videograb/proxy?url=${encodeURIComponent(cleaned)}&filename=${encodeURIComponent(outFilename)}`;
        const resp = await fetch(proxyUrl);
        if (!resp.ok) {
          const errBody = await resp.json().catch(() => ({}));
          throw new Error(errBody.error || `HTTP ${resp.status}`);
        }

        const total = Number(resp.headers.get('content-length')) || inspectData.contentLength || 0;
        const reader = resp.body?.getReader();
        const chunks: BlobPart[] = [];
        let received = 0;

        if (reader) {
          while (true) {
            const { done, value } = await reader.read();
            if (done) break;
            if (value) {
              chunks.push(value);
              received += value.length;
              const pct = total > 0 ? Math.min(99, Math.round((received / total) * 100)) : 68;
              setQueue((prev) =>
                prev.map((q) =>
                  q.id === id ? { ...q, progress: pct, sizeLabel: formatBytes(received) } : q
                )
              );
            }
          }
        }

        const blob = new Blob(chunks, {
          type: resp.headers.get('content-type') || 'video/mp4',
        });
        const downloadUrl = URL.createObjectURL(blob);
        const finalSize = formatBytes(blob.size);

        setQueue((prev) =>
          prev.map((q) =>
            q.id === id
              ? {
                  ...q,
                  progress: 100,
                  status: 'success',
                  sizeLabel: finalSize,
                  downloadUrl,
                }
              : q
          )
        );
        onAddLog('VideoGrab', `Completed ${outFilename} (${finalSize})`, 'success');
        onUpdateRecentTask({
          label: `${formatTab === 'mp3' ? 'MP3' : 'MP4'} downloaded`,
          sizeLabel: finalSize,
          status: 'success',
        });
      } else {
        const errMsg =
          'Protected YouTube/social stream requires native yt-dlp binary; direct .mp4/.webm/.mp3 links download live.';
        setQueue((prev) =>
          prev.map((q) =>
            q.id === id
              ? { ...q, progress: 0, status: 'failed', errorMessage: errMsg }
              : q
          )
        );
        onAddLog('VideoGrab', `Failed ${outFilename}: ${errMsg}`, 'error');
        onUpdateRecentTask({ label: 'Stream extraction blocked', status: 'error' });
      }
    } catch (err) {
      const msg = err instanceof Error ? err.message : 'Download failed';
      setQueue((prev) => [
        {
          id,
          url: cleaned,
          title: 'Failed URL',
          sourceType: 'direct',
          format: selectedFmt,
          quality,
          progress: 0,
          sizeLabel: '0 B',
          status: 'failed',
          errorMessage: msg,
          filename: 'error.log',
          createdAt: new Date().toLocaleTimeString('en-US', { hour12: false }),
        },
        ...prev,
      ]);
      onAddLog('VideoGrab', msg, 'error');
      onUpdateRecentTask({ label: 'Download failed', status: 'error' });
    } finally {
      setBusy(false);
      onTaskStateChange(false);
    }
  };

  const latestItem = queue[0] || null;

  return (
    <div className="min-h-screen max-w-[420px] mx-auto flex flex-col bg-light-surface dark:bg-dark-surface sm:border-x sm:border-light-outline-variant/60 dark:sm:border-dark-outline-variant/60 transition-colors duration-200">
      <TopBar
        title="VideoGrab"
        onBack={onBack}
        rightSlot={
          <span className="font-mono text-mono-sm text-light-primary dark:text-dark-primary">
            YT / MP4
          </span>
        }
      />

      <main className="flex-1 px-page-margin py-gutter-lg flex flex-col gap-gutter-xl">
        {/* Zone 1: URL Input */}
        <section aria-label="Source URL" className="flex flex-col gap-gutter-sm">
          <div className="flex items-center justify-between">
            <label
              className="font-label text-label-sm uppercase text-light-on-surface-variant dark:text-dark-on-surface-variant"
              htmlFor="media-url-input"
            >
              Media URL
            </label>
            <button
              type="button"
              onClick={() => setUrlInput(SAMPLE_DIRECT_URL)}
              className="font-mono text-mono-sm text-light-primary dark:text-dark-primary hover:underline"
            >
              Sample .MP4
            </button>
          </div>

          <div className="flex items-center gap-gutter-sm min-h-[48px] pl-gutter-md pr-gutter-xs rounded bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant dark:border-dark-outline-variant focus-within:border-light-primary dark:focus-within:border-dark-primary focus-within:ring-1 focus-within:ring-light-primary dark:focus-within:ring-dark-primary">
            <span
              className="material-symbols-outlined text-[18px] text-light-on-surface-variant dark:text-dark-on-surface-variant shrink-0"
              aria-hidden="true"
            >
              link
            </span>
            <input
              id="media-url-input"
              type="url"
              inputMode="url"
              value={urlInput}
              onChange={(e) => setUrlInput(e.target.value)}
              placeholder="Paste video or YouTube URL..."
              className="w-full bg-transparent border-0 p-0 font-mono text-mono-md text-light-on-surface dark:text-dark-on-surface placeholder:text-light-on-surface-variant dark:placeholder:text-dark-on-surface-variant focus:ring-0 focus:outline-none"
            />
            <button
              type="button"
              onClick={handlePaste}
              aria-label="Paste URL from clipboard"
              className="inline-flex items-center gap-gutter-xs px-gutter-sm py-gutter-xs rounded-sm bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant text-light-primary dark:text-dark-primary font-label text-label-sm hover:bg-light-surface-container-high dark:hover:bg-dark-surface-container-high shrink-0 transition-colors duration-100"
            >
              <span className="material-symbols-outlined text-[16px]" aria-hidden="true">
                content_paste
              </span>
              <span>Paste</span>
            </button>
          </div>
        </section>

        {/* Zone 2: Format & Quality Configuration */}
        <section aria-label="Output format and quality" className="flex flex-col gap-gutter-lg">
          {/* Segmented Format Selector */}
          <div className="flex flex-col gap-gutter-sm">
            <span className="font-label text-label-sm uppercase text-light-on-surface-variant dark:text-dark-on-surface-variant">
              Format
            </span>
            <div
              role="tablist"
              aria-label="Format selector"
              className="grid grid-cols-2 gap-gutter-xs p-gutter-xs rounded bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant"
            >
              <button
                type="button"
                role="tab"
                aria-selected={formatTab === 'mp4'}
                onClick={() => handleFormatSwitch('mp4')}
                className={`min-h-[40px] px-gutter-sm py-gutter-xs rounded-sm font-label text-label-lg transition-colors duration-100 ${
                  formatTab === 'mp4'
                    ? 'bg-light-primary-container dark:bg-dark-primary-container text-light-on-primary-container dark:text-dark-on-primary-container'
                    : 'bg-transparent text-light-on-surface-variant dark:text-dark-on-surface-variant hover:text-light-on-surface dark:hover:text-dark-on-surface'
                }`}
              >
                Video (MP4)
              </button>
              <button
                type="button"
                role="tab"
                aria-selected={formatTab === 'mp3'}
                onClick={() => handleFormatSwitch('mp3')}
                className={`min-h-[40px] px-gutter-sm py-gutter-xs rounded-sm font-label text-label-lg transition-colors duration-100 ${
                  formatTab === 'mp3'
                    ? 'bg-light-primary-container dark:bg-dark-primary-container text-light-on-primary-container dark:text-dark-on-primary-container'
                    : 'bg-transparent text-light-on-surface-variant dark:text-dark-on-surface-variant hover:text-light-on-surface dark:hover:text-dark-on-surface'
                }`}
              >
                Audio Only (MP3)
              </button>
            </div>
          </div>

          {/* Quality Selector */}
          <div className="flex flex-col gap-gutter-sm">
            <span className="font-label text-label-sm uppercase text-light-on-surface-variant dark:text-dark-on-surface-variant">
              Quality
            </span>
            <div className="grid grid-cols-3 gap-gutter-sm" role="radiogroup" aria-label="Quality selector">
              {qualityOptions.map((opt) => {
                const checked = quality === opt;
                return (
                  <button
                    key={opt}
                    type="button"
                    role="radio"
                    aria-checked={checked}
                    onClick={() => setQuality(opt)}
                    className={`min-h-[40px] px-gutter-sm py-gutter-xs rounded font-mono text-mono-sm transition-colors duration-100 ${
                      checked
                        ? 'bg-light-secondary-container dark:bg-dark-secondary-container border border-light-primary dark:border-dark-primary text-light-primary dark:text-dark-primary'
                        : 'bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant dark:border-dark-outline-variant text-light-on-surface-variant dark:text-dark-on-surface-variant hover:text-light-on-surface dark:hover:text-dark-on-surface'
                    }`}
                  >
                    {opt}
                  </button>
                );
              })}
            </div>
          </div>
        </section>

        {/* Zone 3: Primary Action & Progress Card */}
        <section aria-label="Download action and progress" className="flex flex-col gap-gutter-lg mt-auto">
          <button
            type="button"
            disabled={!urlInput.trim() || busy}
            onClick={handleDownload}
            className="w-full inline-flex items-center justify-center gap-gutter-sm min-h-[48px] px-gutter-lg py-gutter-md rounded bg-light-primary dark:bg-dark-primary text-light-on-primary dark:text-dark-on-primary font-label text-label-lg hover:opacity-90 active:opacity-80 disabled:opacity-40 focus-visible:outline focus-visible:outline-2 focus-visible:outline-light-primary dark:focus-visible:outline-dark-primary transition-colors duration-100"
          >
            <span className="material-symbols-outlined text-[20px]" aria-hidden="true">
              download
            </span>
            <span>{busy ? 'Downloading...' : 'Download to Device'}</span>
          </button>

          {/* Active Progress Card */}
          <article className="bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant dark:border-dark-outline-variant rounded-md p-gutter-lg flex flex-col gap-gutter-md">
            <header className="flex items-center justify-between gap-gutter-sm">
              <div className="flex items-center gap-gutter-sm min-w-0">
                <span
                  className={`material-symbols-outlined text-[18px] shrink-0 ${
                    latestItem?.status === 'failed'
                      ? 'text-light-error dark:text-dark-error'
                      : latestItem?.status === 'success'
                        ? 'text-light-success dark:text-dark-success'
                        : 'text-light-primary dark:text-dark-primary'
                  }`}
                  aria-hidden="true"
                >
                  {latestItem?.status === 'failed'
                    ? 'error'
                    : formatTab === 'mp3'
                      ? 'audio_file'
                      : 'movie'}
                </span>
                <span className="font-body text-body-md text-light-on-surface dark:text-dark-on-surface truncate">
                  {latestItem
                    ? latestItem.status === 'success'
                      ? `Ready: ${latestItem.filename}`
                      : latestItem.status === 'failed'
                        ? 'Extraction failed'
                        : 'Downloading media stream...'
                    : 'Ready to queue media URL'}
                </span>
              </div>
              <span className="font-mono text-mono-md text-light-primary dark:text-dark-primary tabular-nums shrink-0">
                {latestItem ? `${latestItem.progress}%` : '0%'}
              </span>
            </header>

            {/* Progress Track */}
            <div
              className="w-full h-2 rounded-full bg-light-surface-container-high dark:bg-dark-surface-container-high overflow-hidden"
              role="progressbar"
              aria-valuenow={latestItem ? latestItem.progress : 0}
              aria-valuemin={0}
              aria-valuemax={100}
            >
              <div
                className={`h-full rounded-full transition-all duration-150 ${
                  latestItem?.status === 'failed'
                    ? 'bg-light-error dark:bg-dark-error'
                    : latestItem?.status === 'success'
                      ? 'bg-light-success dark:bg-dark-success'
                      : 'bg-light-primary dark:bg-dark-primary'
                }`}
                style={{ width: `${latestItem ? latestItem.progress : 0}%` }}
              />
            </div>

            {latestItem?.status === 'failed' && latestItem.errorMessage && (
              <p className="font-mono text-mono-sm text-light-error dark:text-dark-error text-pretty">
                {latestItem.errorMessage}
              </p>
            )}

            {/* Metadata Row */}
            <div className="flex items-center justify-between gap-gutter-sm pt-gutter-xs border-t border-light-outline-variant dark:border-dark-outline-variant">
              <span className="font-mono text-mono-sm text-light-on-surface-variant dark:text-dark-on-surface-variant tabular-nums">
                {latestItem ? latestItem.sizeLabel : 'Est. 0 MB'}
              </span>
              {latestItem?.status === 'success' && latestItem.downloadUrl ? (
                <a
                  href={latestItem.downloadUrl}
                  download={latestItem.filename}
                  className="font-label text-label-sm text-light-primary dark:text-dark-primary hover:underline"
                >
                  Save File
                </a>
              ) : (
                <span className="font-mono text-mono-sm text-light-on-surface-variant dark:text-dark-on-surface-variant truncate">
                  {formatTab === 'mp3' ? settings.audioOutputDir : settings.videoOutputDir}
                </span>
              )}
            </div>
          </article>
        </section>
      </main>
    </div>
  );
};
