import React, { useEffect, useMemo, useRef, useState } from 'react';
import { Capacitor } from '@capacitor/core';
import { AppLogEntry } from '../types';
import { formatBytes } from '../utils/media';
import {
  AndroidSaveFolder,
  ConvertedImageResult,
  convertImagesOffline,
  ImageOutputFormat,
  LoadedImageSource,
  loadImageSource,
  revokeObjectUrlSafe,
  saveConvertedImageToDevice,
  shareConvertedImage,
} from '../utils/imageConverter';
import { pickNativeImagesAsWebFiles } from '../utils/nativeBridge';
import { TopBar } from './TopBar';

interface ImageConverterViewProps {
  onBack: () => void;
  isDark?: boolean;
  onToggleTheme?: () => void;
  onTaskStateChange: (running: boolean) => void;
  onAddLog: (module: AppLogEntry['module'], message: string, level?: AppLogEntry['level']) => void;
}

const OUTPUT_FORMATS: Array<{
  id: ImageOutputFormat;
  label: string;
  hint: string;
  lossless?: boolean;
}> = [
  { id: 'jpg', label: 'JPG', hint: 'Kompatibilitas universal' },
  { id: 'png', label: 'PNG', hint: 'Lossless & transparansi', lossless: true },
  { id: 'webp', label: 'WEBP', hint: 'Ringkas untuk web & chat' },
  { id: 'pdf', label: 'PDF', hint: 'Dokumen siap cetak & kirim' },
];

const QUALITY_PRESETS = [
  { value: 100, label: 'Asli 100%' },
  { value: 90, label: 'Tinggi 90%' },
  { value: 80, label: 'Ideal 80%' },
  { value: 65, label: 'Hemat 65%' },
];

const WIDTH_PRESETS = [1920, 1280, 800];

export const ImageConverterView: React.FC<ImageConverterViewProps> = ({
  onBack,
  isDark,
  onToggleTheme,
  onTaskStateChange,
  onAddLog,
}) => {
  const isNative = Capacitor.isNativePlatform();

  const [sources, setSources] = useState<LoadedImageSource[]>([]);
  const [results, setResults] = useState<ConvertedImageResult[]>([]);
  const [loadingFiles, setLoadingFiles] = useState(false);
  const [isDragging, setIsDragging] = useState(false);

  const [outputFormat, setOutputFormat] = useState<ImageOutputFormat>('jpg');
  const [quality, setQuality] = useState<number>(85);
  const [resizeEnabled, setResizeEnabled] = useState<boolean>(false);
  const [maintainAspectRatio, setMaintainAspectRatio] = useState<boolean>(true);
  const [maxWidthInput, setMaxWidthInput] = useState<string>('1280');
  const [maxHeightInput, setMaxHeightInput] = useState<string>('1280');
  const [combinePdf, setCombinePdf] = useState<boolean>(true);
  const [androidFolder, setAndroidFolder] = useState<AndroidSaveFolder>('Documents');

  const [converting, setConverting] = useState(false);
  const [progress, setProgress] = useState(0);
  const [statusText, setStatusText] = useState('Siap dikonversi');
  const [busyResultId, setBusyResultId] = useState<string | null>(null);
  const [savingAll, setSavingAll] = useState(false);
  const [errorMsg, setErrorMsg] = useState<string | null>(null);
  const [toastMsg, setToastMsg] = useState<string | null>(null);

  const galleryInputRef = useRef<HTMLInputElement | null>(null);
  const filesInputRef = useRef<HTMLInputElement | null>(null);
  const toastTimerRef = useRef<number | null>(null);
  const sourcesRef = useRef<LoadedImageSource[]>([]);
  sourcesRef.current = sources;
  const resultsRef = useRef<ConvertedImageResult[]>([]);
  resultsRef.current = results;

  const showToast = (msg: string) => {
    setToastMsg(msg);
    if (toastTimerRef.current !== null) {
      window.clearTimeout(toastTimerRef.current);
    }
    toastTimerRef.current = window.setTimeout(() => {
      setToastMsg(null);
      toastTimerRef.current = null;
    }, 3400);
  };

  useEffect(() => {
    return () => {
      if (toastTimerRef.current !== null) {
        window.clearTimeout(toastTimerRef.current);
      }
      sourcesRef.current.forEach((s) => revokeObjectUrlSafe(s.previewUrl));
      resultsRef.current.forEach((r) => revokeObjectUrlSafe(r.previewUrl));
    };
  }, []);

  const clearResults = () => {
    setResults((prev) => {
      const sourceUrls = new Set(sourcesRef.current.map((s) => s.previewUrl));
      prev.forEach((r) => {
        if (!sourceUrls.has(r.previewUrl)) {
          revokeObjectUrlSafe(r.previewUrl);
        }
      });
      return [];
    });
  };

  const handleIncomingFiles = async (fileList: FileList | File[]) => {
    const picked = Array.from(fileList);
    if (picked.length === 0) return;

    setErrorMsg(null);
    setLoadingFiles(true);
    clearResults();

    const loaded: LoadedImageSource[] = [];
    const errors: string[] = [];

    for (const file of picked) {
      try {
        const item = await loadImageSource(file);
        loaded.push(item);
      } catch (err) {
        const detail = err instanceof Error ? err.message : 'Format tidak didukung';
        errors.push(`${file.name}: ${detail}`);
        onAddLog('Image Converter', `Gagal memuat ${file.name}: ${detail}`, 'warning');
      }
    }

    if (loaded.length > 0) {
      setSources((prev) => [...prev, ...loaded]);
      onAddLog(
        'Image Converter',
        `Memuat ${loaded.length} gambar (${loaded.map((l) => l.originalFormat).join(', ')})`,
        'info'
      );
    }

    if (errors.length > 0) {
      setErrorMsg(errors[0]);
    }
    setLoadingFiles(false);
  };

  const handlePickFromGallery = async () => {
    if (loadingFiles) return;
    setErrorMsg(null);
    try {
      const picked = await pickNativeImagesAsWebFiles('gallery', true);
      if (picked !== null) {
        if (picked.length > 0) {
          await handleIncomingFiles(picked);
        }
        return;
      }
    } catch (err) {
      const msg = err instanceof Error ? err.message : 'Gagal membuka galeri perangkat.';
      setErrorMsg(msg);
      onAddLog('Image Converter', msg, 'error');
      return;
    }
    galleryInputRef.current?.click();
  };

  const handlePickFromFiles = async () => {
    if (loadingFiles) return;
    setErrorMsg(null);
    try {
      const picked = await pickNativeImagesAsWebFiles('files', true);
      if (picked !== null) {
        if (picked.length > 0) {
          await handleIncomingFiles(picked);
        }
        return;
      }
    } catch (err) {
      const msg = err instanceof Error ? err.message : 'Gagal membuka File Manager.';
      setErrorMsg(msg);
      onAddLog('Image Converter', msg, 'error');
      return;
    }
    filesInputRef.current?.click();
  };

  const handleRemoveSource = (id: string) => {
    setSources((prev) => {
      const target = prev.find((s) => s.id === id);
      if (target) {
        revokeObjectUrlSafe(target.previewUrl);
      }
      return prev.filter((s) => s.id !== id);
    });
    clearResults();
  };

  const handleClearAll = () => {
    sources.forEach((s) => revokeObjectUrlSafe(s.previewUrl));
    setSources([]);
    clearResults();
    setProgress(0);
    setStatusText('Siap dikonversi');
    setErrorMsg(null);
  };

  const totalSourceBytes = useMemo(
    () => sources.reduce((sum, s) => sum + s.originalSizeBytes, 0),
    [sources]
  );

  const selectedFormatMeta = useMemo(
    () => OUTPUT_FORMATS.find((f) => f.id === outputFormat) || OUTPUT_FORMATS[0],
    [outputFormat]
  );

  const handleConvert = async () => {
    if (sources.length === 0 || converting) return;

    setErrorMsg(null);
    clearResults();
    setConverting(true);
    setProgress(5);
    setStatusText('Menyiapkan kanvas konversi...');
    onTaskStateChange(true);

    const parsedW = Number(maxWidthInput) || 1280;
    const parsedH = Number(maxHeightInput) || 1280;

    try {
      const converted = await convertImagesOffline(
        sources,
        {
          format: outputFormat,
          quality,
          resizeEnabled,
          maintainAspectRatio,
          maxWidth: parsedW,
          maxHeight: parsedH,
          combinePdf: outputFormat === 'pdf' && sources.length > 1 && combinePdf,
        },
        (pct, text) => {
          setProgress(pct);
          setStatusText(text);
        }
      );

      setResults(converted);
      setProgress(100);
      setStatusText(`${converted.length} hasil siap disimpan atau dibagikan`);
      onAddLog(
        'Image Converter',
        `Berhasil mengonversi ${sources.length} gambar ke ${outputFormat.toUpperCase()} (${converted.length} berkas output).`,
        'success'
      );
    } catch (err) {
      const msg = err instanceof Error ? err.message : 'Gagal mengonversi gambar.';
      setErrorMsg(msg);
      setStatusText('Konversi gagal');
      onAddLog('Image Converter', msg, 'error');
    } finally {
      setConverting(false);
      onTaskStateChange(false);
    }
  };

  const handleSaveOne = async (item: ConvertedImageResult) => {
    if (busyResultId) return;
    setBusyResultId(item.id);
    setErrorMsg(null);
    try {
      const saved = await saveConvertedImageToDevice(item, androidFolder);
      setResults((prev) =>
        prev.map((r) =>
          r.id === item.id
            ? { ...r, savedLabel: saved.savedLabel, savedUri: saved.savedUri }
            : r
        )
      );
      showToast(`Tersimpan: ${saved.savedLabel}`);
      onAddLog('Image Converter', `Disimpan ke ${saved.savedLabel}`, 'success');
    } catch (err) {
      const msg = err instanceof Error ? err.message : 'Gagal menyimpan berkas.';
      setErrorMsg(msg);
      onAddLog('Image Converter', msg, 'error');
    } finally {
      setBusyResultId(null);
    }
  };

  const handleSaveAll = async () => {
    if (results.length === 0 || savingAll) return;
    setSavingAll(true);
    setErrorMsg(null);
    let savedCount = 0;
    try {
      for (const item of results) {
        const saved = await saveConvertedImageToDevice(item, androidFolder);
        savedCount += 1;
        setResults((prev) =>
          prev.map((r) =>
            r.id === item.id
              ? { ...r, savedLabel: saved.savedLabel, savedUri: saved.savedUri }
              : r
          )
        );
      }
      showToast(`${savedCount} berkas disimpan ke perangkat`);
      onAddLog('Image Converter', `${savedCount} berkas hasil disimpan ke ${androidFolder}.`, 'success');
    } catch (err) {
      const msg = err instanceof Error ? err.message : 'Gagal menyimpan sebagian berkas.';
      setErrorMsg(msg);
      onAddLog('Image Converter', msg, 'error');
    } finally {
      setSavingAll(false);
    }
  };

  const handleShareOne = async (item: ConvertedImageResult) => {
    if (busyResultId) return;
    setBusyResultId(item.id);
    setErrorMsg(null);
    try {
      await shareConvertedImage(item);
      if (!isNative) {
        showToast(`Menyiapkan share / unduhan ${item.outputFilename}`);
      }
      onAddLog('Image Converter', `Membagikan ${item.outputFilename}`, 'info');
    } catch (err) {
      const msg = err instanceof Error ? err.message : 'Gagal membagikan berkas.';
      // Ignore user dismissing native Android share sheet
      if (!/cancel/i.test(msg)) {
        setErrorMsg(msg);
        onAddLog('Image Converter', msg, 'warning');
      }
    } finally {
      setBusyResultId(null);
    }
  };

  const totalOutputBytes = useMemo(
    () => results.reduce((sum, r) => sum + r.outputSizeBytes, 0),
    [results]
  );

  return (
    <div className="min-h-screen w-full max-w-[480px] sm:max-w-2xl lg:max-w-4xl mx-auto flex flex-col bg-light-surface dark:bg-dark-surface sm:border-x sm:border-light-outline-variant/60 dark:sm:border-dark-outline-variant/60 transition-colors duration-200">
      <TopBar
        title="Image Converter"
        onBack={onBack}
        isDark={isDark}
        onToggleTheme={onToggleTheme}
        rightSlot={
          <span className="px-2.5 py-0.5 rounded-full bg-light-secondary-container dark:bg-dark-secondary-container text-light-on-secondary-container dark:text-dark-on-secondary-container font-label text-label-sm whitespace-nowrap">
            Lokal
          </span>
        }
      />

      <input
        ref={galleryInputRef}
        type="file"
        accept="image/*,.heic,.heif,.heifz,.hif,.avif"
        multiple
        className="hidden"
        onChange={(e) => {
          if (e.target.files) void handleIncomingFiles(e.target.files);
          e.target.value = '';
        }}
      />

      <input
        ref={filesInputRef}
        type="file"
        multiple
        className="hidden"
        onChange={(e) => {
          if (e.target.files) void handleIncomingFiles(e.target.files);
          e.target.value = '';
        }}
      />

      <main className="flex-1 px-4 sm:px-5 py-4 pb-28 flex flex-col gap-5 lg:grid lg:grid-cols-12 lg:items-start lg:gap-6">
        {/* Kolom Kiri (Langkah 1: Upload & Pratinjau Sumber) */}
        <div className="flex flex-col gap-4 lg:col-span-6 min-w-0">
          <section aria-label="Pilih sumber gambar" className="flex flex-col gap-2.5">
            <div className="flex items-center justify-between gap-2">
              <span className="font-label text-label-sm uppercase text-light-on-surface-variant dark:text-dark-on-surface-variant">
                1. Sumber Gambar
              </span>
              {sources.length > 0 && (
                <button
                  type="button"
                  onClick={handleClearAll}
                  className="font-label text-label-sm text-light-error dark:text-dark-error hover:underline"
                >
                  Hapus Semua ({sources.length})
                </button>
              )}
            </div>

            {/* Tombol Pilih Galeri & Berkas (Multi-file) */}
            <div className="grid grid-cols-2 gap-3">
              <button
                type="button"
                onClick={() => void handlePickFromGallery()}
                disabled={loadingFiles}
                className="inline-flex items-center justify-center gap-2 min-h-[44px] px-3 rounded-md bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant dark:border-dark-outline-variant text-light-on-surface dark:text-dark-on-surface font-label text-label-lg hover:border-light-primary dark:hover:border-dark-primary active:scale-[0.98] disabled:opacity-50 transition-all duration-150"
              >
                <span className="material-symbols-outlined text-[18px] text-light-primary dark:text-dark-primary shrink-0">
                  photo_library
                </span>
                <span>Galeri</span>
              </button>

              <button
                type="button"
                onClick={() => void handlePickFromFiles()}
                disabled={loadingFiles}
                className="inline-flex items-center justify-center gap-2 min-h-[44px] px-3 rounded-md bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant dark:border-dark-outline-variant text-light-on-surface dark:text-dark-on-surface font-label text-label-lg hover:border-light-primary dark:hover:border-dark-primary active:scale-[0.98] disabled:opacity-50 transition-all duration-150"
              >
                <span className="material-symbols-outlined text-[18px] text-light-primary dark:text-dark-primary shrink-0">
                  folder_open
                </span>
                <span>Berkas</span>
              </button>
            </div>

            {/* Dropzone Upload Area */}
            <div
              onDragOver={(e) => {
                e.preventDefault();
                setIsDragging(true);
              }}
              onDragLeave={() => setIsDragging(false)}
              onDrop={(e) => {
                e.preventDefault();
                setIsDragging(false);
                if (e.dataTransfer.files) {
                  void handleIncomingFiles(e.dataTransfer.files);
                }
              }}
              onClick={() => void handlePickFromFiles()}
              role="button"
              tabIndex={0}
              onKeyDown={(e) => {
                if (e.key === 'Enter' || e.key === ' ') {
                  e.preventDefault();
                  void handlePickFromFiles();
                }
              }}
              className={`cursor-pointer rounded-md border border-dashed p-4 text-center flex flex-col items-center justify-center gap-1.5 transition-colors ${
                isDragging
                  ? 'bg-light-primary-container/60 dark:bg-dark-primary-container/40 border-light-primary dark:border-dark-primary'
                  : 'bg-light-surface-container-low dark:bg-dark-surface-container-low border-light-outline-variant dark:border-dark-outline-variant hover:border-light-primary dark:hover:border-dark-primary'
              }`}
            >
              <span className="material-symbols-outlined text-[24px] text-light-primary dark:text-dark-primary">
                {loadingFiles ? 'hourglass_top' : 'add_photo_alternate'}
              </span>
              <p className="font-title text-[14px] text-light-on-surface dark:text-dark-on-surface">
                {loadingFiles
                  ? 'Memproses pratinjau & dekode HEIC/HEIFZ...'
                  : sources.length === 0
                    ? 'Pilih atau tarik banyak gambar ke sini'
                    : 'Tambah gambar lain ke antrean konversi'}
              </p>
              <p className="font-body text-body-sm text-light-on-surface-variant dark:text-dark-on-surface-variant">
                Mendukung JPG, PNG, WEBP, AVIF, GIF, SVG, HEIC, HEIF, &amp; HEIFZ
              </p>
            </div>

            {errorMsg && (
              <div
                role="alert"
                className="rounded-md p-3 bg-light-error-container dark:bg-dark-error-container text-light-on-error-container dark:text-dark-on-error-container flex items-start gap-2"
              >
                <span className="material-symbols-outlined text-[18px] shrink-0 mt-0.5">
                  error
                </span>
                <p className="font-body text-body-sm flex-1">{errorMsg}</p>
              </div>
            )}

            {/* Daftar Preview Gambar Sumber */}
            {sources.length > 0 && (
              <div className="flex flex-col gap-2">
                {sources.map((item) => (
                  <article
                    key={item.id}
                    className="bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant dark:border-dark-outline-variant rounded-md p-3 flex items-center gap-3"
                  >
                    <div className="w-16 h-16 rounded-md border border-light-outline-variant dark:border-dark-outline-variant bg-light-surface-container dark:bg-dark-surface-container overflow-hidden shrink-0 flex items-center justify-center">
                      <img
                        src={item.previewUrl}
                        alt={`Pratinjau ${item.name}`}
                        referrerPolicy="no-referrer"
                        className="w-full h-full object-cover"
                      />
                    </div>
                    <div className="flex-1 min-w-0 flex flex-col gap-1">
                      <div className="flex items-center justify-between gap-2">
                        <h2 className="font-title text-[14px] font-semibold text-light-on-surface dark:text-dark-on-surface truncate">
                          {item.name}
                        </h2>
                        <span className="px-2 py-0.5 rounded-full bg-light-primary-container dark:bg-dark-secondary-container text-light-on-primary-container dark:text-dark-on-secondary-container font-mono text-mono-sm shrink-0">
                          {item.originalFormat}
                        </span>
                      </div>
                      <div className="flex items-center gap-2 text-light-on-surface-variant dark:text-dark-on-surface-variant font-mono text-mono-sm">
                        <span className="tabular-nums">{formatBytes(item.originalSizeBytes)}</span>
                        <span aria-hidden="true">·</span>
                        <span className="text-light-primary dark:text-dark-primary tabular-nums">
                          {item.width}×{item.height} px
                        </span>
                      </div>
                    </div>
                    <button
                      type="button"
                      onClick={() => handleRemoveSource(item.id)}
                      aria-label={`Hapus ${item.name}`}
                      className="inline-flex items-center justify-center w-9 h-9 rounded-md text-light-on-surface-variant dark:text-dark-on-surface-variant hover:text-light-error dark:hover:text-dark-error hover:bg-light-surface-container dark:hover:bg-dark-surface-container shrink-0 transition-colors"
                    >
                      <span className="material-symbols-outlined text-[18px]">close</span>
                    </button>
                  </article>
                ))}

                <div className="px-1 flex items-center justify-between font-body text-body-sm text-light-on-surface-variant dark:text-dark-on-surface-variant">
                  <span>{sources.length} gambar siap dikonversi</span>
                  <span className="font-mono text-mono-sm tabular-nums">
                    Total {formatBytes(totalSourceBytes)}
                  </span>
                </div>
              </div>
            )}
          </section>
        </div>

        {/* Kolom Kanan (Langkah 2 & 3: Format Tujuan, Kualitas, Resize, Progress & Hasil) */}
        <div className="flex flex-col gap-5 lg:col-span-6 min-w-0">
          {/* Langkah 2: Format Output */}
          <section aria-label="Pilih format tujuan" className="flex flex-col gap-2.5">
            <div className="flex items-center justify-between gap-2">
              <span className="font-label text-label-sm uppercase text-light-on-surface-variant dark:text-dark-on-surface-variant">
                2. Format Tujuan
              </span>
              <span className="font-body text-body-sm text-light-on-surface-variant dark:text-dark-on-surface-variant">
                {selectedFormatMeta.hint}
              </span>
            </div>

            <div className="grid grid-cols-4 gap-2" role="radiogroup" aria-label="Format output">
              {OUTPUT_FORMATS.map((fmt) => {
                const active = outputFormat === fmt.id;
                return (
                  <button
                    key={fmt.id}
                    type="button"
                    role="radio"
                    aria-checked={active}
                    onClick={() => setOutputFormat(fmt.id)}
                    className={`min-h-[44px] px-2 rounded-full font-mono text-mono-md transition-colors duration-100 ${
                      active
                        ? 'bg-light-primary dark:bg-dark-primary text-light-on-primary dark:text-dark-on-primary'
                        : 'bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant dark:border-dark-outline-variant text-light-on-surface dark:text-dark-on-surface hover:border-light-primary dark:hover:border-dark-primary'
                    }`}
                  >
                    {fmt.label}
                  </button>
                );
              })}
            </div>

            {outputFormat === 'pdf' && sources.length > 1 && (
              <div className="bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant dark:border-dark-outline-variant rounded-md p-3.5 flex items-center justify-between gap-3">
                <div className="flex flex-col gap-0.5">
                  <span className="font-title text-[14px] font-semibold text-light-on-surface dark:text-dark-on-surface">
                    Gabung ke 1 Dokumen PDF
                  </span>
                  <span className="font-body text-body-sm text-light-on-surface-variant dark:text-dark-on-surface-variant">
                    {combinePdf
                      ? `${sources.length} halaman dalam 1 berkas PDF`
                      : 'Buat 1 berkas PDF terpisah per gambar'}
                  </span>
                </div>
                <button
                  type="button"
                  role="switch"
                  aria-checked={combinePdf}
                  aria-label="Gabung ke 1 dokumen PDF"
                  onClick={() => setCombinePdf((v) => !v)}
                  className={`relative inline-flex items-center h-7 w-12 shrink-0 cursor-pointer rounded-full border p-0.5 transition-colors duration-150 ${
                    combinePdf
                      ? 'bg-light-primary dark:bg-dark-primary border-light-primary dark:border-dark-primary'
                      : 'bg-light-surface-container-high dark:bg-dark-surface-container-high border-light-outline-variant dark:border-dark-outline-variant'
                  }`}
                >
                  <span
                    className={`inline-block h-5 w-5 rounded-full bg-white transition-transform duration-150 ${
                      combinePdf ? 'translate-x-5' : 'translate-x-0'
                    }`}
                  />
                </button>
              </div>
            )}
          </section>

          {/* Langkah 3: Kualitas Kompresi & Opsi Resize */}
          <section aria-label="Pengaturan kualitas dan resize" className="flex flex-col gap-2.5">
            <span className="font-label text-label-sm uppercase text-light-on-surface-variant dark:text-dark-on-surface-variant">
              3. Kualitas &amp; Resize
            </span>

            <article className="bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant dark:border-dark-outline-variant rounded-md p-4 flex flex-col gap-4">
              {/* Kualitas Kompresi */}
              <div className="flex flex-col gap-2.5">
                <div className="flex items-center justify-between gap-2">
                  <span className="font-title text-[15px] font-semibold text-light-on-surface dark:text-dark-on-surface">
                    Kualitas Kompresi
                  </span>
                  <span className="font-mono text-mono-sm text-light-primary dark:text-dark-primary tabular-nums">
                    {outputFormat === 'png'
                      ? 'Lossless (100%)'
                      : quality >= 100
                        ? 'Tanpa Kompresi (100%)'
                        : `${quality}%`}
                  </span>
                </div>

                <input
                  type="range"
                  min={10}
                  max={100}
                  step={5}
                  disabled={outputFormat === 'png'}
                  aria-label="Slider kualitas kompresi gambar"
                  value={outputFormat === 'png' ? 100 : quality}
                  onChange={(e) => setQuality(Number(e.target.value))}
                  className="w-full accent-light-primary dark:accent-dark-primary disabled:opacity-45 cursor-pointer"
                />

                <div className="flex items-center justify-between font-mono text-[11px] text-light-on-surface-variant dark:text-dark-on-surface-variant tabular-nums">
                  <span>10% (Kecil)</span>
                  <span>55%</span>
                  <span>100% (Tanpa Kompresi)</span>
                </div>

                <div className="grid grid-cols-2 sm:grid-cols-4 gap-2">
                  {QUALITY_PRESETS.map((preset) => {
                    const active = outputFormat !== 'png' && quality === preset.value;
                    return (
                      <button
                        key={preset.value}
                        type="button"
                        disabled={outputFormat === 'png'}
                        onClick={() => setQuality(preset.value)}
                        className={`min-h-[40px] px-2 rounded-md border font-label text-label-sm transition-colors duration-100 disabled:opacity-45 ${
                          active
                            ? 'bg-light-primary-container dark:bg-dark-secondary-container border-light-primary dark:border-dark-primary text-light-on-primary-container dark:text-dark-on-secondary-container'
                            : 'bg-light-surface-container dark:bg-dark-surface-container border-light-outline-variant dark:border-dark-outline-variant text-light-on-surface dark:text-dark-on-surface'
                        }`}
                      >
                        {preset.label}
                      </button>
                    );
                  })}
                </div>

                <p className="font-body text-[12px] text-light-on-surface-variant dark:text-dark-on-surface-variant">
                  {outputFormat === 'png'
                    ? 'Format PNG bersifat lossless — piksel asli terjaga 100% tanpa pengurangan kualitas.'
                    : quality >= 100
                      ? 'Mode 100% menjaga kualitas penuh tanpa kompresi lossy tambahan (pilih PNG jika butuh 100% lossless dari HEIC/HEIFZ).'
                      : 'Pilih "Asli 100%" atau format PNG jika tidak ingin kualitas gambar dikompresi.'}
                </p>
              </div>

              {/* Opsi Resize */}
              <div className="pt-3.5 border-t border-light-outline-variant dark:border-dark-outline-variant flex flex-col gap-3">
                <div className="flex items-center justify-between gap-3">
                  <div className="flex flex-col gap-0.5">
                    <span className="font-title text-[15px] font-semibold text-light-on-surface dark:text-dark-on-surface">
                      Ubah Ukuran (Resize)
                    </span>
                    <span className="font-body text-body-sm text-light-on-surface-variant dark:text-dark-on-surface-variant">
                      {resizeEnabled
                        ? maintainAspectRatio
                          ? `Lebar maksimal ${maxWidthInput || '1280'} px · Rasio asli`
                          : `Ukuran tepat ${maxWidthInput || '1280'}×${maxHeightInput || '1280'} px`
                        : 'Pertahankan resolusi piksel asli'}
                    </span>
                  </div>
                  <button
                    type="button"
                    role="switch"
                    aria-checked={resizeEnabled}
                    aria-label="Aktifkan ubah ukuran gambar"
                    onClick={() => setResizeEnabled((v) => !v)}
                    className={`relative inline-flex items-center h-7 w-12 shrink-0 cursor-pointer rounded-full border p-0.5 transition-colors duration-150 ${
                      resizeEnabled
                        ? 'bg-light-primary dark:bg-dark-primary border-light-primary dark:border-dark-primary'
                        : 'bg-light-surface-container-high dark:bg-dark-surface-container-high border-light-outline-variant dark:border-dark-outline-variant'
                    }`}
                  >
                    <span
                      className={`inline-block h-5 w-5 rounded-full bg-white transition-transform duration-150 ${
                        resizeEnabled ? 'translate-x-5' : 'translate-x-0'
                      }`}
                    />
                  </button>
                </div>

                {resizeEnabled && (
                  <div className="flex flex-col gap-3 pt-1">
                    <div className="flex items-center justify-between gap-2">
                      <span className="font-body text-body-sm text-light-on-surface dark:text-dark-on-surface">
                        Pertahankan Rasio Aspek
                      </span>
                      <button
                        type="button"
                        role="switch"
                        aria-checked={maintainAspectRatio}
                        aria-label="Pertahankan rasio aspek"
                        onClick={() => setMaintainAspectRatio((v) => !v)}
                        className={`relative inline-flex items-center h-6 w-11 shrink-0 cursor-pointer rounded-full border p-0.5 transition-colors duration-150 ${
                          maintainAspectRatio
                            ? 'bg-light-primary dark:bg-dark-primary border-light-primary dark:border-dark-primary'
                            : 'bg-light-surface-container-high dark:bg-dark-surface-container-high border-light-outline-variant dark:border-dark-outline-variant'
                        }`}
                      >
                        <span
                          className={`inline-block h-4 w-4 rounded-full bg-white transition-transform duration-150 ${
                            maintainAspectRatio ? 'translate-x-5' : 'translate-x-0'
                          }`}
                        />
                      </button>
                    </div>

                    <div className="grid grid-cols-3 gap-2">
                      {WIDTH_PRESETS.map((w) => {
                        const active = maxWidthInput === String(w);
                        return (
                          <button
                            key={w}
                            type="button"
                            onClick={() => setMaxWidthInput(String(w))}
                            className={`min-h-[38px] rounded-md border font-mono text-mono-sm tabular-nums transition-colors ${
                              active
                                ? 'bg-light-primary-container dark:bg-dark-secondary-container border-light-primary dark:border-dark-primary text-light-on-primary-container dark:text-dark-on-secondary-container'
                                : 'bg-light-surface-container dark:bg-dark-surface-container border-light-outline-variant dark:border-dark-outline-variant text-light-on-surface dark:text-dark-on-surface'
                            }`}
                          >
                            {w} px
                          </button>
                        );
                      })}
                    </div>

                    <div
                      className={`grid gap-2.5 ${
                        maintainAspectRatio ? 'grid-cols-1' : 'grid-cols-2'
                      }`}
                    >
                      <label className="flex flex-col gap-1">
                        <span className="font-label text-label-sm text-light-on-surface-variant dark:text-dark-on-surface-variant">
                          {maintainAspectRatio ? 'Lebar Maksimal (px)' : 'Lebar (px)'}
                        </span>
                        <input
                          type="number"
                          min={16}
                          max={8192}
                          value={maxWidthInput}
                          onChange={(e) => setMaxWidthInput(e.target.value)}
                          className="h-10 px-3 rounded-md bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant font-mono text-mono-md text-light-on-surface dark:text-dark-on-surface focus:outline-none focus:border-light-primary dark:focus:border-dark-primary"
                        />
                      </label>

                      {!maintainAspectRatio && (
                        <label className="flex flex-col gap-1">
                          <span className="font-label text-label-sm text-light-on-surface-variant dark:text-dark-on-surface-variant">
                            Tinggi (px)
                          </span>
                          <input
                            type="number"
                            min={16}
                            max={8192}
                            value={maxHeightInput}
                            onChange={(e) => setMaxHeightInput(e.target.value)}
                            className="h-10 px-3 rounded-md bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant font-mono text-mono-md text-light-on-surface dark:text-dark-on-surface focus:outline-none focus:border-light-primary dark:focus:border-dark-primary"
                          />
                        </label>
                      )}
                    </div>
                  </div>
                )}
              </div>
            </article>

            {/* Ringkasan & Progress Bar */}
            <article className="bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant dark:border-dark-outline-variant rounded-md p-4 flex flex-col gap-3">
              <div className="flex items-center justify-between gap-2">
                <div className="flex flex-col gap-0.5 min-w-0">
                  <span className="font-mono text-mono-sm text-light-on-surface-variant dark:text-dark-on-surface-variant truncate">
                    {sources.length > 0
                      ? `${sources.length === 1 ? sources[0].originalFormat : `${sources.length} GAMBAR`} → ${outputFormat.toUpperCase()}`
                      : `PILIH GAMBAR → ${outputFormat.toUpperCase()}`}
                  </span>
                  <span className="font-title text-[14px] font-semibold text-light-primary dark:text-dark-primary truncate">
                    {converting
                      ? statusText
                      : results.length > 0
                        ? `${formatBytes(totalSourceBytes)} → ${formatBytes(totalOutputBytes)}`
                        : outputFormat === 'png'
                          ? 'Lossless Canvas (Client-side)'
                          : `Kualitas ${quality}% · Offline Canvas`}
                  </span>
                </div>

                <span
                  role="status"
                  className={`inline-flex items-center px-2.5 py-1 rounded-full font-label text-label-sm whitespace-nowrap shrink-0 ${
                    converting
                      ? 'bg-light-warning-container dark:bg-dark-warning-container text-light-on-warning-container dark:text-dark-on-warning-container'
                      : results.length > 0
                        ? 'bg-light-success-container dark:bg-dark-success-container text-light-on-success-container dark:text-dark-on-success-container'
                        : 'bg-light-secondary-container dark:bg-dark-secondary-container text-light-on-secondary-container dark:text-dark-on-secondary-container'
                  }`}
                >
                  {converting ? 'Proses' : results.length > 0 ? 'Selesai' : 'Siap'}
                </span>
              </div>

              {(converting || results.length > 0) && (
                <div className="flex flex-col gap-1.5 pt-2.5 border-t border-light-outline-variant dark:border-dark-outline-variant">
                  <div className="flex items-center justify-between gap-2">
                    <span className="font-body text-body-sm text-light-on-surface dark:text-dark-on-surface truncate">
                      {statusText}
                    </span>
                    <span className="font-mono text-mono-sm text-light-primary dark:text-dark-primary tabular-nums shrink-0">
                      {progress}%
                    </span>
                  </div>
                  <div className="w-full h-2.5 rounded-full bg-light-surface-container-high dark:bg-dark-surface-container-high overflow-hidden">
                    <div
                      style={{ width: `${Math.max(4, Math.min(100, progress))}%` }}
                      className="h-full bg-light-primary dark:bg-dark-primary rounded-full transition-all duration-150"
                    />
                  </div>
                </div>
              )}
            </article>
          </section>

          {/* Langkah 4: Hasil Konversi & Save / Share */}
          {results.length > 0 && (
            <section aria-label="Hasil konversi gambar" className="flex flex-col gap-2.5">
              <div className="flex items-center justify-between gap-2 flex-wrap">
                <span className="font-label text-label-sm uppercase text-light-on-surface-variant dark:text-dark-on-surface-variant">
                  4. Hasil Konversi ({results.length})
                </span>
                {results.length > 1 && (
                  <button
                    type="button"
                    onClick={() => void handleSaveAll()}
                    disabled={savingAll}
                    className="inline-flex items-center gap-1 px-3 py-1.5 rounded-full bg-light-primary-container dark:bg-dark-secondary-container text-light-on-primary-container dark:text-dark-on-secondary-container font-label text-label-sm hover:opacity-90 disabled:opacity-50"
                  >
                    <span className="material-symbols-outlined text-[15px]">download</span>
                    <span>{savingAll ? 'Menyimpan...' : 'Simpan Semua'}</span>
                  </button>
                )}
              </div>

              {isNative && (
                <div className="bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant dark:border-dark-outline-variant rounded-md p-3 flex items-center justify-between gap-2 flex-wrap">
                  <span className="font-body text-body-sm text-light-on-surface-variant dark:text-dark-on-surface-variant">
                    Folder simpan Android:
                  </span>
                  <div className="inline-flex items-center gap-1">
                    {(['Documents', 'Pictures', 'Download'] as AndroidSaveFolder[]).map((dir) => (
                      <button
                        key={dir}
                        type="button"
                        onClick={() => setAndroidFolder(dir)}
                        className={`px-2.5 py-1 rounded-full font-mono text-[11px] transition-colors ${
                          androidFolder === dir
                            ? 'bg-light-primary dark:bg-dark-primary text-light-on-primary dark:text-dark-on-primary'
                            : 'bg-light-surface-container dark:bg-dark-surface-container text-light-on-surface-variant dark:text-dark-on-surface-variant'
                        }`}
                      >
                        {dir}
                      </button>
                    ))}
                  </div>
                </div>
              )}

              <div className="flex flex-col gap-3">
                {results.map((res) => {
                  const diffRatio =
                    res.sourceSizeBytes > 0
                      ? Math.round((1 - res.outputSizeBytes / res.sourceSizeBytes) * 100)
                      : 0;
                  const isBusy = busyResultId === res.id || savingAll;

                  return (
                    <article
                      key={res.id}
                      className="bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant dark:border-dark-outline-variant rounded-md p-3.5 flex flex-col gap-3"
                    >
                      <div className="flex items-center gap-3">
                        <div className="w-16 h-16 rounded-md border border-light-outline-variant dark:border-dark-outline-variant bg-light-surface-container dark:bg-dark-surface-container overflow-hidden shrink-0 flex items-center justify-center relative">
                          <img
                            src={res.previewUrl}
                            alt={`Hasil ${res.outputFilename}`}
                            referrerPolicy="no-referrer"
                            className="w-full h-full object-cover"
                          />
                          {res.outputFormat === 'pdf' && (
                            <span className="absolute inset-x-0 bottom-0 py-0.5 text-center bg-black/70 text-white font-mono text-[10px]">
                              PDF{res.pageCount && res.pageCount > 1 ? ` · ${res.pageCount}p` : ''}
                            </span>
                          )}
                        </div>

                        <div className="flex-1 min-w-0 flex flex-col gap-1">
                          <div className="flex items-center justify-between gap-2">
                            <h3 className="font-title text-[14px] font-semibold text-light-on-surface dark:text-dark-on-surface truncate">
                              {res.outputFilename}
                            </h3>
                            <span
                              className={`px-2 py-0.5 rounded-full font-mono text-[11px] tabular-nums shrink-0 ${
                                diffRatio > 0
                                  ? 'bg-light-success-container dark:bg-dark-success-container text-light-on-success-container dark:text-dark-on-success-container'
                                  : 'bg-light-surface-container dark:bg-dark-surface-container text-light-on-surface-variant dark:text-dark-on-surface-variant'
                              }`}
                            >
                              {diffRatio > 0
                                ? `Hemat ${diffRatio}%`
                                : diffRatio < 0
                                  ? `+${Math.abs(diffRatio)}%`
                                  : 'Sama'}
                            </span>
                          </div>

                          <div className="flex items-center gap-1.5 flex-wrap font-mono text-mono-sm tabular-nums">
                            <span className="text-light-on-surface-variant dark:text-dark-on-surface-variant line-through">
                              {formatBytes(res.sourceSizeBytes)}
                            </span>
                            <span aria-hidden="true" className="text-light-primary dark:text-dark-primary">
                              →
                            </span>
                            <span className="font-semibold text-light-primary dark:text-dark-primary">
                              {formatBytes(res.outputSizeBytes)}
                            </span>
                            <span aria-hidden="true" className="text-light-outline-variant dark:text-dark-outline-variant">
                              ·
                            </span>
                            <span className="text-light-on-surface-variant dark:text-dark-on-surface-variant">
                              {res.width}×{res.height}
                            </span>
                          </div>

                          {res.savedLabel && (
                            <p className="font-mono text-[11px] text-light-success dark:text-dark-success truncate">
                              Tersimpan: {res.savedLabel}
                            </p>
                          )}
                        </div>
                      </div>

                      <div className="grid grid-cols-2 gap-2.5">
                        <button
                          type="button"
                          disabled={isBusy}
                          onClick={() => void handleSaveOne(res)}
                          className="min-h-[42px] px-3 rounded-md bg-light-primary dark:bg-dark-primary text-light-on-primary dark:text-dark-on-primary font-label text-label-sm inline-flex items-center justify-center gap-1.5 hover:opacity-90 disabled:opacity-50 transition-opacity"
                        >
                          <span className="material-symbols-outlined text-[17px]">save_alt</span>
                          <span>Save to Device</span>
                        </button>

                        <button
                          type="button"
                          disabled={isBusy}
                          onClick={() => void handleShareOne(res)}
                          className="min-h-[42px] px-3 rounded-md bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant text-light-on-surface dark:text-dark-on-surface font-label text-label-sm inline-flex items-center justify-center gap-1.5 hover:border-light-primary dark:hover:border-dark-primary disabled:opacity-50 transition-colors"
                        >
                          <span className="material-symbols-outlined text-[17px]">share</span>
                          <span>Share</span>
                        </button>
                      </div>
                    </article>
                  );
                })}
              </div>
            </section>
          )}
        </div>
      </main>

      {/* Sticky Bottom Convert CTA */}
      <div className="sticky bottom-0 z-20 pb-safe px-4 sm:px-5 py-3 bg-light-surface-container-low/95 dark:bg-dark-surface-container-low/95 backdrop-blur-md border-t border-light-outline-variant dark:border-dark-outline-variant">
        <button
          type="button"
          disabled={sources.length === 0 || converting || loadingFiles}
          onClick={() => void handleConvert()}
          className="w-full inline-flex items-center justify-center gap-2 min-h-[48px] px-4 rounded-md bg-light-primary dark:bg-dark-primary text-light-on-primary dark:text-dark-on-primary font-label text-label-lg hover:opacity-90 active:scale-[0.99] disabled:opacity-45 disabled:cursor-not-allowed transition-all duration-150"
        >
          <span
            className={`material-symbols-outlined text-[20px] ${
              converting ? 'animate-spin' : ''
            }`}
            aria-hidden="true"
          >
            {converting ? 'progress_activity' : 'transform'}
          </span>
          <span>
            {converting
              ? `Mengonversi ke ${outputFormat.toUpperCase()}...`
              : `Convert ke ${outputFormat.toUpperCase()}`}
          </span>
        </button>
      </div>

      {toastMsg && (
        <div
          role="status"
          aria-live="polite"
          className="fixed bottom-[calc(4.75rem+env(safe-area-inset-bottom,0px))] left-1/2 -translate-x-1/2 z-40 px-4 py-2 rounded-full bg-zinc-900 dark:bg-zinc-100 text-white dark:text-zinc-900 font-body text-body-sm shadow-xl whitespace-nowrap max-w-[92vw] truncate"
        >
          {toastMsg}
        </div>
      )}
    </div>
  );
};
