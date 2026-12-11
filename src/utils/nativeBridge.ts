import { Capacitor, registerPlugin, type PluginListenerHandle } from '@capacitor/core';

export interface NativeInspectResult {
  ok: boolean;
  title: string;
  author: string;
  duration?: number | null;
  ext?: string;
  contentLength?: number | null;
  extractor?: string;
  filename: string;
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
  }): Promise<NativeDownloadResult>;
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
