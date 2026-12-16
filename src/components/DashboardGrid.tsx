import React from 'react';
import {
  ActiveTaskMap,
  AppLogEntry,
  DownloadManagerItem,
  HomeTab,
  MediaQueueItem,
  RecentTaskSummary,
  ToolId,
  VideoGrabItem,
} from '../types';
import { formatBytes } from '../utils/media';

interface DashboardGridProps {
  activeTab: HomeTab;
  onChangeTab: (tab: HomeTab) => void;
  onSelectTool: (tool: ToolId) => void;
  onOpenSettings: () => void;
  isDark: boolean;
  onToggleTheme: () => void;
  activeTasks: ActiveTaskMap;
  compressorProgress?: number;
  editorProgress?: number;
  videoGrabProgress?: number;
  downloadManagerProgress?: number;
  recentTask: RecentTaskSummary;
  queue: VideoGrabItem[];
  mediaQueue: MediaQueueItem[];
  downloadQueue: DownloadManagerItem[];
  onCancelQueueTask: (id: string) => void;
  onCancelMediaTask: (id: string) => void;
  onPauseDownloadTask: (id: string) => void;
  onResumeDownloadTask: (id: string) => void;
  onCancelDownloadTask: (id: string) => void;
  onRemoveDownloadTask: (id: string) => void;
  onRemoveQueueTask: (id: string) => void;
  onRemoveMediaTask: (id: string) => void;
  onClearQueue: () => void;
  logs: AppLogEntry[];
  onClearLogs: () => void;
}

interface ToolCardDef {
  id: ToolId;
  category: 'media' | 'api';
  title: string;
  description: string;
  icon: string;
  badgeText: string;
  badgeVariant: 'success' | 'accent' | 'neutral' | 'warning';
  iconTinted?: boolean;
}

const TOOLS: ToolCardDef[] = [
  {
    id: 'smart-browser',
    category: 'media',
    title: 'Smart Browser',
    description: 'AdBlock, YT PiP & Video Sniffer',
    icon: 'language',
    badgeText: 'Shield',
    badgeVariant: 'success',
    iconTinted: true,
  },
  {
    id: 'videograb',
    category: 'media',
    title: 'VideoGrab',
    description: 'URL download & YT to MP3',
    icon: 'download',
    badgeText: 'Ready',
    badgeVariant: 'accent',
    iconTinted: true,
  },
  {
    id: 'compressor',
    category: 'media',
    title: 'Video Compressor',
    description: 'Optimum size, quality kept',
    icon: 'compress',
    badgeText: 'Local',
    badgeVariant: 'neutral',
  },
  {
    id: 'editor',
    category: 'media',
    title: 'Video Editor',
    description: 'Trim & merge clips',
    icon: 'content_cut',
    badgeText: 'Local',
    badgeVariant: 'neutral',
  },
  {
    id: 'health-api',
    category: 'api',
    title: 'SATUSEHAT & BPJS',
    description: 'FHIR R4 Postman & VClaim API',
    icon: 'medical_services',
    badgeText: 'FHIR / JKN',
    badgeVariant: 'success',
    iconTinted: true,
  },
  {
    id: 'download-manager',
    category: 'api',
    title: 'Download Manager',
    description: 'Multi-thread, Pause/Resume & Torrent',
    icon: 'downloading',
    badgeText: 'Active',
    badgeVariant: 'accent',
    iconTinted: true,
  },
];

export const DashboardGrid: React.FC<DashboardGridProps> = ({
  activeTab,
  onChangeTab,
  onSelectTool,
  onOpenSettings,
  isDark,
  onToggleTheme,
  activeTasks,
  compressorProgress,
  editorProgress,
  videoGrabProgress,
  downloadManagerProgress,
  recentTask,
  queue,
  mediaQueue,
  downloadQueue,
  onCancelQueueTask,
  onCancelMediaTask,
  onPauseDownloadTask,
  onResumeDownloadTask,
  onCancelDownloadTask,
  onRemoveDownloadTask,
  onRemoveQueueTask,
  onRemoveMediaTask,
  onClearQueue,
  logs,
  onClearLogs,
}) => {
  const linkedVgIds = new Set(
    downloadQueue.map((d) => d.linkedVideoGrabId).filter((v): v is string => Boolean(v))
  );
  const unlinkedVideoGrabQueue = queue.filter((q) => !linkedVgIds.has(q.id));
  const runningQueueCount =
    unlinkedVideoGrabQueue.filter((i) => i.status === 'queued' || i.status === 'downloading')
      .length +
    mediaQueue.filter((i) => i.status === 'running').length +
    downloadQueue.filter(
      (i) => i.status === 'downloading' || i.status === 'connecting' || i.status === 'queued'
    ).length;
  const totalQueueCount =
    unlinkedVideoGrabQueue.length + mediaQueue.length + downloadQueue.length;

  const mediaTools = TOOLS.filter((t) => t.category === 'media');
  const apiTools = TOOLS.filter((t) => t.category === 'api');

  const renderToolCard = (tool: ToolCardDef) => {
    const isRunning = activeTasks[tool.id];
    const badgeClasses = isRunning
      ? 'bg-light-warning-container dark:bg-dark-warning-container text-light-on-warning-container dark:text-dark-on-warning-container'
      : tool.badgeVariant === 'success'
        ? 'bg-light-success-container dark:bg-dark-success-container text-light-on-success-container dark:text-dark-on-success-container'
        : tool.badgeVariant === 'accent'
          ? 'bg-light-secondary-container dark:bg-dark-secondary-container text-light-on-secondary-container dark:text-dark-on-secondary-container'
          : tool.badgeVariant === 'warning'
            ? 'bg-light-warning-container dark:bg-dark-warning-container text-light-on-warning-container dark:text-dark-on-warning-container'
            : 'bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant text-light-on-surface-variant dark:text-dark-on-surface-variant';

    return (
      <button
        key={tool.id}
        type="button"
        onClick={() => onSelectTool(tool.id)}
        className="h-full text-left bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant dark:border-dark-outline-variant rounded-md p-gutter-lg flex flex-col justify-between gap-gutter-lg hover:border-light-primary dark:hover:border-dark-primary active:scale-[0.98] focus-visible:outline focus-visible:outline-2 focus-visible:outline-light-primary dark:focus-visible:outline-dark-primary transition-all duration-100"
      >
        <header className="flex items-start justify-between gap-gutter-xs w-full">
          <div
            className={`w-11 h-11 rounded-md border border-light-outline-variant dark:border-dark-outline-variant flex items-center justify-center text-light-primary dark:text-dark-primary shrink-0 ${
              tool.iconTinted
                ? 'bg-light-primary-container dark:bg-dark-secondary-container'
                : 'bg-light-surface-container dark:bg-dark-surface-container'
            }`}
          >
            <span className="material-symbols-outlined text-[22px]" aria-hidden="true">
              {tool.icon}
            </span>
          </div>
          <span
            role="status"
            className={`inline-flex items-center gap-1 px-gutter-sm py-1 rounded-full font-label text-label-sm whitespace-nowrap shrink-0 ${badgeClasses}`}
          >
            {isRunning && (
              <span className="w-1.5 h-1.5 rounded-full bg-light-warning dark:bg-dark-warning animate-pulse" />
            )}
            <span className="tabular-nums">
              {isRunning
                ? tool.id === 'compressor' && typeof compressorProgress === 'number'
                  ? `${compressorProgress}%`
                  : tool.id === 'editor' && typeof editorProgress === 'number'
                    ? `${editorProgress}%`
                    : tool.id === 'videograb' && typeof videoGrabProgress === 'number'
                      ? `${videoGrabProgress}%`
                      : tool.id === 'download-manager' &&
                          typeof downloadManagerProgress === 'number'
                        ? `${downloadManagerProgress}%`
                        : 'Active'
                : tool.badgeText}
            </span>
          </span>
        </header>
        <div className="flex flex-col gap-gutter-xs min-w-0">
          <h3 className="font-title text-title-md text-light-on-surface dark:text-dark-on-surface truncate">
            {tool.title}
          </h3>
          <p className="font-body text-body-sm text-light-on-surface-variant dark:text-dark-on-surface-variant line-clamp-2 text-pretty">
            {tool.description}
          </p>
        </div>
      </button>
    );
  };

  return (
    <div className="min-h-screen w-full max-w-[430px] mx-auto flex flex-col bg-light-surface dark:bg-dark-surface sm:border-x sm:border-light-outline-variant/60 dark:sm:border-dark-outline-variant/60 transition-colors duration-200">
      {/* Top App Bar (56px) */}
      <header className="sticky top-0 z-20 h-14 px-page-margin flex items-center justify-between gap-gutter-sm bg-light-surface-container-low/95 dark:bg-dark-surface-container-low/95 backdrop-blur border-b border-light-outline-variant dark:border-dark-outline-variant shrink-0">
        <div className="flex items-center gap-gutter-sm min-w-0">
          <div className="w-9 h-9 rounded-md bg-light-primary-container dark:bg-dark-secondary-container border border-light-outline-variant dark:border-dark-outline-variant flex items-center justify-center text-light-primary dark:text-dark-primary shrink-0">
            <span className="material-symbols-outlined text-[20px]" aria-hidden="true">
              terminal
            </span>
          </div>
          <h1 className="font-headline text-headline-lg-mobile text-light-on-surface dark:text-dark-on-surface truncate">
            WorkBench
          </h1>
          <span
            role="status"
            className="inline-flex items-center gap-gutter-xs px-gutter-sm py-1 rounded-full bg-light-success-container dark:bg-dark-success-container text-light-on-success-container dark:text-dark-on-success-container font-label text-label-sm shrink-0"
          >
            <span
              className="w-1.5 h-1.5 rounded-full bg-light-success dark:bg-dark-success"
              aria-hidden="true"
            />
            <span className="whitespace-nowrap">Local Ready</span>
          </span>
        </div>

        {/* Theme Toggle & Settings (44x44px touch targets) */}
        <div className="flex items-center gap-gutter-xs shrink-0">
          <button
            type="button"
            onClick={onToggleTheme}
            aria-label="Toggle dark mode"
            className="inline-flex items-center justify-center w-11 h-11 rounded-md bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant text-light-on-surface dark:text-dark-on-surface hover:border-light-primary dark:hover:border-dark-primary active:scale-95 transition-all duration-100 shrink-0"
          >
            <span className="material-symbols-outlined text-[20px]" aria-hidden="true">
              {isDark ? 'light_mode' : 'dark_mode'}
            </span>
          </button>
          <button
            type="button"
            onClick={onOpenSettings}
            aria-label="Open settings"
            className="inline-flex items-center justify-center w-11 h-11 rounded-md bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant text-light-on-surface-variant dark:text-dark-on-surface-variant hover:text-light-on-surface dark:hover:text-dark-on-surface hover:border-light-primary dark:hover:border-dark-primary active:scale-95 transition-all duration-100 shrink-0"
          >
            <span className="material-symbols-outlined text-[20px]" aria-hidden="true">
              settings
            </span>
          </button>
        </div>
      </header>

      {/* Main Content */}
      <main className="flex-1 px-page-margin py-gutter-lg flex flex-col gap-gutter-xl pb-6">
        {activeTab === 'tools' && (
          <>
            {/* Category 1: Media & Utilities */}
            <section aria-labelledby="media-heading" className="flex flex-col gap-gutter-md">
              <div className="flex items-center justify-between gap-gutter-sm">
                <h2
                  id="media-heading"
                  className="font-label text-label-sm uppercase text-light-on-surface-variant dark:text-dark-on-surface-variant"
                >
                  Media &amp; Utilitas
                </h2>
                <span className="px-gutter-sm py-0.5 rounded-full bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant font-label text-label-sm text-light-on-surface-variant dark:text-dark-on-surface-variant tabular-nums">
                  {mediaTools.length} modul
                </span>
              </div>

              <div className="grid grid-cols-2 gap-gutter-md items-stretch">
                {mediaTools.map(renderToolCard)}
              </div>
            </section>

            {/* Category 2: API & Transfer */}
            <section aria-labelledby="api-heading" className="flex flex-col gap-gutter-md">
              <div className="flex items-center justify-between gap-gutter-sm">
                <h2
                  id="api-heading"
                  className="font-label text-label-sm uppercase text-light-on-surface-variant dark:text-dark-on-surface-variant"
                >
                  API &amp; Transfer
                </h2>
                <span className="px-gutter-sm py-0.5 rounded-full bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant font-label text-label-sm text-light-on-surface-variant dark:text-dark-on-surface-variant tabular-nums">
                  {apiTools.length} modul
                </span>
              </div>

              <div className="grid grid-cols-2 gap-gutter-md items-stretch">
                {apiTools.map(renderToolCard)}
              </div>
            </section>

            {/* Recent Job Status Card */}
            <section aria-label="Recent job status">
              <button
                type="button"
                onClick={() => onChangeTab('queue')}
                className="w-full text-left bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant dark:border-dark-outline-variant rounded-md px-gutter-lg py-gutter-md flex items-center justify-between gap-gutter-sm hover:border-light-primary dark:hover:border-dark-primary active:scale-[0.99] transition-all duration-100"
              >
                <div className="flex items-center gap-gutter-sm min-w-0">
                  <span
                    className={`material-symbols-outlined text-[20px] shrink-0 ${
                      recentTask.status === 'error'
                        ? 'text-light-error dark:text-dark-error'
                        : recentTask.status === 'running'
                          ? 'text-light-warning dark:text-dark-warning'
                          : 'text-light-success dark:text-dark-success'
                    }`}
                    aria-hidden="true"
                  >
                    {recentTask.status === 'error'
                      ? 'error'
                      : recentTask.status === 'running'
                        ? 'sync'
                        : 'check_circle'}
                  </span>
                  <div className="flex flex-col min-w-0">
                    <span className="font-body text-body-md text-light-on-surface dark:text-dark-on-surface truncate">
                      {recentTask.label}
                    </span>
                    <span className="font-mono text-mono-sm text-light-on-surface-variant dark:text-dark-on-surface-variant tabular-nums truncate">
                      {recentTask.sizeLabel ? `${recentTask.sizeLabel} • ` : ''}
                      Aktivitas terakhir
                    </span>
                  </div>
                </div>
                <div className="flex items-center gap-gutter-xs shrink-0">
                  <span
                    className={`px-gutter-sm py-1 rounded-full font-label text-label-sm ${
                      recentTask.status === 'error'
                        ? 'bg-light-error-container dark:bg-dark-error-container text-light-on-error-container dark:text-dark-on-error-container'
                        : recentTask.status === 'running'
                          ? 'bg-light-warning-container dark:bg-dark-warning-container text-light-on-warning-container dark:text-dark-on-warning-container'
                          : 'bg-light-success-container dark:bg-dark-success-container text-light-on-success-container dark:text-dark-on-success-container'
                    }`}
                  >
                    {recentTask.status === 'error'
                      ? 'Gagal'
                      : recentTask.status === 'running'
                        ? 'Berjalan'
                        : 'Selesai'}
                  </span>
                  <span
                    className="material-symbols-outlined text-[18px] text-light-on-surface-variant dark:text-dark-on-surface-variant"
                    aria-hidden="true"
                  >
                    chevron_right
                  </span>
                </div>
              </button>
            </section>
          </>
        )}

        {activeTab === 'queue' && (
          <section className="flex flex-col gap-gutter-md flex-1">
            <div className="flex items-center justify-between gap-gutter-sm">
              <h2 className="font-label text-label-sm uppercase text-light-on-surface-variant dark:text-dark-on-surface-variant">
                Download &amp; Task Queue
              </h2>
              {totalQueueCount > 0 && (
                <button
                  type="button"
                  onClick={onClearQueue}
                  className="min-h-[36px] px-gutter-sm rounded-md font-label text-label-sm text-light-primary dark:text-dark-primary hover:bg-light-primary-container/50 dark:hover:bg-dark-secondary-container transition-colors"
                >
                  Clear
                </button>
              )}
            </div>

            {totalQueueCount === 0 ? (
              <div className="flex-1 flex flex-col items-center justify-center text-center bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant dark:border-dark-outline-variant rounded-md p-gutter-xl gap-gutter-sm min-h-[300px]">
                <div className="w-12 h-12 rounded-md bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant flex items-center justify-center text-light-primary dark:text-dark-primary">
                  <span className="material-symbols-outlined text-[24px]" aria-hidden="true">
                    playlist_play
                  </span>
                </div>
                <p className="font-title text-title-md text-light-on-surface dark:text-dark-on-surface">
                  Queue is empty
                </p>
                <p className="font-body text-body-sm text-light-on-surface-variant dark:text-dark-on-surface-variant max-w-xs">
                  VideoGrab downloads, Video Compressor, and Video Editor tasks appear here with live progress.
                </p>
              </div>
            ) : (
              <div className="flex flex-col gap-gutter-sm">
                {mediaQueue.map((item) => (
                  <article
                    key={item.id}
                    className="bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant dark:border-dark-outline-variant rounded-md p-gutter-md flex flex-col gap-gutter-sm"
                  >
                    <div className="flex items-center justify-between gap-gutter-sm">
                      <div className="flex items-center gap-gutter-xs min-w-0">
                        <span className="px-gutter-sm py-0.5 rounded-full bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant font-label text-[10px] uppercase text-light-on-surface-variant dark:text-dark-on-surface-variant shrink-0">
                          {item.tool === 'compressor' ? 'Compress' : 'Editor'}
                        </span>
                        <span className="font-mono text-mono-md text-light-on-surface dark:text-dark-on-surface truncate">
                          {item.filename}
                        </span>
                      </div>
                      <span className="font-mono text-mono-sm text-light-primary dark:text-dark-primary tabular-nums shrink-0">
                        {item.progress}%
                      </span>
                    </div>
                    <div className="w-full h-2 rounded-full bg-light-surface-container-high dark:bg-dark-surface-container-high overflow-hidden">
                      <div
                        className={`h-full rounded-full transition-all duration-150 ${
                          item.status === 'failed'
                            ? 'bg-light-error dark:bg-dark-error'
                            : item.status === 'success'
                              ? 'bg-light-success dark:bg-dark-success'
                              : 'bg-light-primary dark:bg-dark-primary'
                        }`}
                        style={{ width: `${item.progress}%` }}
                      />
                    </div>
                    <div className="flex items-center justify-between gap-gutter-sm">
                      <span className="font-mono text-mono-sm text-light-on-surface-variant dark:text-dark-on-surface-variant truncate tabular-nums">
                        {item.detailLabel} • {item.sizeLabel}
                      </span>
                      <div className="flex items-center gap-gutter-sm shrink-0">
                        {item.status === 'running' ? (
                          <>
                            <button
                              type="button"
                              onClick={() => onSelectTool(item.tool)}
                              className="min-h-[36px] px-2 rounded font-label text-label-sm text-light-primary dark:text-dark-primary hover:underline"
                            >
                              Open
                            </button>
                            <button
                              type="button"
                              onClick={() => onCancelMediaTask(item.id)}
                              className="min-h-[36px] px-2 rounded font-label text-label-sm text-light-error dark:text-dark-error hover:underline"
                            >
                              Batalkan
                            </button>
                          </>
                        ) : (
                          <>
                            {item.status === 'success' && item.downloadUrl ? (
                              <a
                                href={item.downloadUrl}
                                download={item.filename}
                                className="min-h-[36px] inline-flex items-center px-2 rounded font-label text-label-sm text-light-primary dark:text-dark-primary hover:underline"
                              >
                                Save File
                              </a>
                            ) : (
                              <button
                                type="button"
                                onClick={() => onSelectTool(item.tool)}
                                className="min-h-[36px] px-2 rounded font-label text-label-sm text-light-primary dark:text-dark-primary hover:underline"
                              >
                                View
                              </button>
                            )}
                            <button
                              type="button"
                              onClick={() => onRemoveMediaTask(item.id)}
                              aria-label="Remove task from queue"
                              className="inline-flex items-center justify-center w-9 h-9 rounded-md text-light-on-surface-variant dark:text-dark-on-surface-variant hover:bg-light-surface-container dark:hover:bg-dark-surface-container hover:text-light-on-surface dark:hover:text-dark-on-surface"
                            >
                              <span className="material-symbols-outlined text-[16px]">close</span>
                            </button>
                          </>
                        )}
                      </div>
                    </div>
                    {item.status === 'success' && item.publicPath && (
                      <p className="font-mono text-[11px] text-light-success dark:text-dark-success truncate">
                        Saved: {item.publicPath}
                      </p>
                    )}
                    {item.status === 'failed' && item.errorMessage && (
                      <p className="font-mono text-mono-sm text-light-error dark:text-dark-error text-pretty">
                        {item.errorMessage}
                      </p>
                    )}
                  </article>
                ))}

                {downloadQueue.map((dl) => {
                  const isActive =
                    dl.status === 'downloading' ||
                    dl.status === 'connecting' ||
                    dl.status === 'queued';
                  const isPaused = dl.status === 'paused' || dl.status === 'waiting-wifi';
                  const srcLabel =
                    dl.source === 'torrent'
                      ? 'Torrent'
                      : dl.source === 'browser'
                        ? 'Browser'
                        : dl.source === 'videograb'
                          ? 'VideoGrab'
                          : 'Direct';
                  const speedText =
                    dl.status === 'downloading' && dl.speedBps > 0
                      ? `${formatBytes(dl.speedBps)}/s`
                      : dl.status === 'paused'
                        ? 'Dijeda'
                        : dl.status === 'waiting-wifi'
                          ? 'Menunggu Wi-Fi'
                          : dl.status === 'queued'
                            ? 'Antre'
                            : dl.status === 'completed'
                              ? 'Selesai'
                              : dl.status === 'cancelled'
                                ? 'Dibatalkan'
                                : 'Gagal';
                  return (
                    <article
                      key={dl.id}
                      className="bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant dark:border-dark-outline-variant rounded-md p-gutter-md flex flex-col gap-gutter-sm"
                    >
                      <div className="flex items-center justify-between gap-gutter-sm">
                        <div className="flex items-center gap-gutter-xs min-w-0">
                          <span className="px-gutter-sm py-0.5 rounded-full bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant font-label text-[10px] uppercase text-light-on-surface-variant dark:text-dark-on-surface-variant shrink-0">
                            {srcLabel}
                          </span>
                          <span className="font-mono text-mono-md text-light-on-surface dark:text-dark-on-surface truncate">
                            {dl.filename}
                          </span>
                        </div>
                        <span className="font-mono text-mono-sm text-light-primary dark:text-dark-primary tabular-nums shrink-0">
                          {dl.progress}%
                        </span>
                      </div>
                      <div className="w-full h-2 rounded-full bg-light-surface-container-high dark:bg-dark-surface-container-high overflow-hidden">
                        <div
                          className={`h-full rounded-full transition-all duration-150 ${
                            dl.status === 'failed' || dl.status === 'cancelled'
                              ? 'bg-light-error dark:bg-dark-error'
                              : dl.status === 'completed'
                                ? 'bg-light-success dark:bg-dark-success'
                                : isPaused
                                  ? 'bg-light-warning dark:bg-dark-warning'
                                  : 'bg-light-primary dark:bg-dark-primary'
                          }`}
                          style={{ width: `${dl.progress}%` }}
                        />
                      </div>
                      <div className="flex items-center justify-between gap-gutter-sm">
                        <span className="font-mono text-mono-sm text-light-on-surface-variant dark:text-dark-on-surface-variant truncate tabular-nums">
                          {speedText} · {formatBytes(dl.downloadedBytes)}
                          {dl.totalBytes > 0 ? ` / ${formatBytes(dl.totalBytes)}` : ''}
                        </span>
                        <div className="flex items-center gap-gutter-xs shrink-0">
                          {isActive && (
                            <button
                              type="button"
                              onClick={() => onPauseDownloadTask(dl.id)}
                              className="min-h-[36px] px-2 rounded font-label text-label-sm text-light-warning dark:text-dark-warning hover:underline"
                            >
                              Pause
                            </button>
                          )}
                          {(isPaused || dl.status === 'failed' || dl.status === 'cancelled') && (
                            <button
                              type="button"
                              onClick={() => onResumeDownloadTask(dl.id)}
                              className="min-h-[36px] px-2 rounded font-label text-label-sm text-light-primary dark:text-dark-primary hover:underline"
                            >
                              {dl.status === 'failed' || dl.status === 'cancelled'
                                ? 'Retry'
                                : 'Continue'}
                            </button>
                          )}
                          {(isActive || isPaused) && (
                            <button
                              type="button"
                              onClick={() => onCancelDownloadTask(dl.id)}
                              className="min-h-[36px] px-2 rounded font-label text-label-sm text-light-error dark:text-dark-error hover:underline"
                            >
                              Batalkan
                            </button>
                          )}
                          {dl.status === 'completed' && dl.downloadUrl && (
                            <a
                              href={dl.downloadUrl}
                              download={dl.filename}
                              className="min-h-[36px] inline-flex items-center px-2 rounded font-label text-label-sm text-light-primary dark:text-dark-primary hover:underline"
                            >
                              Save File
                            </a>
                          )}
                          <button
                            type="button"
                            onClick={() => onSelectTool('download-manager')}
                            className="min-h-[36px] px-2 rounded font-label text-label-sm text-light-on-surface-variant dark:text-dark-on-surface-variant hover:underline"
                          >
                            Detail
                          </button>
                          {!isActive && (
                            <button
                              type="button"
                              onClick={() => onRemoveDownloadTask(dl.id)}
                              aria-label="Remove download"
                              className="inline-flex items-center justify-center w-9 h-9 rounded-md text-light-on-surface-variant dark:text-dark-on-surface-variant hover:bg-light-surface-container dark:hover:bg-dark-surface-container hover:text-light-on-surface dark:hover:text-dark-on-surface"
                            >
                              <span className="material-symbols-outlined text-[16px]">close</span>
                            </button>
                          )}
                        </div>
                      </div>
                      {dl.status === 'failed' && dl.errorMessage && (
                        <p className="font-mono text-mono-sm text-light-error dark:text-dark-error text-pretty">
                          {dl.errorMessage}
                        </p>
                      )}
                    </article>
                  );
                })}

                {unlinkedVideoGrabQueue.map((item) => {
                  const extBadge = (item.filename.split('.').pop() || item.format).toUpperCase();
                  const isActive = item.status === 'downloading' || item.status === 'queued';
                  return (
                    <article
                      key={item.id}
                      className="bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant dark:border-dark-outline-variant rounded-md p-gutter-md flex flex-col gap-gutter-sm"
                    >
                      <div className="flex items-center justify-between gap-gutter-sm">
                        <div className="flex items-center gap-gutter-xs min-w-0">
                          <span className="px-gutter-sm py-0.5 rounded-full bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant font-label text-[10px] uppercase text-light-on-surface-variant dark:text-dark-on-surface-variant shrink-0">
                            {extBadge}
                          </span>
                          <span className="font-mono text-mono-md text-light-on-surface dark:text-dark-on-surface truncate">
                            {item.filename}
                          </span>
                        </div>
                        <span className="font-mono text-mono-sm text-light-primary dark:text-dark-primary tabular-nums shrink-0">
                          {item.progress}%
                        </span>
                      </div>
                      <div className="w-full h-2 rounded-full bg-light-surface-container-high dark:bg-dark-surface-container-high overflow-hidden">
                        <div
                          className={`h-full rounded-full transition-all duration-150 ${
                            item.status === 'failed'
                              ? 'bg-light-error dark:bg-dark-error'
                              : item.status === 'success'
                                ? 'bg-light-success dark:bg-dark-success'
                                : 'bg-light-primary dark:bg-dark-primary'
                          }`}
                          style={{ width: `${item.progress}%` }}
                        />
                      </div>
                      <div className="flex items-center justify-between gap-gutter-sm">
                        <span className="font-mono text-mono-sm text-light-on-surface-variant dark:text-dark-on-surface-variant truncate">
                          {item.quality} • {item.sizeLabel}
                        </span>
                        <div className="flex items-center gap-gutter-xs shrink-0">
                          {isActive ? (
                            <>
                              <button
                                type="button"
                                onClick={() => onSelectTool('videograb')}
                                className="min-h-[36px] px-2 rounded font-label text-label-sm text-light-primary dark:text-dark-primary hover:underline"
                              >
                                Open
                              </button>
                              <button
                                type="button"
                                onClick={() => onCancelQueueTask(item.id)}
                                className="min-h-[36px] px-2 rounded font-label text-label-sm text-light-error dark:text-dark-error hover:underline"
                              >
                                Batalkan
                              </button>
                            </>
                          ) : (
                            <>
                              {item.status === 'success' && item.downloadUrl && (
                                <a
                                  href={item.downloadUrl}
                                  download={item.filename}
                                  className="min-h-[36px] inline-flex items-center px-2 rounded font-label text-label-sm text-light-primary dark:text-dark-primary hover:underline"
                                >
                                  Save File
                                </a>
                              )}
                              <button
                                type="button"
                                onClick={() => onRemoveQueueTask(item.id)}
                                aria-label="Remove download from queue"
                                className="inline-flex items-center justify-center w-9 h-9 rounded-md text-light-on-surface-variant dark:text-dark-on-surface-variant hover:bg-light-surface-container dark:hover:bg-dark-surface-container hover:text-light-on-surface dark:hover:text-dark-on-surface"
                              >
                                <span className="material-symbols-outlined text-[16px]">close</span>
                              </button>
                            </>
                          )}
                        </div>
                      </div>
                      {item.status === 'failed' && item.errorMessage && (
                        <p className="font-mono text-mono-sm text-light-error dark:text-dark-error text-pretty">
                          {item.errorMessage}
                        </p>
                      )}
                    </article>
                  );
                })}
              </div>
            )}
          </section>
        )}

        {activeTab === 'logs' && (
          <section className="flex flex-col gap-gutter-md flex-1">
            <div className="flex items-center justify-between gap-gutter-sm">
              <h2 className="font-label text-label-sm uppercase text-light-on-surface-variant dark:text-dark-on-surface-variant">
                Execution Logs
              </h2>
              <div className="flex items-center gap-gutter-sm">
                <button
                  type="button"
                  onClick={onOpenSettings}
                  className="min-h-[36px] px-gutter-sm rounded-md font-label text-label-sm text-light-primary dark:text-dark-primary hover:bg-light-primary-container/50 dark:hover:bg-dark-secondary-container transition-colors"
                >
                  Settings
                </button>
                {logs.length > 0 && (
                  <button
                    type="button"
                    onClick={onClearLogs}
                    className="min-h-[36px] px-gutter-sm rounded-md font-label text-label-sm text-light-on-surface-variant dark:text-dark-on-surface-variant hover:bg-light-surface-container dark:hover:bg-dark-surface-container transition-colors"
                  >
                    Clear
                  </button>
                )}
              </div>
            </div>

            <div className="flex-1 bg-light-surface-container-low dark:bg-dark-surface-container-lowest border border-light-outline-variant dark:border-dark-outline-variant rounded-md p-gutter-md font-mono text-mono-sm space-y-2 overflow-y-auto max-h-[560px]">
              {logs.length === 0 ? (
                <p className="text-light-on-surface-variant dark:text-dark-on-surface-variant">
                  No log entries recorded yet.
                </p>
              ) : (
                logs.map((entry) => (
                  <div
                    key={entry.id}
                    className="border-b border-light-outline-variant/40 dark:border-dark-outline-variant/40 pb-2 last:border-none"
                  >
                    <div className="flex items-center justify-between text-[11px] text-light-on-surface-variant dark:text-dark-on-surface-variant">
                      <span>[{entry.module}]</span>
                      <span className="tabular-nums">{entry.timestamp}</span>
                    </div>
                    <p
                      className={
                        entry.level === 'error'
                          ? 'text-light-error dark:text-dark-error'
                          : entry.level === 'success'
                            ? 'text-light-success dark:text-dark-success'
                            : entry.level === 'warning'
                              ? 'text-light-warning dark:text-dark-warning'
                              : 'text-light-on-surface dark:text-dark-on-surface'
                      }
                    >
                      {entry.message}
                    </p>
                  </div>
                ))
              )}
            </div>
          </section>
        )}
      </main>

      {/* Thumb-Friendly Bottom Navigation Bar */}
      <nav
        aria-label="Primary navigation"
        className="sticky bottom-0 z-20 bg-light-surface-container-low/95 dark:bg-dark-surface-container-low/95 backdrop-blur border-t border-light-outline-variant dark:border-dark-outline-variant px-page-margin py-gutter-xs shrink-0"
      >
        <div className="grid grid-cols-3 gap-gutter-sm">
          {(
            [
              { id: 'tools', label: 'Tools', icon: 'grid_view' },
              { id: 'queue', label: 'Queue', icon: 'playlist_play' },
              { id: 'logs', label: 'Logs', icon: 'receipt_long' },
            ] as const
          ).map((nav) => {
            const active = activeTab === nav.id;
            return (
              <button
                key={nav.id}
                type="button"
                onClick={() => onChangeTab(nav.id)}
                aria-current={active ? 'page' : undefined}
                className={`min-h-[44px] flex flex-col items-center justify-center gap-0.5 py-1 rounded-md transition-colors duration-100 ${
                  active
                    ? 'text-light-primary dark:text-dark-primary bg-light-primary-container/50 dark:bg-dark-secondary-container/60'
                    : 'text-light-on-surface-variant dark:text-dark-on-surface-variant hover:text-light-on-surface dark:hover:text-dark-on-surface'
                }`}
              >
                <span className="relative inline-flex">
                  <span
                    className="material-symbols-outlined text-[22px]"
                    style={active ? { fontVariationSettings: "'FILL' 1" } : undefined}
                    aria-hidden="true"
                  >
                    {nav.icon}
                  </span>
                  {nav.id === 'queue' && runningQueueCount > 0 && (
                    <span className="absolute -top-0.5 -right-1 w-2 h-2 rounded-full bg-light-warning dark:bg-dark-warning" />
                  )}
                </span>
                <span className="font-label text-label-sm tabular-nums">
                  {nav.id === 'queue' && totalQueueCount > 0
                    ? `${nav.label} (${totalQueueCount})`
                    : nav.label}
                </span>
              </button>
            );
          })}
        </div>
      </nav>
    </div>
  );
};
