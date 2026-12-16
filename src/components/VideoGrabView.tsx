import React, { useMemo, useRef, useState } from 'react';
import { Capacitor } from '@capacitor/core';
import { Clipboard } from '@capacitor/clipboard';
import { TopBar } from './TopBar';
import { AppLogEntry, RecentTaskSummary, VideoGrabItem, WorkKitSettings } from '../types';
import { formatBytes } from '../utils/media';
import {
  isNativeBridgeAvailable,
  NativeFormatOption,
  WorkKitNative,
} from '../utils/nativeBridge';

interface VideoGrabViewProps {
  onBack: () => void;
  settings: WorkKitSettings;
  queue: VideoGrabItem[];
  setQueue: React.Dispatch<React.SetStateAction<VideoGrabItem[]>>;
  onCancelTask: (taskId: string) => void;
  onTaskStateChange: (running: boolean) => void;
  onSyncDownloadItem?: (event: {
    id: string;
    action: 'start' | 'progress' | 'complete' | 'error';
    item?: VideoGrabItem;
    progress?: number;
    downloadedBytes?: number;
    totalBytes?: number;
    publicPath?: string;
    downloadUrl?: string;
    errorMessage?: string;
  }) => void;
  onOpenDownloadManager?: () => void;
  onAddLog: (module: AppLogEntry['module'], message: string, level?: AppLogEntry['level']) => void;
  onUpdateRecentTask: (summary: RecentTaskSummary) => void;
}

interface InspectInfo {
  url: string;
  sourceType: 'youtube' | 'social' | 'direct';
  title: string;
  author: string;
  durationSec?: number | null;
  contentType: string;
  contentLength: number | null;
  directDownloadable: boolean;
  filename: string;
  backendAvailable: boolean;
  formats: NativeFormatOption[];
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

function formatDurationBadge(sec?: number | null): string | null {
  if (!sec || !Number.isFinite(sec) || sec <= 0) return null;
  const total = Math.round(sec);
  const h = Math.floor(total / 3600);
  const m = Math.floor((total % 3600) / 60);
  const s = total % 60;
  if (h > 0) {
    return `${h}:${String(m).padStart(2, '0')}:${String(s).padStart(2, '0')}`;
  }
  return `${m}:${String(s).padStart(2, '0')}`;
}

function formatOptionSize(opt: NativeFormatOption): string {
  if (!opt.sizeBytes || opt.sizeBytes <= 0) return 'Size auto';
  const formatted = formatBytes(opt.sizeBytes);
  return opt.sizeEstimated ? `~${formatted}` : formatted;
}

export const VideoGrabView: React.FC<VideoGrabViewProps> = ({
  onBack,
  settings,
  queue,
  setQueue,
  onCancelTask,
  onSyncDownloadItem,
  onOpenDownloadManager,
  onAddLog,
  onUpdateRecentTask,
}) => {
  const inputRef = useRef<HTMLInputElement | null>(null);
  const queueRef = useRef<VideoGrabItem[]>(queue);
  queueRef.current = queue;

  const nativeAvailable = isNativeBridgeAvailable();
  const [urlInput, setUrlInput] = useState('');
  const [notice, setNotice] = useState<{ text: string; tone: 'warning' | 'error' } | null>(null);
  const [inspecting, setInspecting] = useState(false);
  const [inspected, setInspected] = useState<InspectInfo | null>(null);
  const [formatTab, setFormatTab] = useState<'mp4' | 'mp3'>('mp4');
  const [selectedFormatId, setSelectedFormatId] = useState<string>('');
  const [convertToMp3, setConvertToMp3] = useState<boolean>(nativeAvailable);
  const [submitting, setSubmitting] = useState(false);
  const [nativeYtDlpReady, setNativeYtDlpReady] = useState(false);

  React.useEffect(() => {
    if (!nativeAvailable) return;
    let mounted = true;
    void WorkKitNative.hasNativeExtractor()
      .then((res) => {
        if (mounted && res.available) {
          setNativeYtDlpReady(true);
        }
      })
      .catch(() => {});
    return () => {
      mounted = false;
    };
  }, [nativeAvailable]);

  const inspectWebSafely = async (cleaned: string): Promise<InspectInfo> => {
    const parsed = new URL(cleaned);
    const sourceType = detectClientSourceType(parsed);
    const apiBase = settings.apiBaseUrl ? settings.apiBaseUrl.replace(/\/$/, '') : '';

    try {
      const inspectResp = await fetch(`${apiBase}/api/videograb/inspect`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ url: cleaned }),
      });

      const data = await readJsonSafely<
        Omit<InspectInfo, 'backendAvailable' | 'url' | 'formats'> & { error?: string }
      >(inspectResp);
      if (data) {
        if (!inspectResp.ok) {
          throw new Error(data.error || `HTTP ${inspectResp.status}`);
        }
        const directSize = data.contentLength;
        return {
          ...data,
          url: cleaned,
          backendAvailable: true,
          formats: [
            {
              id: 'mp4_source',
              mode: 'mp4',
              label: 'Source Video (MP4)',
              quality: '1080p',
              detail: 'Direct Stream',
              ext: 'mp4',
              sizeBytes: directSize,
              sizeEstimated: !directSize,
            },
            {
              id: 'audio_source',
              mode: 'mp3',
              label: 'Audio Only (MP3)',
              quality: '192kbps MP3',
              detail: 'Audio Stream',
              ext: 'mp3',
              sizeBytes: directSize ? Math.round(directSize * 0.15) : null,
              sizeEstimated: true,
            },
          ],
        };
      }
    } catch (err) {
      if (err instanceof Error && err.message.startsWith('Invalid or restricted URL')) {
        throw err;
      }
    }

    const segment = parsed.pathname.split('/').filter(Boolean).pop() || 'workkit_media';
    let title = decodeURIComponent(segment);
    let author = parsed.hostname;

    if (sourceType === 'youtube') {
      title = `YouTube (${parsed.searchParams.get('v') || segment})`;
      author = 'YouTube';
      try {
        const oembed = await fetch(
          `https://www.youtube.com/oembed?url=${encodeURIComponent(cleaned)}&format=json`
        );
        if (oembed.ok) {
          const yt = await readJsonSafely<{ title?: string; author_name?: string }>(oembed);
          if (yt) {
            title = yt.title || title;
            author = yt.author_name || author;
          }
        }
      } catch {
        // Ignore oEmbed errors
      }
    } else if (sourceType === 'social') {
      title = `${parsed.hostname} Media`;
    }

    const safeName = (title || 'workkit_media').replace(/[^\w.-]+/g, '_').slice(0, 60);
    return {
      url: cleaned,
      sourceType,
      title,
      author,
      contentType: 'video/mp4',
      contentLength: null,
      directDownloadable: sourceType === 'direct',
      filename: safeName,
      backendAvailable: false,
      formats: [
        {
          id: 'mp4_1080',
          mode: 'mp4',
          label: '1080p FHD',
          quality: '1080p',
          detail: 'MP4 • H.264',
          ext: 'mp4',
          height: 1080,
          sizeBytes: null,
          sizeEstimated: true,
        },
        {
          id: 'mp4_720',
          mode: 'mp4',
          label: '720p HD',
          quality: '720p',
          detail: 'MP4 • H.264',
          ext: 'mp4',
          height: 720,
          sizeBytes: null,
          sizeEstimated: true,
        },
        {
          id: 'audio_128',
          mode: 'mp3',
          label: '128 kbps • M4A',
          quality: '128kbps M4A',
          detail: 'Audio • AAC',
          ext: 'm4a',
          abr: 128,
          sizeBytes: null,
          sizeEstimated: true,
        },
      ],
    };
  };

  const handleInspect = async (overrideUrl?: string) => {
    const cleaned = (overrideUrl ?? urlInput).trim();
    if (!cleaned || inspecting) return;

    let parsedUrl: URL;
    try {
      parsedUrl = new URL(cleaned);
      if (parsedUrl.protocol !== 'http:' && parsedUrl.protocol !== 'https:') {
        throw new Error('Invalid protocol');
      }
    } catch {
      setNotice({ text: 'URL tidak valid. Pastikan diawali dengan http:// atau https://', tone: 'error' });
      onAddLog('VideoGrab', 'Invalid URL format. Include http:// or https://', 'error');
      return;
    }

    setNotice(null);
    setInspecting(true);
    setInspected(null);

    try {
      let result: InspectInfo;
      if (isNativeBridgeAvailable()) {
        const nativeInfo = await WorkKitNative.inspectMedia({ url: cleaned });
        const formats: NativeFormatOption[] =
          nativeInfo.formats && nativeInfo.formats.length > 0
            ? nativeInfo.formats
            : [
                {
                  id: 'mp4_best',
                  mode: 'mp4',
                  label: 'Best Video (MP4)',
                  quality: '1080p',
                  detail: 'MP4 • Auto',
                  ext: 'mp4',
                  sizeBytes: nativeInfo.contentLength ?? null,
                  sizeEstimated: !nativeInfo.contentLength,
                },
                {
                  id: 'audio_best',
                  mode: 'mp3',
                  label: 'Best Audio (M4A)',
                  quality: '128kbps M4A',
                  detail: 'Audio • AAC',
                  ext: 'm4a',
                  sizeBytes: null,
                  sizeEstimated: true,
                },
              ];

        result = {
          url: cleaned,
          sourceType: detectClientSourceType(parsedUrl),
          title: nativeInfo.title || 'WorkKit Media',
          author: nativeInfo.author || parsedUrl.hostname,
          durationSec: nativeInfo.duration ?? null,
          contentType: 'video/mp4',
          contentLength: nativeInfo.contentLength ?? null,
          directDownloadable: false,
          filename: nativeInfo.filename || 'workkit_media',
          backendAvailable: true,
          formats,
        };
      } else {
        result = await inspectWebSafely(cleaned);
      }

      setInspected(result);
      const tabOptions = result.formats.filter((f) => f.mode === formatTab);
      if (tabOptions.length > 0) {
        setSelectedFormatId(tabOptions[0].id);
      } else if (result.formats.length > 0) {
        setFormatTab(result.formats[0].mode);
        setSelectedFormatId(result.formats[0].id);
      }
      onAddLog('VideoGrab', `Inspected ${result.title} (${result.formats.length} formats found)`, 'info');
    } catch (err) {
      const msg = err instanceof Error ? err.message : 'Failed to inspect URL formats';
      setNotice({ text: msg, tone: 'error' });
      onAddLog('VideoGrab', `Inspect failed: ${msg}`, 'error');
    } finally {
      setInspecting(false);
    }
  };

  const handlePaste = async () => {
    setNotice(null);

    const applyAndInspect = (rawText: string) => {
      const cleaned = rawText.trim();
      setUrlInput(cleaned);
      setInspected(null);
      onAddLog('VideoGrab', 'Pasted URL from clipboard', 'info');
      try {
        const u = new URL(cleaned);
        if (u.protocol === 'http:' || u.protocol === 'https:') {
          void handleInspect(cleaned);
        }
      } catch {
        // Ignore auto-inspect if clipboard text is not yet a valid URL
      }
    };

    try {
      const result = await Clipboard.read();
      if (result.value && result.value.trim()) {
        applyAndInspect(result.value);
        return;
      }
    } catch {
      // Fallback to browser navigator.clipboard
    }

    try {
      if (navigator.clipboard && typeof navigator.clipboard.readText === 'function') {
        const text = await navigator.clipboard.readText();
        if (text && text.trim()) {
          applyAndInspect(text);
          return;
        }
      }
    } catch {
      // Blocked in restricted iframe/WebView
    }

    inputRef.current?.focus();
    setNotice({
      text: 'Clipboard kosong atau diblokir oleh browser/WebView. Tempel manual lalu tekan Periksa URL.',
      tone: 'warning',
    });
    onAddLog('VideoGrab', 'Clipboard read unavailable; awaiting manual paste', 'warning');
  };

  const filteredFormats = useMemo(() => {
    if (!inspected) return [];
    return inspected.formats.filter((f) => f.mode === formatTab);
  }, [inspected, formatTab]);

  const selectedOption = useMemo(() => {
    if (!filteredFormats.length) return null;
    return filteredFormats.find((f) => f.id === selectedFormatId) || filteredFormats[0];
  }, [filteredFormats, selectedFormatId]);

  const handleFormatSwitch = (next: 'mp4' | 'mp3') => {
    setFormatTab(next);
    if (inspected) {
      const list = inspected.formats.filter((f) => f.mode === next);
      if (list.length > 0) {
        setSelectedFormatId(list[0].id);
      }
    }
  };

  const handleDownload = async () => {
    if (!inspected || !selectedOption || submitting) return;

    const cleaned = inspected.url;
    setNotice(null);
    setSubmitting(true);

    const willConvertMp3 = nativeAvailable && selectedOption.mode === 'mp3' && convertToMp3;
    const mp3TargetKbps = selectedOption.abr && selectedOption.abr >= 96 ? 192 : 128;
    const qualityDisplay = willConvertMp3 ? `${selectedOption.label} → MP3` : selectedOption.label;

    onUpdateRecentTask({ label: `Downloading ${qualityDisplay}`, status: 'running' });

    const id = `${Date.now()}_${Math.random().toString(36).slice(2, 6)}`;
    const selectedFmt: VideoGrabItem['format'] =
      selectedOption.mode === 'mp3'
        ? selectedOption.abr && selectedOption.abr <= 192
          ? 'mp3-192'
          : 'mp3-320'
        : 'mp4';

    const ext = willConvertMp3
      ? 'mp3'
      : selectedOption.ext || (selectedOption.mode === 'mp3' ? 'm4a' : 'mp4');
    const initialName = `${(inspected.filename || 'workkit_media').replace(/\.[^.]+$/, '')}.${ext}`;

    const item: VideoGrabItem = {
      id,
      url: cleaned,
      title: inspected.title || initialName,
      sourceType: inspected.sourceType,
      format: selectedFmt,
      quality: qualityDisplay,
      progress: 1,
      sizeLabel: selectedOption.sizeBytes ? formatOptionSize(selectedOption) : 'Downloading...',
      status: 'downloading',
      filename: initialName,
      createdAt: new Date().toLocaleTimeString('en-US', { hour12: false }),
    };

    setQueue((prev) => [item, ...prev]);
    onSyncDownloadItem?.({
      id,
      action: 'start',
      item,
      totalBytes: selectedOption.sizeBytes ?? undefined,
    });

    // 1. On-device Chaquopy Python yt-dlp extractor + Foreground Service (Android APK)
    if (nativeAvailable) {
      try {
        onAddLog('VideoGrab', `Starting ${qualityDisplay}: ${inspected.title}`, 'info');
        setSubmitting(false);

        const dlResult = await WorkKitNative.downloadMedia({
          url: cleaned,
          mode: selectedOption.mode,
          quality: selectedOption.quality,
          taskId: id,
          targetDir: selectedOption.mode === 'mp3' ? settings.audioOutputDir : settings.videoOutputDir,
          title: inspected.title || initialName,
          formatId: selectedOption.formatId || '',
          convertToMp3: willConvertMp3,
          audioBitrate: mp3TargetKbps,
        });

        const finalSize = formatBytes(dlResult.sizeBytes);
        const localWebUrl = Capacitor.convertFileSrc(dlResult.filePath);
        const existing = queueRef.current.find((x) => x.id === id);
        const alreadyDone = existing?.status === 'success';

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
        onSyncDownloadItem?.({
          id,
          action: 'complete',
          progress: 100,
          downloadedBytes: dlResult.sizeBytes,
          totalBytes: dlResult.sizeBytes,
          publicPath: dlResult.publicPath,
          downloadUrl: localWebUrl,
        });
        if (!alreadyDone) {
          onAddLog('VideoGrab', `Saved to ${dlResult.publicPath} (${finalSize})`, 'success');
          onUpdateRecentTask({
            label: dlResult.filename,
            sizeLabel: finalSize,
            status: 'success',
          });
        }
      } catch (nativeErr) {
        const msg = nativeErr instanceof Error ? nativeErr.message : 'On-device yt-dlp extraction failed';
        const cancelled = msg === 'Dibatalkan oleh pengguna';
        const existing = queueRef.current.find((x) => x.id === id);
        const alreadyHandled = existing?.status === 'failed';

        setQueue((prev) =>
          prev.map((q) =>
            q.id === id
              ? {
                  ...q,
                  progress: 0,
                  status: 'failed',
                  sizeLabel: cancelled ? 'Dibatalkan' : 'Failed',
                  errorMessage: msg,
                }
              : q
          )
        );
        onSyncDownloadItem?.({ id, action: 'error', errorMessage: msg });
        if (!alreadyHandled) {
          onAddLog('VideoGrab', cancelled ? `Cancelled: ${initialName}` : `yt-dlp error: ${msg}`, cancelled ? 'warning' : 'error');
          onUpdateRecentTask({ label: cancelled ? 'Download cancelled' : 'Extraction failed', status: 'error' });
        }
      } finally {
        setSubmitting(false);
      }
      return;
    }

    // 2. Web / Backend Proxy fallback
    try {
      if (inspected.sourceType === 'direct' || inspected.directDownloadable) {
        const apiBase = settings.apiBaseUrl ? settings.apiBaseUrl.replace(/\/$/, '') : '';
        const fetchTarget = inspected.backendAvailable
          ? `${apiBase}/api/videograb/proxy?url=${encodeURIComponent(cleaned)}&filename=${encodeURIComponent(initialName)}`
          : cleaned;

        try {
          const resp = await fetch(fetchTarget);
          const respCt = resp.headers.get('content-type') || '';

          if (!resp.ok || (inspected.backendAvailable && respCt.includes('text/html'))) {
            throw new Error(`HTTP ${resp.status} ${resp.statusText}`.trim());
          }

          const total = Number(resp.headers.get('content-length')) || inspected.contentLength || 0;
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
                onSyncDownloadItem?.({
                  id,
                  action: 'progress',
                  progress: pct,
                  downloadedBytes: received,
                  totalBytes: total,
                });
              }
            }
          } else {
            const buf = await resp.arrayBuffer();
            chunks.push(buf);
          }

          const blob = new Blob(chunks, {
            type: respCt || (selectedOption.mode === 'mp3' ? 'audio/mpeg' : 'video/mp4'),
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
          onSyncDownloadItem?.({
            id,
            action: 'complete',
            progress: 100,
            downloadedBytes: blob.size,
            totalBytes: blob.size,
            downloadUrl,
          });
          onAddLog('VideoGrab', `Completed ${initialName} (${finalSize})`, 'success');
          onUpdateRecentTask({
            label: `${selectedOption.label} downloaded`,
            sizeLabel: finalSize,
            status: 'success',
          });
        } catch (directErr) {
          if (!inspected.backendAvailable) {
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
            onSyncDownloadItem?.({
              id,
              action: 'complete',
              progress: 100,
              downloadUrl: cleaned,
            });
            onAddLog(
              'VideoGrab',
              `CORS restricted in-app buffering; use Save File to open direct link (${initialName})`,
              'warning'
            );
            onUpdateRecentTask({ label: 'Direct link ready', status: 'success' });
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
        onSyncDownloadItem?.({ id, action: 'error', errorMessage: errMsg });
        onAddLog('VideoGrab', `Failed ${initialName}: ${errMsg}`, 'error');
        onUpdateRecentTask({ label: 'Stream extraction blocked', status: 'error' });
      }
    } catch (err) {
      const msg = err instanceof Error ? err.message : 'Download failed';
      setQueue((prev) =>
        prev.map((q) =>
          q.id === id ? { ...q, progress: 0, status: 'failed', sizeLabel: 'Failed', errorMessage: msg } : q
        )
      );
      onSyncDownloadItem?.({ id, action: 'error', errorMessage: msg });
      onAddLog('VideoGrab', msg, 'error');
      onUpdateRecentTask({ label: 'Download failed', status: 'error' });
    } finally {
      setSubmitting(false);
    }
  };

  const latestItem = queue[0] || null;
  const activeCount = queue.filter((q) => q.status === 'downloading' || q.status === 'queued').length;
  const needsReinspect = Boolean(urlInput.trim()) && inspected?.url !== urlInput.trim();
  const durationBadge = formatDurationBadge(inspected?.durationSec);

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

      <main className="flex-1 px-page-margin py-gutter-lg flex flex-col gap-gutter-lg">
        {/* Zone 1: URL Input + Inspect Action */}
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
                const next = e.target.value;
                setNotice(null);
                setUrlInput(next);
                if (inspected && inspected.url !== next.trim()) {
                  setInspected(null);
                }
              }}
              placeholder="Paste video or YouTube URL..."
              className="w-full bg-transparent border-0 p-0 font-mono text-mono-md text-light-on-surface dark:text-dark-on-surface placeholder:text-light-on-surface-variant dark:placeholder:text-dark-on-surface-variant focus:ring-0 focus:outline-none"
            />
            {urlInput && (
              <button
                type="button"
                onClick={() => {
                  setUrlInput('');
                  setInspected(null);
                  setNotice(null);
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

          <button
            type="button"
            disabled={!urlInput.trim() || inspecting}
            onClick={() => void handleInspect()}
            className="w-full inline-flex items-center justify-center gap-gutter-xs min-h-[42px] px-gutter-md py-gutter-xs rounded bg-light-secondary-container dark:bg-dark-secondary-container border border-light-outline-variant dark:border-dark-outline-variant text-light-on-secondary-container dark:text-dark-on-secondary-container font-label text-label-lg hover:opacity-90 disabled:opacity-40 transition-colors duration-100"
          >
            <span className="material-symbols-outlined text-[18px]" aria-hidden="true">
              {inspecting ? 'hourglass_top' : 'manage_search'}
            </span>
            <span>
              {inspecting
                ? 'Memeriksa kualitas & ukuran file...'
                : needsReinspect
                  ? 'Periksa URL & Cek Kualitas'
                  : 'Periksa Ulang URL'}
            </span>
          </button>

          {notice && (
            <p
              className={`font-mono text-mono-sm text-pretty ${
                notice.tone === 'error'
                  ? 'text-light-error dark:text-dark-error'
                  : 'text-light-warning dark:text-dark-warning'
              }`}
            >
              {notice.text}
            </p>
          )}
        </section>

        {/* Zone 2: Discovered Media Info + Quality & File Size Picker */}
        {inspected ? (
          <section aria-label="Available formats and sizes" className="flex flex-col gap-gutter-md">
            <article className="bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant dark:border-dark-outline-variant rounded-md p-gutter-md flex flex-col gap-gutter-xs">
              <div className="flex items-start justify-between gap-gutter-sm">
                <h2 className="font-title text-title-md text-light-on-surface dark:text-dark-on-surface line-clamp-2">
                  {inspected.title}
                </h2>
                {durationBadge && (
                  <span className="px-gutter-xs py-0.5 rounded bg-light-surface-container dark:bg-dark-surface-container font-mono text-mono-sm text-light-primary dark:text-dark-primary tabular-nums shrink-0">
                    {durationBadge}
                  </span>
                )}
              </div>
              <span className="font-mono text-mono-sm text-light-on-surface-variant dark:text-dark-on-surface-variant truncate">
                {inspected.author}
              </span>
            </article>

            <div className="flex flex-col gap-gutter-xs">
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
                  className={`min-h-[38px] px-gutter-sm py-gutter-xs rounded-sm font-label text-label-lg transition-colors duration-100 ${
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
                  className={`min-h-[38px] px-gutter-sm py-gutter-xs rounded-sm font-label text-label-lg transition-colors duration-100 ${
                    formatTab === 'mp3'
                      ? 'bg-light-primary-container dark:bg-dark-primary-container text-light-on-primary-container dark:text-dark-on-primary-container'
                      : 'bg-transparent text-light-on-surface-variant dark:text-dark-on-surface-variant hover:text-light-on-surface dark:hover:text-dark-on-surface'
                  }`}
                >
                  Audio Only
                </button>
              </div>
            </div>

            {formatTab === 'mp3' && nativeAvailable && (
              <button
                type="button"
                role="switch"
                aria-checked={convertToMp3}
                onClick={() => setConvertToMp3((v) => !v)}
                className={`w-full flex items-center justify-between gap-gutter-sm px-gutter-md py-gutter-sm rounded border text-left transition-colors duration-100 ${
                  convertToMp3
                    ? 'bg-light-secondary-container dark:bg-dark-secondary-container border-light-primary dark:border-dark-primary'
                    : 'bg-light-surface-container-low dark:bg-dark-surface-container-low border-light-outline-variant dark:border-dark-outline-variant'
                }`}
              >
                <div className="flex items-center gap-gutter-sm min-w-0">
                  <span
                    className={`material-symbols-outlined text-[18px] shrink-0 ${
                      convertToMp3
                        ? 'text-light-primary dark:text-dark-primary'
                        : 'text-light-on-surface-variant dark:text-dark-on-surface-variant'
                    }`}
                    aria-hidden="true"
                  >
                    {convertToMp3 ? 'check_box' : 'check_box_outline_blank'}
                  </span>
                  <div className="flex flex-col min-w-0">
                    <span className="font-label text-label-lg text-light-on-surface dark:text-dark-on-surface">
                      Konversi ke MP3 (.mp3)
                    </span>
                    <span className="font-mono text-mono-sm text-light-on-surface-variant dark:text-dark-on-surface-variant">
                      {convertToMp3
                        ? 'Otomatis ubah M4A/WEBM ke .mp3 via FFmpeg'
                        : 'Simpan format asli (M4A / WEBM) tanpa konversi'}
                    </span>
                  </div>
                </div>
                <span className="font-mono text-mono-sm text-light-primary dark:text-dark-primary shrink-0">
                  {convertToMp3 ? 'MP3 ON' : 'ASLI'}
                </span>
              </button>
            )}

            <div className="flex flex-col gap-gutter-xs">
              <span className="font-label text-label-sm uppercase text-light-on-surface-variant dark:text-dark-on-surface-variant">
                Pilih Kualitas &amp; Ukuran File
              </span>
              <div className="flex flex-col gap-gutter-xs" role="radiogroup" aria-label="Available qualities">
                {filteredFormats.map((opt) => {
                  const checked = selectedOption?.id === opt.id;
                  return (
                    <button
                      key={opt.id}
                      type="button"
                      role="radio"
                      aria-checked={checked}
                      onClick={() => setSelectedFormatId(opt.id)}
                      className={`w-full flex items-center justify-between gap-gutter-sm px-gutter-md py-gutter-sm rounded border text-left transition-colors duration-100 ${
                        checked
                          ? 'bg-light-secondary-container dark:bg-dark-secondary-container border-light-primary dark:border-dark-primary text-light-on-surface dark:text-dark-on-surface'
                          : 'bg-light-surface-container-low dark:bg-dark-surface-container-low border-light-outline-variant dark:border-dark-outline-variant text-light-on-surface-variant dark:text-dark-on-surface-variant hover:text-light-on-surface dark:hover:text-dark-on-surface'
                      }`}
                    >
                      <div className="flex items-center gap-gutter-sm min-w-0">
                        <span
                          className={`material-symbols-outlined text-[18px] shrink-0 ${
                            checked
                              ? 'text-light-primary dark:text-dark-primary'
                              : 'text-light-on-surface-variant dark:text-dark-on-surface-variant'
                          }`}
                          aria-hidden="true"
                        >
                          {checked ? 'radio_button_checked' : 'radio_button_unchecked'}
                        </span>
                        <div className="flex flex-col min-w-0">
                          <span className="font-label text-label-lg text-light-on-surface dark:text-dark-on-surface truncate">
                            {opt.label}
                          </span>
                          <span className="font-mono text-mono-sm text-light-on-surface-variant dark:text-dark-on-surface-variant truncate">
                            {opt.detail}
                            {nativeAvailable && opt.mode === 'mp3' && convertToMp3 ? ' → MP3' : ''}
                          </span>
                        </div>
                      </div>
                      <span className="font-mono text-mono-sm text-light-primary dark:text-dark-primary tabular-nums shrink-0">
                        {formatOptionSize(opt)}
                      </span>
                    </button>
                  );
                })}
              </div>
            </div>
          </section>
        ) : (
          <section
            aria-label="Inspection prompt"
            className="bg-light-surface-container-low dark:bg-dark-surface-container-low border border-dashed border-light-outline-variant dark:border-dark-outline-variant rounded-md p-gutter-lg flex flex-col items-center justify-center text-center gap-gutter-xs"
          >
            <span
              className="material-symbols-outlined text-[24px] text-light-primary dark:text-dark-primary"
              aria-hidden="true"
            >
              {inspecting ? 'downloading' : 'tune'}
            </span>
            <p className="font-body text-body-sm text-light-on-surface-variant dark:text-dark-on-surface-variant text-pretty">
              {inspecting
                ? 'Sedang mengambil daftar resolusi, format audio, dan ukuran file...'
                : 'Tempel atau masukkan URL lalu tekan Periksa URL untuk melihat daftar kualitas dan ukuran file yang tersedia.'}
            </p>
          </section>
        )}

        {/* Zone 3: Primary Download Action & Progress Card */}
        <section aria-label="Download action and progress" className="flex flex-col gap-gutter-lg mt-auto">
          <button
            type="button"
            disabled={!inspected || !selectedOption || inspecting || submitting}
            onClick={handleDownload}
            className="w-full inline-flex items-center justify-center gap-gutter-sm min-h-[48px] px-gutter-lg py-gutter-md rounded bg-light-primary dark:bg-dark-primary text-light-on-primary dark:text-dark-on-primary font-label text-label-lg hover:opacity-90 active:opacity-80 disabled:opacity-40 focus-visible:outline focus-visible:outline-2 focus-visible:outline-light-primary dark:focus-visible:outline-dark-primary transition-colors duration-100"
          >
            <span className="material-symbols-outlined text-[20px]" aria-hidden="true">
              download
            </span>
            <span>
              {submitting
                ? 'Memulai download...'
                : selectedOption
                  ? `Download ${
                      nativeAvailable && selectedOption.mode === 'mp3' && convertToMp3
                        ? 'MP3'
                        : selectedOption.label
                    } (${formatOptionSize(selectedOption)})`
                  : 'Pilih Kualitas untuk Download'}
            </span>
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
                        ? latestItem.sizeLabel === 'Dibatalkan'
                          ? 'Download dibatalkan'
                          : 'Extraction failed'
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
                {activeCount > 1 ? ` • ${activeCount} aktif` : ''}
              </span>
              <div className="flex items-center gap-gutter-xs shrink-0">
                {onOpenDownloadManager && (
                  <button
                    type="button"
                    onClick={onOpenDownloadManager}
                    className="font-label text-label-sm text-light-primary dark:text-dark-primary hover:underline whitespace-nowrap"
                  >
                    Download Manager
                  </button>
                )}
                {latestItem?.status === 'downloading' || latestItem?.status === 'queued' ? (
                  <button
                    type="button"
                    onClick={() => onCancelTask(latestItem.id)}
                    className="inline-flex items-center gap-1 px-gutter-sm py-1 rounded bg-light-error-container dark:bg-dark-error-container text-light-on-error-container dark:text-dark-on-error-container font-label text-label-sm hover:opacity-90 shrink-0"
                  >
                    <span className="material-symbols-outlined text-[14px]" aria-hidden="true">
                      cancel
                    </span>
                    <span>Batalkan</span>
                  </button>
                ) : latestItem?.status === 'success' && latestItem.downloadUrl ? (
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
            </div>
          </article>
        </section>
      </main>
    </div>
  );
};
