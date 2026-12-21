import React, { useMemo, useState } from 'react';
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
import { formatEta } from '../utils/downloadEngine';
import { BrowserHomeView } from './BrowserHomeView';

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
  adShieldEnabled?: boolean;
  onToggleAdShield?: () => void;
  hasBrowserSession?: boolean;
  lastBrowserTitle?: string;
  lastBrowserUrl?: string;
  onSubmitBrowserUrl?: (rawInput: string) => void;
  onRefreshBrowser?: () => void;
  onOpenActiveBrowser?: () => void;
}

interface ToolCardDef {
  id: ToolId;
  category: 'media' | 'api';
  title: string;
  description: string;
  keywords: string;
  icon: string;
  defaultBadge: string;
  badgeVariant: 'success' | 'accent' | 'neutral' | 'warning';
  iconTinted?: boolean;
}

export const WORKBENCH_MODULES: ToolCardDef[] = [
  {
    id: 'smart-browser',
    category: 'media',
    title: 'Smart Browser',
    description: 'Peramban bebas iklan, YT PiP & Video Sniffer otomatis',
    keywords: 'browser web adblock youtube pip sniffer m3u8',
    icon: 'language',
    defaultBadge: 'Siap',
    badgeVariant: 'success',
    iconTinted: true,
  },
  {
    id: 'videograb',
    category: 'media',
    title: 'VideoGrab',
    description: 'Unduh video dari tautan URL & ekstrak audio MP3',
    keywords: 'download url youtube mp3 mp4 extractor',
    icon: 'download',
    defaultBadge: 'Siap',
    badgeVariant: 'accent',
    iconTinted: true,
  },
  {
    id: 'compressor',
    category: 'media',
    title: 'Video Compressor',
    description: 'Perkecil ukuran video lokal dengan kualitas tetap terjaga',
    keywords: 'kompres video ukuran kecil h264 hevc lokal',
    icon: 'compress',
    defaultBadge: 'Lokal',
    badgeVariant: 'neutral',
  },
  {
    id: 'editor',
    category: 'media',
    title: 'Video Editor',
    description: 'Potong presisi, bagi segmen, dan gabungkan klip video',
    keywords: 'edit trim split merge gabung klip video lokal',
    icon: 'content_cut',
    defaultBadge: 'Lokal',
    badgeVariant: 'neutral',
  },
  {
    id: 'image-converter',
    category: 'media',
    title: 'Image Converter',
    description: 'Konversi & kompres JPG, PNG, WEBP, HEIC/HEIFZ & PDF lokal',
    keywords: 'gambar image converter foto heic heif heifz webp png jpg pdf resize kompres',
    icon: 'imagesmode',
    defaultBadge: 'Lokal',
    badgeVariant: 'accent',
    iconTinted: true,
  },
  {
    id: 'health-api',
    category: 'api',
    title: 'SATUSEHAT & JKN',
    description: 'Eksplorasi API FHIR R4 Kemenkes & BPJS VClaim',
    keywords: 'api health satusehat fhir jkn bpjs vclaim postman',
    icon: 'medical_services',
    defaultBadge: 'FHIR / JKN',
    badgeVariant: 'success',
    iconTinted: true,
  },
  {
    id: 'download-manager',
    category: 'api',
    title: 'Download Manager',
    description: 'Unduhan multi-thread, jeda/lanjut & dukungan Torrent',
    keywords: 'unduhan transfer manager torrent magnet range pause',
    icon: 'downloading',
    defaultBadge: 'Siap',
    badgeVariant: 'accent',
    iconTinted: true,
  },
];

const TOOLS = WORKBENCH_MODULES;

type CategoryFilter = 'all' | 'media' | 'api';
type LogLevelFilter = 'all' | AppLogEntry['level'];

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
  adShieldEnabled = true,
  onToggleAdShield,
  hasBrowserSession = false,
  lastBrowserTitle,
  lastBrowserUrl,
  onSubmitBrowserUrl,
  onRefreshBrowser,
  onOpenActiveBrowser,
}) => {
  const [moduleSearch, setModuleSearch] = useState('');
  const [categoryFilter, setCategoryFilter] = useState<CategoryFilter>('all');
  const [logSearch, setLogSearch] = useState('');
  const [logLevelFilter, setLogLevelFilter] = useState<LogLevelFilter>('all');
  const [expandedLogId, setExpandedLogId] = useState<string | null>(null);
  const [copiedLogId, setCopiedLogId] = useState<string | null>(null);
  const [confirmClearLogsOpen, setConfirmClearLogsOpen] = useState(false);

  const linkedVgIds = useMemo(
    () =>
      new Set(
        downloadQueue.map((d) => d.linkedVideoGrabId).filter((v): v is string => Boolean(v))
      ),
    [downloadQueue]
  );

  const unlinkedVideoGrabQueue = useMemo(
    () => queue.filter((q) => !linkedVgIds.has(q.id)),
    [queue, linkedVgIds]
  );

  const activeVgCount = useMemo(
    () => queue.filter((i) => i.status === 'queued' || i.status === 'downloading').length,
    [queue]
  );

  const activeDlCount = useMemo(
    () =>
      downloadQueue.filter(
        (i) =>
          i.status === 'downloading' ||
          i.status === 'connecting' ||
          i.status === 'queued' ||
          i.status === 'paused' ||
          i.status === 'waiting-wifi'
      ).length,
    [downloadQueue]
  );

  const runningQueueCount = useMemo(
    () =>
      unlinkedVideoGrabQueue.filter((i) => i.status === 'queued' || i.status === 'downloading')
        .length +
      mediaQueue.filter((i) => i.status === 'running').length +
      downloadQueue.filter(
        (i) => i.status === 'downloading' || i.status === 'connecting' || i.status === 'queued'
      ).length,
    [unlinkedVideoGrabQueue, mediaQueue, downloadQueue]
  );

  const totalQueueCount = unlinkedVideoGrabQueue.length + mediaQueue.length + downloadQueue.length;

  const errorLogCount = useMemo(
    () => logs.filter((l) => l.level === 'error').length,
    [logs]
  );

  const normalizedQuery = moduleSearch.trim().toLowerCase();

  const filteredTools = useMemo(() => {
    return TOOLS.filter((tool) => {
      if (categoryFilter !== 'all' && tool.category !== categoryFilter) {
        return false;
      }
      if (!normalizedQuery) return true;
      const haystack = `${tool.title} ${tool.description} ${tool.keywords}`.toLowerCase();
      return haystack.includes(normalizedQuery);
    });
  }, [categoryFilter, normalizedQuery]);

  const mediaModuleCount = useMemo(
    () => TOOLS.filter((t) => t.category === 'media').length,
    []
  );
  const apiModuleCount = useMemo(
    () => TOOLS.filter((t) => t.category === 'api').length,
    []
  );

  const mediaTools = useMemo(
    () => filteredTools.filter((t) => t.category === 'media'),
    [filteredTools]
  );
  const apiTools = useMemo(
    () => filteredTools.filter((t) => t.category === 'api'),
    [filteredTools]
  );

  const logLevelCounts = useMemo(() => {
    let info = 0;
    let success = 0;
    let warning = 0;
    let error = 0;
    for (const l of logs) {
      if (l.level === 'info') info += 1;
      else if (l.level === 'success') success += 1;
      else if (l.level === 'warning') warning += 1;
      else if (l.level === 'error') error += 1;
    }
    return { all: logs.length, info, success, warning, error };
  }, [logs]);

  const filteredLogs = useMemo(() => {
    const q = logSearch.trim().toLowerCase();
    return logs.filter((entry) => {
      if (logLevelFilter !== 'all' && entry.level !== logLevelFilter) {
        return false;
      }
      if (!q) return true;
      return `${entry.module} ${entry.message} ${entry.level} ${entry.timestamp}`
        .toLowerCase()
        .includes(q);
    });
  }, [logs, logLevelFilter, logSearch]);

  const workspaceHasIssue = recentTask.status === 'error';
  const workspaceRunning = runningQueueCount > 0 || recentTask.status === 'running';

  const getModuleBadge = (tool: ToolCardDef): { text: string; variant: ToolCardDef['badgeVariant'] } => {
    const isRunning = activeTasks[tool.id];
    if (isRunning) {
      if (tool.id === 'compressor' && typeof compressorProgress === 'number') {
        return { text: `${compressorProgress}%`, variant: 'warning' };
      }
      if (tool.id === 'editor' && typeof editorProgress === 'number') {
        return { text: `${editorProgress}%`, variant: 'warning' };
      }
      if (tool.id === 'videograb' && typeof videoGrabProgress === 'number') {
        return { text: `${videoGrabProgress}%`, variant: 'warning' };
      }
      if (tool.id === 'download-manager' && typeof downloadManagerProgress === 'number') {
        return { text: `${downloadManagerProgress}%`, variant: 'warning' };
      }
      return { text: 'Berjalan', variant: 'warning' };
    }
    if (tool.id === 'videograb' && activeVgCount > 0) {
      return { text: `${activeVgCount} antre`, variant: 'accent' };
    }
    if (tool.id === 'download-manager' && activeDlCount > 0) {
      return { text: `${activeDlCount} antre`, variant: 'accent' };
    }
    return { text: tool.defaultBadge, variant: tool.badgeVariant };
  };

  const renderBadgeStyle = (variant: ToolCardDef['badgeVariant']) => {
    if (variant === 'success') {
      return 'bg-light-success-container dark:bg-dark-success-container text-light-on-success-container dark:text-dark-on-success-container';
    }
    if (variant === 'accent') {
      return 'bg-light-secondary-container dark:bg-dark-secondary-container text-light-on-secondary-container dark:text-dark-on-secondary-container';
    }
    if (variant === 'warning') {
      return 'bg-light-warning-container dark:bg-dark-warning-container text-light-on-warning-container dark:text-dark-on-warning-container';
    }
    return 'bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant text-light-on-surface-variant dark:text-dark-on-surface-variant';
  };

  const renderToolCard = (tool: ToolCardDef) => {
    const isRunning = activeTasks[tool.id];
    const badge = getModuleBadge(tool);

    return (
      <button
        key={tool.id}
        type="button"
        onClick={() => onSelectTool(tool.id)}
        className="w-full min-h-[84px] text-left bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant dark:border-dark-outline-variant rounded-[18px] p-4 flex items-center gap-3.5 hover:border-light-primary dark:hover:border-dark-primary active:scale-[0.99] focus-visible:outline focus-visible:outline-2 focus-visible:outline-light-primary dark:focus-visible:outline-dark-primary transition-all duration-150"
      >
        <div
          className={`w-12 h-12 rounded-2xl border border-light-outline-variant/80 dark:border-dark-outline-variant flex items-center justify-center text-light-primary dark:text-dark-primary shrink-0 ${
            tool.iconTinted
              ? 'bg-light-primary-container dark:bg-dark-primary-container'
              : 'bg-light-surface-container dark:bg-dark-surface-container'
          }`}
        >
          <span className="material-symbols-outlined text-[24px]" aria-hidden="true">
            {tool.icon}
          </span>
        </div>

        <div className="flex-1 min-w-0 flex flex-col gap-1">
          <div className="flex items-start justify-between gap-2">
            <h3 className="font-title text-[15px] leading-snug font-semibold text-light-on-surface dark:text-dark-on-surface">
              {tool.title}
            </h3>
            <span
              role="status"
              className={`inline-flex items-center gap-1 px-2.5 py-0.5 rounded-full font-label text-[11px] leading-4 whitespace-nowrap shrink-0 ${renderBadgeStyle(badge.variant)}`}
            >
              {isRunning && (
                <span className="w-1.5 h-1.5 rounded-full bg-light-warning dark:bg-dark-warning animate-pulse" />
              )}
              <span className="tabular-nums">{badge.text}</span>
            </span>
          </div>
          <p className="font-body text-body-sm text-light-on-surface-variant dark:text-dark-on-surface-variant leading-snug">
            {tool.description}
          </p>
        </div>

        <span
          className="material-symbols-outlined text-[20px] text-light-on-surface-variant/70 dark:text-dark-on-surface-variant/70 shrink-0"
          aria-hidden="true"
        >
          chevron_right
        </span>
      </button>
    );
  };

  const handleCopyLog = async (entry: AppLogEntry) => {
    try {
      await navigator.clipboard.writeText(
        `[${entry.timestamp}] [${entry.level.toUpperCase()}] [${entry.module}] ${entry.message}`
      );
      setCopiedLogId(entry.id);
      window.setTimeout(() => {
        setCopiedLogId((cur) => (cur === entry.id ? null : cur));
      }, 1800);
    } catch {
      // Clipboard unsupported
    }
  };

  return (
    <div className="min-h-screen w-full max-w-[480px] sm:max-w-2xl lg:max-w-5xl mx-auto flex flex-col bg-light-surface dark:bg-dark-surface sm:border-x sm:border-light-outline-variant/70 dark:sm:border-dark-outline-variant/70 transition-colors duration-200">
      {/* Top App Bar — Material 3 compact header dengan status readiness & safe-area top */}
      <header className="sticky top-0 z-20 pt-safe bg-light-surface/95 dark:bg-dark-surface/95 backdrop-blur-md border-b border-light-outline-variant/60 dark:border-dark-outline-variant/60 shrink-0">
        <div className="h-[58px] px-4 sm:px-5 flex items-center justify-between gap-2">
          <div className="flex items-center gap-2.5 min-w-0">
            <div className="w-9 h-9 rounded-[11px] bg-light-primary-container dark:bg-dark-primary-container border border-light-primary/15 dark:border-dark-primary/20 flex items-center justify-center text-light-primary dark:text-dark-primary shrink-0">
              <span className="material-symbols-outlined text-[20px]" aria-hidden="true">
                terminal
              </span>
            </div>
            <h1 className="font-headline text-[20px] leading-tight font-bold tracking-tight text-light-on-surface dark:text-dark-on-surface whitespace-nowrap shrink-0">
              WorkBench
            </h1>
          </div>

          <div className="flex items-center gap-1.5 shrink-0">
            <button
              type="button"
              onClick={() => onChangeTab(workspaceHasIssue ? 'logs' : workspaceRunning ? 'queue' : 'tools')}
              role="status"
              aria-label={`Status WorkBench: ${workspaceHasIssue ? 'Periksa' : workspaceRunning ? 'Aktif' : 'Siap'}`}
              className={`min-h-[32px] px-2.5 rounded-full inline-flex items-center gap-1.5 font-label text-[12px] font-semibold border transition-colors whitespace-nowrap shrink-0 ${
                workspaceHasIssue
                  ? 'bg-light-error-container dark:bg-dark-error-container border-light-error/30 text-light-on-error-container dark:text-dark-on-error-container'
                  : workspaceRunning
                    ? 'bg-light-warning-container dark:bg-dark-warning-container border-light-warning/30 text-light-on-warning-container dark:text-dark-on-warning-container'
                    : 'bg-light-success-container dark:bg-dark-success-container border-light-success/30 text-light-on-success-container dark:text-dark-on-success-container'
              }`}
            >
              <span
                className="material-symbols-outlined text-[15px]"
                style={{ fontVariationSettings: "'FILL' 1" }}
                aria-hidden="true"
              >
                {workspaceHasIssue ? 'warning' : workspaceRunning ? 'sync' : 'verified_user'}
              </span>
              <span>{workspaceHasIssue ? 'Periksa' : workspaceRunning ? 'Aktif' : 'Siap'}</span>
            </button>

            <button
              type="button"
              onClick={onToggleTheme}
              aria-label={isDark ? 'Aktifkan mode terang' : 'Aktifkan mode gelap'}
              className="inline-flex items-center justify-center w-10 h-10 rounded-full text-light-on-surface dark:text-dark-on-surface hover:bg-light-surface-container dark:hover:bg-dark-surface-container active:scale-95 transition-all duration-150 shrink-0"
            >
              <span className="material-symbols-outlined text-[21px]" aria-hidden="true">
                {isDark ? 'light_mode' : 'dark_mode'}
              </span>
            </button>
            <button
              type="button"
              onClick={onOpenSettings}
              aria-label="Pengaturan WorkBench"
              className="inline-flex items-center justify-center w-10 h-10 rounded-full text-light-on-surface dark:text-dark-on-surface hover:bg-light-surface-container dark:hover:bg-dark-surface-container active:scale-95 transition-all duration-150 shrink-0"
            >
              <span className="material-symbols-outlined text-[21px]" aria-hidden="true">
                settings
              </span>
            </button>
          </div>
        </div>
      </header>

      {/* Main Content */}
      <main className="flex-1 px-4 sm:px-5 pt-4 pb-6 flex flex-col gap-5">
        {activeTab === 'browser' && (
          <BrowserHomeView
            adShieldEnabled={adShieldEnabled}
            onToggleAdShield={() => onToggleAdShield?.()}
            hasBrowserSession={hasBrowserSession}
            lastBrowserTitle={lastBrowserTitle}
            lastBrowserUrl={lastBrowserUrl}
            runningQueueCount={runningQueueCount}
            logsCount={logs.length}
            errorLogCount={errorLogCount}
            totalModulesCount={TOOLS.length}
            workspaceHasIssue={workspaceHasIssue}
            workspaceRunning={workspaceRunning}
            onSubmitBrowserUrl={(raw) =>
              onSubmitBrowserUrl ? onSubmitBrowserUrl(raw) : onSelectTool('smart-browser')
            }
            onRefreshBrowser={() => {
              if (onRefreshBrowser) onRefreshBrowser();
            }}
            onOpenActiveBrowser={() =>
              onOpenActiveBrowser ? onOpenActiveBrowser() : onSelectTool('smart-browser')
            }
            onOpenTools={() => onChangeTab('tools')}
            onOpenQueue={() => onChangeTab('queue')}
            onOpenLogs={() => onChangeTab('logs')}
            onSelectTool={onSelectTool}
          />
        )}

        {activeTab === 'tools' && (
          <>
            {/* Panel Ringkasan Workspace (Berbasis data aktual aplikasi) */}
            <section
              aria-label="Ringkasan workspace"
              className="bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant dark:border-dark-outline-variant rounded-[18px] p-4 flex flex-col gap-3.5"
            >
              <div className="flex items-center justify-between gap-3">
                <div className="flex items-center gap-2.5 min-w-0">
                  <span
                    className={`w-9 h-9 rounded-xl flex items-center justify-center shrink-0 ${
                      workspaceHasIssue
                        ? 'bg-light-error-container dark:bg-dark-error-container text-light-on-error-container dark:text-dark-on-error-container'
                        : workspaceRunning
                          ? 'bg-light-warning-container dark:bg-dark-warning-container text-light-on-warning-container dark:text-dark-on-warning-container'
                          : 'bg-light-success-container dark:bg-dark-success-container text-light-on-success-container dark:text-dark-on-success-container'
                    }`}
                  >
                    <span className="material-symbols-outlined text-[20px]" aria-hidden="true">
                      {workspaceHasIssue ? 'warning' : workspaceRunning ? 'sync' : 'verified_user'}
                    </span>
                  </span>
                  <div className="min-w-0">
                    <p className="font-title text-[15px] font-semibold text-light-on-surface dark:text-dark-on-surface">
                      {workspaceHasIssue
                        ? 'Perlu Perhatian'
                        : workspaceRunning
                          ? 'Proses Sedang Berjalan'
                          : 'Workspace Lokal Siap'}
                    </p>
                    <p className="font-body text-body-sm text-light-on-surface-variant dark:text-dark-on-surface-variant truncate">
                      {runningQueueCount > 0
                        ? `${runningQueueCount} tugas aktif di antrean`
                        : 'Semua modul lokal tersedia offline & API'}
                    </p>
                  </div>
                </div>
                <span
                  className={`px-2.5 py-1 rounded-full font-label text-[11px] whitespace-nowrap shrink-0 ${
                    workspaceHasIssue
                      ? 'bg-light-error-container dark:bg-dark-error-container text-light-on-error-container dark:text-dark-on-error-container'
                      : workspaceRunning
                        ? 'bg-light-warning-container dark:bg-dark-warning-container text-light-on-warning-container dark:text-dark-on-warning-container'
                        : 'bg-light-success-container dark:bg-dark-success-container text-light-on-success-container dark:text-dark-on-success-container'
                  }`}
                >
                  {workspaceHasIssue ? 'Periksa' : workspaceRunning ? 'Aktif' : 'Siap'}
                </span>
              </div>

              <div className="grid grid-cols-3 gap-2.5 pt-2 border-t border-light-outline-variant/70 dark:border-dark-outline-variant/70">
                <div className="rounded-xl bg-light-surface-container/80 dark:bg-dark-surface-container/70 px-3 py-2">
                  <p className="font-body text-[11px] text-light-on-surface-variant dark:text-dark-on-surface-variant">
                    Modul
                  </p>
                  <p className="font-title text-[16px] font-bold text-light-on-surface dark:text-dark-on-surface tabular-nums">
                    {TOOLS.length}
                  </p>
                </div>
                <button
                  type="button"
                  onClick={() => onChangeTab('queue')}
                  className="text-left rounded-xl bg-light-surface-container/80 dark:bg-dark-surface-container/70 px-3 py-2 hover:bg-light-primary-container/60 dark:hover:bg-dark-primary-container/50 transition-colors"
                >
                  <p className="font-body text-[11px] text-light-on-surface-variant dark:text-dark-on-surface-variant">
                    Antrean
                  </p>
                  <p className="font-title text-[16px] font-bold text-light-on-surface dark:text-dark-on-surface tabular-nums">
                    {runningQueueCount > 0 ? `${runningQueueCount} aktif` : totalQueueCount}
                  </p>
                </button>
                <button
                  type="button"
                  onClick={() => onChangeTab('logs')}
                  className="text-left rounded-xl bg-light-surface-container/80 dark:bg-dark-surface-container/70 px-3 py-2 hover:bg-light-primary-container/60 dark:hover:bg-dark-primary-container/50 transition-colors"
                >
                  <p className="font-body text-[11px] text-light-on-surface-variant dark:text-dark-on-surface-variant">
                    Catatan Log
                  </p>
                  <p className="font-title text-[16px] font-bold text-light-on-surface dark:text-dark-on-surface tabular-nums">
                    {logs.length}
                    {errorLogCount > 0 ? (
                      <span className="text-[11px] font-medium text-light-error dark:text-dark-error ml-1">
                        ({errorLogCount}!)
                      </span>
                    ) : null}
                  </p>
                </button>
              </div>
            </section>

            {/* Kolom Pencarian & Filter Kategori */}
            <section aria-label="Pencarian dan filter modul" className="flex flex-col gap-3">
              <div className="relative flex items-center">
                <span
                  className="material-symbols-outlined text-[20px] text-light-on-surface-variant dark:text-dark-on-surface-variant absolute left-3.5 pointer-events-none"
                  aria-hidden="true"
                >
                  search
                </span>
                <input
                  type="search"
                  value={moduleSearch}
                  onChange={(e) => setModuleSearch(e.target.value)}
                  placeholder="Cari modul..."
                  aria-label="Cari modul"
                  className="w-full min-h-[48px] pl-11 pr-12 rounded-xl bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant dark:border-dark-outline-variant font-body text-body-md text-light-on-surface dark:text-dark-on-surface placeholder:text-light-on-surface-variant/80 dark:placeholder:text-dark-on-surface-variant/80 focus:outline-none focus:border-light-primary dark:focus:border-dark-primary transition-colors"
                />
                {moduleSearch && (
                  <button
                    type="button"
                    onClick={() => setModuleSearch('')}
                    aria-label="Hapus pencarian modul"
                    className="absolute right-0.5 inline-flex items-center justify-center w-11 h-11 rounded-xl text-light-on-surface-variant dark:text-dark-on-surface-variant hover:text-light-on-surface dark:hover:text-dark-on-surface"
                  >
                    <span className="material-symbols-outlined text-[20px]">close</span>
                  </button>
                )}
              </div>

              <div
                role="tablist"
                aria-label="Filter kategori modul"
                className="flex items-center gap-2 overflow-x-auto no-scrollbar"
              >
                {(
                  [
                    { id: 'all', label: `Semua (${TOOLS.length})` },
                    { id: 'media', label: `Media & Utilitas (${mediaModuleCount})` },
                    { id: 'api', label: `API & Transfer (${apiModuleCount})` },
                  ] as const
                ).map((cat) => {
                  const selected = categoryFilter === cat.id;
                  return (
                    <button
                      key={cat.id}
                      type="button"
                      role="tab"
                      aria-selected={selected}
                      onClick={() => setCategoryFilter(cat.id)}
                      className={`min-h-[40px] px-3.5 py-2 rounded-full font-label text-[12px] whitespace-nowrap shrink-0 border transition-colors ${
                        selected
                          ? 'bg-light-primary dark:bg-dark-primary text-light-on-primary dark:text-dark-on-primary border-light-primary dark:border-dark-primary'
                          : 'bg-light-surface-container-low dark:bg-dark-surface-container-low text-light-on-surface-variant dark:text-dark-on-surface-variant border-light-outline-variant dark:border-dark-outline-variant hover:border-light-primary/60 dark:hover:border-dark-primary/60'
                      }`}
                    >
                      {cat.label}
                    </button>
                  );
                })}
              </div>
            </section>

            {/* Daftar Modul Terkelompok */}
            {filteredTools.length === 0 ? (
              <div className="bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant dark:border-dark-outline-variant rounded-[18px] p-6 flex flex-col items-center text-center gap-2.5">
                <span
                  className="material-symbols-outlined text-[28px] text-light-on-surface-variant dark:text-dark-on-surface-variant"
                  aria-hidden="true"
                >
                  search_off
                </span>
                <p className="font-title text-title-md text-light-on-surface dark:text-dark-on-surface">
                  Modul tidak ditemukan
                </p>
                <p className="font-body text-body-sm text-light-on-surface-variant dark:text-dark-on-surface-variant">
                  Tidak ada modul yang cocok dengan kata kunci &ldquo;{moduleSearch}&rdquo;.
                </p>
                <button
                  type="button"
                  onClick={() => {
                    setModuleSearch('');
                    setCategoryFilter('all');
                  }}
                  className="mt-1 min-h-[44px] px-4 rounded-xl bg-light-primary-container dark:bg-dark-primary-container text-light-on-primary-container dark:text-dark-on-primary-container font-label text-label-sm"
                >
                  Reset Pencarian
                </button>
              </div>
            ) : (
              <>
                {mediaTools.length > 0 && (
                  <section aria-labelledby="media-heading" className="flex flex-col gap-3">
                    <div className="flex items-center justify-between gap-2 px-0.5">
                      <h2
                        id="media-heading"
                        className="font-label text-label-sm uppercase text-light-on-surface-variant dark:text-dark-on-surface-variant"
                      >
                        MEDIA &amp; UTILITAS
                      </h2>
                      <span className="px-2.5 py-0.5 rounded-full bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant font-label text-[11px] text-light-on-surface-variant dark:text-dark-on-surface-variant tabular-nums">
                        {mediaTools.length} modul
                      </span>
                    </div>

                    <div className="grid grid-cols-1 sm:grid-cols-2 gap-3 items-stretch">
                      {mediaTools.map(renderToolCard)}
                    </div>
                  </section>
                )}

                {apiTools.length > 0 && (
                  <section aria-labelledby="api-heading" className="flex flex-col gap-3">
                    <div className="flex items-center justify-between gap-2 px-0.5">
                      <h2
                        id="api-heading"
                        className="font-label text-label-sm uppercase text-light-on-surface-variant dark:text-dark-on-surface-variant"
                      >
                        API &amp; TRANSFER
                      </h2>
                      <span className="px-2.5 py-0.5 rounded-full bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant font-label text-[11px] text-light-on-surface-variant dark:text-dark-on-surface-variant tabular-nums">
                        {apiTools.length} modul
                      </span>
                    </div>

                    <div className="grid grid-cols-1 sm:grid-cols-2 gap-3 items-stretch">
                      {apiTools.map(renderToolCard)}
                    </div>
                  </section>
                )}
              </>
            )}

            {/* Panel Status Workspace & Aktivitas Terakhir */}
            <section aria-label="Status workspace dan aktivitas terakhir">
              <button
                type="button"
                onClick={() =>
                  onChangeTab(recentTask.status === 'error' && totalQueueCount === 0 ? 'logs' : 'queue')
                }
                className="w-full min-h-[64px] text-left bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant dark:border-dark-outline-variant rounded-[18px] px-4 py-3.5 flex items-center justify-between gap-3 hover:border-light-primary dark:hover:border-dark-primary active:scale-[0.99] transition-all duration-150"
              >
                <div className="flex items-center gap-3 min-w-0">
                  <div
                    className={`w-10 h-10 rounded-xl flex items-center justify-center shrink-0 ${
                      recentTask.status === 'error'
                        ? 'bg-light-error-container dark:bg-dark-error-container text-light-error dark:text-dark-error'
                        : recentTask.status === 'running'
                          ? 'bg-light-warning-container dark:bg-dark-warning-container text-light-warning dark:text-dark-warning'
                          : 'bg-light-success-container dark:bg-dark-success-container text-light-success dark:text-dark-success'
                    }`}
                  >
                    <span className="material-symbols-outlined text-[20px]" aria-hidden="true">
                      {recentTask.status === 'error'
                        ? 'error'
                        : recentTask.status === 'running'
                          ? 'sync'
                          : 'check_circle'}
                    </span>
                  </div>
                  <div className="flex flex-col min-w-0">
                    <span className="font-title text-[14px] font-semibold text-light-on-surface dark:text-dark-on-surface truncate">
                      {recentTask.label}
                    </span>
                    <span className="font-mono text-mono-sm text-light-on-surface-variant dark:text-dark-on-surface-variant tabular-nums truncate">
                      {recentTask.sizeLabel ? `${recentTask.sizeLabel} · ` : ''}
                      Aktivitas terakhir
                    </span>
                  </div>
                </div>
                <div className="flex items-center gap-1.5 shrink-0">
                  <span
                    className={`px-2.5 py-1 rounded-full font-label text-[11px] whitespace-nowrap ${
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
                    className="material-symbols-outlined text-[20px] text-light-on-surface-variant dark:text-dark-on-surface-variant"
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
          <section className="flex flex-col gap-4 flex-1">
            <div className="flex items-center justify-between gap-3">
              <div>
                <h2 className="font-title text-title-md text-light-on-surface dark:text-dark-on-surface">
                  Antrean Tugas &amp; Unduhan
                </h2>
                <p className="font-body text-body-sm text-light-on-surface-variant dark:text-dark-on-surface-variant tabular-nums">
                  {runningQueueCount > 0
                    ? `${runningQueueCount} berjalan · ${totalQueueCount} total`
                    : `${totalQueueCount} tugas tercatat`}
                </p>
              </div>
              {totalQueueCount > 0 && (
                <button
                  type="button"
                  onClick={onClearQueue}
                  className="min-h-[44px] px-3.5 rounded-xl bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant dark:border-dark-outline-variant font-label text-label-sm text-light-primary dark:text-dark-primary hover:border-light-primary dark:hover:border-dark-primary transition-colors"
                >
                  Bersihkan Selesai
                </button>
              )}
            </div>

            {totalQueueCount === 0 ? (
              <div className="flex-1 flex flex-col items-center justify-center text-center bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant dark:border-dark-outline-variant rounded-[18px] p-6 gap-2.5 min-h-[300px]">
                <div className="w-14 h-14 rounded-2xl bg-light-primary-container dark:bg-dark-primary-container border border-light-outline-variant dark:border-dark-outline-variant flex items-center justify-center text-light-primary dark:text-dark-primary">
                  <span className="material-symbols-outlined text-[28px]" aria-hidden="true">
                    playlist_play
                  </span>
                </div>
                <p className="font-title text-title-md text-light-on-surface dark:text-dark-on-surface">
                  Antrean masih kosong
                </p>
                <p className="font-body text-body-sm text-light-on-surface-variant dark:text-dark-on-surface-variant max-w-xs">
                  Proses unduhan VideoGrab, Download Manager, Video Compressor, dan Video Editor akan tampil di sini secara real-time.
                </p>
              </div>
            ) : (
              <div className="flex flex-col gap-3">
                {mediaQueue.map((item) => {
                  const statusLabel =
                    item.status === 'running'
                      ? 'Berjalan'
                      : item.status === 'success'
                        ? 'Selesai'
                        : 'Gagal';
                  const statusStyle =
                    item.status === 'failed'
                      ? 'bg-light-error-container dark:bg-dark-error-container text-light-on-error-container dark:text-dark-on-error-container'
                      : item.status === 'success'
                        ? 'bg-light-success-container dark:bg-dark-success-container text-light-on-success-container dark:text-dark-on-success-container'
                        : 'bg-light-warning-container dark:bg-dark-warning-container text-light-on-warning-container dark:text-dark-on-warning-container';

                  return (
                    <article
                      key={item.id}
                      className="bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant dark:border-dark-outline-variant rounded-[18px] p-4 flex flex-col gap-3"
                    >
                      <div className="flex items-start justify-between gap-3">
                        <div className="flex items-center gap-2 min-w-0">
                          <span className="px-2.5 py-0.5 rounded-full bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant font-label text-[11px] text-light-on-surface-variant dark:text-dark-on-surface-variant shrink-0">
                            {item.tool === 'compressor' ? 'Compressor' : 'Editor'}
                          </span>
                          <span className={`px-2.5 py-0.5 rounded-full font-label text-[11px] shrink-0 ${statusStyle}`}>
                            {statusLabel}
                          </span>
                        </div>
                        <span className="font-mono text-mono-sm font-semibold text-light-primary dark:text-dark-primary tabular-nums shrink-0">
                          {item.progress}%
                        </span>
                      </div>

                      <p className="font-mono text-mono-md text-light-on-surface dark:text-dark-on-surface break-words">
                        {item.filename}
                      </p>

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

                      <div className="flex flex-wrap items-center justify-between gap-2 pt-0.5">
                        <span className="font-mono text-mono-sm text-light-on-surface-variant dark:text-dark-on-surface-variant tabular-nums">
                          {item.detailLabel} · {item.sizeLabel}
                        </span>
                        <div className="flex items-center gap-1.5 shrink-0">
                          {item.status === 'running' ? (
                            <>
                              <button
                                type="button"
                                onClick={() => onSelectTool(item.tool)}
                                className="min-h-[44px] px-3 rounded-xl bg-light-surface-container dark:bg-dark-surface-container font-label text-label-sm text-light-primary dark:text-dark-primary"
                              >
                                Buka
                              </button>
                              <button
                                type="button"
                                onClick={() => onCancelMediaTask(item.id)}
                                className="min-h-[44px] px-3 rounded-xl bg-light-error-container dark:bg-dark-error-container font-label text-label-sm text-light-on-error-container dark:text-dark-on-error-container"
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
                                  className="min-h-[44px] inline-flex items-center px-3 rounded-xl bg-light-primary-container dark:bg-dark-primary-container font-label text-label-sm text-light-on-primary-container dark:text-dark-on-primary-container"
                                >
                                  Simpan File
                                </a>
                              ) : (
                                <button
                                  type="button"
                                  onClick={() => onSelectTool(item.tool)}
                                  className="min-h-[44px] px-3 rounded-xl bg-light-surface-container dark:bg-dark-surface-container font-label text-label-sm text-light-primary dark:text-dark-primary"
                                >
                                  Lihat
                                </button>
                              )}
                              <button
                                type="button"
                                onClick={() => onRemoveMediaTask(item.id)}
                                aria-label="Hapus tugas dari antrean"
                                className="inline-flex items-center justify-center w-11 h-11 rounded-xl text-light-on-surface-variant dark:text-dark-on-surface-variant hover:bg-light-surface-container dark:hover:bg-dark-surface-container"
                              >
                                <span className="material-symbols-outlined text-[18px]">close</span>
                              </button>
                            </>
                          )}
                        </div>
                      </div>
                      {item.status === 'success' && item.publicPath && (
                        <p className="font-mono text-[11px] text-light-success dark:text-dark-success break-all">
                          Tersimpan: {item.publicPath}
                        </p>
                      )}
                      {item.status === 'failed' && item.errorMessage && (
                        <p className="font-mono text-mono-sm text-light-error dark:text-dark-error text-pretty">
                          {item.errorMessage}
                        </p>
                      )}
                    </article>
                  );
                })}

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
                        ? 'Smart Browser'
                        : dl.source === 'videograb'
                          ? 'VideoGrab'
                          : 'Langsung';
                  const statusLabel =
                    dl.status === 'downloading'
                      ? 'Mengunduh'
                      : dl.status === 'connecting'
                        ? 'Menghubungkan'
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
                  const statusBadgeStyle =
                    dl.status === 'failed' || dl.status === 'cancelled'
                      ? 'bg-light-error-container dark:bg-dark-error-container text-light-on-error-container dark:text-dark-on-error-container'
                      : dl.status === 'completed'
                        ? 'bg-light-success-container dark:bg-dark-success-container text-light-on-success-container dark:text-dark-on-success-container'
                        : isPaused
                          ? 'bg-light-warning-container dark:bg-dark-warning-container text-light-on-warning-container dark:text-dark-on-warning-container'
                          : 'bg-light-primary-container dark:bg-dark-primary-container text-light-on-primary-container dark:text-dark-on-primary-container';

                  const speedEtaParts: string[] = [];
                  if (dl.status === 'downloading' && dl.speedBps > 0) {
                    speedEtaParts.push(`${formatBytes(dl.speedBps)}/s`);
                  }
                  if (dl.status === 'downloading' && dl.etaSec !== null && dl.etaSec > 0) {
                    speedEtaParts.push(`ETA ${formatEta(dl.etaSec)}`);
                  }

                  return (
                    <article
                      key={dl.id}
                      className="bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant dark:border-dark-outline-variant rounded-[18px] p-4 flex flex-col gap-3"
                    >
                      <div className="flex items-start justify-between gap-3">
                        <div className="flex flex-wrap items-center gap-1.5 min-w-0">
                          <span className="px-2.5 py-0.5 rounded-full bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant font-label text-[11px] text-light-on-surface-variant dark:text-dark-on-surface-variant shrink-0">
                            {srcLabel}
                          </span>
                          <span className={`px-2.5 py-0.5 rounded-full font-label text-[11px] shrink-0 ${statusBadgeStyle}`}>
                            {statusLabel}
                          </span>
                        </div>
                        <span className="font-mono text-mono-sm font-semibold text-light-primary dark:text-dark-primary tabular-nums shrink-0">
                          {dl.progress}%
                        </span>
                      </div>

                      <p className="font-mono text-mono-md text-light-on-surface dark:text-dark-on-surface break-words">
                        {dl.filename}
                      </p>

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

                      <div className="flex flex-wrap items-center justify-between gap-2 pt-0.5">
                        <span className="font-mono text-mono-sm text-light-on-surface-variant dark:text-dark-on-surface-variant tabular-nums">
                          {formatBytes(dl.downloadedBytes)}
                          {dl.totalBytes > 0 ? ` / ${formatBytes(dl.totalBytes)}` : ''}
                          {speedEtaParts.length > 0 ? ` · ${speedEtaParts.join(' · ')}` : ''}
                        </span>
                        <div className="flex flex-wrap items-center gap-1.5 shrink-0">
                          {isActive && (
                            <button
                              type="button"
                              onClick={() => onPauseDownloadTask(dl.id)}
                              className="min-h-[44px] px-3 rounded-xl bg-light-warning-container dark:bg-dark-warning-container font-label text-label-sm text-light-on-warning-container dark:text-dark-on-warning-container"
                            >
                              Jeda
                            </button>
                          )}
                          {(isPaused || dl.status === 'failed' || dl.status === 'cancelled') && (
                            <button
                              type="button"
                              onClick={() => onResumeDownloadTask(dl.id)}
                              className="min-h-[44px] px-3 rounded-xl bg-light-primary-container dark:bg-dark-primary-container font-label text-label-sm text-light-on-primary-container dark:text-dark-on-primary-container"
                            >
                              {dl.status === 'failed' || dl.status === 'cancelled'
                                ? 'Coba Lagi'
                                : 'Lanjutkan'}
                            </button>
                          )}
                          {(isActive || isPaused) && (
                            <button
                              type="button"
                              onClick={() => onCancelDownloadTask(dl.id)}
                              className="min-h-[44px] px-3 rounded-xl bg-light-error-container dark:bg-dark-error-container font-label text-label-sm text-light-on-error-container dark:text-dark-on-error-container"
                            >
                              Batalkan
                            </button>
                          )}
                          {dl.status === 'completed' && dl.downloadUrl && (
                            <a
                              href={dl.downloadUrl}
                              download={dl.filename}
                              className="min-h-[44px] inline-flex items-center px-3 rounded-xl bg-light-primary-container dark:bg-dark-primary-container font-label text-label-sm text-light-on-primary-container dark:text-dark-on-primary-container"
                            >
                              Simpan File
                            </a>
                          )}
                          <button
                            type="button"
                            onClick={() => onSelectTool('download-manager')}
                            className="min-h-[44px] px-3 rounded-xl bg-light-surface-container dark:bg-dark-surface-container font-label text-label-sm text-light-on-surface-variant dark:text-dark-on-surface-variant"
                          >
                            Detail
                          </button>
                          {!isActive && (
                            <button
                              type="button"
                              onClick={() => onRemoveDownloadTask(dl.id)}
                              aria-label="Hapus unduhan"
                              className="inline-flex items-center justify-center w-11 h-11 rounded-xl text-light-on-surface-variant dark:text-dark-on-surface-variant hover:bg-light-surface-container dark:hover:bg-dark-surface-container"
                            >
                              <span className="material-symbols-outlined text-[18px]">close</span>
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
                  const vgStatusLabel =
                    item.status === 'downloading'
                      ? 'Mengunduh'
                      : item.status === 'queued'
                        ? 'Antre'
                        : item.status === 'success'
                          ? 'Selesai'
                          : 'Gagal';
                  const vgBadgeStyle =
                    item.status === 'failed'
                      ? 'bg-light-error-container dark:bg-dark-error-container text-light-on-error-container dark:text-dark-on-error-container'
                      : item.status === 'success'
                        ? 'bg-light-success-container dark:bg-dark-success-container text-light-on-success-container dark:text-dark-on-success-container'
                        : 'bg-light-primary-container dark:bg-dark-primary-container text-light-on-primary-container dark:text-dark-on-primary-container';

                  return (
                    <article
                      key={item.id}
                      className="bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant dark:border-dark-outline-variant rounded-[18px] p-4 flex flex-col gap-3"
                    >
                      <div className="flex items-start justify-between gap-3">
                        <div className="flex items-center gap-1.5 min-w-0">
                          <span className="px-2.5 py-0.5 rounded-full bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant font-label text-[11px] text-light-on-surface-variant dark:text-dark-on-surface-variant shrink-0">
                            {extBadge}
                          </span>
                          <span className={`px-2.5 py-0.5 rounded-full font-label text-[11px] shrink-0 ${vgBadgeStyle}`}>
                            {vgStatusLabel}
                          </span>
                        </div>
                        <span className="font-mono text-mono-sm font-semibold text-light-primary dark:text-dark-primary tabular-nums shrink-0">
                          {item.progress}%
                        </span>
                      </div>

                      <p className="font-mono text-mono-md text-light-on-surface dark:text-dark-on-surface break-words">
                        {item.filename}
                      </p>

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

                      <div className="flex flex-wrap items-center justify-between gap-2 pt-0.5">
                        <span className="font-mono text-mono-sm text-light-on-surface-variant dark:text-dark-on-surface-variant tabular-nums">
                          {item.quality} · {item.sizeLabel}
                        </span>
                        <div className="flex items-center gap-1.5 shrink-0">
                          {isActive ? (
                            <>
                              <button
                                type="button"
                                onClick={() => onSelectTool('videograb')}
                                className="min-h-[44px] px-3 rounded-xl bg-light-surface-container dark:bg-dark-surface-container font-label text-label-sm text-light-primary dark:text-dark-primary"
                              >
                                Buka
                              </button>
                              <button
                                type="button"
                                onClick={() => onCancelQueueTask(item.id)}
                                className="min-h-[44px] px-3 rounded-xl bg-light-error-container dark:bg-dark-error-container font-label text-label-sm text-light-on-error-container dark:text-dark-on-error-container"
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
                                  className="min-h-[44px] inline-flex items-center px-3 rounded-xl bg-light-primary-container dark:bg-dark-primary-container font-label text-label-sm text-light-on-primary-container dark:text-dark-on-primary-container"
                                >
                                  Simpan File
                                </a>
                              )}
                              <button
                                type="button"
                                onClick={() => onRemoveQueueTask(item.id)}
                                aria-label="Hapus unduhan dari antrean"
                                className="inline-flex items-center justify-center w-11 h-11 rounded-xl text-light-on-surface-variant dark:text-dark-on-surface-variant hover:bg-light-surface-container dark:hover:bg-dark-surface-container"
                              >
                                <span className="material-symbols-outlined text-[18px]">close</span>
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
          <section className="flex flex-col gap-4 flex-1">
            <div className="flex flex-wrap items-center justify-between gap-2">
              <div>
                <h2 className="font-title text-title-md text-light-on-surface dark:text-dark-on-surface">
                  Log Eksekusi
                </h2>
                <p className="font-body text-body-sm text-light-on-surface-variant dark:text-dark-on-surface-variant tabular-nums">
                  {filteredLogs.length} dari {logs.length} entri catatan
                </p>
              </div>
              <div className="flex items-center gap-2">
                <button
                  type="button"
                  onClick={onOpenSettings}
                  className="min-h-[44px] px-3.5 rounded-xl bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant dark:border-dark-outline-variant font-label text-label-sm text-light-primary dark:text-dark-primary"
                >
                  Pengaturan
                </button>
                {logs.length > 0 && (
                  <button
                    type="button"
                    onClick={() => setConfirmClearLogsOpen(true)}
                    className="min-h-[44px] px-3.5 rounded-xl bg-light-error-container dark:bg-dark-error-container font-label text-label-sm text-light-on-error-container dark:text-dark-on-error-container"
                  >
                    Hapus Log
                  </button>
                )}
              </div>
            </div>

            {confirmClearLogsOpen && logs.length > 0 && (
              <div
                role="alertdialog"
                aria-label="Konfirmasi hapus log"
                className="bg-light-error-container/70 dark:bg-dark-error-container/60 border border-light-error/40 dark:border-dark-error/40 rounded-[16px] p-4 flex flex-col sm:flex-row sm:items-center sm:justify-between gap-3"
              >
                <div className="min-w-0">
                  <p className="font-title text-[14px] font-semibold text-light-on-error-container dark:text-dark-on-error-container">
                    Hapus semua riwayat log?
                  </p>
                  <p className="font-body text-body-sm text-light-on-error-container/90 dark:text-dark-on-error-container/90">
                    Seluruh {logs.length} entri log sesi ini akan dibersihkan.
                  </p>
                </div>
                <div className="flex items-center gap-2 shrink-0">
                  <button
                    type="button"
                    onClick={() => setConfirmClearLogsOpen(false)}
                    className="min-h-[44px] px-3.5 rounded-xl bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant dark:border-dark-outline-variant font-label text-label-sm text-light-on-surface dark:text-dark-on-surface"
                  >
                    Batal
                  </button>
                  <button
                    type="button"
                    onClick={() => {
                      setConfirmClearLogsOpen(false);
                      setExpandedLogId(null);
                      onClearLogs();
                    }}
                    className="min-h-[44px] px-3.5 rounded-xl bg-light-error dark:bg-dark-error font-label text-label-sm text-light-on-error dark:text-dark-on-error"
                  >
                    Ya, Hapus
                  </button>
                </div>
              </div>
            )}

            {/* Pencarian & Filter Level Log */}
            <div className="flex flex-col gap-2.5">
              <div className="relative flex items-center">
                <span
                  className="material-symbols-outlined text-[20px] text-light-on-surface-variant dark:text-dark-on-surface-variant absolute left-3.5 pointer-events-none"
                  aria-hidden="true"
                >
                  search
                </span>
                <input
                  type="search"
                  value={logSearch}
                  onChange={(e) => setLogSearch(e.target.value)}
                  placeholder="Cari pesan log atau modul..."
                  aria-label="Cari pesan log"
                  className="w-full min-h-[48px] pl-11 pr-12 rounded-xl bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant dark:border-dark-outline-variant font-body text-body-md text-light-on-surface dark:text-dark-on-surface placeholder:text-light-on-surface-variant/80 dark:placeholder:text-dark-on-surface-variant/80 focus:outline-none focus:border-light-primary dark:focus:border-dark-primary transition-colors"
                />
                {logSearch && (
                  <button
                    type="button"
                    onClick={() => setLogSearch('')}
                    aria-label="Hapus pencarian log"
                    className="absolute right-0.5 inline-flex items-center justify-center w-11 h-11 rounded-xl text-light-on-surface-variant dark:text-dark-on-surface-variant"
                  >
                    <span className="material-symbols-outlined text-[20px]">close</span>
                  </button>
                )}
              </div>

              <div
                role="tablist"
                aria-label="Filter level log"
                className="flex items-center gap-2 overflow-x-auto no-scrollbar"
              >
                {(
                  [
                    { id: 'all', label: `Semua (${logLevelCounts.all})` },
                    { id: 'info', label: `INFO (${logLevelCounts.info})` },
                    { id: 'success', label: `SUCCESS (${logLevelCounts.success})` },
                    { id: 'warning', label: `WARNING (${logLevelCounts.warning})` },
                    { id: 'error', label: `ERROR (${logLevelCounts.error})` },
                  ] as const
                ).map((lvl) => {
                  const selected = logLevelFilter === lvl.id;
                  return (
                    <button
                      key={lvl.id}
                      type="button"
                      role="tab"
                      aria-selected={selected}
                      onClick={() => setLogLevelFilter(lvl.id)}
                      className={`min-h-[40px] px-3 py-1.5 rounded-full font-label text-[11px] whitespace-nowrap shrink-0 border tabular-nums transition-colors ${
                        selected
                          ? 'bg-light-primary dark:bg-dark-primary text-light-on-primary dark:text-dark-on-primary border-light-primary dark:border-dark-primary'
                          : 'bg-light-surface-container-low dark:bg-dark-surface-container-low text-light-on-surface-variant dark:text-dark-on-surface-variant border-light-outline-variant dark:border-dark-outline-variant'
                      }`}
                    >
                      {lvl.label}
                    </button>
                  );
                })}
              </div>
            </div>

            <div className="flex-1 bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant dark:border-dark-outline-variant rounded-[18px] overflow-hidden">
              {filteredLogs.length === 0 ? (
                <div className="p-8 flex flex-col items-center justify-center text-center gap-2">
                  <span
                    className="material-symbols-outlined text-[28px] text-light-on-surface-variant dark:text-dark-on-surface-variant"
                    aria-hidden="true"
                  >
                    receipt_long
                  </span>
                  <p className="font-title text-[15px] font-semibold text-light-on-surface dark:text-dark-on-surface">
                    {logs.length === 0 ? 'Belum ada catatan log' : 'Tidak ada log yang cocok'}
                  </p>
                  <p className="font-body text-body-sm text-light-on-surface-variant dark:text-dark-on-surface-variant">
                    {logs.length === 0
                      ? 'Aktivitas dari setiap modul WorkBench akan tercatat di sini.'
                      : 'Coba ubah filter level atau kata kunci pencarian.'}
                  </p>
                </div>
              ) : (
                <div className="divide-y divide-light-outline-variant/60 dark:divide-dark-outline-variant/60 max-h-[560px] overflow-y-auto">
                  {filteredLogs.map((entry) => {
                    const expanded = expandedLogId === entry.id;
                    const levelBadge =
                      entry.level === 'error'
                        ? 'bg-light-error-container dark:bg-dark-error-container text-light-on-error-container dark:text-dark-on-error-container'
                        : entry.level === 'success'
                          ? 'bg-light-success-container dark:bg-dark-success-container text-light-on-success-container dark:text-dark-on-success-container'
                          : entry.level === 'warning'
                            ? 'bg-light-warning-container dark:bg-dark-warning-container text-light-on-warning-container dark:text-dark-on-warning-container'
                            : 'bg-light-primary-container dark:bg-dark-primary-container text-light-on-primary-container dark:text-dark-on-primary-container';

                    return (
                      <div key={entry.id} className="p-3.5 sm:p-4">
                        <button
                          type="button"
                          onClick={() => setExpandedLogId(expanded ? null : entry.id)}
                          aria-expanded={expanded}
                          className="w-full text-left flex flex-col gap-1.5"
                        >
                          <div className="flex items-center justify-between gap-2">
                            <div className="flex items-center gap-2 min-w-0">
                              <span
                                className={`px-2 py-0.5 rounded-full font-label text-[10px] uppercase shrink-0 ${levelBadge}`}
                              >
                                {entry.level.toUpperCase()}
                              </span>
                              <span className="font-mono text-[12px] font-semibold text-light-on-surface dark:text-dark-on-surface truncate">
                                {entry.module}
                              </span>
                            </div>
                            <div className="flex items-center gap-1 shrink-0">
                              <span className="font-mono text-[11px] text-light-on-surface-variant dark:text-dark-on-surface-variant tabular-nums">
                                {entry.timestamp}
                              </span>
                              <span
                                className="material-symbols-outlined text-[18px] text-light-on-surface-variant dark:text-dark-on-surface-variant"
                                aria-hidden="true"
                              >
                                {expanded ? 'expand_less' : 'expand_more'}
                              </span>
                            </div>
                          </div>
                          <p
                            className={`font-mono text-mono-sm text-light-on-surface dark:text-dark-on-surface ${
                              expanded ? 'break-words' : 'line-clamp-2'
                            }`}
                          >
                            {entry.message}
                          </p>
                        </button>

                        {expanded && (
                          <div className="mt-2.5 pt-2.5 border-t border-light-outline-variant/60 dark:border-dark-outline-variant/60 flex flex-wrap items-center justify-between gap-2">
                            <span className="font-mono text-[11px] text-light-on-surface-variant dark:text-dark-on-surface-variant tabular-nums">
                              ID: {entry.id} · Waktu: {entry.timestamp}
                            </span>
                            <button
                              type="button"
                              onClick={() => void handleCopyLog(entry)}
                              className="min-h-[36px] px-3 rounded-lg bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant font-label text-[11px] text-light-primary dark:text-dark-primary inline-flex items-center gap-1"
                            >
                              <span className="material-symbols-outlined text-[14px]" aria-hidden="true">
                                {copiedLogId === entry.id ? 'check' : 'content_copy'}
                              </span>
                              <span>{copiedLogId === entry.id ? 'Tersalin' : 'Salin Log'}</span>
                            </button>
                          </div>
                        )}
                      </div>
                    );
                  })}
                </div>
              )}
            </div>
          </section>
        )}
      </main>

      {/* Navigasi Bawah 4 Tab (Browser, Tools, Queue, Logs) dengan safe-area inset */}
      <nav
        aria-label="Navigasi utama"
        className="sticky bottom-0 z-20 pb-safe bg-light-surface-container-low/95 dark:bg-dark-surface-container-low/95 backdrop-blur-md border-t border-light-outline-variant/80 dark:border-dark-outline-variant/80 px-2 sm:px-4 pt-1.5 pb-1.5 shrink-0"
      >
        <div className="grid grid-cols-4 gap-1">
          {(
            [
              { id: 'browser', label: 'Browser', icon: 'public' },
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
                className="min-h-[54px] flex flex-col items-center justify-center gap-0.5 px-1 py-1 rounded-xl transition-colors duration-150 focus-visible:outline focus-visible:outline-2 focus-visible:outline-light-primary dark:focus-visible:outline-dark-primary"
              >
                <span
                  className={`relative inline-flex items-center justify-center w-14 h-8 rounded-full transition-colors duration-150 ${
                    active
                      ? 'bg-light-primary-container dark:bg-dark-primary-container text-light-primary dark:text-dark-primary'
                      : 'text-light-on-surface-variant dark:text-dark-on-surface-variant'
                  }`}
                >
                  <span
                    className="material-symbols-outlined text-[22px]"
                    style={active ? { fontVariationSettings: "'FILL' 1" } : undefined}
                    aria-hidden="true"
                  >
                    {nav.icon}
                  </span>
                  {nav.id === 'queue' && runningQueueCount > 0 && (
                    <span className="absolute top-1 right-2.5 w-2 h-2 rounded-full bg-light-warning dark:bg-dark-warning" />
                  )}
                  {nav.id === 'logs' && errorLogCount > 0 && !active && (
                    <span className="absolute top-1 right-2.5 w-2 h-2 rounded-full bg-light-error dark:bg-dark-error" />
                  )}
                </span>
                <span
                  className={`font-label text-[11.5px] leading-4 tabular-nums whitespace-nowrap ${
                    active
                      ? 'font-semibold text-light-primary dark:text-dark-primary'
                      : 'font-medium text-light-on-surface-variant dark:text-dark-on-surface-variant'
                  }`}
                >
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

