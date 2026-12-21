import React, { useMemo, useState } from 'react';
import { QuickAccessShortcut, ToolId } from '../types';
import {
  DEFAULT_QUICK_ACCESS_SHORTCUTS,
  extractDomainDisplay,
  loadQuickAccessShortcuts,
  normalizeShortcutUrl,
  saveQuickAccessShortcuts,
} from '../utils/quickAccess';

interface BrowserHomeViewProps {
  adShieldEnabled: boolean;
  onToggleAdShield: () => void;
  hasBrowserSession: boolean;
  lastBrowserTitle?: string;
  lastBrowserUrl?: string;
  runningQueueCount: number;
  logsCount: number;
  errorLogCount: number;
  totalModulesCount: number;
  workspaceHasIssue: boolean;
  workspaceRunning: boolean;
  onSubmitBrowserUrl: (rawInput: string) => void;
  onRefreshBrowser: () => void;
  onOpenActiveBrowser: () => void;
  onOpenTools: () => void;
  onOpenQueue: () => void;
  onOpenLogs: () => void;
  onSelectTool: (tool: ToolId) => void;
}

interface QuickToolItem {
  id: ToolId;
  label: string;
  icon: string;
  tileClass: string;
  iconClass: string;
}

const QUICK_TOOLS: QuickToolItem[] = [
  {
    id: 'videograb',
    label: 'VideoGrab',
    icon: 'download',
    tileClass: 'bg-[#E6F4FE] dark:bg-[#17364F]',
    iconClass: 'text-[#1565A8] dark:text-[#7CC4FA]',
  },
  {
    id: 'compressor',
    label: 'Compressor',
    icon: 'compress',
    tileClass: 'bg-[#E1F7F7] dark:bg-[#133A3E]',
    iconClass: 'text-[#0E747A] dark:text-[#6EE7EA]',
  },
  {
    id: 'health-api',
    label: 'SATUSEHAT',
    icon: 'health_and_safety',
    tileClass: 'bg-[#E0F7EF] dark:bg-[#123A2E]',
    iconClass: 'text-[#14835E] dark:text-[#6FE5BA]',
  },
  {
    id: 'download-manager',
    label: 'Download',
    icon: 'folder_copy',
    tileClass: 'bg-[#E9EEFC] dark:bg-[#1D2D52]',
    iconClass: 'text-[#2D55B8] dark:text-[#9CB8FF]',
  },
];

const ShortcutIcon: React.FC<{ shortcut: QuickAccessShortcut }> = ({ shortcut }) => {
  if (shortcut.brandKey === 'google') {
    return (
      <svg viewBox="0 0 24 24" className="w-7 h-7" aria-hidden="true">
        <path
          fill="#4285F4"
          d="M22.56 12.25c0-.78-.07-1.53-.2-2.25H12v4.26h5.92c-.26 1.37-1.04 2.53-2.21 3.31v2.77h3.57c2.08-1.92 3.28-4.74 3.28-8.09z"
        />
        <path
          fill="#34A853"
          d="M12 23c2.97 0 5.46-.98 7.28-2.66l-3.57-2.77c-.98.66-2.23 1.06-3.71 1.06-2.86 0-5.29-1.93-6.16-4.53H2.18v2.84C3.99 20.53 7.7 23 12 23z"
        />
        <path
          fill="#FBBC05"
          d="M5.84 14.09c-.22-.66-.35-1.36-.35-2.09s.13-1.43.35-2.09V7.07H2.18C1.43 8.55 1 10.22 1 12s.43 3.45 1.18 4.93l3.66-2.84z"
        />
        <path
          fill="#EA4335"
          d="M12 5.38c1.62 0 3.06.56 4.21 1.64l3.15-3.15C17.45 2.09 14.97 1 12 1 7.7 1 3.99 3.47 2.18 7.07l3.66 2.84c.87-2.6 3.3-4.53 6.16-4.53z"
        />
      </svg>
    );
  }

  if (shortcut.brandKey === 'youtube') {
    return (
      <svg viewBox="0 0 24 24" className="w-7 h-7" aria-hidden="true">
        <path
          fill="#FF0000"
          d="M23.5 6.2a3.02 3.02 0 0 0-2.12-2.14C19.5 3.55 12 3.55 12 3.55s-7.5 0-9.38.51A3.02 3.02 0 0 0 .5 6.2C0 8.08 0 12 0 12s0 3.92.5 5.8a3.02 3.02 0 0 0 2.12 2.14c1.88.51 9.38.51 9.38.51s7.5 0 9.38-.51a3.02 3.02 0 0 0 2.12-2.14c.5-1.88.5-5.8.5-5.8s0-3.92-.5-5.8z"
        />
        <path fill="#FFFFFF" d="M9.6 15.6V8.4L15.8 12l-6.2 3.6z" />
      </svg>
    );
  }

  if (shortcut.brandKey === 'wikipedia') {
    return (
      <span
        className="font-serif text-[25px] leading-none font-bold text-[#172033] dark:text-[#EDF3FA] select-none"
        aria-hidden="true"
      >
        W
      </span>
    );
  }

  if (shortcut.brandKey === 'jkn') {
    return (
      <svg viewBox="0 0 36 28" className="w-8 h-6" aria-hidden="true">
        <path
          d="M4 9.5C9.5 3.5 23.5 2.5 31.5 9"
          fill="none"
          stroke="#1976B9"
          strokeWidth="2.4"
          strokeLinecap="round"
        />
        <path
          d="M7 10.5C12.5 5.8 23.5 5.2 29 10"
          fill="none"
          stroke="#239B62"
          strokeWidth="2.2"
          strokeLinecap="round"
        />
        <text
          x="18"
          y="23.5"
          textAnchor="middle"
          fill="#239B62"
          fontSize="12.5"
          fontWeight="800"
          fontFamily="Plus Jakarta Sans, sans-serif"
          letterSpacing="-0.5"
        >
          Jkn
        </text>
      </svg>
    );
  }

  return (
    <span
      className="material-symbols-outlined text-[24px] text-light-primary dark:text-dark-primary"
      aria-hidden="true"
    >
      {shortcut.icon || 'public'}
    </span>
  );
};

interface BrowserAddressBarProps {
  adShieldEnabled: boolean;
  onToggleAdShield: () => void;
  hasBrowserSession: boolean;
  onSubmitUrl: (rawInput: string) => void;
  onRefresh: () => void;
}

export const BrowserAddressBar: React.FC<BrowserAddressBarProps> = ({
  adShieldEnabled,
  onToggleAdShield,
  hasBrowserSession,
  onSubmitUrl,
  onRefresh,
}) => {
  const [query, setQuery] = useState('');

  const handleSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    const trimmed = query.trim();
    if (!trimmed) return;
    onSubmitUrl(trimmed);
  };

  return (
    <form
      onSubmit={handleSubmit}
      role="search"
      aria-label="Kolom pencarian atau alamat URL"
      className="w-full min-h-[54px] px-2 pl-3.5 rounded-full bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant dark:border-dark-outline-variant shadow-[0_3px_14px_rgba(23,32,51,0.06)] dark:shadow-[0_3px_16px_rgba(0,0,0,0.28)] flex items-center gap-2 focus-within:border-light-primary dark:focus-within:border-dark-primary transition-colors"
    >
      <span
        className="material-symbols-outlined text-[22px] text-light-on-surface-variant dark:text-dark-on-surface-variant shrink-0"
        aria-hidden="true"
      >
        public
      </span>

      <input
        type="text"
        inputMode="url"
        autoCapitalize="none"
        autoCorrect="off"
        spellCheck={false}
        enterKeyHint="go"
        value={query}
        onChange={(e) => setQuery(e.target.value)}
        placeholder="Cari atau ketik URL..."
        aria-label="Cari atau ketik URL"
        className="flex-1 min-w-0 h-11 bg-transparent font-body text-[15px] text-light-on-surface dark:text-dark-on-surface placeholder:text-light-on-surface-variant/85 dark:placeholder:text-dark-on-surface-variant/80 focus:outline-none"
      />

      {query.length > 0 && (
        <button
          type="button"
          onClick={() => setQuery('')}
          aria-label="Bersihkan kolom pencarian"
          className="inline-flex items-center justify-center w-9 h-9 rounded-full text-light-on-surface-variant dark:text-dark-on-surface-variant hover:bg-light-surface-container dark:hover:bg-dark-surface-container shrink-0"
        >
          <span className="material-symbols-outlined text-[18px]" aria-hidden="true">
            close
          </span>
        </button>
      )}

      <button
        type="button"
        onClick={onToggleAdShield}
        aria-pressed={adShieldEnabled}
        title={
          adShieldEnabled
            ? 'AdBlock aktif — ketuk untuk menonaktifkan'
            : 'AdBlock nonaktif — ketuk untuk mengaktifkan'
        }
        className={`min-h-[34px] px-2.5 rounded-full inline-flex items-center gap-1 font-label text-[12px] whitespace-nowrap shrink-0 border transition-colors ${
          adShieldEnabled
            ? 'bg-light-surface-container dark:bg-dark-surface-container border-light-outline-variant/80 dark:border-dark-outline-variant text-light-on-surface-variant dark:text-dark-on-surface'
            : 'bg-light-error-container/70 dark:bg-dark-error-container/60 border-transparent text-light-on-error-container dark:text-dark-on-error-container'
        }`}
      >
        <span
          className="material-symbols-outlined text-[15px]"
          style={adShieldEnabled ? { fontVariationSettings: "'FILL' 1" } : undefined}
          aria-hidden="true"
        >
          {adShieldEnabled ? 'shield' : 'remove_moderator'}
        </span>
        <span>{adShieldEnabled ? 'AdBlock' : 'Mati'}</span>
      </button>

      <button
        type="button"
        onClick={onRefresh}
        disabled={!hasBrowserSession}
        aria-label="Muat ulang halaman aktif"
        title={hasBrowserSession ? 'Muat ulang halaman aktif' : 'Belum ada sesi halaman aktif'}
        className={`inline-flex items-center justify-center w-10 h-10 rounded-full shrink-0 transition-colors ${
          hasBrowserSession
            ? 'text-light-on-surface-variant dark:text-dark-on-surface-variant hover:bg-light-surface-container dark:hover:bg-dark-surface-container active:scale-95'
            : 'text-light-on-surface-variant/40 dark:text-dark-on-surface-variant/35 cursor-not-allowed'
        }`}
      >
        <span className="material-symbols-outlined text-[21px]" aria-hidden="true">
          refresh
        </span>
      </button>
    </form>
  );
};

interface QuickAccessSectionProps {
  shortcuts: QuickAccessShortcut[];
  onOpenShortcut: (url: string) => void;
  onManage: () => void;
  onQuickAdd: () => void;
}

export const QuickAccessSection: React.FC<QuickAccessSectionProps> = ({
  shortcuts,
  onOpenShortcut,
  onManage,
  onQuickAdd,
}) => {
  return (
    <section aria-labelledby="quick-access-heading" className="flex flex-col gap-3">
      <div className="flex items-center justify-between gap-2 px-0.5">
        <h2
          id="quick-access-heading"
          className="font-title text-[16px] font-bold text-light-on-surface dark:text-dark-on-surface"
        >
          Akses Cepat
        </h2>
        <button
          type="button"
          onClick={onManage}
          className="min-h-[36px] px-2 -mr-2 rounded-lg font-label text-[13px] font-medium text-light-primary dark:text-dark-primary hover:bg-light-primary-container/50 dark:hover:bg-dark-primary-container/40 transition-colors"
        >
          Kelola
        </button>
      </div>

      <div className="grid grid-cols-5 gap-2 items-start">
        {shortcuts.slice(0, 4).map((shortcut) => (
          <button
            key={shortcut.id}
            type="button"
            onClick={() => onOpenShortcut(shortcut.url)}
            className="flex flex-col items-center gap-2 group focus-visible:outline-none"
          >
            <span className="w-14 h-14 rounded-full bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant/90 dark:border-dark-outline-variant shadow-[0_2px_10px_rgba(23,32,51,0.05)] dark:shadow-none flex items-center justify-center group-hover:border-light-primary dark:group-hover:border-dark-primary group-active:scale-95 transition-all">
              <ShortcutIcon shortcut={shortcut} />
            </span>
            <span className="font-body text-[12px] leading-tight text-light-on-surface dark:text-dark-on-surface text-center line-clamp-1 max-w-full">
              {shortcut.label}
            </span>
          </button>
        ))}

        <button
          type="button"
          onClick={onQuickAdd}
          aria-label="Tambah pintasan akses cepat"
          className="flex flex-col items-center gap-2 group focus-visible:outline-none"
        >
          <span className="w-14 h-14 rounded-full bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant/90 dark:border-dark-outline-variant shadow-[0_2px_10px_rgba(23,32,51,0.05)] dark:shadow-none flex items-center justify-center text-light-on-surface dark:text-dark-on-surface group-hover:border-light-primary dark:group-hover:border-dark-primary group-active:scale-95 transition-all">
            <span className="material-symbols-outlined text-[26px]" aria-hidden="true">
              add
            </span>
          </span>
          <span className="font-body text-[12px] leading-tight text-light-on-surface dark:text-dark-on-surface text-center whitespace-nowrap">
            Tambah
          </span>
        </button>
      </div>

      {shortcuts.length > 4 && (
        <div className="flex items-center gap-3 overflow-x-auto no-scrollbar pt-1">
          {shortcuts.slice(4).map((shortcut) => (
            <button
              key={shortcut.id}
              type="button"
              onClick={() => onOpenShortcut(shortcut.url)}
              className="flex items-center gap-2 px-3 py-1.5 min-h-[40px] rounded-full bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant dark:border-dark-outline-variant shrink-0 hover:border-light-primary dark:hover:border-dark-primary transition-colors"
            >
              <span className="material-symbols-outlined text-[16px] text-light-primary dark:text-dark-primary" aria-hidden="true">
                {shortcut.icon || 'public'}
              </span>
              <span className="font-body text-[12px] text-light-on-surface dark:text-dark-on-surface whitespace-nowrap">
                {shortcut.label}
              </span>
            </button>
          ))}
        </div>
      )}
    </section>
  );
};

interface QuickToolsSectionProps {
  totalModulesCount: number;
  onSelectTool: (tool: ToolId) => void;
  onOpenTools: () => void;
}

export const QuickToolsSection: React.FC<QuickToolsSectionProps> = ({
  totalModulesCount,
  onSelectTool,
  onOpenTools,
}) => {
  return (
    <section aria-labelledby="quick-tools-heading" className="flex flex-col gap-3">
      <div className="flex items-center justify-between gap-2 px-0.5">
        <h2
          id="quick-tools-heading"
          className="font-title text-[16px] font-bold text-light-on-surface dark:text-dark-on-surface"
        >
          Alat Cepat
        </h2>
        <button
          type="button"
          onClick={onOpenTools}
          className="min-h-[36px] px-2 -mr-2 rounded-lg font-label text-[13px] font-medium text-light-primary dark:text-dark-primary hover:bg-light-primary-container/50 dark:hover:bg-dark-primary-container/40 transition-colors tabular-nums"
        >
          Lihat Semua ({totalModulesCount})
        </button>
      </div>

      <div className="grid grid-cols-4 gap-2.5">
        {QUICK_TOOLS.map((tool) => (
          <button
            key={tool.id}
            type="button"
            onClick={() => onSelectTool(tool.id)}
            className="min-h-[96px] px-1.5 py-3 rounded-[18px] bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant/90 dark:border-dark-outline-variant shadow-[0_2px_10px_rgba(23,32,51,0.04)] dark:shadow-none flex flex-col items-center justify-center gap-2 hover:border-light-primary dark:hover:border-dark-primary active:scale-[0.97] transition-all"
          >
            <span
              className={`w-11 h-11 rounded-[14px] flex items-center justify-center ${tool.tileClass} ${tool.iconClass}`}
            >
              <span className="material-symbols-outlined text-[22px]" aria-hidden="true">
                {tool.icon}
              </span>
            </span>
            <span className="font-body text-[11.5px] font-medium leading-tight text-light-on-surface dark:text-dark-on-surface text-center line-clamp-1 max-w-full">
              {tool.label}
            </span>
          </button>
        ))}
      </div>
    </section>
  );
};

interface WorkspaceSummaryCardProps {
  runningQueueCount: number;
  logsCount: number;
  errorLogCount: number;
  workspaceHasIssue: boolean;
  workspaceRunning: boolean;
  onOpenQueue: () => void;
  onOpenLogs: () => void;
  onOpenTools: () => void;
}

export const WorkspaceSummaryCard: React.FC<WorkspaceSummaryCardProps> = ({
  runningQueueCount,
  logsCount,
  errorLogCount,
  workspaceHasIssue,
  workspaceRunning,
  onOpenQueue,
  onOpenLogs,
  onOpenTools,
}) => {
  const statusLabel = workspaceHasIssue
    ? 'Periksa Status'
    : workspaceRunning
      ? 'Sedang Aktif'
      : 'Status WorkBench';

  const statusNote = workspaceHasIssue
    ? 'Terdapat catatan error terbaru. Ketuk Log untuk memeriksa.'
    : workspaceRunning
      ? `${runningQueueCount} tugas sedang diproses di latar belakang.`
      : 'Modul lokal tersedia dan layanan terintegrasi siap digunakan.';

  return (
    <section
      aria-label="Ringkasan Workspace"
      className="bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant dark:border-dark-outline-variant rounded-[20px] p-4 shadow-[0_2px_12px_rgba(23,32,51,0.04)] dark:shadow-none flex flex-col gap-3"
    >
      <div className="flex items-center justify-between gap-2">
        <h2 className="font-title text-[16px] font-bold text-light-on-surface dark:text-dark-on-surface">
          Ringkasan Workspace
        </h2>
        <span
          className={`font-body text-[12px] font-medium whitespace-nowrap ${
            workspaceHasIssue
              ? 'text-light-error dark:text-dark-error'
              : workspaceRunning
                ? 'text-light-warning dark:text-dark-warning'
                : 'text-light-on-surface-variant dark:text-dark-on-surface-variant'
          }`}
        >
          {statusLabel}
        </span>
      </div>

      <div className="flex flex-wrap items-center justify-between gap-x-3 gap-y-2">
        <div className="flex items-center gap-3.5 min-w-0">
          <button
            type="button"
            onClick={onOpenQueue}
            className="inline-flex items-center gap-1.5 font-body text-[13px] text-light-on-surface dark:text-dark-on-surface hover:text-light-primary dark:hover:text-dark-primary transition-colors tabular-nums"
          >
            <span
              className="material-symbols-outlined text-[18px] text-light-on-surface-variant dark:text-dark-on-surface-variant"
              aria-hidden="true"
            >
              playlist_play
            </span>
            <span>Antrean Aktif: {runningQueueCount}</span>
          </button>

          <button
            type="button"
            onClick={onOpenLogs}
            className="inline-flex items-center gap-1.5 font-body text-[13px] text-light-on-surface dark:text-dark-on-surface hover:text-light-primary dark:hover:text-dark-primary transition-colors tabular-nums"
          >
            <span
              className="material-symbols-outlined text-[17px] text-light-on-surface-variant dark:text-dark-on-surface-variant"
              aria-hidden="true"
            >
              receipt_long
            </span>
            <span>
              Log Terbaru: {logsCount}
              {errorLogCount > 0 ? (
                <span className="ml-1 text-light-error dark:text-dark-error font-semibold">
                  ({errorLogCount}!)
                </span>
              ) : null}
            </span>
          </button>
        </div>

        <button
          type="button"
          onClick={onOpenTools}
          className="inline-flex items-center gap-1 font-label text-[13px] font-semibold text-light-primary dark:text-dark-primary hover:underline whitespace-nowrap shrink-0"
        >
          <span>Lihat Semua Modul</span>
          <span className="material-symbols-outlined text-[16px]" aria-hidden="true">
            arrow_forward
          </span>
        </button>
      </div>

      <p className="font-body text-[12.5px] text-light-on-surface-variant dark:text-dark-on-surface-variant leading-relaxed">
        {statusNote}
      </p>
    </section>
  );
};

interface RecentBrowserCardProps {
  hasBrowserSession: boolean;
  lastBrowserTitle?: string;
  lastBrowserUrl?: string;
  onOpenActiveBrowser: () => void;
}

export const RecentBrowserCard: React.FC<RecentBrowserCardProps> = ({
  hasBrowserSession,
  lastBrowserTitle,
  lastBrowserUrl,
  onOpenActiveBrowser,
}) => {
  const domainLabel = useMemo(
    () => (lastBrowserUrl ? extractDomainDisplay(lastBrowserUrl) : ''),
    [lastBrowserUrl]
  );

  return (
    <section aria-labelledby="recent-browser-heading" className="flex flex-col gap-3">
      <div className="flex items-center justify-between gap-2 px-0.5">
        <h2
          id="recent-browser-heading"
          className="font-title text-[16px] font-bold text-light-on-surface dark:text-dark-on-surface"
        >
          Terakhir Dikunjungi
        </h2>
        <button
          type="button"
          onClick={onOpenActiveBrowser}
          className="min-h-[36px] px-2 -mr-2 rounded-lg font-label text-[13px] font-medium text-light-on-surface-variant dark:text-dark-on-surface-variant hover:text-light-primary dark:hover:text-dark-primary transition-colors"
        >
          Fitur Browser
        </button>
      </div>

      <div className="bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant dark:border-dark-outline-variant rounded-[20px] p-4 shadow-[0_2px_12px_rgba(23,32,51,0.04)] dark:shadow-none flex items-center justify-between gap-3.5">
        <div className="min-w-0 flex-1 flex flex-col gap-1">
          <div className="flex items-center gap-1.5 flex-wrap">
            <span className="font-title text-[15px] font-bold text-light-on-surface dark:text-dark-on-surface">
              Smart Browser
            </span>
            <span
              className={`font-label text-[12px] font-semibold inline-flex items-center gap-1 ${
                hasBrowserSession
                  ? 'text-light-success dark:text-dark-success'
                  : 'text-light-primary dark:text-dark-primary'
              }`}
            >
              <span
                className={`w-1.5 h-1.5 rounded-full ${
                  hasBrowserSession
                    ? 'bg-light-success dark:bg-dark-success'
                    : 'bg-light-primary dark:bg-dark-primary'
                }`}
                aria-hidden="true"
              />
              {hasBrowserSession ? 'Aktif' : 'Siap'}
            </span>
          </div>

          {hasBrowserSession && (lastBrowserTitle || domainLabel) && (
            <p className="font-body text-[12.5px] font-medium text-light-on-surface dark:text-dark-on-surface truncate">
              {lastBrowserTitle || domainLabel}
              {lastBrowserTitle && domainLabel ? (
                <span className="font-normal text-light-on-surface-variant dark:text-dark-on-surface-variant">
                  {' '}
                  · {domainLabel}
                </span>
              ) : null}
            </p>
          )}

          <p className="font-body text-[12.5px] text-light-on-surface-variant dark:text-dark-on-surface-variant leading-snug line-clamp-2">
            Peramban bebas iklan, video sniffer otomatis, YT PiP, dan pengunduh media.
          </p>
        </div>

        <button
          type="button"
          onClick={onOpenActiveBrowser}
          className="min-h-[44px] px-4 rounded-xl bg-light-primary dark:bg-dark-primary text-light-on-primary dark:text-dark-on-primary font-label text-[13px] font-semibold whitespace-nowrap shrink-0 hover:opacity-95 active:scale-[0.98] transition-all shadow-[0_2px_8px_rgba(25,118,185,0.22)] dark:shadow-none"
        >
          Buka Peramban
        </button>
      </div>
    </section>
  );
};

export const BrowserHomeView: React.FC<BrowserHomeViewProps> = ({
  adShieldEnabled,
  onToggleAdShield,
  hasBrowserSession,
  lastBrowserTitle,
  lastBrowserUrl,
  runningQueueCount,
  logsCount,
  errorLogCount,
  totalModulesCount,
  workspaceHasIssue,
  workspaceRunning,
  onSubmitBrowserUrl,
  onRefreshBrowser,
  onOpenActiveBrowser,
  onOpenTools,
  onOpenQueue,
  onOpenLogs,
  onSelectTool,
}) => {
  const [shortcuts, setShortcuts] = useState<QuickAccessShortcut[]>(() =>
    loadQuickAccessShortcuts()
  );
  const [manageOpen, setManageOpen] = useState(false);
  const [editingId, setEditingId] = useState<string | null>(null);
  const [draftLabel, setDraftLabel] = useState('');
  const [draftUrl, setDraftUrl] = useState('');
  const [formError, setFormError] = useState<string | null>(null);

  const persistShortcuts = (next: QuickAccessShortcut[]) => {
    setShortcuts(next);
    saveQuickAccessShortcuts(next);
  };

  const openManageModal = (startAdd = false) => {
    setEditingId(null);
    setDraftLabel('');
    setDraftUrl('');
    setFormError(null);
    setManageOpen(true);
    if (startAdd) {
      window.setTimeout(() => {
        const input = document.getElementById('qa-shortcut-label');
        input?.focus();
      }, 40);
    }
  };

  const handleSaveShortcut = (e: React.FormEvent) => {
    e.preventDefault();
    const label = draftLabel.trim();
    const rawUrl = draftUrl.trim();
    if (!label) {
      setFormError('Nama pintasan wajib diisi.');
      return;
    }
    if (!rawUrl) {
      setFormError('Alamat URL wajib diisi.');
      return;
    }

    const url = normalizeShortcutUrl(rawUrl);

    if (editingId) {
      const next = shortcuts.map((item) =>
        item.id === editingId
          ? {
              ...item,
              label,
              url,
            }
          : item
      );
      persistShortcuts(next);
    } else {
      const next: QuickAccessShortcut[] = [
        ...shortcuts,
        {
          id: `qa_${Date.now().toString(36)}`,
          label,
          url,
          icon: 'public',
        },
      ];
      persistShortcuts(next);
    }

    setEditingId(null);
    setDraftLabel('');
    setDraftUrl('');
    setFormError(null);
  };

  const handleStartEdit = (shortcut: QuickAccessShortcut) => {
    setEditingId(shortcut.id);
    setDraftLabel(shortcut.label);
    setDraftUrl(shortcut.url);
    setFormError(null);
  };

  const handleDeleteShortcut = (id: string) => {
    const next = shortcuts.filter((item) => item.id !== id);
    persistShortcuts(next);
    if (editingId === id) {
      setEditingId(null);
      setDraftLabel('');
      setDraftUrl('');
    }
  };

  const handleMoveShortcut = (index: number, direction: -1 | 1) => {
    const target = index + direction;
    if (target < 0 || target >= shortcuts.length) return;
    const next = [...shortcuts];
    const [moved] = next.splice(index, 1);
    next.splice(target, 0, moved);
    persistShortcuts(next);
  };

  const handleResetShortcuts = () => {
    persistShortcuts(DEFAULT_QUICK_ACCESS_SHORTCUTS);
    setEditingId(null);
    setDraftLabel('');
    setDraftUrl('');
    setFormError(null);
  };

  return (
    <>
      <div className="flex flex-col gap-5">
        <BrowserAddressBar
          adShieldEnabled={adShieldEnabled}
          onToggleAdShield={onToggleAdShield}
          hasBrowserSession={hasBrowserSession}
          onSubmitUrl={onSubmitBrowserUrl}
          onRefresh={onRefreshBrowser}
        />

        <QuickAccessSection
          shortcuts={shortcuts}
          onOpenShortcut={onSubmitBrowserUrl}
          onManage={() => openManageModal(false)}
          onQuickAdd={() => openManageModal(true)}
        />

        <QuickToolsSection
          totalModulesCount={totalModulesCount}
          onSelectTool={onSelectTool}
          onOpenTools={onOpenTools}
        />

        <WorkspaceSummaryCard
          runningQueueCount={runningQueueCount}
          logsCount={logsCount}
          errorLogCount={errorLogCount}
          workspaceHasIssue={workspaceHasIssue}
          workspaceRunning={workspaceRunning}
          onOpenQueue={onOpenQueue}
          onOpenLogs={onOpenLogs}
          onOpenTools={onOpenTools}
        />

        <RecentBrowserCard
          hasBrowserSession={hasBrowserSession}
          lastBrowserTitle={lastBrowserTitle}
          lastBrowserUrl={lastBrowserUrl}
          onOpenActiveBrowser={onOpenActiveBrowser}
        />
      </div>

      {manageOpen && (
        <div
          role="dialog"
          aria-modal="true"
          aria-labelledby="manage-qa-title"
          className="fixed inset-0 z-50 bg-black/45 backdrop-blur-[2px] flex items-end sm:items-center justify-center p-0 sm:p-4"
        >
          <div className="w-full max-w-[480px] max-h-[85dvh] bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant dark:border-dark-outline-variant rounded-t-[24px] sm:rounded-[24px] shadow-xl flex flex-col overflow-hidden pb-safe">
            <div className="px-5 py-4 border-b border-light-outline-variant dark:border-dark-outline-variant flex items-center justify-between gap-3 shrink-0">
              <div>
                <h3
                  id="manage-qa-title"
                  className="font-title text-[16px] font-bold text-light-on-surface dark:text-dark-on-surface"
                >
                  Kelola Akses Cepat
                </h3>
                <p className="font-body text-[12px] text-light-on-surface-variant dark:text-dark-on-surface-variant">
                  4 pintasan teratas tampil di baris utama beranda.
                </p>
              </div>
              <button
                type="button"
                onClick={() => setManageOpen(false)}
                aria-label="Tutup pengelola pintasan"
                className="inline-flex items-center justify-center w-10 h-10 rounded-full text-light-on-surface-variant dark:text-dark-on-surface-variant hover:bg-light-surface-container dark:hover:bg-dark-surface-container"
              >
                <span className="material-symbols-outlined text-[20px]">close</span>
              </button>
            </div>

            <div className="p-5 overflow-y-auto flex flex-col gap-4">
              <form
                onSubmit={handleSaveShortcut}
                className="bg-light-surface-container/60 dark:bg-dark-surface-container/60 border border-light-outline-variant dark:border-dark-outline-variant rounded-2xl p-3.5 flex flex-col gap-2.5"
              >
                <p className="font-label text-[12px] font-semibold text-light-on-surface dark:text-dark-on-surface">
                  {editingId ? 'Edit Pintasan' : 'Tambah Pintasan Baru'}
                </p>
                <input
                  id="qa-shortcut-label"
                  type="text"
                  value={draftLabel}
                  onChange={(e) => setDraftLabel(e.target.value)}
                  placeholder="Nama pintasan (mis. GitHub)"
                  className="w-full min-h-[44px] px-3 rounded-xl bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant dark:border-dark-outline-variant font-body text-[14px] text-light-on-surface dark:text-dark-on-surface focus:outline-none focus:border-light-primary dark:focus:border-dark-primary"
                />
                <input
                  type="text"
                  inputMode="url"
                  autoCapitalize="none"
                  autoCorrect="off"
                  value={draftUrl}
                  onChange={(e) => setDraftUrl(e.target.value)}
                  placeholder="URL (mis. github.com)"
                  className="w-full min-h-[44px] px-3 rounded-xl bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant dark:border-dark-outline-variant font-body text-[14px] text-light-on-surface dark:text-dark-on-surface focus:outline-none focus:border-light-primary dark:focus:border-dark-primary"
                />
                {formError && (
                  <p className="font-body text-[12px] text-light-error dark:text-dark-error">
                    {formError}
                  </p>
                )}
                <div className="flex items-center justify-end gap-2 pt-1">
                  {editingId && (
                    <button
                      type="button"
                      onClick={() => {
                        setEditingId(null);
                        setDraftLabel('');
                        setDraftUrl('');
                        setFormError(null);
                      }}
                      className="min-h-[40px] px-3.5 rounded-xl bg-light-surface-container dark:bg-dark-surface-container font-label text-[12px] text-light-on-surface-variant dark:text-dark-on-surface-variant"
                    >
                      Batal
                    </button>
                  )}
                  <button
                    type="submit"
                    className="min-h-[40px] px-4 rounded-xl bg-light-primary dark:bg-dark-primary text-light-on-primary dark:text-dark-on-primary font-label text-[12px] font-semibold"
                  >
                    {editingId ? 'Simpan Perubahan' : 'Tambah Pintasan'}
                  </button>
                </div>
              </form>

              <div className="flex flex-col gap-2">
                <div className="flex items-center justify-between">
                  <p className="font-label text-[12px] uppercase text-light-on-surface-variant dark:text-dark-on-surface-variant">
                    Daftar Pintasan ({shortcuts.length})
                  </p>
                  <button
                    type="button"
                    onClick={handleResetShortcuts}
                    className="font-label text-[12px] text-light-primary dark:text-dark-primary hover:underline"
                  >
                    Reset Default
                  </button>
                </div>

                {shortcuts.length === 0 ? (
                  <p className="font-body text-[13px] text-light-on-surface-variant dark:text-dark-on-surface-variant py-4 text-center">
                    Belum ada pintasan. Tambahkan dari formulir di atas.
                  </p>
                ) : (
                  <div className="flex flex-col gap-2">
                    {shortcuts.map((shortcut, index) => (
                      <div
                        key={shortcut.id}
                        className="flex items-center gap-2.5 p-2.5 rounded-xl bg-light-surface dark:bg-dark-surface border border-light-outline-variant dark:border-dark-outline-variant"
                      >
                        <div className="w-9 h-9 rounded-full bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant/80 dark:border-dark-outline-variant flex items-center justify-center shrink-0">
                          <ShortcutIcon shortcut={shortcut} />
                        </div>
                        <div className="min-w-0 flex-1">
                          <p className="font-body text-[13.5px] font-semibold text-light-on-surface dark:text-dark-on-surface truncate">
                            {shortcut.label}
                          </p>
                          <p className="font-body text-[11.5px] text-light-on-surface-variant dark:text-dark-on-surface-variant truncate">
                            {extractDomainDisplay(shortcut.url)}
                          </p>
                        </div>
                        <div className="flex items-center gap-0.5 shrink-0">
                          <button
                            type="button"
                            onClick={() => handleMoveShortcut(index, -1)}
                            disabled={index === 0}
                            aria-label={`Geser ${shortcut.label} ke atas`}
                            className="w-8 h-8 rounded-lg inline-flex items-center justify-center text-light-on-surface-variant dark:text-dark-on-surface-variant disabled:opacity-30 hover:bg-light-surface-container dark:hover:bg-dark-surface-container"
                          >
                            <span className="material-symbols-outlined text-[18px]">arrow_upward</span>
                          </button>
                          <button
                            type="button"
                            onClick={() => handleMoveShortcut(index, 1)}
                            disabled={index === shortcuts.length - 1}
                            aria-label={`Geser ${shortcut.label} ke bawah`}
                            className="w-8 h-8 rounded-lg inline-flex items-center justify-center text-light-on-surface-variant dark:text-dark-on-surface-variant disabled:opacity-30 hover:bg-light-surface-container dark:hover:bg-dark-surface-container"
                          >
                            <span className="material-symbols-outlined text-[18px]">arrow_downward</span>
                          </button>
                          <button
                            type="button"
                            onClick={() => handleStartEdit(shortcut)}
                            aria-label={`Edit ${shortcut.label}`}
                            className="w-8 h-8 rounded-lg inline-flex items-center justify-center text-light-primary dark:text-dark-primary hover:bg-light-primary-container/50 dark:hover:bg-dark-primary-container/40"
                          >
                            <span className="material-symbols-outlined text-[17px]">edit</span>
                          </button>
                          <button
                            type="button"
                            onClick={() => handleDeleteShortcut(shortcut.id)}
                            aria-label={`Hapus ${shortcut.label}`}
                            className="w-8 h-8 rounded-lg inline-flex items-center justify-center text-light-error dark:text-dark-error hover:bg-light-error-container/60 dark:hover:bg-dark-error-container/40"
                          >
                            <span className="material-symbols-outlined text-[17px]">delete</span>
                          </button>
                        </div>
                      </div>
                    ))}
                  </div>
                )}
              </div>
            </div>
          </div>
        </div>
      )}
    </>
  );
};
