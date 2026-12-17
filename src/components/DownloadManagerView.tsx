import React, { useMemo, useRef, useState } from 'react';
import { TopBar } from './TopBar';
import {
  DownloadCategory,
  DownloadManagerItem,
  DownloadManagerSettings,
  TorrentMetaInfo,
} from '../types';
import { formatBytes } from '../utils/media';
import { formatEta, formatSpeed, probeHttpDownload } from '../utils/downloadEngine';
import { parseMagnetUri, parseTorrentBuffer } from '../utils/torrentParser';

interface DownloadManagerViewProps {
  onBack: () => void;
  downloads: DownloadManagerItem[];
  dlSettings: DownloadManagerSettings;
  onUpdateDlSettings: (next: DownloadManagerSettings) => void;
  onAddDirectDownload: (params: {
    url: string;
    filename: string;
    mimeType: string;
    totalBytes: number;
    supportsRange: boolean;
    source: 'direct' | 'browser' | 'videograb';
    qualityLabel?: string;
    formatMode?: 'mp4' | 'mp3' | 'file';
  }) => void;
  onAddTorrentDownload: (torrent: TorrentMetaInfo) => void;
  onPauseDownload: (id: string) => void;
  onResumeDownload: (id: string) => void;
  onCancelDownload: (id: string) => void;
  onRemoveDownload: (id: string) => void;
  onClearFinished: () => void;
  apiBaseUrl: string;
  isDark?: boolean;
  onToggleTheme?: () => void;
}

function getFileTypeIcon(item: DownloadManagerItem): string {
  if (item.source === 'torrent' || item.torrent) return 'hub';
  const name = item.filename.toLowerCase();
  const mime = (item.mimeType || '').toLowerCase();
  if (mime.startsWith('video/') || /\.(mp4|mkv|webm|mov|m3u8)$/.test(name)) return 'movie';
  if (mime.startsWith('audio/') || /\.(mp3|m4a|aac|flac|wav)$/.test(name)) return 'music_note';
  if (/\.(zip|rar|7z|tar|gz)$/.test(name)) return 'folder_zip';
  if (name.endsWith('.apk')) return 'android';
  if (/\.(pdf|docx?|xlsx?|txt)$/.test(name)) return 'description';
  return 'insert_drive_file';
}

export const DownloadManagerView: React.FC<DownloadManagerViewProps> = ({
  onBack,
  downloads,
  dlSettings,
  onUpdateDlSettings,
  onAddDirectDownload,
  onAddTorrentDownload,
  onPauseDownload,
  onResumeDownload,
  onCancelDownload,
  onRemoveDownload,
  onClearFinished,
  apiBaseUrl,
  isDark,
  onToggleTheme,
}) => {
  const [category, setCategory] = useState<DownloadCategory>('all');
  const [addModalOpen, setAddModalOpen] = useState(false);
  const [settingsOpen, setSettingsOpen] = useState(false);

  // Add Download modal state
  const [addMode, setAddMode] = useState<'url' | 'torrent'>('url');
  const [urlInput, setUrlInput] = useState('');
  const [probingUrl, setProbingUrl] = useState(false);
  const [probeError, setProbeError] = useState<string | null>(null);
  const [probedMeta, setProbedMeta] = useState<{
    finalUrl: string;
    filename: string;
    mimeType: string;
    totalBytes: number;
    supportsRange: boolean;
  } | null>(null);
  const [customFilename, setCustomFilename] = useState('');

  // Magnet / Torrent add state
  const [magnetInput, setMagnetInput] = useState('');
  const [inspectingTorrent, setInspectingTorrent] = useState(false);
  const [torrentError, setTorrentError] = useState<string | null>(null);
  const [parsedTorrent, setParsedTorrent] = useState<TorrentMetaInfo | null>(null);
  const torrentFileInputRef = useRef<HTMLInputElement | null>(null);

  // Local draft for settings modal
  const [draftSettings, setDraftSettings] = useState<DownloadManagerSettings>(dlSettings);

  const apiBase = apiBaseUrl.trim().replace(/\/+$/, '');

  const counts = useMemo(() => {
    const active = downloads.filter(
      (d) =>
        d.status === 'downloading' ||
        d.status === 'connecting' ||
        d.status === 'queued' ||
        d.status === 'paused' ||
        d.status === 'waiting-wifi'
    ).length;
    const completed = downloads.filter((d) => d.status === 'completed').length;
    const torrent = downloads.filter((d) => d.source === 'torrent' || Boolean(d.torrent)).length;
    return { all: downloads.length, active, completed, torrent };
  }, [downloads]);

  const filteredDownloads = useMemo(() => {
    if (category === 'active') {
      return downloads.filter(
        (d) =>
          d.status === 'downloading' ||
          d.status === 'connecting' ||
          d.status === 'queued' ||
          d.status === 'paused' ||
          d.status === 'waiting-wifi'
      );
    }
    if (category === 'completed') {
      return downloads.filter((d) => d.status === 'completed');
    }
    if (category === 'torrent') {
      return downloads.filter((d) => d.source === 'torrent' || Boolean(d.torrent));
    }
    return downloads;
  }, [downloads, category]);

  const activeTransfers = downloads.filter(
    (d) => d.status === 'downloading' || d.status === 'connecting'
  );
  const totalSpeedBps = activeTransfers.reduce((acc, d) => acc + (d.speedBps || 0), 0);

  const handleProbeDirectUrl = async () => {
    const cleaned = urlInput.trim();
    if (!cleaned) return;
    if (cleaned.toLowerCase().startsWith('magnet:?')) {
      setAddMode('torrent');
      setMagnetInput(cleaned);
      void handleInspectMagnet(cleaned);
      return;
    }
    setProbeError(null);
    setProbingUrl(true);
    setProbedMeta(null);
    try {
      const res = await probeHttpDownload(cleaned, apiBase);
      setProbedMeta(res);
      setCustomFilename(res.filename);
    } catch (err) {
      setProbeError(err instanceof Error ? err.message : 'Gagal memeriksa URL');
    } finally {
      setProbingUrl(false);
    }
  };

  const handleSubmitDirect = () => {
    const targetUrl = probedMeta?.finalUrl || urlInput.trim();
    if (!targetUrl) return;
    let fallbackName = 'download.bin';
    try {
      fallbackName =
        new URL(targetUrl).pathname.split('/').filter(Boolean).pop() || 'download.bin';
    } catch {
      // ignore
    }
    const finalName = (customFilename.trim() || probedMeta?.filename || fallbackName).replace(
      /[\\/:*?"<>|]/g,
      '_'
    );
    onAddDirectDownload({
      url: targetUrl,
      filename: finalName,
      mimeType: probedMeta?.mimeType || 'application/octet-stream',
      totalBytes: probedMeta?.totalBytes || 0,
      supportsRange: probedMeta?.supportsRange ?? true,
      source: 'direct',
      formatMode: 'file',
    });
    setAddModalOpen(false);
    setUrlInput('');
    setProbedMeta(null);
    setCustomFilename('');
  };

  const queryTrackerStats = async (meta: TorrentMetaInfo): Promise<TorrentMetaInfo> => {
    try {
      const resp = await fetch(`${apiBase}/api/downloads/torrent/inspect`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ infoHash: meta.infoHash, trackers: meta.trackers }),
      });
      if (resp.ok) {
        const stats = (await resp.json()) as {
          seeds?: number;
          peers?: number;
          checkedTrackers?: number;
        };
        return {
          ...meta,
          seeds: stats.seeds ?? 0,
          peers: stats.peers ?? 0,
        };
      }
    } catch {
      // Offline / no tracker reachability
    }
    return meta;
  };

  const handleInspectMagnet = async (overrideMagnet?: string) => {
    const raw = (overrideMagnet ?? magnetInput).trim();
    if (!raw) return;
    setTorrentError(null);
    setInspectingTorrent(true);
    try {
      const parsed = parseMagnetUri(raw);
      if (!parsed) {
        throw new Error('Format Magnet URI tidak valid (harus magnet:?xt=urn:btih:...)');
      }
      const enriched = await queryTrackerStats(parsed);
      setParsedTorrent(enriched);
    } catch (err) {
      setTorrentError(err instanceof Error ? err.message : 'Gagal memproses Magnet URI');
      setParsedTorrent(null);
    } finally {
      setInspectingTorrent(false);
    }
  };

  const handlePickTorrentFile = async (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    e.target.value = '';
    if (!file) return;
    setTorrentError(null);
    setInspectingTorrent(true);
    try {
      const buf = await file.arrayBuffer();
      const parsed = await parseTorrentBuffer(buf, file.name);
      const enriched = await queryTrackerStats(parsed);
      setParsedTorrent(enriched);
    } catch (err) {
      setTorrentError(err instanceof Error ? err.message : 'File .torrent tidak valid');
      setParsedTorrent(null);
    } finally {
      setInspectingTorrent(false);
    }
  };

  const toggleTorrentFile = (idx: number) => {
    setParsedTorrent((prev) => {
      if (!prev) return prev;
      return {
        ...prev,
        files: prev.files.map((f) => (f.index === idx ? { ...f, selected: !f.selected } : f)),
      };
    });
  };

  const selectedTorrentBytes = useMemo(() => {
    if (!parsedTorrent) return 0;
    return parsedTorrent.files
      .filter((f) => f.selected)
      .reduce((acc, f) => acc + f.sizeBytes, 0);
  }, [parsedTorrent]);

  const handleSubmitTorrent = () => {
    if (!parsedTorrent) return;
    onAddTorrentDownload(parsedTorrent);
    setAddModalOpen(false);
    setMagnetInput('');
    setParsedTorrent(null);
    setCategory('torrent');
  };

  return (
    <div className="min-h-screen max-w-[460px] md:max-w-[920px] xl:max-w-[1160px] mx-auto flex flex-col bg-light-surface dark:bg-dark-surface sm:border-x sm:border-light-outline-variant/60 dark:sm:border-dark-outline-variant/60 transition-colors duration-200">
      <TopBar
        title="Download Manager"
        onBack={onBack}
        isDark={isDark}
        onToggleTheme={onToggleTheme}
        rightSlot={
          <div className="flex items-center gap-1.5">
            <button
              type="button"
              onClick={() => {
                setDraftSettings(dlSettings);
                setSettingsOpen(true);
              }}
              aria-label="Pengaturan Download Manager"
              className="inline-flex items-center justify-center w-9 h-9 rounded-md bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant text-light-on-surface-variant dark:text-dark-on-surface-variant hover:text-light-primary dark:hover:text-dark-primary active:scale-95 transition-all duration-150"
            >
              <span className="material-symbols-outlined text-[18px]">tune</span>
            </button>
            <button
              type="button"
              onClick={() => {
                setProbeError(null);
                setTorrentError(null);
                setAddModalOpen(true);
              }}
              className="inline-flex items-center justify-center gap-1 h-9 px-2.5 sm:px-3 rounded-md bg-light-primary dark:bg-dark-primary text-light-on-primary dark:text-dark-on-primary font-label text-label-sm whitespace-nowrap shrink-0 hover:opacity-90 active:scale-95 transition-all duration-150"
            >
              <span className="material-symbols-outlined text-[17px]">add</span>
              <span className="hidden sm:inline">Tambah Unduhan</span>
              <span className="sm:hidden">Tambah</span>
            </button>
          </div>
        }
      />

      <main className="flex-1 px-page-margin py-gutter-lg flex flex-col gap-gutter-md">
        {/* Global Bandwidth & Settings Status Strip */}
        <section className="grid grid-cols-3 gap-gutter-sm bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant dark:border-dark-outline-variant rounded-md p-gutter-md">
          <div className="flex flex-col">
            <span className="font-body text-[11px] text-light-on-surface-variant dark:text-dark-on-surface-variant">
              Kecepatan Total
            </span>
            <span className="font-mono text-title-md text-light-primary dark:text-dark-primary tabular-nums">
              {formatSpeed(totalSpeedBps)}
            </span>
          </div>
          <div className="flex flex-col">
            <span className="font-body text-[11px] text-light-on-surface-variant dark:text-dark-on-surface-variant">
              Slot Aktif
            </span>
            <span className="font-mono text-title-md text-light-on-surface dark:text-dark-on-surface tabular-nums">
              {activeTransfers.length} / {dlSettings.maxConcurrent}
            </span>
          </div>
          <div className="flex flex-col min-w-0">
            <span className="font-body text-[11px] text-light-on-surface-variant dark:text-dark-on-surface-variant">
              Jaringan &amp; Folder
            </span>
            <span className="font-mono text-[12px] text-light-on-surface dark:text-dark-on-surface truncate">
              {dlSettings.wifiOnly ? 'Wi-Fi Only' : 'Semua'} · {dlSettings.targetDir}
            </span>
          </div>
        </section>

        {/* Category Filter Tabs */}
        <div className="flex items-center justify-between gap-gutter-sm flex-wrap">
          <div
            role="tablist"
            aria-label="Filter kategori unduhan"
            className="grid grid-cols-4 gap-1 p-1 rounded-md bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant w-full md:w-auto"
          >
            {(
              [
                { id: 'all', label: `Semua (${counts.all})` },
                { id: 'active', label: `Berjalan (${counts.active})` },
                { id: 'completed', label: `Selesai (${counts.completed})` },
                { id: 'torrent', label: `Torrent (${counts.torrent})` },
              ] as const
            ).map((tab) => {
              const selected = category === tab.id;
              return (
                <button
                  key={tab.id}
                  type="button"
                  role="tab"
                  aria-selected={selected}
                  onClick={() => setCategory(tab.id)}
                  className={`min-h-[40px] px-2 py-1.5 rounded font-label text-[11px] truncate transition-colors tabular-nums whitespace-nowrap ${
                    selected
                      ? 'bg-light-primary-container dark:bg-dark-primary-container text-light-on-primary-container dark:text-dark-on-primary-container'
                      : 'text-light-on-surface-variant dark:text-dark-on-surface-variant hover:text-light-on-surface dark:hover:text-dark-on-surface'
                  }`}
                >
                  {tab.label}
                </button>
              );
            })}
          </div>

          {counts.completed > 0 && (
            <button
              type="button"
              onClick={onClearFinished}
              className="min-h-[36px] px-2 font-mono text-mono-sm text-light-primary dark:text-dark-primary hover:underline whitespace-nowrap"
            >
              Bersihkan Selesai
            </button>
          )}
        </div>

        {/* Downloads List */}
        {filteredDownloads.length === 0 ? (
          <div className="flex-1 flex flex-col items-center justify-center text-center bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant dark:border-dark-outline-variant rounded-md p-gutter-xl gap-gutter-sm min-h-[280px]">
            <span className="material-symbols-outlined text-[36px] text-light-primary dark:text-dark-primary">
              downloading
            </span>
            <p className="font-title text-title-md text-light-on-surface dark:text-dark-on-surface">
              Belum ada item unduhan
            </p>
            <p className="font-body text-body-sm text-light-on-surface-variant dark:text-dark-on-surface-variant max-w-md">
              Klik <strong>+ Tambah Unduhan</strong> untuk mengunduh URL HTTP/HTTPS dengan Pause &amp; Resume Range, file .torrent, atau link Magnet, maupun kirim video langsung dari Smart Browser.
            </p>
            <button
              type="button"
              onClick={() => setAddModalOpen(true)}
              className="mt-2 inline-flex items-center gap-1.5 min-h-[44px] px-gutter-lg py-2.5 rounded-md bg-light-primary dark:bg-dark-primary text-light-on-primary dark:text-dark-on-primary font-label text-label-lg"
            >
              <span className="material-symbols-outlined text-[18px]">add</span>
              <span>Tambah Unduhan</span>
            </button>
          </div>
        ) : (
          <div className="grid grid-cols-1 lg:grid-cols-2 gap-gutter-md">
            {filteredDownloads.map((item) => {
              const isDownloading = item.status === 'downloading' || item.status === 'connecting';
              const isQueued = item.status === 'queued';
              const isPaused = item.status === 'paused' || item.status === 'waiting-wifi';
              const isDone = item.status === 'completed';
              const isError = item.status === 'failed' || item.status === 'cancelled';

              const statusText = isDownloading
                ? formatSpeed(item.speedBps)
                : item.status === 'queued'
                  ? 'Dalam antrean'
                  : item.status === 'paused'
                    ? 'Dijeda (siap lanjut)'
                    : item.status === 'waiting-wifi'
                      ? 'Menunggu Wi-Fi'
                      : isDone
                        ? 'Selesai'
                        : item.status === 'cancelled'
                          ? 'Dibatalkan'
                          : 'Gagal';

              return (
                <article
                  key={item.id}
                  className="bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant dark:border-dark-outline-variant rounded-md p-gutter-md flex flex-col gap-gutter-sm"
                >
                  {/* Top Row: Icon + Filename + Percentage */}
                  <div className="flex items-start justify-between gap-gutter-sm">
                    <div className="flex items-start gap-gutter-sm min-w-0">
                      <div className="w-10 h-10 rounded bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant flex items-center justify-center text-light-primary dark:text-dark-primary shrink-0">
                        <span className="material-symbols-outlined text-[20px]">
                          {getFileTypeIcon(item)}
                        </span>
                      </div>
                      <div className="min-w-0">
                        <h3 className="font-title text-body-md font-semibold text-light-on-surface dark:text-dark-on-surface truncate">
                          {item.filename}
                        </h3>
                        <div className="flex items-center gap-1.5 text-[11px] font-mono text-light-on-surface-variant dark:text-dark-on-surface-variant flex-wrap">
                          <span className="capitalize">{item.source}</span>
                          {item.qualityLabel && (
                            <>
                              <span aria-hidden="true">·</span>
                              <span>{item.qualityLabel}</span>
                            </>
                          )}
                          {item.supportsRange && !item.torrent && (
                            <>
                              <span aria-hidden="true">·</span>
                              <span className="text-light-primary dark:text-dark-primary">
                                Range Resume
                              </span>
                            </>
                          )}
                        </div>
                      </div>
                    </div>
                    <span className="font-mono text-title-md text-light-primary dark:text-dark-primary tabular-nums shrink-0">
                      {item.progress}%
                    </span>
                  </div>

                  {/* Progress Bar */}
                  <div className="w-full h-2 rounded-full bg-light-surface-container-high dark:bg-dark-surface-container-high overflow-hidden">
                    <div
                      className={`h-full rounded-full transition-all duration-150 ${
                        isError
                          ? 'bg-light-error dark:bg-dark-error'
                          : isDone
                            ? 'bg-light-success dark:bg-dark-success'
                            : isPaused
                              ? 'bg-light-warning dark:bg-dark-warning'
                              : 'bg-light-primary dark:bg-dark-primary'
                      }`}
                      style={{ width: `${Math.min(100, Math.max(0, item.progress))}%` }}
                    />
                  </div>

                  {/* Telemetry Row: Speed, Downloaded vs Total, ETA */}
                  <div className="flex items-center justify-between gap-gutter-sm font-mono text-[11px] text-light-on-surface-variant dark:text-dark-on-surface-variant tabular-nums flex-wrap">
                    <span>
                      {statusText}
                      {isDownloading && item.etaSec !== null ? ` · ETA ${formatEta(item.etaSec)}` : ''}
                    </span>
                    <span>
                      {formatBytes(item.downloadedBytes)}
                      {item.totalBytes > 0 ? ` / ${formatBytes(item.totalBytes)}` : ''}
                    </span>
                  </div>

                  {/* Torrent / Magnet Seeds & Peers Telemetry */}
                  {item.torrent && (
                    <div className="px-2.5 py-1.5 rounded bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant/70 dark:border-dark-outline-variant/70 flex items-center justify-between gap-2 text-[11px] font-mono tabular-nums">
                      <span>
                        Seeds: <strong>{item.torrent.seeds}</strong> · Peers:{' '}
                        <strong>{item.torrent.peers}</strong>
                      </span>
                      <span>
                        Up: {formatSpeed(item.torrent.uploadSpeedBps)} ·{' '}
                        {item.torrent.files.filter((f) => f.selected).length}/{item.torrent.files.length}{' '}
                        file
                      </span>
                    </div>
                  )}

                  {item.errorMessage && (
                    <p className="font-mono text-mono-sm text-light-error dark:text-dark-error text-pretty">
                      {item.errorMessage}
                    </p>
                  )}

                  {isDone && item.publicPath && (
                    <p className="font-mono text-[11px] text-light-success dark:text-dark-success truncate">
                      Tersimpan di: {item.publicPath}
                    </p>
                  )}

                  {/* Actions Row */}
                  <div className="flex items-center justify-end gap-gutter-xs pt-1 border-t border-light-outline-variant/50 dark:border-dark-outline-variant/50">
                    {(isDownloading || isQueued) && (
                      <button
                        type="button"
                        onClick={() => onPauseDownload(item.id)}
                        className="inline-flex items-center gap-1 px-3 py-1.5 rounded bg-light-warning-container dark:bg-dark-warning-container text-light-on-warning-container dark:text-dark-on-warning-container font-label text-[11px]"
                      >
                        <span className="material-symbols-outlined text-[15px]">pause</span>
                        <span>Pause</span>
                      </button>
                    )}

                    {(isPaused || isError) && (
                      <button
                        type="button"
                        onClick={() => onResumeDownload(item.id)}
                        className="inline-flex items-center gap-1 px-3 py-1.5 rounded bg-light-primary dark:bg-dark-primary text-light-on-primary dark:text-dark-on-primary font-label text-[11px]"
                      >
                        <span className="material-symbols-outlined text-[15px]">
                          {isError ? 'refresh' : 'play_arrow'}
                        </span>
                        <span>{isError ? 'Retry' : 'Continue'}</span>
                      </button>
                    )}

                    {(isDownloading || isQueued || isPaused) && (
                      <button
                        type="button"
                        onClick={() => onCancelDownload(item.id)}
                        className="inline-flex items-center gap-1 px-3 py-1.5 rounded bg-light-error-container dark:bg-dark-error-container text-light-on-error-container dark:text-dark-on-error-container font-label text-[11px]"
                      >
                        <span className="material-symbols-outlined text-[15px]">cancel</span>
                        <span>Cancel</span>
                      </button>
                    )}

                    {isDone && item.downloadUrl && (
                      <a
                        href={item.downloadUrl}
                        download={item.filename}
                        className="inline-flex items-center gap-1 px-3 py-1.5 rounded bg-light-primary dark:bg-dark-primary text-light-on-primary dark:text-dark-on-primary font-label text-[11px]"
                      >
                        <span className="material-symbols-outlined text-[15px]">save_alt</span>
                        <span>Simpan File</span>
                      </a>
                    )}

                    {!isDownloading && (
                      <button
                        type="button"
                        onClick={() => onRemoveDownload(item.id)}
                        aria-label="Hapus item unduhan"
                        className="inline-flex items-center justify-center w-9 h-9 rounded-md bg-light-surface-container dark:bg-dark-surface-container text-light-on-surface-variant hover:text-light-error"
                      >
                        <span className="material-symbols-outlined text-[18px]">delete</span>
                      </button>
                    )}
                  </div>
                </article>
              );
            })}
          </div>
        )}
      </main>

      {/* + Tambah Unduhan Modal */}
      {addModalOpen && (
        <div className="fixed inset-0 z-50 flex items-end sm:items-center justify-center bg-black/60 p-0 sm:p-4 backdrop-blur-xs">
          <div className="w-full max-w-[460px] max-h-[90vh] overflow-y-auto rounded-t-2xl sm:rounded-md bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant dark:border-dark-outline-variant p-gutter-lg flex flex-col gap-gutter-md">
            <div className="flex items-center justify-between border-b border-light-outline-variant dark:border-dark-outline-variant pb-3">
              <h2 className="font-headline text-headline-md text-light-on-surface dark:text-dark-on-surface">
                Tambah Unduhan Baru
              </h2>
              <button
                type="button"
                onClick={() => setAddModalOpen(false)}
                aria-label="Tutup"
                className="w-11 h-11 rounded-md bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant inline-flex items-center justify-center"
              >
                <span className="material-symbols-outlined text-[20px]">close</span>
              </button>
            </div>

            <div className="grid grid-cols-2 gap-1 p-1 rounded bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant">
              <button
                type="button"
                onClick={() => setAddMode('url')}
                className={`min-h-[38px] rounded-sm font-label text-label-sm ${
                  addMode === 'url'
                    ? 'bg-light-primary-container dark:bg-dark-primary-container text-light-on-primary-container dark:text-dark-on-primary-container'
                    : 'text-light-on-surface-variant dark:text-dark-on-surface-variant'
                }`}
              >
                URL Langsung (HTTP/S)
              </button>
              <button
                type="button"
                onClick={() => setAddMode('torrent')}
                className={`min-h-[38px] rounded-sm font-label text-label-sm ${
                  addMode === 'torrent'
                    ? 'bg-light-primary-container dark:bg-dark-primary-container text-light-on-primary-container dark:text-dark-on-primary-container'
                    : 'text-light-on-surface-variant dark:text-dark-on-surface-variant'
                }`}
              >
                Magnet / .torrent
              </button>
            </div>

            {addMode === 'url' ? (
              <div className="flex flex-col gap-gutter-sm">
                <label className="block space-y-1">
                  <span className="font-mono text-[11px] text-light-on-surface-variant dark:text-dark-on-surface-variant">
                    Link File / Video / ZIP / APK
                  </span>
                  <div className="flex gap-1.5">
                    <input
                      type="url"
                      placeholder="https://example.com/file.mp4"
                      value={urlInput}
                      onChange={(e) => setUrlInput(e.target.value)}
                      className="flex-1 min-w-0 min-h-[42px] px-gutter-sm rounded bg-light-surface-container dark:bg-dark-surface-container-lowest border border-light-outline-variant dark:border-dark-outline-variant font-mono text-mono-sm"
                    />
                    <button
                      type="button"
                      disabled={probingUrl || !urlInput.trim()}
                      onClick={handleProbeDirectUrl}
                      className="px-gutter-md min-h-[42px] rounded bg-light-secondary-container dark:bg-dark-secondary-container text-light-on-secondary-container dark:text-dark-on-secondary-container font-label text-label-sm whitespace-nowrap shrink-0 disabled:opacity-45"
                    >
                      {probingUrl ? 'Cek...' : 'Periksa'}
                    </button>
                  </div>
                </label>

                {probeError && (
                  <p className="font-mono text-mono-sm text-light-error dark:text-dark-error">
                    {probeError}
                  </p>
                )}

                {probedMeta && (
                  <div className="p-gutter-sm rounded bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant space-y-1 font-mono text-[11px]">
                    <p className="text-light-on-surface dark:text-dark-on-surface font-semibold truncate">
                      {probedMeta.filename}
                    </p>
                    <p className="text-light-on-surface-variant dark:text-dark-on-surface-variant">
                      Ukuran: {probedMeta.totalBytes > 0 ? formatBytes(probedMeta.totalBytes) : 'Auto'} ·{' '}
                      {probedMeta.supportsRange ? 'HTTP Range Resume Supported' : 'Single Stream'}
                    </p>
                  </div>
                )}

                <label className="block space-y-1">
                  <span className="font-mono text-[11px] text-light-on-surface-variant dark:text-dark-on-surface-variant">
                    Nama File Output (Opsional)
                  </span>
                  <input
                    type="text"
                    placeholder="otomatis dari URL"
                    value={customFilename}
                    onChange={(e) => setCustomFilename(e.target.value)}
                    className="w-full min-h-[40px] px-gutter-sm rounded bg-light-surface-container dark:bg-dark-surface-container-lowest border border-light-outline-variant dark:border-dark-outline-variant font-mono text-mono-sm"
                  />
                </label>

                <button
                  type="button"
                  disabled={!urlInput.trim()}
                  onClick={handleSubmitDirect}
                  className="mt-2 min-h-[44px] w-full rounded bg-light-primary dark:bg-dark-primary text-light-on-primary dark:text-dark-on-primary font-label text-label-lg disabled:opacity-40"
                >
                  Mulai Unduh Sekarang
                </button>
              </div>
            ) : (
              <div className="flex flex-col gap-gutter-sm">
                <label className="block space-y-1">
                  <span className="font-mono text-[11px] text-light-on-surface-variant dark:text-dark-on-surface-variant">
                    Magnet URI (magnet:?xt=urn:btih:...)
                  </span>
                  <div className="flex gap-1.5">
                    <input
                      type="text"
                      placeholder="magnet:?xt=urn:btih:..."
                      value={magnetInput}
                      onChange={(e) => setMagnetInput(e.target.value)}
                      className="flex-1 min-w-0 min-h-[42px] px-gutter-sm rounded bg-light-surface-container dark:bg-dark-surface-container-lowest border border-light-outline-variant dark:border-dark-outline-variant font-mono text-mono-sm"
                    />
                    <button
                      type="button"
                      disabled={inspectingTorrent || !magnetInput.trim()}
                      onClick={() => void handleInspectMagnet()}
                      className="px-gutter-md min-h-[42px] rounded bg-light-secondary-container dark:bg-dark-secondary-container text-light-on-secondary-container dark:text-dark-on-secondary-container font-label text-label-sm whitespace-nowrap shrink-0 disabled:opacity-45"
                    >
                      {inspectingTorrent ? 'Cek...' : 'Cek Magnet'}
                    </button>
                  </div>
                </label>

                <div className="flex items-center gap-2">
                  <input
                    ref={torrentFileInputRef}
                    type="file"
                    accept=".torrent,application/x-bittorrent"
                    onChange={handlePickTorrentFile}
                    className="hidden"
                  />
                  <button
                    type="button"
                    onClick={() => torrentFileInputRef.current?.click()}
                    className="w-full min-h-[42px] rounded border border-dashed border-light-primary dark:border-dark-primary bg-light-primary-container/30 dark:bg-dark-secondary-container/40 text-light-primary dark:text-dark-primary font-label text-label-sm inline-flex items-center justify-center gap-1.5"
                  >
                    <span className="material-symbols-outlined text-[18px]">upload_file</span>
                    <span>Upload File .torrent</span>
                  </button>
                </div>

                {torrentError && (
                  <p className="font-mono text-mono-sm text-light-error dark:text-dark-error">
                    {torrentError}
                  </p>
                )}

                {parsedTorrent && (
                  <div className="p-gutter-sm rounded bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant flex flex-col gap-2">
                    <div className="flex items-start justify-between gap-2 border-b border-light-outline-variant/60 dark:border-dark-outline-variant/60 pb-2">
                      <div className="min-w-0">
                        <p className="font-title text-body-md font-semibold text-light-on-surface dark:text-dark-on-surface truncate">
                          {parsedTorrent.name}
                        </p>
                        <p className="font-mono text-[10px] text-light-on-surface-variant dark:text-dark-on-surface-variant truncate">
                          Hash: {parsedTorrent.infoHash}
                        </p>
                      </div>
                      <span className="font-mono text-[11px] text-light-primary dark:text-dark-primary shrink-0 tabular-nums">
                        {parsedTorrent.totalBytes > 0
                          ? formatBytes(parsedTorrent.totalBytes)
                          : 'Size via peer'}
                      </span>
                    </div>

                    <div className="flex items-center justify-between font-mono text-[11px] tabular-nums">
                      <span>
                        Seeds: <strong>{parsedTorrent.seeds}</strong> · Peers:{' '}
                        <strong>{parsedTorrent.peers}</strong>
                      </span>
                      <span>Trackers: {parsedTorrent.trackers.length}</span>
                    </div>

                    <div className="space-y-1 max-h-40 overflow-y-auto pt-1">
                      <span className="font-label text-[10px] uppercase text-light-on-surface-variant dark:text-dark-on-surface-variant">
                        Pilih File untuk Diunduh ({parsedTorrent.files.filter((f) => f.selected).length}
                        /{parsedTorrent.files.length})
                      </span>
                      {parsedTorrent.files.map((f) => (
                        <label
                          key={f.index}
                          className="flex items-center justify-between gap-2 py-1 px-1.5 rounded hover:bg-light-surface-container-low dark:hover:bg-dark-surface-container-low cursor-pointer"
                        >
                          <div className="flex items-center gap-2 min-w-0">
                            <input
                              type="checkbox"
                              checked={f.selected}
                              onChange={() => toggleTorrentFile(f.index)}
                              className="w-4 h-4 accent-light-primary shrink-0"
                            />
                            <span className="font-mono text-[11px] truncate">{f.path}</span>
                          </div>
                          <span className="font-mono text-[10px] text-light-on-surface-variant dark:text-dark-on-surface-variant shrink-0 tabular-nums">
                            {f.sizeBytes > 0 ? formatBytes(f.sizeBytes) : '--'}
                          </span>
                        </label>
                      ))}
                    </div>

                    <button
                      type="button"
                      disabled={parsedTorrent.files.every((f) => !f.selected)}
                      onClick={handleSubmitTorrent}
                      className="mt-1 min-h-[44px] w-full rounded bg-light-primary dark:bg-dark-primary text-light-on-primary dark:text-dark-on-primary font-label text-label-lg disabled:opacity-40"
                    >
                      Unduh File Terpilih (
                      {selectedTorrentBytes > 0 ? formatBytes(selectedTorrentBytes) : 'Torrent'})
                    </button>
                  </div>
                )}
              </div>
            )}
          </div>
        </div>
      )}

      {/* Download Manager Settings Modal */}
      {settingsOpen && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/60 p-4 backdrop-blur-xs">
          <div className="w-full max-w-[400px] rounded-md bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant dark:border-dark-outline-variant p-gutter-lg flex flex-col gap-gutter-md">
            <div className="flex items-center justify-between border-b border-light-outline-variant dark:border-dark-outline-variant pb-3">
              <h2 className="font-headline text-headline-md text-light-on-surface dark:text-dark-on-surface">
                Pengaturan Download Manager
              </h2>
              <button
                type="button"
                onClick={() => setSettingsOpen(false)}
                aria-label="Tutup pengaturan"
                className="w-11 h-11 rounded-md bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant inline-flex items-center justify-center"
              >
                <span className="material-symbols-outlined text-[20px]">close</span>
              </button>
            </div>

            <div className="space-y-3">
              <div className="space-y-1.5">
                <span className="block font-label text-label-sm text-light-on-surface dark:text-dark-on-surface">
                  Maksimal Unduhan Bersamaan
                </span>
                <div className="grid grid-cols-5 gap-1">
                  {[1, 2, 3, 4, 5].map((n) => (
                    <button
                      key={n}
                      type="button"
                      onClick={() => setDraftSettings({ ...draftSettings, maxConcurrent: n })}
                      className={`min-h-[40px] rounded font-mono text-mono-md tabular-nums border ${
                        draftSettings.maxConcurrent === n
                          ? 'bg-light-primary dark:bg-dark-primary text-light-on-primary dark:text-dark-on-primary border-transparent'
                          : 'bg-light-surface-container dark:bg-dark-surface-container border-light-outline-variant dark:border-dark-outline-variant'
                      }`}
                    >
                      {n}
                    </button>
                  ))}
                </div>
              </div>

              <label className="flex items-center justify-between gap-3 p-gutter-sm rounded bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant cursor-pointer">
                <div>
                  <span className="block font-label text-label-sm text-light-on-surface dark:text-dark-on-surface">
                    Hanya Unduh Lewat Wi-Fi
                  </span>
                  <span className="block font-body text-[11px] text-light-on-surface-variant dark:text-dark-on-surface-variant">
                    Tahan unduhan otomatis saat memakai data seluler
                  </span>
                </div>
                <input
                  type="checkbox"
                  checked={draftSettings.wifiOnly}
                  onChange={(e) =>
                    setDraftSettings({ ...draftSettings, wifiOnly: e.target.checked })
                  }
                  className="w-5 h-5 accent-light-primary shrink-0"
                />
              </label>

              <label className="block space-y-1">
                <span className="block font-label text-label-sm text-light-on-surface dark:text-dark-on-surface">
                  Folder Penyimpanan Lokal
                </span>
                <input
                  type="text"
                  value={draftSettings.targetDir}
                  onChange={(e) =>
                    setDraftSettings({ ...draftSettings, targetDir: e.target.value })
                  }
                  className="w-full min-h-[40px] px-gutter-sm rounded bg-light-surface-container dark:bg-dark-surface-container-lowest border border-light-outline-variant dark:border-dark-outline-variant font-mono text-mono-sm"
                />
                <div className="flex gap-1.5 pt-1 flex-wrap">
                  {['/Download/WorkKit', '/Movies/WorkKit', '/Music/WorkKit'].map((preset) => (
                    <button
                      key={preset}
                      type="button"
                      onClick={() => setDraftSettings({ ...draftSettings, targetDir: preset })}
                      className="px-2 py-0.5 rounded bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant font-mono text-[10px]"
                    >
                      {preset}
                    </button>
                  ))}
                </div>
              </label>
            </div>

            <div className="flex justify-end gap-gutter-sm pt-2">
              <button
                type="button"
                onClick={() => setSettingsOpen(false)}
                className="min-h-[40px] px-gutter-lg rounded bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant font-label text-label-lg"
              >
                Batal
              </button>
              <button
                type="button"
                onClick={() => {
                  onUpdateDlSettings(draftSettings);
                  setSettingsOpen(false);
                }}
                className="min-h-[40px] px-gutter-lg rounded bg-light-primary dark:bg-dark-primary text-light-on-primary dark:text-dark-on-primary font-label text-label-lg"
              >
                Simpan
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
};
