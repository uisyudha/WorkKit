import { Capacitor } from '@capacitor/core';
import { Directory, Filesystem } from '@capacitor/filesystem';
import { Share } from '@capacitor/share';
import { heicTo, isHeic } from 'heic-to';
import { jsPDF } from 'jspdf';

export type ImageOutputFormat = 'jpg' | 'png' | 'webp' | 'pdf';
export type AndroidSaveFolder = 'Documents' | 'Pictures' | 'Download';

export interface LoadedImageSource {
  id: string;
  file: File;
  name: string;
  originalFormat: string;
  originalSizeBytes: number;
  width: number;
  height: number;
  previewUrl: string;
  decodedBlob: Blob;
}

export interface ConvertedImageResult {
  id: string;
  sourceId: string;
  sourceName: string;
  sourceFormat: string;
  sourceSizeBytes: number;
  outputFilename: string;
  outputFormat: ImageOutputFormat;
  mimeType: string;
  outputSizeBytes: number;
  width: number;
  height: number;
  pageCount?: number;
  blob: Blob;
  previewUrl: string;
  savedUri?: string;
  savedLabel?: string;
}

export interface ImageConvertOptions {
  format: ImageOutputFormat;
  quality: number; // 10 - 100
  resizeEnabled: boolean;
  maintainAspectRatio: boolean;
  maxWidth: number;
  maxHeight: number;
  combinePdf: boolean;
}

export function extractFileExtension(filename: string): string {
  const idx = filename.lastIndexOf('.');
  if (idx < 0 || idx + 1 >= filename.length) return '';
  return filename.slice(idx + 1).trim().toLowerCase();
}

export function stripFileExtension(filename: string): string {
  const idx = filename.lastIndexOf('.');
  if (idx <= 0) return filename;
  return filename.slice(0, idx);
}

export function detectDisplayFormat(file: File): string {
  const ext = extractFileExtension(file.name);
  if (ext === 'heic' || ext === 'heif' || ext === 'heifz' || ext === 'hif') {
    return ext.toUpperCase();
  }
  if (ext === 'jpeg' || ext === 'jpg') return 'JPG';
  if (ext === 'png') return 'PNG';
  if (ext === 'webp') return 'WEBP';
  if (ext === 'avif') return 'AVIF';
  if (ext === 'gif') return 'GIF';
  if (ext === 'bmp') return 'BMP';
  if (ext === 'svg') return 'SVG';

  const mime = (file.type || '').toLowerCase();
  if (mime.includes('heic')) return 'HEIC';
  if (mime.includes('heif')) return 'HEIF';
  if (mime.includes('jpeg')) return 'JPG';
  if (mime.includes('png')) return 'PNG';
  if (mime.includes('webp')) return 'WEBP';
  if (mime.includes('avif')) return 'AVIF';
  if (mime.includes('gif')) return 'GIF';
  if (mime.includes('bmp')) return 'BMP';
  if (mime.includes('svg')) return 'SVG';
  return ext ? ext.toUpperCase() : 'IMG';
}

function hasIsoHeifSignature(bytes: Uint8Array): boolean {
  if (bytes.length < 12) return false;
  const boxType =
    String.fromCharCode(bytes[4], bytes[5], bytes[6], bytes[7]);
  if (boxType !== 'ftyp') return false;
  const brand = String.fromCharCode(bytes[8], bytes[9], bytes[10], bytes[11]).toLowerCase();
  return (
    brand === 'heic' ||
    brand === 'heix' ||
    brand === 'hevc' ||
    brand === 'hevx' ||
    brand === 'mif1' ||
    brand === 'msf1' ||
    brand === 'avif' ||
    brand === 'avis'
  );
}

async function gunzipUint8(bytes: Uint8Array): Promise<Uint8Array> {
  if (typeof DecompressionStream === 'undefined') {
    throw new Error('Browser tidak mendukung dekompresi GZIP untuk berkas HEIFZ.');
  }
  const copy = new Uint8Array(bytes.byteLength);
  copy.set(bytes);
  const ds = new DecompressionStream('gzip');
  const stream = new Blob([copy]).stream().pipeThrough(ds);
  const ab = await new Response(stream).arrayBuffer();
  return new Uint8Array(ab);
}

async function inflateRawUint8(bytes: Uint8Array): Promise<Uint8Array> {
  if (typeof DecompressionStream === 'undefined') {
    throw new Error('Browser tidak mendukung dekompresi DEFLATE untuk berkas HEIFZ.');
  }
  const copy = new Uint8Array(bytes.byteLength);
  copy.set(bytes);
  const ds = new DecompressionStream('deflate-raw');
  const stream = new Blob([copy]).stream().pipeThrough(ds);
  const ab = await new Response(stream).arrayBuffer();
  return new Uint8Array(ab);
}

/**
 * Extracts compressed HEIF payload when a `.heifz` file uses GZIP or ZIP packaging,
 * or returns raw bytes directly when it is already an ISO-BMFF HEIF/HEIC stream.
 */
async function unwrapHeifzIfNeeded(blob: Blob, ext: string): Promise<Blob> {
  const headBuf = await blob.slice(0, 16).arrayBuffer();
  const head = new Uint8Array(headBuf);
  if (head.length < 4) {
    throw new Error('Berkas gambar kosong atau rusak.');
  }

  // Already a standard ISO-BMFF HEIF/HEIC/AVIF container
  if (hasIsoHeifSignature(head)) {
    return new Blob([blob], { type: 'image/heic' });
  }

  // GZIP-compressed HEIFZ (1F 8B)
  if (head[0] === 0x1f && head[1] === 0x8b) {
    const full = new Uint8Array(await blob.arrayBuffer());
    const unpacked = await gunzipUint8(full);
    const outBytes = new Uint8Array(unpacked.byteLength);
    outBytes.set(unpacked);
    return new Blob([outBytes], { type: 'image/heic' });
  }

  // ZIP-wrapped HEIFZ (50 4B 03 04)
  if (head[0] === 0x50 && head[1] === 0x4b && head[2] === 0x03 && head[3] === 0x04) {
    const full = new Uint8Array(await blob.arrayBuffer());
    const view = new DataView(full.buffer, full.byteOffset, full.byteLength);
    let offset = 0;
    while (offset + 30 <= full.length) {
      if (view.getUint32(offset, true) !== 0x04034b50) break;
      const compression = view.getUint16(offset + 8, true);
      const compSize = view.getUint32(offset + 18, true);
      const nameLen = view.getUint16(offset + 26, true);
      const extraLen = view.getUint16(offset + 28, true);
      const nameBytes = full.slice(offset + 30, offset + 30 + nameLen);
      const entryName = new TextDecoder().decode(nameBytes).toLowerCase();
      const dataStart = offset + 30 + nameLen + extraLen;
      const dataEnd = Math.min(full.length, dataStart + compSize);
      const rawPayload = full.slice(dataStart, dataEnd);

      const looksLikeImage =
        /\.(heic|heif|hif|avif|jpg|jpeg|png|webp)$/i.test(entryName) ||
        hasIsoHeifSignature(rawPayload);

      if (compSize > 0 && looksLikeImage) {
        if (compression === 0) {
          const outBytes = new Uint8Array(rawPayload.byteLength);
          outBytes.set(rawPayload);
          return new Blob([outBytes], { type: 'image/heic' });
        }
        if (compression === 8) {
          const inflated = await inflateRawUint8(rawPayload);
          const outBytes = new Uint8Array(inflated.byteLength);
          outBytes.set(inflated);
          return new Blob([outBytes], { type: 'image/heic' });
        }
      }

      if (compSize === 0) break;
      offset = dataEnd;
    }
  }

  if (ext === 'heic' || ext === 'heif' || ext === 'heifz' || ext === 'hif') {
    return new Blob([blob], { type: 'image/heic' });
  }
  return blob;
}

function readDimensionsFromImageElement(blob: Blob): Promise<{ width: number; height: number }> {
  return new Promise((resolve, reject) => {
    const objectUrl = URL.createObjectURL(blob);
    const img = new Image();
    const timer = window.setTimeout(() => {
      URL.revokeObjectURL(objectUrl);
      reject(new Error('Waktu muat gambar habis.'));
    }, 15000);

    img.onload = () => {
      window.clearTimeout(timer);
      const width = img.naturalWidth || img.width;
      const height = img.naturalHeight || img.height;
      URL.revokeObjectURL(objectUrl);
      if (!width || !height) {
        reject(new Error('Dimensi gambar tidak valid (0×0).'));
        return;
      }
      resolve({ width, height });
    };
    img.onerror = () => {
      window.clearTimeout(timer);
      URL.revokeObjectURL(objectUrl);
      reject(new Error('Format gambar tidak didukung atau berkas rusak.'));
    };
    img.src = objectUrl;
  });
}

async function decodeHeifWithFallback(blob: Blob): Promise<Blob> {
  try {
    return await heicTo({
      blob,
      type: 'image/png',
    });
  } catch (err) {
    // Some devices support native HEIC/HEIF in Chromium/ImageDecoder even if libheif rejects
    try {
      await readDimensionsFromImageElement(blob);
      return blob;
    } catch {
      const detail = err instanceof Error ? err.message : '';
      throw new Error(
        detail
          ? `Gagal mendekode HEIC/HEIF/HEIFZ (${detail}). Pastikan berkas tidak rusak.`
          : 'Gagal mendekode berkas HEIC/HEIF/HEIFZ. Pastikan berkas tidak rusak.'
      );
    }
  }
}

export async function loadImageSource(file: File): Promise<LoadedImageSource> {
  if (!file || file.size <= 0) {
    throw new Error(`Berkas "${file?.name || 'tidak dikenal'}" kosong.`);
  }

  const ext = extractFileExtension(file.name);
  const originalFormat = detectDisplayFormat(file);
  const mimeLower = (file.type || '').toLowerCase();

  let headerBytes = new Uint8Array(0);
  try {
    headerBytes = new Uint8Array(await file.slice(0, 16).arrayBuffer());
  } catch {
    throw new Error(`Tidak dapat membaca berkas "${file.name}".`);
  }

  let looksHeif =
    ext === 'heic' ||
    ext === 'heif' ||
    ext === 'heifz' ||
    ext === 'hif' ||
    mimeLower.includes('heic') ||
    mimeLower.includes('heif') ||
    hasIsoHeifSignature(headerBytes);

  if (!looksHeif) {
    try {
      looksHeif = await isHeic(file);
    } catch {
      // Ignore detection error for non-HEIF files
    }
  }

  let decodedBlob: Blob = file;
  if (looksHeif) {
    const unwrapped = await unwrapHeifzIfNeeded(file, ext);
    decodedBlob = await decodeHeifWithFallback(unwrapped);
  }

  let dims: { width: number; height: number };
  try {
    dims = await readDimensionsFromImageElement(decodedBlob);
  } catch (err) {
    // Last-chance HEIC/HEIF decode fallback if a JPG/IMG-named file actually holds HEIC bytes
    if (!looksHeif) {
      const unwrapped = await unwrapHeifzIfNeeded(file, ext);
      decodedBlob = await decodeHeifWithFallback(unwrapped);
      dims = await readDimensionsFromImageElement(decodedBlob);
    } else {
      throw err;
    }
  }

  const previewUrl = URL.createObjectURL(decodedBlob);
  return {
    id: `img_${Date.now()}_${Math.random().toString(36).slice(2, 7)}`,
    file,
    name: file.name,
    originalFormat,
    originalSizeBytes: file.size,
    width: dims.width,
    height: dims.height,
    previewUrl,
    decodedBlob,
  };
}

function computeTargetDimensions(
  origWidth: number,
  origHeight: number,
  options: ImageConvertOptions
): { width: number; height: number } {
  if (!options.resizeEnabled) {
    return { width: origWidth, height: origHeight };
  }

  const safeMaxW = Math.max(16, Math.min(8192, Math.round(options.maxWidth || origWidth)));
  const safeMaxH = Math.max(16, Math.min(8192, Math.round(options.maxHeight || origHeight)));

  if (options.maintainAspectRatio) {
    if (origWidth <= safeMaxW) {
      return { width: origWidth, height: origHeight };
    }
    const scale = safeMaxW / origWidth;
    return {
      width: Math.max(1, Math.round(origWidth * scale)),
      height: Math.max(1, Math.round(origHeight * scale)),
    };
  }

  return {
    width: safeMaxW,
    height: safeMaxH,
  };
}

async function renderBlobToCanvas(
  sourceBlob: Blob,
  targetWidth: number,
  targetHeight: number,
  opaqueBackground: boolean
): Promise<HTMLCanvasElement> {
  const canvas = document.createElement('canvas');
  canvas.width = targetWidth;
  canvas.height = targetHeight;
  const ctx = canvas.getContext('2d');
  if (!ctx) {
    throw new Error('Konteks Canvas 2D tidak tersedia pada perangkat ini.');
  }

  ctx.imageSmoothingEnabled = true;
  ctx.imageSmoothingQuality = 'high';

  if (opaqueBackground) {
    ctx.fillStyle = '#FFFFFF';
    ctx.fillRect(0, 0, targetWidth, targetHeight);
  }

  if (typeof createImageBitmap === 'function') {
    let bitmap: ImageBitmap | null = null;
    try {
      bitmap = await createImageBitmap(sourceBlob);
      ctx.drawImage(bitmap, 0, 0, targetWidth, targetHeight);
      return canvas;
    } catch {
      // Fall back to HTMLImageElement below
    } finally {
      bitmap?.close();
    }
  }

  const objectUrl = URL.createObjectURL(sourceBlob);
  try {
    const img = await new Promise<HTMLImageElement>((resolve, reject) => {
      const el = new Image();
      el.onload = () => resolve(el);
      el.onerror = () => reject(new Error('Gagal merender gambar ke canvas.'));
      el.src = objectUrl;
    });
    ctx.drawImage(img, 0, 0, targetWidth, targetHeight);
    return canvas;
  } finally {
    URL.revokeObjectURL(objectUrl);
  }
}

function canvasToBlobAsync(
  canvas: HTMLCanvasElement,
  mimeType: string,
  quality?: number
): Promise<Blob> {
  return new Promise((resolve, reject) => {
    try {
      canvas.toBlob(
        (blob) => {
          if (blob && blob.size > 0) {
            resolve(blob);
            return;
          }
          // Fallback via toDataURL in case WebView toBlob returns null
          try {
            const dataUrl = canvas.toDataURL(mimeType, quality);
            const commaIdx = dataUrl.indexOf(',');
            if (commaIdx < 0) {
              reject(new Error(`Browser gagal mengonversi ke ${mimeType}.`));
              return;
            }
            const b64 = dataUrl.slice(commaIdx + 1);
            const bin = atob(b64);
            const arr = new Uint8Array(bin.length);
            for (let i = 0; i < bin.length; i++) {
              arr[i] = bin.charCodeAt(i);
            }
            resolve(new Blob([arr], { type: mimeType }));
          } catch {
            reject(new Error(`Format output ${mimeType} tidak didukung di browser ini.`));
          }
        },
        mimeType,
        quality
      );
    } catch (err) {
      reject(err instanceof Error ? err : new Error('Konversi canvas gagal.'));
    }
  });
}

function cleanupCanvas(canvas: HTMLCanvasElement): void {
  try {
    canvas.width = 0;
    canvas.height = 0;
  } catch {
    // ignore
  }
}

function getOutputMimeAndExt(format: ImageOutputFormat): { mimeType: string; ext: string } {
  switch (format) {
    case 'jpg':
      return { mimeType: 'image/jpeg', ext: 'jpg' };
    case 'png':
      return { mimeType: 'image/png', ext: 'png' };
    case 'webp':
      return { mimeType: 'image/webp', ext: 'webp' };
    case 'pdf':
      return { mimeType: 'application/pdf', ext: 'pdf' };
  }
}

export async function convertImagesOffline(
  sources: LoadedImageSource[],
  options: ImageConvertOptions,
  onProgress?: (pct: number, statusText: string) => void
): Promise<ConvertedImageResult[]> {
  if (sources.length === 0) return [];

  const clampedQuality = Math.max(0.1, Math.min(1, (options.quality || 85) / 100));
  const results: ConvertedImageResult[] = [];

  if (options.format === 'pdf' && options.combinePdf) {
    let doc: jsPDF | null = null;
    let totalSourceBytes = 0;
    let firstWidth = 0;
    let firstHeight = 0;

    for (let i = 0; i < sources.length; i++) {
      const src = sources[i];
      totalSourceBytes += src.originalSizeBytes;
      onProgress?.(
        Math.round(((i + 0.25) / sources.length) * 90),
        `Menyusun halaman PDF ${i + 1} dari ${sources.length}...`
      );

      const dims = computeTargetDimensions(src.width, src.height, options);
      if (i === 0) {
        firstWidth = dims.width;
        firstHeight = dims.height;
      }

      const useLosslessPdf = options.quality >= 100;
      const canvas = await renderBlobToCanvas(src.decodedBlob, dims.width, dims.height, true);
      try {
        const imgDataUrl = useLosslessPdf
          ? canvas.toDataURL('image/png')
          : canvas.toDataURL('image/jpeg', clampedQuality);
        const pdfImgType = useLosslessPdf ? 'PNG' : 'JPEG';
        const orientation = dims.width >= dims.height ? 'l' : 'p';
        if (!doc) {
          doc = new jsPDF({
            orientation,
            unit: 'px',
            format: [dims.width, dims.height],
            compress: !useLosslessPdf,
          });
        } else {
          doc.addPage([dims.width, dims.height], orientation);
        }
        doc.addImage(
          imgDataUrl,
          pdfImgType,
          0,
          0,
          dims.width,
          dims.height,
          undefined,
          useLosslessPdf ? 'NONE' : 'FAST'
        );
      } finally {
        cleanupCanvas(canvas);
      }
      onProgress?.(
        Math.round(((i + 1) / sources.length) * 92),
        `Halaman ${i + 1}/${sources.length} ditambahkan...`
      );
    }

    if (!doc) {
      throw new Error('Tidak ada halaman yang berhasil dibuat untuk PDF.');
    }

    const pdfBlob = doc.output('blob');
    const previewUrl = sources[0].previewUrl;
    const baseName =
      sources.length === 1
        ? stripFileExtension(sources[0].name)
        : `WorkBench_Gabungan_${sources.length}_Gambar`;

    onProgress?.(100, 'Konversi PDF selesai.');
    results.push({
      id: `out_${Date.now()}_pdf`,
      sourceId: sources[0].id,
      sourceName:
        sources.length === 1 ? sources[0].name : `${sources.length} gambar digabung`,
      sourceFormat: sources.length === 1 ? sources[0].originalFormat : 'BATCH',
      sourceSizeBytes: totalSourceBytes,
      outputFilename: `${baseName}.pdf`,
      outputFormat: 'pdf',
      mimeType: 'application/pdf',
      outputSizeBytes: pdfBlob.size,
      width: firstWidth,
      height: firstHeight,
      pageCount: sources.length,
      blob: pdfBlob,
      previewUrl,
    });
    return results;
  }

  for (let i = 0; i < sources.length; i++) {
    const src = sources[i];
    onProgress?.(
      Math.round((i / sources.length) * 100),
      `Mengonversi ${i + 1} / ${sources.length}: ${src.name}`
    );

    const dims = computeTargetDimensions(src.width, src.height, options);
    const { mimeType, ext } = getOutputMimeAndExt(options.format);
    const srcFmtLower = src.originalFormat.toLowerCase();
    const isSameFormat =
      (options.format === 'jpg' && (srcFmtLower === 'jpg' || srcFmtLower === 'jpeg')) ||
      (options.format === 'png' && srcFmtLower === 'png') ||
      (options.format === 'webp' && srcFmtLower === 'webp');

    let outputBlob: Blob;
    let resultPreviewUrl: string;

    if (!options.resizeEnabled && options.quality >= 100 && isSameFormat) {
      // Pertahankan berkas asli 100% tanpa re-kompresi lossy saat format dan ukuran sama
      outputBlob = src.file;
      resultPreviewUrl = URL.createObjectURL(outputBlob);
    } else {
      const needsOpaque = options.format === 'jpg' || options.format === 'pdf';
      const canvas = await renderBlobToCanvas(
        src.decodedBlob,
        dims.width,
        dims.height,
        needsOpaque
      );

      try {
        if (options.format === 'pdf') {
          const useLosslessPdf = options.quality >= 100;
          const imgDataUrl = useLosslessPdf
            ? canvas.toDataURL('image/png')
            : canvas.toDataURL('image/jpeg', clampedQuality);
          const orientation = dims.width >= dims.height ? 'l' : 'p';
          const doc = new jsPDF({
            orientation,
            unit: 'px',
            format: [dims.width, dims.height],
            compress: !useLosslessPdf,
          });
          doc.addImage(
            imgDataUrl,
            useLosslessPdf ? 'PNG' : 'JPEG',
            0,
            0,
            dims.width,
            dims.height,
            undefined,
            useLosslessPdf ? 'NONE' : 'FAST'
          );
          outputBlob = doc.output('blob');
          resultPreviewUrl = src.previewUrl;
        } else {
          const qualityArg = options.format === 'png' ? undefined : clampedQuality;
          outputBlob = await canvasToBlobAsync(canvas, mimeType, qualityArg);
          resultPreviewUrl = URL.createObjectURL(outputBlob);
        }
      } finally {
        cleanupCanvas(canvas);
      }
    }

    results.push({
      id: `out_${Date.now()}_${i}_${Math.random().toString(36).slice(2, 6)}`,
      sourceId: src.id,
      sourceName: src.name,
      sourceFormat: src.originalFormat,
      sourceSizeBytes: src.originalSizeBytes,
      outputFilename: `${stripFileExtension(src.name)}.${ext}`,
      outputFormat: options.format,
      mimeType,
      outputSizeBytes: outputBlob.size,
      width: dims.width,
      height: dims.height,
      pageCount: options.format === 'pdf' ? 1 : undefined,
      blob: outputBlob,
      previewUrl: resultPreviewUrl,
    });

    onProgress?.(
      Math.round(((i + 1) / sources.length) * 100),
      `Selesai ${i + 1} / ${sources.length}`
    );
  }

  return results;
}

function blobToBase64(blob: Blob): Promise<string> {
  return new Promise((resolve, reject) => {
    const reader = new FileReader();
    reader.onloadend = () => {
      const result = typeof reader.result === 'string' ? reader.result : '';
      const comma = result.indexOf(',');
      if (comma < 0) {
        reject(new Error('Gagal mengonversi berkas ke Base64.'));
        return;
      }
      resolve(result.slice(comma + 1));
    };
    reader.onerror = () => reject(new Error('Gagal membaca data hasil konversi.'));
    reader.readAsDataURL(blob);
  });
}

function sanitizeFilename(name: string): string {
  return name.replace(/[\\/:*?"<>|]/g, '_').trim() || `image_${Date.now()}.bin`;
}

function triggerWebBlobDownload(blob: Blob, filename: string): void {
  const url = URL.createObjectURL(blob);
  try {
    const a = document.createElement('a');
    a.href = url;
    a.download = sanitizeFilename(filename);
    a.style.display = 'none';
    document.body.appendChild(a);
    a.click();
    document.body.removeChild(a);
  } finally {
    window.setTimeout(() => URL.revokeObjectURL(url), 4000);
  }
}

async function ensureCapacitorStoragePermission(): Promise<void> {
  try {
    const status = await Filesystem.checkPermissions();
    if (status.publicStorage !== 'granted') {
      const next = await Filesystem.requestPermissions();
      if (next.publicStorage === 'denied') {
        throw new Error(
          'Izin penyimpanan perangkat ditolak. Aktifkan izin Storage/Files di Pengaturan Android.'
        );
      }
    }
  } catch (err) {
    // Re-throw explicit denial, ignore unsupported runtime messages on Android 13+ scoped storage
    if (err instanceof Error && err.message.includes('ditolak')) {
      throw err;
    }
  }
}

export async function saveConvertedImageToDevice(
  item: ConvertedImageResult,
  folder: AndroidSaveFolder = 'Documents'
): Promise<{ savedLabel: string; savedUri?: string }> {
  const safeName = sanitizeFilename(item.outputFilename);

  if (!Capacitor.isNativePlatform()) {
    triggerWebBlobDownload(item.blob, safeName);
    return { savedLabel: `Unduhan Browser (${safeName})` };
  }

  await ensureCapacitorStoragePermission();
  const base64Data = await blobToBase64(item.blob);

  if (folder === 'Documents') {
    const relPath = `WorkBench/${safeName}`;
    const res = await Filesystem.writeFile({
      path: relPath,
      data: base64Data,
      directory: Directory.Documents,
      recursive: true,
    });
    return {
      savedLabel: `Documents/${relPath}`,
      savedUri: res.uri,
    };
  }

  // Try Pictures/WorkBench or Download/WorkBench via ExternalStorage first,
  // falling back cleanly to Directory.Documents on Android 11+ scoped storage if restricted.
  const externalRelPath = `${folder}/WorkBench/${safeName}`;
  try {
    const res = await Filesystem.writeFile({
      path: externalRelPath,
      data: base64Data,
      directory: Directory.ExternalStorage,
      recursive: true,
    });
    return {
      savedLabel: externalRelPath,
      savedUri: res.uri,
    };
  } catch {
    const fallbackPath = `WorkBench/${safeName}`;
    const res = await Filesystem.writeFile({
      path: fallbackPath,
      data: base64Data,
      directory: Directory.Documents,
      recursive: true,
    });
    return {
      savedLabel: `Documents/${fallbackPath}`,
      savedUri: res.uri,
    };
  }
}

export async function shareConvertedImage(item: ConvertedImageResult): Promise<void> {
  const safeName = sanitizeFilename(item.outputFilename);

  if (!Capacitor.isNativePlatform()) {
    const file = new File([item.blob], safeName, { type: item.mimeType });
    if (
      typeof navigator !== 'undefined' &&
      typeof navigator.share === 'function' &&
      (!navigator.canShare || navigator.canShare({ files: [file] }))
    ) {
      await navigator.share({
        title: safeName,
        text: 'Hasil konversi dari WorkBench Image Converter',
        files: [file],
      });
      return;
    }
    triggerWebBlobDownload(item.blob, safeName);
    return;
  }

  const base64Data = await blobToBase64(item.blob);
  const cachePath = `share_cache/${Date.now()}_${safeName}`;
  await Filesystem.writeFile({
    path: cachePath,
    data: base64Data,
    directory: Directory.Cache,
    recursive: true,
  });

  const { uri } = await Filesystem.getUri({
    directory: Directory.Cache,
    path: cachePath,
  });

  await Share.share({
    title: safeName,
    text: `Hasil konversi (${item.outputFormat.toUpperCase()}) dari WorkBench`,
    url: uri,
    files: [uri],
    dialogTitle: 'Bagikan Hasil Konversi',
  });
}

export function revokeObjectUrlSafe(url: string | undefined | null): void {
  if (!url || !url.startsWith('blob:')) return;
  try {
    URL.revokeObjectURL(url);
  } catch {
    // ignore
  }
}
