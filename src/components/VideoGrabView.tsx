import React, { useState } from 'react';
import {
  ClipboardPaste,
  X,
  Download,
  CheckCircle2,
  AlertTriangle,
  Loader2,
  ExternalLink,
  Music,
  Film,
  Link2,
} from 'lucide-react';
import { TopBar } from './TopBar';
import { VideoGrabItem, WorkKitSettings } from '../types';
import { formatBytes } from '../utils/media';

interface VideoGrabViewProps {
  onBack: () => void;
  settings: WorkKitSettings;
  queue: VideoGrabItem[];
  setQueue: React.Dispatch<React.SetStateAction<VideoGrabItem[]>>;
  onTaskStateChange: (running: boolean) => void;
}

interface InspectResult {
  sourceType: 'youtube' | 'social' | 'direct';
  title: string;
  author: string;
  thumbnailUrl: string | null;
  contentType: string;
  contentLength: number | null;
  directDownloadable: boolean;
  filename: string;
}

const SAMPLE_DIRECT_URL = 'https://interactive-examples.mdn.mozilla.net/media/cc0-videos/flower.mp4';

export const VideoGrabView: React.FC<VideoGrabViewProps> = ({
  onBack,
  settings,
  queue,
  setQueue,
  onTaskStateChange,
}) => {
  const [urlInput, setUrlInput] = useState('');
  const [inspecting, setInspecting] = useState(false);
  const [inspectError, setInspectError] = useState<string | null>(null);
  const [inspected, setInspected] = useState<InspectResult | null>(null);
  const [selectedFormat, setSelectedFormat] = useState<'mp4' | 'mp3-192' | 'mp3-320' | 'original'>('mp4');
  const [logs, setLogs] = useState<string[]>([
    '[VideoGrab] Ready. Paste a YouTube, social, or direct .mp4/.webm URL.',
  ]);

  const appendLog = (msg: string) => {
    const time = new Date().toLocaleTimeString('en-US', { hour12: false });
    setLogs((prev) => [`[${time}] ${msg}`, ...prev].slice(0, 25));
  };

  const detectClientSource = (raw: string): 'youtube' | 'social' | 'direct' | null => {
    try {
      const u = new URL(raw.trim());
      const host = u.hostname.toLowerCase();
      if (host.includes('youtube.com') || host.includes('youtu.be')) return 'youtube';
      if (
        host.includes('tiktok.com') ||
        host.includes('instagram.com') ||
        host.includes('x.com') ||
        host.includes('twitter.com') ||
        host.includes('vimeo.com')
      ) {
        return 'social';
      }
      return 'direct';
    } catch {
      return null;
    }
  };

  const handlePaste = async () => {
    try {
      const text = await navigator.clipboard.readText();
      if (text) {
        setUrlInput(text.trim());
        void inspectUrl(text.trim());
      }
    } catch {
      appendLog('Clipboard read permission denied by browser. Paste manually with Ctrl/Cmd+V.');
    }
  };

  const inspectUrl = async (targetUrl: string) => {
    const cleaned = targetUrl.trim();
    if (!cleaned) {
      setInspected(null);
      setInspectError(null);
      return;
    }

    setInspecting(true);
    setInspectError(null);
    appendLog(`Inspecting URL: ${cleaned}`);

    try {
      const resp = await fetch('/api/videograb/inspect', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ url: cleaned }),
      });

      const data = await resp.json();
      if (!resp.ok) {
        throw new Error(data.error || `HTTP ${resp.status}`);
      }

      const result = data as InspectResult;
      setInspected(result);
      setSelectedFormat(result.sourceType === 'youtube' ? 'mp4' : 'original');
      appendLog(
        `Detected [${result.sourceType.toUpperCase()}] "${result.title}" (${result.contentType}${
          result.contentLength ? `, ${formatBytes(result.contentLength)}` : ''
        })`
      );
    } catch (err) {
      const msg = err instanceof Error ? err.message : 'Failed to inspect URL';
      setInspectError(msg);
      setInspected(null);
      appendLog(`Inspect error: ${msg}`);
    } finally {
      setInspecting(false);
    }
  };

  const handleDownload = async () => {
    const targetUrl = urlInput.trim();
    if (!targetUrl) return;

    let currentInfo = inspected;
    if (!currentInfo) {
      await inspectUrl(targetUrl);
      return;
    }

    const id = `${Date.now()}_${Math.random().toString(36).slice(2, 7)}`;
    const ext =
      selectedFormat === 'mp3-192' || selectedFormat === 'mp3-320'
        ? 'mp3'
        : currentInfo.filename.includes('.')
          ? currentInfo.filename.split('.').pop() || 'mp4'
          : 'mp4';

    const outFilename = currentInfo.filename.endsWith(`.${ext}`)
      ? currentInfo.filename
      : `${currentInfo.filename}.${ext}`;

    const newItem: VideoGrabItem = {
      id,
      url: targetUrl,
      title: currentInfo.title,
      sourceType: currentInfo.sourceType,
      format: selectedFormat,
      progress: 5,
      sizeLabel: currentInfo.contentLength ? formatBytes(currentInfo.contentLength) : 'Unknown',
      status: 'downloading',
      filename: outFilename,
      createdAt: new Date().toLocaleTimeString('en-US', { hour12: false }),
    };

    setQueue((prev) => [newItem, ...prev]);
    onTaskStateChange(true);
    appendLog(`Starting download: ${outFilename} (${selectedFormat.toUpperCase()})`);

    if (currentInfo.sourceType === 'direct' || currentInfo.directDownloadable) {
      try {
        const proxyUrl = `/api/videograb/proxy?url=${encodeURIComponent(targetUrl)}&filename=${encodeURIComponent(outFilename)}`;
        const response = await fetch(proxyUrl);
        if (!response.ok) {
          const errBody = await response.json().catch(() => ({}));
          throw new Error(errBody.error || `HTTP ${response.status} ${response.statusText}`);
        }

        const total = Number(response.headers.get('content-length')) || currentInfo.contentLength || 0;
        const reader = response.body?.getReader();
        const chunks: BlobPart[] = [];
        let received = 0;

        if (reader) {
          while (true) {
            const { done, value } = await reader.read();
            if (done) break;
            if (value) {
              chunks.push(value);
              received += value.length;
              const pct = total > 0 ? Math.min(99, Math.round((received / total) * 100)) : 65;
              setQueue((prev) =>
                prev.map((item) =>
                  item.id === id
                    ? { ...item, progress: pct, sizeLabel: formatBytes(received) }
                    : item
                )
              );
            }
          }
        }

        const blob = new Blob(chunks, {
          type: response.headers.get('content-type') || 'video/mp4',
        });
        const blobUrl = URL.createObjectURL(blob);

        setQueue((prev) =>
          prev.map((item) =>
            item.id === id
              ? {
                  ...item,
                  progress: 100,
                  status: 'success',
                  sizeLabel: formatBytes(blob.size),
                  downloadUrl: blobUrl,
                }
              : item
          )
        );
        appendLog(`Completed: ${outFilename} (${formatBytes(blob.size)}) -> ${settings.videoOutputDir}`);
      } catch (err) {
        const msg = err instanceof Error ? err.message : 'Download stream interrupted';
        setQueue((prev) =>
          prev.map((item) =>
            item.id === id
              ? {
                  ...item,
                  progress: 0,
                  status: 'failed',
                  errorMessage: msg,
                }
              : item
          )
        );
        appendLog(`Failed [${outFilename}]: ${msg}`);
      } finally {
        onTaskStateChange(false);
      }
      return;
    }

    // Protected YouTube/Social stream notice in web container without native yt-dlp
    setTimeout(() => {
      const technicalMsg =
        'HTTP 403 / Protected stream: Web container lacks native yt-dlp binary for YouTube/Social extraction. Use direct .mp4/.webm/.mp3 media links for live download.';
      setQueue((prev) =>
        prev.map((item) =>
          item.id === id
            ? {
                ...item,
                progress: 0,
                status: 'failed',
                errorMessage: technicalMsg,
              }
            : item
        )
      );
      appendLog(`Failed [${outFilename}]: ${technicalMsg}`);
      onTaskStateChange(false);
    }, 600);
  };

  const quickDetected = detectClientSource(urlInput);

  return (
    <div className="mx-auto flex min-h-screen w-full max-w-4xl flex-col bg-[#0F1115]">
      <TopBar
        title="VideoGrab"
        subtitle="MEDIA DOWNLOADER & AUDIO EXTRACTOR"
        onBack={onBack}
        onReset={() => {
          setUrlInput('');
          setInspected(null);
          setInspectError(null);
          setLogs(['[VideoGrab] Workspace reset.']);
        }}
      />

      <div className="flex flex-1 flex-col gap-4 p-4 sm:p-6">
        {/* ZONE 1: Input Area */}
        <section className="rounded-[12px] border border-[#2D323B] bg-[#181B20] p-4">
          <div className="mb-2 flex items-center justify-between">
            <label className="text-[12px] font-bold uppercase tracking-[0.08em] text-[#9CA3AF]">
              1. Media URL Input
            </label>
            <button
              type="button"
              onClick={() => {
                setUrlInput(SAMPLE_DIRECT_URL);
                void inspectUrl(SAMPLE_DIRECT_URL);
              }}
              className="font-mono text-[11px] text-[#3B82F6] hover:underline"
            >
              Load Sample .MP4
            </button>
          </div>

          <div className="flex flex-col gap-2 sm:flex-row">
            <div className="relative flex-1">
              <input
                type="url"
                value={urlInput}
                onChange={(e) => setUrlInput(e.target.value)}
                onKeyDown={(e) => {
                  if (e.key === 'Enter') void inspectUrl(urlInput);
                }}
                placeholder="https://example.com/video.mp4 or YouTube URL..."
                className="h-11 w-full rounded-lg border border-[#2D323B] bg-[#0F1115] pl-3 pr-20 font-mono text-[13px] text-[#F3F4F6] placeholder-[#9CA3AF]/50 focus:border-[#3B82F6] focus:outline-none"
              />
              <div className="absolute right-2 top-1/2 flex -translate-y-1/2 items-center gap-1">
                {urlInput && (
                  <button
                    type="button"
                    onClick={() => {
                      setUrlInput('');
                      setInspected(null);
                      setInspectError(null);
                    }}
                    title="Clear URL"
                    className="rounded p-1.5 text-[#9CA3AF] hover:bg-[#22262E] hover:text-[#F3F4F6]"
                  >
                    <X className="h-4 w-4" />
                  </button>
                )}
                <button
                  type="button"
                  onClick={handlePaste}
                  title="Paste from clipboard"
                  className="flex items-center gap-1 rounded border border-[#2D323B] bg-[#181B20] px-2 py-1 text-[11px] font-medium text-[#F3F4F6] hover:border-[#3B82F6]"
                >
                  <ClipboardPaste className="h-3.5 w-3.5" />
                  Paste
                </button>
              </div>
            </div>

            <button
              type="button"
              disabled={!urlInput.trim() || inspecting}
              onClick={() => inspectUrl(urlInput)}
              className="flex h-11 items-center justify-center gap-2 rounded-lg border border-[#2D323B] bg-[#22262E] px-4 text-[13px] font-medium text-[#F3F4F6] transition-colors hover:border-[#3B82F6] disabled:opacity-40"
            >
              {inspecting ? <Loader2 className="h-4 w-4 animate-spin" /> : <Link2 className="h-4 w-4" />}
              Inspect
            </button>
          </div>

          {quickDetected && (
            <div className="mt-2.5 flex items-center gap-2 font-mono text-[11px] text-[#9CA3AF]">
              <span>SOURCE DETECTED:</span>
              <span className="rounded border border-[#2D323B] bg-[#0F1115] px-2 py-0.5 uppercase text-[#F3F4F6]">
                {quickDetected}
              </span>
            </div>
          )}

          {inspectError && (
            <div className="mt-3 flex items-center gap-2 rounded-lg border border-[#EF4444]/40 bg-[#EF4444]/10 px-3 py-2 font-mono text-[12px] text-[#EF4444]">
              <AlertTriangle className="h-4 w-4 shrink-0" />
              <span>{inspectError}</span>
            </div>
          )}
        </section>

        {/* ZONE 2: Configuration & Preview */}
        <section className="rounded-[12px] border border-[#2D323B] bg-[#181B20] p-4">
          <div className="mb-3 flex items-center justify-between">
            <span className="text-[12px] font-bold uppercase tracking-[0.08em] text-[#9CA3AF]">
              2. Format & Stream Preview
            </span>
            <span className="font-mono text-[11px] text-[#9CA3AF]">
              OUT:{' '}
              {selectedFormat.startsWith('mp3') ? settings.audioOutputDir : settings.videoOutputDir}
            </span>
          </div>

          {inspected ? (
            <div className="space-y-4">
              <div className="flex items-start gap-3 rounded-lg border border-[#2D323B] bg-[#0F1115] p-3">
                {inspected.thumbnailUrl ? (
                  <img
                    src={inspected.thumbnailUrl}
                    alt={inspected.title}
                    className="h-14 w-24 rounded border border-[#2D323B] object-cover"
                  />
                ) : (
                  <div className="flex h-14 w-20 shrink-0 items-center justify-center rounded border border-[#2D323B] bg-[#181B20] text-[#9CA3AF]">
                    <Film className="h-5 w-5" />
                  </div>
                )}
                <div className="min-w-0 flex-1">
                  <p className="truncate text-[14px] font-medium text-[#F3F4F6]">{inspected.title}</p>
                  <p className="mt-1 font-mono text-[11px] text-[#9CA3AF]">
                    {inspected.author} · {inspected.contentType} ·{' '}
                    {inspected.contentLength ? formatBytes(inspected.contentLength) : 'Stream size unknown'}
                  </p>
                </div>
              </div>

              {inspected.sourceType === 'youtube' ? (
                <div className="grid grid-cols-1 gap-2 sm:grid-cols-3">
                  <button
                    type="button"
                    onClick={() => setSelectedFormat('mp4')}
                    className={`flex items-center gap-2.5 rounded-lg border p-3 text-left transition-colors ${
                      selectedFormat === 'mp4'
                        ? 'border-[#3B82F6] bg-[#3B82F6]/10 text-[#F3F4F6]'
                        : 'border-[#2D323B] bg-[#0F1115] text-[#9CA3AF] hover:border-[#3D434F]'
                    }`}
                  >
                    <Film className="h-4 w-4 shrink-0" />
                    <div>
                      <div className="text-[13px] font-medium">Video (MP4)</div>
                      <div className="font-mono text-[11px] opacity-75">Best Resolution</div>
                    </div>
                  </button>

                  <button
                    type="button"
                    onClick={() => setSelectedFormat('mp3-192')}
                    className={`flex items-center gap-2.5 rounded-lg border p-3 text-left transition-colors ${
                      selectedFormat === 'mp3-192'
                        ? 'border-[#3B82F6] bg-[#3B82F6]/10 text-[#F3F4F6]'
                        : 'border-[#2D323B] bg-[#0F1115] text-[#9CA3AF] hover:border-[#3D434F]'
                    }`}
                  >
                    <Music className="h-4 w-4 shrink-0" />
                    <div>
                      <div className="text-[13px] font-medium">Audio (MP3)</div>
                      <div className="font-mono text-[11px] opacity-75">192 kbps</div>
                    </div>
                  </button>

                  <button
                    type="button"
                    onClick={() => setSelectedFormat('mp3-320')}
                    className={`flex items-center gap-2.5 rounded-lg border p-3 text-left transition-colors ${
                      selectedFormat === 'mp3-320'
                        ? 'border-[#3B82F6] bg-[#3B82F6]/10 text-[#F3F4F6]'
                        : 'border-[#2D323B] bg-[#0F1115] text-[#9CA3AF] hover:border-[#3D434F]'
                    }`}
                  >
                    <Music className="h-4 w-4 shrink-0" />
                    <div>
                      <div className="text-[13px] font-medium">Audio (MP3)</div>
                      <div className="font-mono text-[11px] opacity-75">320 kbps</div>
                    </div>
                  </button>
                </div>
              ) : (
                <div className="flex items-center justify-between rounded-lg border border-[#3B82F6]/40 bg-[#3B82F6]/10 px-3 py-2.5">
                  <div className="flex items-center gap-2 text-[13px] font-medium text-[#F3F4F6]">
                    <Film className="h-4 w-4 text-[#3B82F6]" />
                    Original Media Stream
                  </div>
                  <span className="font-mono text-[11px] text-[#9CA3AF]">{inspected.filename}</span>
                </div>
              )}
            </div>
          ) : (
            <div className="rounded-lg border border-dashed border-[#2D323B] bg-[#0F1115] p-6 text-center font-mono text-[12px] text-[#9CA3AF]">
              Enter a URL and click Inspect to detect stream format and metadata.
            </div>
          )}
        </section>

        {/* ZONE 3: Primary Action & Download Queue / Output Log */}
        <section className="flex flex-1 flex-col gap-3 rounded-[12px] border border-[#2D323B] bg-[#181B20] p-4">
          <button
            type="button"
            disabled={!urlInput.trim() || inspecting}
            onClick={handleDownload}
            className="flex h-12 w-full items-center justify-center gap-2 rounded-[8px] bg-[#3B82F6] text-[14px] font-medium text-white transition-colors hover:bg-[#2563EB] disabled:cursor-not-allowed disabled:opacity-40"
          >
            <Download className="h-4 w-4" />
            {inspected ? 'Download Media' : 'Inspect & Queue Media'}
          </button>

          {/* Active Queue */}
          <div>
            <div className="mb-2 flex items-center justify-between">
              <span className="text-[12px] font-bold uppercase tracking-[0.08em] text-[#9CA3AF]">
                Download Queue ({queue.length})
              </span>
              {queue.length > 0 && (
                <button
                  type="button"
                  onClick={() => setQueue([])}
                  className="font-mono text-[11px] text-[#9CA3AF] hover:text-[#F3F4F6]"
                >
                  Clear Queue
                </button>
              )}
            </div>

            {queue.length === 0 ? (
              <div className="rounded-lg border border-[#2D323B] bg-[#0F1115] px-3 py-4 text-center font-mono text-[12px] text-[#9CA3AF]">
                No active downloads in queue.
              </div>
            ) : (
              <div className="space-y-2">
                {queue.map((item) => (
                  <div
                    key={item.id}
                    className="rounded-lg border border-[#2D323B] bg-[#0F1115] p-3"
                  >
                    <div className="flex items-start justify-between gap-2">
                      <div className="min-w-0 flex-1">
                        <div className="flex items-center gap-2">
                          {item.status === 'success' && (
                            <CheckCircle2 className="h-4 w-4 shrink-0 text-[#10B981]" />
                          )}
                          {item.status === 'downloading' && (
                            <Loader2 className="h-4 w-4 shrink-0 animate-spin text-[#F59E0B]" />
                          )}
                          {item.status === 'failed' && (
                            <AlertTriangle className="h-4 w-4 shrink-0 text-[#EF4444]" />
                          )}
                          <span className="truncate text-[13px] font-medium text-[#F3F4F6]">
                            {item.filename}
                          </span>
                        </div>
                        <div className="mt-1 flex flex-wrap items-center gap-2 font-mono text-[11px] text-[#9CA3AF]">
                          <span>{item.format.toUpperCase()}</span>
                          <span>·</span>
                          <span>{item.sizeLabel}</span>
                          <span>·</span>
                          <span>{item.progress}%</span>
                        </div>
                      </div>

                      {item.status === 'success' && item.downloadUrl && (
                        <a
                          href={item.downloadUrl}
                          download={item.filename}
                          className="flex shrink-0 items-center gap-1 rounded border border-[#10B981]/40 bg-[#10B981]/10 px-2.5 py-1.5 font-mono text-[11px] font-medium text-[#10B981] hover:bg-[#10B981]/20"
                        >
                          <ExternalLink className="h-3.5 w-3.5" />
                          Save File
                        </a>
                      )}
                    </div>

                    {item.status === 'downloading' && (
                      <div className="mt-2 h-1.5 w-full overflow-hidden rounded-full bg-[#22262E]">
                        <div
                          className="h-full bg-[#F59E0B] transition-all duration-150"
                          style={{ width: `${item.progress}%` }}
                        />
                      </div>
                    )}

                    {item.status === 'failed' && item.errorMessage && (
                      <p className="mt-2 rounded border border-[#EF4444]/30 bg-[#EF4444]/5 px-2.5 py-1.5 font-mono text-[11px] text-[#EF4444]">
                        {item.errorMessage}
                      </p>
                    )}
                  </div>
                ))}
              </div>
            )}
          </div>

          {/* Technical Output Log */}
          <div className="mt-auto">
            <span className="mb-1.5 block text-[12px] font-bold uppercase tracking-[0.08em] text-[#9CA3AF]">
              Process Log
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
