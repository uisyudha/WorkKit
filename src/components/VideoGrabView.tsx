import React, { useEffect, useRef, useState } from 'react';
import { Capacitor } from '@capacitor/core';
import { Clipboard } from '@capacitor/clipboard';
import { TopBar } from './TopBar';
import { AppLogEntry, RecentTaskSummary, VideoGrabItem, WorkKitSettings } from '../types';
import { formatBytes } from '../utils/media';
import { isNativeBridgeAvailable, WorkKitNative } from '../utils/nativeBridge';

interface VideoGrabViewProps {
  onBack: () => void;
  settings: WorkKitSettings;
  queue: VideoGrabItem[];
  setQueue: React.Dispatch<React.SetStateAction<VideoGrabItem[]>>;
  onTaskStateChange: (running: boolean) => void;
  onAddLog: (module: AppLogEntry['module'], message: string, level?: AppLogEntry['level']) => void;
  onUpdateRecentTask: (summary: RecentTaskSummary) => void;
}

interface InspectInfo {
  sourceType: 'youtube' | 'social' | 'direct';
  title: string;
  author: string;
  contentType: string;
  contentLength: number | null;
  directDownloadable: boolean;
  filename: string;
  backendAvailable: boolean;
}

async function readJsonSafely<T>(resp: Response): Promise<T | null> {
  const ct = (resp.headers.get('content-type') || '').toLowerCase();
  if (!ct.includes('application/json')) return null;
  const raw = await resp.text();
  if (!raw || raw.trimStart().startsWith('<')) return null;
  try {
    return JSON.parse(raw) as T;
  } catch {
    return null;
  }
}

function detectClientSourceType(parsed: URL): 'youtube' | 'social' | 'direct' {
  const host = parsed.hostname.toLowerCase();
  if (host.includes('youtube.com') || host.includes('youtu.be')) return 'youtube';
  if (
    host.includes('tiktok.com') ||
    host.includes('instagram.com') ||
    host.includes('x.com') ||
    host.includes('twitter.com') ||
    host.includes('facebook.com') ||
    host.includes('fb.watch') ||
    host.includes('vimeo.com')
  ) {
    return 'social';
  }
  return 'direct';
}

export const VideoGrabView: React.FC<VideoGrabViewProps> = ({
  onBack,
  settings,
  queue,
  setQueue,
  onTaskStateChange,
  onAddLog,
  onUpdateRecentTask,
}) => {
  const inputRef = useRef<HTMLInputElement | null>(null);
  const [urlInput, setUrlInput] = useState('');
  const [pasteNotice, setPasteNotice] = useState<string | null>(null);
  const [formatTab, setFormatTab] = useState<'mp4' | 'mp3'>('mp3');
  const [quality, setQuality] = useState<string>('320kbps MP3');
  const [busy, setBusy] = useState(false);
  const [nativeYtDlpReady, setNativeYtDlpReady] = useState(false);

  useEffect(() => {
    if (!isNativeBridgeAvailable()) return;

    let mounted = true;
    void WorkKitNative.hasNativeExtractor()
      .then((res) => {
        if (mounted && res.available) {
          setNativeYtDlpReady(true);
        }
      })
      .catch(() => {
        // Ignore if native extractor check fails
      });

    let progressHandle: { remove: () => Promise<void> } | null = null;
    void WorkKitNative.addListener('videograbProgress', ({ taskId, progress, downloadedBytes }) => {
      setQueue((prev) =>
        prev.map((q) =>
          q.id === taskId
            ? {
                ...q,
                progress,
                sizeLabel: downloadedBytes > 0 ? formatBytes(downloadedBytes) : q.sizeLabel,
              }
            : q
        )
      );
    }).then((handle) => {
      if (mounted) {
        progressHandle = handle;
      } else {
        void handle.remove();
      }
    });

    return () => {
      mounted = false;
      if (progressHandle) {
        void progressHandle.remove();
      }
    };
  }, [setQueue]);

  const qualityOptions =
    formatTab === 'mp4'
      ? ['1080p', '720p', 'Original']
      : ['128kbps MP3', '192kbps MP3', '320kbps MP3'];

  const handleFormatSwitch = (next: 'mp4' | 'mp3') => {
    setFormatTab(next);
    setQuality(next === 'mp4' ? '1080p' : '320kbps MP3');
  };

  const handlePaste = async () => {
    setPasteNotice(null);

    try {
      const result = await Clipboard.read();
      if (result.value && result.value.trim()) {
        setUrlInput(result.value.trim());
        onAddLog('VideoGrab', 'Pasted URL from clipboard', 'info');
        return;
      }
    } catch {
      // Fallback to browser navigator.clipboard
    }

    try {
      if (navigator.clipboard && typeof navigator.clipboard.readText === 'function') {
        const text = await navigator.clipboard.readText();
        if (text && text.trim()) {
          setUrlInput(text.trim());
          onAddLog('VideoGrab', 'Pasted URL from clipboard', 'info');
          return;
        }
      }
    } catch {
      // Blocked in restricted iframe/WebView
    }

    inputRef.current?.focus();
    setPasteNotice(
      'Clipboard kosong atau diblokir oleh browser/WebView. Tempel manual (tekan lama / Ctrl+V) di kolom URL.'
    );
    onAddLog('VideoGrab', 'Clipboard read unavailable; awaiting manual paste', 'warning');
  };

  const inspectSafely = async (cleaned: string): Promise<InspectInfo> => {
    let parsed: URL;
    try {
      parsed = new URL(cleaned);
      if (parsed.protocol !== 'http:' && parsed.protocol !== 'https:') {
        throw new Error('URL must start with http:// or https://');
      }
    } catch {
      throw new Error('Invalid URL format. Include http:// or https://');
    }

    const apiBase = settings.apiBaseUrl ? settings.apiBaseUrl.replace(/\/$/, '') : '';

    try {
      const inspectResp = await fetch(`${apiBase}/api/videograb/inspect`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ url: cleaned }),
      });

      const data = await readJsonSafely<Omit<InspectInfo, 'backendAvailable'> & { error?: string }>(
        inspectResp
      );
      if (data) {
        if (!inspectResp.ok) {
          throw new Error(data.error || `HTTP ${inspectResp.status}`);
        }
        return {
          ...data,
          backendAvailable: true,
        };
      }
    } catch (err) {
      if (err instanceof Error && err.message.startsWith('Invalid or restricted URL')) {
        throw err;
      }
    }

    const sourceType = detectClientSourceType(parsed);
    const segment = parsed.pathname.split('/').filter(Boolean).pop() || 'workkit_media';

    if (sourceType === 'youtube') {
      try {
        const oembed = await fetch(
          `https://www.youtube.com/oembed?url=${encodeURIComponent(cleaned)}&format=json`
        );
        if (oembed.ok) {
          const yt = await readJsonSafely<{ title?: string; author_name?: string }>(oembed);
          if (yt) {
            return {
              sourceType: 'youtube',
              title: yt.title || 'YouTube Media',
              author: yt.author_name || 'YouTube',
              contentType: 'video/mp4',
              contentLength: null,
              directDownloadable: false,
              filename: (yt.title || 'youtube_media').replace(/[^\w.-]+/g, '_').slice(0, 60),
              backendAvailable: false,
            };
          }
        }
      } catch {
        // Ignore oEmbed errors
      }
      return {
        sourceType: 'youtube',
        title: `YouTube (${parsed.searchParams.get('v') || segment})`,
        author: 'YouTube',
        contentType: 'video/mp4',
        contentLength: null,
        directDownloadable: false,
        filename: `yt_${parsed.searchParams.get('v') || 'video'}`,
        backendAvailable: false,
      };
    }

    if (sourceType === 'social') {
      return {
        sourceType: 'social',
        title: `${parsed.hostname} Media`,
        author: parsed.hostname,
        contentType: 'video/mp4',
        contentLength: null,
        directDownloadable: false,
        filename: `social_${Date.now()}.mp4`,
        backendAvailable: false,
      };
    }

    return {
      sourceType: 'direct',
      title: decodeURIComponent(segment),
      author: parsed.hostname,
      contentType: 'video/mp4',
      contentLength: null,
      directDownloadable: true,
      filename: decodeURIComponent(segment) || 'workkit_media.mp4',
      backendAvailable: false,
    };
  };

  const handleDownload = async () => {
    const cleaned = urlInput.trim();
    if (!cleaned || busy) return;

    let parsedUrl: URL;
    try {
      parsedUrl = new URL(cleaned);
      if (parsedUrl.protocol !== 'http:' && parsedUrl.protocol !== 'https:') {
        throw new Error('Invalid protocol');
      }
    } catch {
      onAddLog('VideoGrab', 'Invalid URL format. Include http:// or https://', 'error');
      setPasteNotice('URL tidak valid. Pastikan diawali dengan http:// atau https://');
      return;
    }

    setPasteNotice(null);
    setBusy(true);
    onTaskStateChange(true);
    onUpdateRecentTask({ label: 'Extracting media with yt-dlp', status: 'running' });

    const id = `${Date.now()}_${Math.random().toString(36).slice(2, 6)}`;
    const selectedFmt =
      formatTab === 'mp3'
        ? quality.includes('192')
          ? 'mp3-192'
          : 'mp3-320'
        : 'mp4';

    // 1. On-device Chaquopy Python yt-dlp extractor (Android APK)
    if (isNativeBridgeAvailable()) {
      const sourceType = detectClientSourceType(parsedUrl);
      try {
        const nativeInfo = await WorkKitNative.inspectMedia({ url: cleaned });
        const ext = formatTab === 'mp3' ? (nativeInfo.ext === 'mp3' ? 'mp3' : 'm4a') : nativeInfo.ext || 'mp4';
        const initialName = `${(nativeInfo.filename || 'workkit_media').replace(/\.[^.]+$/, '')}.${ext}`;

        const item: VideoGrabItem = {
          id,
          url: cleaned,
          title: nativeInfo.title || initialName,
          sourceType,
          format: selectedFmt,
          quality,
          progress: 6,
          sizeLabel: nativeInfo.contentLength ? formatBytes(nativeInfo.contentLength) : 'Downloading...',
          status: 'downloading',
          filename: initialName,
          createdAt: new Date().toLocaleTimeString('en-US', { hour12: false }),
        };

        setQueue((prev) => [item, ...prev]);
        onAddLog('VideoGrab', `Chaquopy yt-dlp inspecting: ${nativeInfo.title}`, 'info');

        const dlResult = await WorkKitNative.downloadMedia({
          url: cleaned,
          mode: formatTab,
          quality,
          taskId: id,
          targetDir: formatTab === 'mp3' ? settings.audioOutputDir : settings.videoOutputDir,
          title: nativeInfo.title || initialName,
        });

        const finalSize = formatBytes(dlResult.sizeBytes);
        const localWebUrl = Capacitor.convertFileSrc(dlResult.filePath);

        setQueue((prev) =>
          prev.map((q) =>
            q.id === id
              ? {
                  ...q,
                  title: dlResult.title || q.title,
                  filename: dlResult.filename,
                  progress: 100,
                  status: 'success',
                  sizeLabel: `${finalSize} • ${dlResult.publicPath}`,
                  downloadUrl: localWebUrl,
                }
              : q
          )
        );
        onAddLog('VideoGrab', `Saved to ${dlResult.publicPath} (${finalSize})`, 'success');
        onUpdateRecentTask({
          label: `${dlResult.filename}`,
          sizeLabel: finalSize,
          status: 'success',
        });
        setBusy(false);
        onTaskStateChange(false);
        return;
      } catch (nativeErr) {
        const msg = nativeErr instanceof Error ? nativeErr.message : 'On-device yt-dlp extraction failed';
        setQueue((prev) => {
          const exists = prev.some((q) => q.id === id);
          if (exists) {
            return prev.map((q) =>
              q.id === id
                ? { ...q, progress: 0, status: 'failed', sizeLabel: 'Failed', errorMessage: msg }
                : q
            );
          }
          return [
            {
              id,
              url: cleaned,
              title: parsedUrl.hostname,
              sourceType,
              format: selectedFmt,
              quality,
              progress: 0,
              sizeLabel: '0 B',
              status: 'failed',
              errorMessage: msg,
              filename: 'ytdlp_error.log',
              createdAt: new Date().toLocaleTimeString('en-US', { hour12: false }),
            },
            ...prev,
          ];
        });
        onAddLog('VideoGrab', `yt-dlp error: ${msg}`, 'error');
        onUpdateRecentTask({ label: 'Extraction failed', status: 'error' });
        setBusy(false);
        onTaskStateChange(false);
        return;
      }
    }

    // 2. Web / Backend Proxy fallback
    try {
      const inspectData = await inspectSafely(cleaned);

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
        sizeLabel: inspectData.contentLength ? formatBytes(inspectData.contentLength) : 'Fetching...',
        status: 'downloading',
        filename: outFilename,
        createdAt: new Date().toLocaleTimeString('en-US', { hour12: false }),
      };

      setQueue((prev) => [item, ...prev]);
      onAddLog('VideoGrab', `Queued ${outFilename} (${quality})`, 'info');

      if (inspectData.sourceType === 'direct' || inspectData.directDownloadable) {
        const apiBase = settings.apiBaseUrl ? settings.apiBaseUrl.replace(/\/$/, '') : '';
        const fetchTarget = inspectData.backendAvailable
          ? `${apiBase}/api/videograb/proxy?url=${encodeURIComponent(cleaned)}&filename=${encodeURIComponent(outFilename)}`
          : cleaned;

        try {
          const resp = await fetch(fetchTarget);
          const respCt = resp.headers.get('content-type') || '';

          if (!resp.ok || (inspectData.backendAvailable && respCt.includes('text/html'))) {
            throw new Error(`HTTP ${resp.status} ${resp.statusText}`.trim());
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
          } else {
            const buf = await resp.arrayBuffer();
            chunks.push(buf);
          }

          const blob = new Blob(chunks, {
            type: respCt || (formatTab === 'mp3' ? 'audio/mpeg' : 'video/mp4'),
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
        } catch (directErr) {
          if (!inspectData.backendAvailable) {
            setQueue((prev) =>
              prev.map((q) =>
                q.id === id
                  ? {
                      ...q,
                      progress: 100,
                      status: 'success',
                      sizeLabel: 'Direct Link',
                      downloadUrl: cleaned,
                    }
                  : q
              )
            );
            onAddLog(
              'VideoGrab',
              `CORS restricted in-app buffering; use Save File to open direct link (${outFilename})`,
              'warning'
            );
            onUpdateRecentTask({
              label: 'Direct link ready',
              status: 'success',
            });
          } else {
            throw directErr;
          }
        }
      } else {
        const errMsg =
          'Protected YouTube/social URL requires the Android APK build (Chaquopy yt-dlp on-device) or a direct .mp4/.mp3 file URL.';
        setQueue((prev) =>
          prev.map((q) =>
            q.id === id
              ? { ...q, progress: 0, status: 'failed', sizeLabel: 'Blocked', errorMessage: errMsg }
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
            {nativeYtDlpReady ? 'YT-DLP ON-DEVICE' : 'YT / MP4'}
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
          </div>

          <div className="flex items-center gap-gutter-xs min-h-[48px] pl-gutter-md pr-gutter-xs rounded bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant dark:border-dark-outline-variant focus-within:border-light-primary dark:focus-within:border-dark-primary focus-within:ring-1 focus-within:ring-light-primary dark:focus-within:ring-dark-primary">
            <span
              className="material-symbols-outlined text-[18px] text-light-on-surface-variant dark:text-dark-on-surface-variant shrink-0"
              aria-hidden="true"
            >
              link
            </span>
            <input
              ref={inputRef}
              id="media-url-input"
              type="url"
              inputMode="url"
              value={urlInput}
              onChange={(e) => {
                setPasteNotice(null);
                setUrlInput(e.target.value);
              }}
              placeholder="Paste video or YouTube URL..."
              className="w-full bg-transparent border-0 p-0 font-mono text-mono-md text-light-on-surface dark:text-dark-on-surface placeholder:text-light-on-surface-variant dark:placeholder:text-dark-on-surface-variant focus:ring-0 focus:outline-none"
            />
            {urlInput && (
              <button
                type="button"
                onClick={() => {
                  setUrlInput('');
                  setPasteNotice(null);
                  inputRef.current?.focus();
                }}
                aria-label="Clear URL"
                className="inline-flex items-center justify-center w-7 h-7 rounded-sm text-light-on-surface-variant dark:text-dark-on-surface-variant hover:text-light-on-surface dark:hover:text-dark-on-surface shrink-0"
              >
                <span className="material-symbols-outlined text-[16px]">close</span>
              </button>
            )}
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

          {pasteNotice && (
            <p className="font-mono text-mono-sm text-light-warning dark:text-dark-warning text-pretty">
              {pasteNotice}
            </p>
          )}
        </section>

        {/* Zone 2: Format & Quality Configuration */}
        <section aria-label="Output format and quality" className="flex flex-col gap-gutter-lg">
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
                Audio Only
              </button>
            </div>
          </div>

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
                        : latestItem.title || 'Downloading media stream...'
                    : 'Ready to queue media URL'}
                </span>
              </div>
              <span className="font-mono text-mono-md text-light-primary dark:text-dark-primary tabular-nums shrink-0">
                {latestItem ? `${latestItem.progress}%` : '0%'}
              </span>
            </header>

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

            <div className="flex items-center justify-between gap-gutter-sm pt-gutter-xs border-t border-light-outline-variant dark:border-dark-outline-variant">
              <span className="font-mono text-mono-sm text-light-on-surface-variant dark:text-dark-on-surface-variant tabular-nums truncate">
                {latestItem ? latestItem.sizeLabel : 'Est. 0 MB'}
              </span>
              {latestItem?.status === 'success' && latestItem.downloadUrl ? (
                <a
                  href={latestItem.downloadUrl}
                  download={latestItem.filename}
                  target={latestItem.downloadUrl.startsWith('http') ? '_blank' : undefined}
                  rel="noopener noreferrer"
                  className="font-label text-label-sm text-light-primary dark:text-dark-primary hover:underline shrink-0"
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
