import { VideoMetadata } from '../types';

export function formatBytes(bytes: number | null | undefined): string {
  if (!bytes || bytes <= 0) return '0 B';
  const units = ['B', 'KB', 'MB', 'GB'];
  let idx = 0;
  let value = bytes;
  while (value >= 1024 && idx < units.length - 1) {
    value /= 1024;
    idx++;
  }
  return `${value.toFixed(idx === 0 ? 0 : 1)} ${units[idx]}`;
}

export function formatTimestamp(seconds: number): string {
  if (!Number.isFinite(seconds) || seconds < 0) return '00:00:00.00';
  const hrs = Math.floor(seconds / 3600);
  const mins = Math.floor((seconds % 3600) / 60);
  const secs = Math.floor(seconds % 60);
  const cs = Math.floor((seconds % 1) * 100);
  return `${String(hrs).padStart(2, '0')}:${String(mins).padStart(2, '0')}:${String(secs).padStart(2, '0')}.${String(cs).padStart(2, '0')}`;
}

export function inferCodecLabelFromMeta(mime: string, name: string): string {
  const m = (mime || '').toLowerCase();
  const n = (name || '').toLowerCase();
  if (m.includes('webm') || n.endsWith('.webm')) return 'VP8 / VP9';
  if (m.includes('quicktime') || n.endsWith('.mov')) return 'H.264 / MOV';
  if (m.includes('x-matroska') || n.endsWith('.mkv')) return 'H.264 / MKV';
  return 'H.264 (MP4)';
}

export function inferCodecLabel(file: File): string {
  return inferCodecLabelFromMeta(file.type, file.name);
}

export async function readVideoMetadataFromSource(source: {
  objectUrl: string;
  name: string;
  sizeBytes: number;
  mimeType: string;
  file?: File;
  nativePath?: string;
  probeError?: string;
}): Promise<VideoMetadata> {
  return new Promise((resolve, reject) => {
    const video = document.createElement('video');
    video.preload = 'metadata';
    video.muted = true;
    video.playsInline = true;

    let resolved = false;
    let metadataReady = false;
    let capturedWidth = 0;
    let capturedHeight = 0;
    let capturedDuration = 0;
    let frameWaitTimer: number | null = null;
    let overallTimeout: number | null = null;

    const cleanup = () => {
      if (frameWaitTimer !== null) {
        window.clearTimeout(frameWaitTimer);
        frameWaitTimer = null;
      }
      if (overallTimeout !== null) {
        window.clearTimeout(overallTimeout);
        overallTimeout = null;
      }
      video.onloadeddata = null;
      video.onloadedmetadata = null;
      video.onerror = null;
      try {
        video.pause();
        video.removeAttribute('src');
        video.load();
      } catch {
        // Ignore cleanup errors
      }
    };

    const buildErrorMessage = (timedOut: boolean) => {
      const parts: string[] = [];
      if (timedOut) parts.push('timeout');
      if (video.error?.code) parts.push(`mediaCode=${video.error.code}`);
      if (source.probeError) parts.push(`native=${source.probeError}`);
      const suffix = parts.length > 0 ? ` (${parts.join('; ')})` : '';
      return `Could not read video metadata. Ensure the file is a valid playable video.${suffix}`;
    };

    const finish = (thumbnailUrl?: string) => {
      if (resolved) return;
      resolved = true;
      const w = video.videoWidth || capturedWidth || 1280;
      const h = video.videoHeight || capturedHeight || 720;
      const rawDur = Number.isFinite(video.duration) && video.duration > 0 ? video.duration : capturedDuration;
      const meta: VideoMetadata = {
        file: source.file,
        nativePath: source.nativePath,
        objectUrl: source.objectUrl,
        name: source.name,
        sizeBytes: source.sizeBytes,
        width: w,
        height: h,
        durationSec: rawDur > 0 ? rawDur : 10,
        codecLabel: inferCodecLabelFromMeta(source.mimeType, source.name),
        thumbnailUrl,
      };
      cleanup();
      resolve(meta);
    };

    overallTimeout = window.setTimeout(() => {
      if (resolved) return;
      if (metadataReady || (video.videoWidth > 0 && video.videoHeight > 0)) {
        finish(undefined);
      } else {
        const msg = buildErrorMessage(true);
        resolved = true;
        cleanup();
        if (source.file) {
          URL.revokeObjectURL(source.objectUrl);
        }
        reject(new Error(msg));
      }
    }, 12_000);

    video.onloadeddata = () => {
      if (resolved) return;
      try {
        const canvas = document.createElement('canvas');
        canvas.width = 160;
        canvas.height = 90;
        const ctx = canvas.getContext('2d');
        if (ctx) {
          ctx.drawImage(video, 0, 0, canvas.width, canvas.height);
          finish(canvas.toDataURL('image/jpeg', 0.65));
          return;
        }
      } catch {
        // Fallback without thumbnail
      }
      finish(undefined);
    };

    video.onloadedmetadata = () => {
      if (resolved) return;
      metadataReady = true;
      if (video.videoWidth > 0) capturedWidth = video.videoWidth;
      if (video.videoHeight > 0) capturedHeight = video.videoHeight;
      if (Number.isFinite(video.duration) && video.duration > 0) {
        capturedDuration = video.duration;
      }
      frameWaitTimer = window.setTimeout(() => finish(undefined), 500);
    };

    video.onerror = () => {
      if (resolved) return;
      if (metadataReady && (capturedWidth > 0 || capturedDuration > 0)) {
        finish(undefined);
        return;
      }
      const msg = buildErrorMessage(false);
      resolved = true;
      cleanup();
      if (source.file) {
        URL.revokeObjectURL(source.objectUrl);
      }
      reject(new Error(msg));
    };

    video.src = source.objectUrl;
    video.load();
  });
}

export async function readVideoMetadata(file: File): Promise<VideoMetadata> {
  const objectUrl = URL.createObjectURL(file);
  return readVideoMetadataFromSource({
    objectUrl,
    name: file.name,
    sizeBytes: file.size,
    mimeType: file.type,
    file,
  });
}

export async function extractTimelineFramesWindow(
  objectUrl: string,
  startSec: number,
  endSec: number,
  frameCount = 12,
  shouldAbort?: () => boolean
): Promise<string[]> {
  return new Promise((resolve) => {
    const video = document.createElement('video');
    video.muted = true;
    video.preload = 'metadata';
    video.playsInline = true;
    video.src = objectUrl;

    const frames: string[] = [];
    const canvas = document.createElement('canvas');
    canvas.width = 96;
    canvas.height = 54;
    const ctx = canvas.getContext('2d');

    const cleanup = () => {
      video.onloadeddata = null;
      video.onseeked = null;
      video.onerror = null;
      try {
        video.pause();
        video.removeAttribute('src');
        video.load();
      } catch {
        // Ignore cleanup errors
      }
    };

    if (!ctx) {
      cleanup();
      resolve([]);
      return;
    }

    const safeStart = Math.max(0, startSec);
    const safeSpan = Math.max(0.1, endSec - safeStart);
    const count = Math.max(2, frameCount);
    const step = count > 1 ? safeSpan / (count - 1) : safeSpan;
    let index = 0;
    let finished = false;
    let seekTimeout: number | null = null;

    const finish = () => {
      if (finished) return;
      finished = true;
      if (seekTimeout !== null) {
        window.clearTimeout(seekTimeout);
        seekTimeout = null;
      }
      cleanup();
      resolve(frames);
    };

    const captureNext = () => {
      if (finished || shouldAbort?.() || index >= count) {
        finish();
        return;
      }
      const rawTarget = safeStart + index * step;
      const maxDur = Number.isFinite(video.duration) && video.duration > 0 ? video.duration - 0.04 : endSec;
      const targetTime = Math.max(0, Math.min(rawTarget, Math.max(0, maxDur)));

      if (seekTimeout !== null) window.clearTimeout(seekTimeout);
      seekTimeout = window.setTimeout(() => {
        index += 1;
        captureNext();
      }, 900);

      video.currentTime = targetTime;
    };

    video.onloadeddata = () => {
      captureNext();
    };

    video.onseeked = () => {
      if (seekTimeout !== null) {
        window.clearTimeout(seekTimeout);
        seekTimeout = null;
      }
      if (shouldAbort?.()) {
        finish();
        return;
      }
      try {
        ctx.drawImage(video, 0, 0, canvas.width, canvas.height);
        frames.push(canvas.toDataURL('image/jpeg', 0.62));
      } catch {
        // Ignore frame capture errors
      }
      index += 1;
      captureNext();
    };

    video.onerror = () => finish();
  });
}

export async function extractTimelineFrames(
  objectUrl: string,
  durationSec: number,
  frameCount = 12
): Promise<string[]> {
  return extractTimelineFramesWindow(objectUrl, 0, Math.max(0.1, durationSec), frameCount);
}

export function getSupportedRecorderMimeType(): string {
  const candidates = [
    'video/mp4;codecs=avc1.42E01E,mp4a.40.2',
    'video/mp4;codecs=avc1,mp4a',
    'video/mp4',
    'video/webm;codecs=vp9,opus',
    'video/webm;codecs=vp8,opus',
    'video/webm',
  ];
  for (const mime of candidates) {
    if (typeof MediaRecorder !== 'undefined' && MediaRecorder.isTypeSupported(mime)) {
      return mime;
    }
  }
  return 'video/mp4';
}

export async function transcodeVideoInBrowser(options: {
  sourceUrl: string;
  startSec?: number;
  endSec?: number;
  targetWidth: number;
  targetHeight: number;
  videoBitsPerSecond: number;
  onProgress: (pct: number) => void;
  signal?: AbortSignal;
}): Promise<{ blob: Blob; mimeType: string }> {
  const {
    sourceUrl,
    startSec = 0,
    endSec,
    targetWidth,
    targetHeight,
    videoBitsPerSecond,
    onProgress,
    signal,
  } = options;

  return new Promise((resolve, reject) => {
    const video = document.createElement('video');
    video.src = sourceUrl;
    video.muted = false;
    video.playsInline = true;
    video.crossOrigin = 'anonymous';

    const cleanup = () => {
      video.pause();
      video.removeAttribute('src');
      video.load();
    };

    if (signal) {
      signal.addEventListener('abort', () => {
        cleanup();
        reject(new Error('Operation cancelled by user.'));
      });
    }

    video.onloadedmetadata = async () => {
      const totalDuration = video.duration || 10;
      const clipStart = Math.max(0, Math.min(startSec, totalDuration - 0.1));
      const clipEnd = endSec !== undefined ? Math.min(endSec, totalDuration) : totalDuration;
      const clipDuration = Math.max(clipEnd - clipStart, 0.2);

      const canvas = document.createElement('canvas');
      canvas.width = targetWidth;
      canvas.height = targetHeight;
      const ctx = canvas.getContext('2d');
      if (!ctx) {
        cleanup();
        reject(new Error('2D Canvas context unavailable.'));
        return;
      }

      const canvasStream = canvas.captureStream(30);
      const mimeType = getSupportedRecorderMimeType();
      const chunks: BlobPart[] = [];

      let recorder: MediaRecorder;
      try {
        recorder = new MediaRecorder(canvasStream, {
          mimeType,
          videoBitsPerSecond,
        });
      } catch {
        recorder = new MediaRecorder(canvasStream);
      }

      recorder.ondataavailable = (e) => {
        if (e.data && e.data.size > 0) chunks.push(e.data);
      };

      recorder.onstop = () => {
        cleanup();
        resolve({ blob: new Blob(chunks, { type: mimeType }), mimeType });
      };

      recorder.onerror = () => {
        cleanup();
        reject(new Error('MediaRecorder failed during encoding.'));
      };

      video.currentTime = clipStart;

      video.onseeked = async () => {
        video.onseeked = null;
        recorder.start(250);
        try {
          video.muted = true;
          await video.play();
        } catch (err) {
          recorder.stop();
          cleanup();
          reject(err instanceof Error ? err : new Error('Playback failed during transcode.'));
          return;
        }

        const scheduleNext = (fn: () => void) => {
          if (typeof document !== 'undefined' && document.hidden) {
            window.setTimeout(fn, 33);
          } else {
            requestAnimationFrame(fn);
          }
        };

        const drawLoop = () => {
          if (signal?.aborted) {
            if (recorder.state !== 'inactive') recorder.stop();
            return;
          }

          ctx.fillStyle = '#0F1115';
          ctx.fillRect(0, 0, targetWidth, targetHeight);
          const srcW = video.videoWidth || targetWidth;
          const srcH = video.videoHeight || targetHeight;
          const scale = Math.min(targetWidth / srcW, targetHeight / srcH);
          const drawW = srcW * scale;
          const drawH = srcH * scale;
          const offsetX = (targetWidth - drawW) / 2;
          const offsetY = (targetHeight - drawH) / 2;
          ctx.drawImage(video, offsetX, offsetY, drawW, drawH);

          const elapsed = Math.max(0, video.currentTime - clipStart);
          const pct = Math.min(99, Math.round((elapsed / clipDuration) * 100));
          onProgress(pct);

          if (video.currentTime >= clipEnd || video.ended) {
            video.pause();
            onProgress(100);
            if (recorder.state !== 'inactive') recorder.stop();
            return;
          }
          scheduleNext(drawLoop);
        };

        scheduleNext(drawLoop);
      };
    };

    video.onerror = () => {
      cleanup();
      reject(new Error('Failed to load video stream for processing.'));
    };
  });
}

export interface MergeClipInput extends VideoMetadata {
  startSec?: number;
  endSec?: number;
}

export async function mergeVideosInBrowser(options: {
  clips: MergeClipInput[];
  targetWidth: number;
  targetHeight: number;
  videoBitsPerSecond?: number;
  onProgress: (pct: number, clipIdx: number) => void;
  signal?: AbortSignal;
}): Promise<{ blob: Blob; mimeType: string }> {
  const {
    clips,
    targetWidth,
    targetHeight,
    videoBitsPerSecond = 2_500_000,
    onProgress,
    signal,
  } = options;
  if (clips.length < 2) {
    throw new Error('Select at least 2 video clips to merge.');
  }

  const canvas = document.createElement('canvas');
  canvas.width = targetWidth;
  canvas.height = targetHeight;
  const ctx = canvas.getContext('2d');
  if (!ctx) throw new Error('2D Canvas context unavailable.');

  const clipSpan = (c: MergeClipInput) => {
    const start = Math.max(0, c.startSec ?? 0);
    const end = Math.min(c.durationSec, c.endSec ?? c.durationSec);
    return Math.max(0.2, end - start);
  };
  const totalDuration = clips.reduce((acc, c) => acc + clipSpan(c), 0) || 1;
  const stream = canvas.captureStream(30);
  const mimeType = getSupportedRecorderMimeType();
  const chunks: BlobPart[] = [];

  let recorder: MediaRecorder;
  try {
    recorder = new MediaRecorder(stream, {
      mimeType,
      videoBitsPerSecond,
    });
  } catch {
    recorder = new MediaRecorder(stream);
  }

  recorder.ondataavailable = (e) => {
    if (e.data && e.data.size > 0) chunks.push(e.data);
  };

  const completionPromise = new Promise<{ blob: Blob; mimeType: string }>((resolve, reject) => {
    recorder.onstop = () => {
      if (signal?.aborted) {
        reject(new Error('Operation cancelled by user.'));
      } else {
        resolve({ blob: new Blob(chunks, { type: mimeType }), mimeType });
      }
    };
  });

  recorder.start(250);

  let accumulatedTime = 0;

  for (let i = 0; i < clips.length; i++) {
    if (signal?.aborted) {
      if (recorder.state !== 'inactive') recorder.stop();
      break;
    }
    const clip = clips[i];
    const startAt = Math.max(0, Math.min(clip.startSec ?? 0, clip.durationSec - 0.1));
    const endAt = Math.min(clip.durationSec, clip.endSec ?? clip.durationSec);
    const span = Math.max(0.2, endAt - startAt);

    await new Promise<void>((resolveClip, rejectClip) => {
      const video = document.createElement('video');
      video.src = clip.objectUrl;
      video.muted = true;
      video.playsInline = true;

      const onAbort = () => {
        video.pause();
        rejectClip(new Error('Operation cancelled by user.'));
      };
      signal?.addEventListener('abort', onAbort, { once: true });

      const beginDrawLoop = async () => {
        try {
          await video.play();
        } catch (err) {
          signal?.removeEventListener('abort', onAbort);
          rejectClip(err);
          return;
        }

        const scheduleNext = (fn: () => void) => {
          if (typeof document !== 'undefined' && document.hidden) {
            window.setTimeout(fn, 33);
          } else {
            requestAnimationFrame(fn);
          }
        };

        const drawFrame = () => {
          if (signal?.aborted) {
            video.pause();
            if (recorder.state !== 'inactive') recorder.stop();
            resolveClip();
            return;
          }

          ctx.fillStyle = '#0F1115';
          ctx.fillRect(0, 0, targetWidth, targetHeight);
          const scale = Math.min(targetWidth / (video.videoWidth || targetWidth), targetHeight / (video.videoHeight || targetHeight));
          const drawW = (video.videoWidth || targetWidth) * scale;
          const drawH = (video.videoHeight || targetHeight) * scale;
          const offsetX = (targetWidth - drawW) / 2;
          const offsetY = (targetHeight - drawH) / 2;
          ctx.drawImage(video, offsetX, offsetY, drawW, drawH);

          const elapsed = Math.max(0, video.currentTime - startAt);
          const overallPct = Math.min(
            99,
            Math.round(((accumulatedTime + elapsed) / totalDuration) * 100)
          );
          onProgress(overallPct, i);

          if (video.ended || video.currentTime >= endAt - 0.05) {
            video.pause();
            signal?.removeEventListener('abort', onAbort);
            accumulatedTime += span;
            resolveClip();
            return;
          }
          scheduleNext(drawFrame);
        };

        scheduleNext(drawFrame);
      };

      video.onloadedmetadata = () => {
        if (startAt > 0.05) {
          video.onseeked = () => {
            video.onseeked = null;
            void beginDrawLoop();
          };
          video.currentTime = startAt;
        } else if (video.readyState >= 2) {
          void beginDrawLoop();
        } else {
          video.onloadeddata = () => {
            void beginDrawLoop();
          };
        }
      };

      video.onerror = () => {
        signal?.removeEventListener('abort', onAbort);
        rejectClip(new Error(`Failed to decode clip: ${clip.name}`));
      };
    });
  }

  if (!signal?.aborted) {
    onProgress(100, clips.length - 1);
  }
  if (recorder.state !== 'inactive') {
    recorder.stop();
  }

  return completionPromise;
}
