import { Capacitor, registerPlugin, type PluginListenerHandle } from '@capacitor/core';

export interface NativeFormatOption {
  id: string;
  mode: 'mp4' | 'mp3';
  label: string;
  quality: string;
  detail: string;
  ext: string;
  height?: number | null;
  abr?: number | null;
  sizeBytes?: number | null;
  sizeEstimated?: boolean;
  formatId?: string;
}

export interface NativeInspectResult {
  ok: boolean;
  title: string;
  author: string;
  duration?: number | null;
  ext?: string;
  contentLength?: number | null;
  extractor?: string;
  filename: string;
  formats?: NativeFormatOption[];
}

export interface NativeDownloadResult {
  ok: boolean;
  filePath: string;
  publicPath: string;
  filename: string;
  title: string;
  sizeBytes: number;
  mimeType: string;
}

export interface NativeDownloadTaskState {
  found: boolean;
  status?: 'downloading' | 'success' | 'failed';
  progress?: number;
  downloadedBytes?: number;
  totalBytes?: number;
  filePath?: string;
  publicPath?: string;
  filename?: string;
  title?: string;
  mimeType?: string;
  error?: string;
}

export interface NativePickedFile {
  name: string;
  path: string;
  size: number;
  mimeType: string;
}

export interface WorkKitNativePlugin {
  hasNativeExtractor(): Promise<{ available: boolean; error?: string }>;
  inspectMedia(options: { url: string }): Promise<NativeInspectResult>;
  downloadMedia(options: {
    url: string;
    mode: 'mp4' | 'mp3';
    quality: string;
    taskId: string;
    targetDir?: string;
    title?: string;
    formatId?: string;
  }): Promise<NativeDownloadResult>;
  getDownloadTaskState(options: { taskId: string }): Promise<NativeDownloadTaskState>;
  startBackgroundTask(options: {
    title: string;
    detail: string;
    kind: 'download' | 'convert';
    progress?: number;
  }): Promise<void>;
  updateBackgroundTask(options: {
    title: string;
    detail: string;
    kind: 'download' | 'convert';
    progress?: number;
  }): Promise<void>;
  finishBackgroundTask(options: {
    title: string;
    detail: string;
    success: boolean;
  }): Promise<void>;
  beginSaveMedia(options: { filename: string }): Promise<{ uploadId: string }>;
  appendSaveMediaChunk(options: { uploadId: string; chunkBase64: string }): Promise<void>;
  finishSaveMedia(options: {
    uploadId: string;
    filename: string;
    mimeType: string;
    targetDir: string;
  }): Promise<{ publicPath: string; filename: string; sizeBytes: number }>;
  pickFromFiles(options: { multiple?: boolean }): Promise<{
    cancelled: boolean;
    files: NativePickedFile[];
  }>;
  addListener(
    eventName: 'videograbProgress',
    listenerFunc: (event: {
      taskId: string;
      progress: number;
      downloadedBytes: number;
      totalBytes: number;
    }) => void
  ): Promise<PluginListenerHandle>;
}

export const WorkKitNative = registerPlugin<WorkKitNativePlugin>('WorkKitNative');

export function isNativeBridgeAvailable(): boolean {
  return Capacitor.isNativePlatform() && Capacitor.isPluginAvailable('WorkKitNative');
}

export async function pickNativeFilesAsWebFiles(multiple = false): Promise<File[] | null> {
  if (!isNativeBridgeAvailable()) return null;

  const res = await WorkKitNative.pickFromFiles({ multiple });
  if (res.cancelled || !res.files || res.files.length === 0) {
    return [];
  }

  const out: File[] = [];
  for (const item of res.files) {
    const srcUrl = Capacitor.convertFileSrc(item.path);
    const resp = await fetch(srcUrl);
    if (!resp.ok) {
      throw new Error(`Failed to read picked file: ${item.name}`);
    }
    const blob = await resp.blob();
    out.push(
      new File([blob], item.name, {
        type: item.mimeType || blob.type || 'video/mp4',
      })
    );
  }
  return out;
}

function arrayBufferToBase64(buffer: ArrayBuffer): string {
  const bytes = new Uint8Array(buffer);
  const parts: string[] = [];
  const step = 0x8000;
  for (let i = 0; i < bytes.length; i += step) {
    parts.push(String.fromCharCode(...bytes.subarray(i, i + step)));
  }
  return btoa(parts.join(''));
}

export async function saveBlobToNativeDirectory(
  blob: Blob,
  filename: string,
  mimeType: string,
  targetDir: string
): Promise<string | null> {
  if (!isNativeBridgeAvailable()) return null;

  const { uploadId } = await WorkKitNative.beginSaveMedia({ filename });
  const chunkSize = 512 * 1024;
  for (let offset = 0; offset < blob.size; offset += chunkSize) {
    const slice = blob.slice(offset, Math.min(blob.size, offset + chunkSize));
    const buf = await slice.arrayBuffer();
    const chunkBase64 = arrayBufferToBase64(buf);
    await WorkKitNative.appendSaveMediaChunk({ uploadId, chunkBase64 });
  }

  const res = await WorkKitNative.finishSaveMedia({
    uploadId,
    filename,
    mimeType: mimeType || blob.type || 'video/mp4',
    targetDir,
  });
  return res.publicPath;
}

export async function notifyBackgroundStart(
  title: string,
  detail: string,
  kind: 'download' | 'convert' = 'convert',
  progress = 0
): Promise<void> {
  if (!isNativeBridgeAvailable()) return;
  try {
    await WorkKitNative.startBackgroundTask({ title, detail, kind, progress });
  } catch {
    // Ignore notification service failures
  }
}

export async function notifyBackgroundUpdate(
  title: string,
  detail: string,
  kind: 'download' | 'convert' = 'convert',
  progress = -1
): Promise<void> {
  if (!isNativeBridgeAvailable()) return;
  try {
    await WorkKitNative.updateBackgroundTask({ title, detail, kind, progress });
  } catch {
    // Ignore notification service failures
  }
}

export async function notifyBackgroundFinish(
  title: string,
  detail: string,
  success: boolean
): Promise<void> {
  if (!isNativeBridgeAvailable()) return;
  try {
    await WorkKitNative.finishBackgroundTask({ title, detail, success });
  } catch {
    // Ignore notification service failures
  }
}
