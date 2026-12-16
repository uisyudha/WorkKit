import { formatBytes } from './media';

const DB_NAME = 'workkit_dl_chunks_db';
const STORE_NAME = 'chunks';

interface StoredChunkRecord {
  key: string;
  taskId: string;
  chunkIndex: number;
  startByte: number;
  data: ArrayBuffer;
}

function openChunkDb(): Promise<IDBDatabase> {
  return new Promise((resolve, reject) => {
    if (typeof indexedDB === 'undefined') {
      reject(new Error('IndexedDB unavailable'));
      return;
    }
    const req = indexedDB.open(DB_NAME, 1);
    req.onupgradeneeded = () => {
      const db = req.result;
      if (!db.objectStoreNames.contains(STORE_NAME)) {
        const store = db.createObjectStore(STORE_NAME, { keyPath: 'key' });
        store.createIndex('by_task', 'taskId', { unique: false });
      }
    };
    req.onsuccess = () => resolve(req.result);
    req.onerror = () => reject(req.error || new Error('Failed to open chunk DB'));
  });
}

export async function saveTaskChunk(
  taskId: string,
  chunkIndex: number,
  startByte: number,
  data: ArrayBuffer
): Promise<void> {
  try {
    const db = await openChunkDb();
    await new Promise<void>((resolve, reject) => {
      const tx = db.transaction(STORE_NAME, 'readwrite');
      const store = tx.objectStore(STORE_NAME);
      const record: StoredChunkRecord = {
        key: `${taskId}::${chunkIndex}`,
        taskId,
        chunkIndex,
        startByte,
        data,
      };
      store.put(record);
      tx.oncomplete = () => resolve();
      tx.onerror = () => reject(tx.error);
    });
    db.close();
  } catch {
    // Best-effort persistence in browser
  }
}

export async function loadTaskChunkIndexes(taskId: string): Promise<Map<number, number>> {
  const map = new Map<number, number>();
  try {
    const db = await openChunkDb();
    await new Promise<void>((resolve) => {
      const tx = db.transaction(STORE_NAME, 'readonly');
      const idx = tx.objectStore(STORE_NAME).index('by_task');
      const req = idx.openCursor(IDBKeyRange.only(taskId));
      req.onsuccess = () => {
        const cursor = req.result;
        if (cursor) {
          const val = cursor.value as StoredChunkRecord;
          map.set(val.chunkIndex, val.data.byteLength);
          cursor.continue();
        } else {
          resolve();
        }
      };
      req.onerror = () => resolve();
    });
    db.close();
  } catch {
    // Ignore IDB errors
  }
  return map;
}

export async function assembleTaskBlob(taskId: string, mimeType: string): Promise<Blob | null> {
  try {
    const db = await openChunkDb();
    const parts = await new Promise<StoredChunkRecord[]>((resolve) => {
      const rows: StoredChunkRecord[] = [];
      const tx = db.transaction(STORE_NAME, 'readonly');
      const idx = tx.objectStore(STORE_NAME).index('by_task');
      const req = idx.openCursor(IDBKeyRange.only(taskId));
      req.onsuccess = () => {
        const cursor = req.result;
        if (cursor) {
          rows.push(cursor.value as StoredChunkRecord);
          cursor.continue();
        } else {
          rows.sort((a, b) => a.chunkIndex - b.chunkIndex);
          resolve(rows);
        }
      };
      req.onerror = () => resolve([]);
    });
    db.close();
    if (parts.length === 0) return null;
    return new Blob(
      parts.map((p) => p.data),
      { type: mimeType || 'application/octet-stream' }
    );
  } catch {
    return null;
  }
}

export async function clearTaskChunks(taskId: string): Promise<void> {
  try {
    const db = await openChunkDb();
    await new Promise<void>((resolve) => {
      const tx = db.transaction(STORE_NAME, 'readwrite');
      const idx = tx.objectStore(STORE_NAME).index('by_task');
      const req = idx.openCursor(IDBKeyRange.only(taskId));
      req.onsuccess = () => {
        const cursor = req.result;
        if (cursor) {
          cursor.delete();
          cursor.continue();
        } else {
          resolve();
        }
      };
      req.onerror = () => resolve();
    });
    db.close();
  } catch {
    // Ignore IDB cleanup failures
  }
}

export function isWifiConnectionAvailable(): boolean {
  const nav = navigator as Navigator & {
    connection?: { type?: string; saveData?: boolean };
  };
  const conn = nav.connection;
  if (!conn) return true;
  if (conn.type === 'cellular' || conn.type === 'wimax') return false;
  return true;
}

export function formatEta(seconds: number | null): string {
  if (seconds === null || !Number.isFinite(seconds) || seconds <= 0) return '--';
  const s = Math.round(seconds);
  const h = Math.floor(s / 3600);
  const m = Math.floor((s % 3600) / 60);
  const rem = s % 60;
  if (h > 0) return `${h}j ${m}m`;
  if (m > 0) return `${m}m ${rem}d`;
  return `${rem}d`;
}

export function formatSpeed(bps: number): string {
  if (!bps || bps <= 0) return '0 B/s';
  return `${formatBytes(bps)}/s`;
}

export interface ProbeDownloadResult {
  ok: boolean;
  finalUrl: string;
  filename: string;
  mimeType: string;
  totalBytes: number;
  supportsRange: boolean;
}

export async function probeHttpDownload(url: string, apiBase = ''): Promise<ProbeDownloadResult> {
  const base = apiBase.trim().replace(/\/+$/, '');
  const resp = await fetch(`${base}/api/downloads/probe`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ url }),
  });
  const data = (await resp.json()) as ProbeDownloadResult & { error?: string };
  if (!resp.ok || data.error) {
    throw new Error(data.error || `HTTP ${resp.status}`);
  }
  return data;
}

export interface RangeDownloadCallbacks {
  onProgress: (downloadedBytes: number, totalBytes: number, speedBps: number, etaSec: number | null) => void;
  onComplete: (blobUrl: string, finalBytes: number) => void;
  onError: (errMsg: string) => void;
  onPaused: (downloadedBytes: number) => void;
}

const CHUNK_SIZE = 512 * 1024; // 512 KB per bounded Range chunk
const WORKER_THREADS = 3;

export async function runResumableRangeDownload(
  taskId: string,
  url: string,
  knownTotalBytes: number,
  mimeType: string,
  supportsRange: boolean,
  apiBase: string,
  signal: AbortSignal,
  cb: RangeDownloadCallbacks
): Promise<void> {
  const base = apiBase.trim().replace(/\/+$/, '');
  let totalBytes = knownTotalBytes;
  let rangeOk = supportsRange;
  let effectiveMime = mimeType;

  try {
    if (totalBytes <= 0) {
      try {
        const probe = await probeHttpDownload(url, base);
        totalBytes = probe.totalBytes;
        rangeOk = probe.supportsRange;
        effectiveMime = probe.mimeType || effectiveMime;
      } catch {
        // Proceed with single-stream fetch
      }
    }

    const existingMap = await loadTaskChunkIndexes(taskId);
    let alreadyDownloaded = 0;
    existingMap.forEach((len) => {
      alreadyDownloaded += len;
    });

    let emaSpeed = 0;
    let lastTickTime = performance.now();
    let bytesSinceTick = 0;
    let totalDownloaded = alreadyDownloaded;

    const emitSpeed = (deltaBytes: number) => {
      totalDownloaded += deltaBytes;
      bytesSinceTick += deltaBytes;
      const now = performance.now();
      const dtSec = (now - lastTickTime) / 1000;
      if (dtSec >= 0.45) {
        const inst = bytesSinceTick / dtSec;
        emaSpeed = emaSpeed > 0 ? emaSpeed * 0.6 + inst * 0.4 : inst;
        lastTickTime = now;
        bytesSinceTick = 0;
      }
      const eta =
        emaSpeed > 100 && totalBytes > totalDownloaded
          ? (totalBytes - totalDownloaded) / emaSpeed
          : null;
      cb.onProgress(totalDownloaded, totalBytes, emaSpeed, eta);
    };

    if (rangeOk && totalBytes > CHUNK_SIZE) {
      const totalChunks = Math.ceil(totalBytes / CHUNK_SIZE);
      const pendingIndices: number[] = [];
      for (let idx = 0; idx < totalChunks; idx++) {
        if (!existingMap.has(idx)) {
          pendingIndices.push(idx);
        }
      }

      if (alreadyDownloaded > 0) {
        cb.onProgress(alreadyDownloaded, totalBytes, 0, null);
      }

      let cursor = 0;
      const worker = async () => {
        while (cursor < pendingIndices.length) {
          if (signal.aborted) return;
          const myPos = cursor++;
          const chunkIdx = pendingIndices[myPos];
          const start = chunkIdx * CHUNK_SIZE;
          const end = Math.min(totalBytes - 1, start + CHUNK_SIZE - 1);

          const chunkUrl = `${base}/api/downloads/chunk?url=${encodeURIComponent(
            url
          )}&start=${start}&end=${end}`;
          const resp = await fetch(chunkUrl, { signal });
          if (!resp.ok && resp.status !== 206) {
            throw new Error(`Chunk ${chunkIdx} gagal: HTTP ${resp.status}`);
          }
          const buf = await resp.arrayBuffer();
          if (signal.aborted) return;
          await saveTaskChunk(taskId, chunkIdx, start, buf);
          emitSpeed(buf.byteLength);
        }
      };

      const workerCount = Math.min(WORKER_THREADS, Math.max(1, pendingIndices.length));
      await Promise.all(Array.from({ length: workerCount }, () => worker()));

      if (signal.aborted) {
        cb.onPaused(totalDownloaded);
        return;
      }

      const blob = await assembleTaskBlob(taskId, effectiveMime);
      if (!blob) {
        throw new Error('Gagal merakit file dari potongan unduhan');
      }
      const blobUrl = URL.createObjectURL(blob);
      cb.onComplete(blobUrl, blob.size);
      return;
    }

    // Sequential stream with Resume offset if server supports partial bytes
    const startOffset = rangeOk && alreadyDownloaded > 0 ? alreadyDownloaded : 0;
    const streamUrl =
      startOffset > 0
        ? `${base}/api/downloads/chunk?url=${encodeURIComponent(url)}&start=${startOffset}`
        : `${base}/api/downloads/chunk?url=${encodeURIComponent(url)}`;

    const resp = await fetch(streamUrl, { signal });
    if (!resp.ok && resp.status !== 206) {
      throw new Error(`HTTP ${resp.status} ${resp.statusText}`.trim());
    }

    const headerLen = Number(resp.headers.get('content-length') || 0);
    if (totalBytes <= 0 && headerLen > 0) {
      totalBytes = startOffset + headerLen;
    }

    let nextChunkIndex = existingMap.size;
    const reader = resp.body?.getReader();
    if (reader) {
      let pending = new Uint8Array(0);
      while (true) {
        if (signal.aborted) {
          await reader.cancel().catch(() => {});
          cb.onPaused(totalDownloaded);
          return;
        }
        const { done, value } = await reader.read();
        if (done) break;
        if (value && value.byteLength > 0) {
          const merged = new Uint8Array(pending.byteLength + value.byteLength);
          merged.set(pending, 0);
          merged.set(value, pending.byteLength);
          pending = merged;
          emitSpeed(value.byteLength);

          while (pending.byteLength >= CHUNK_SIZE) {
            const slice = pending.slice(0, CHUNK_SIZE);
            await saveTaskChunk(taskId, nextChunkIndex, nextChunkIndex * CHUNK_SIZE, slice.buffer);
            nextChunkIndex++;
            pending = pending.slice(CHUNK_SIZE);
          }
        }
      }
      if (pending.byteLength > 0) {
        await saveTaskChunk(taskId, nextChunkIndex, nextChunkIndex * CHUNK_SIZE, pending.buffer);
      }
    } else {
      const buf = await resp.arrayBuffer();
      await saveTaskChunk(taskId, nextChunkIndex, startOffset, buf);
      emitSpeed(buf.byteLength);
    }

    if (signal.aborted) {
      cb.onPaused(totalDownloaded);
      return;
    }

    const blob = await assembleTaskBlob(taskId, effectiveMime);
    if (!blob) throw new Error('File output kosong');
    const blobUrl = URL.createObjectURL(blob);
    cb.onComplete(blobUrl, blob.size);
  } catch (err) {
    if (signal.aborted || (err instanceof DOMException && err.name === 'AbortError')) {
      const savedMap = await loadTaskChunkIndexes(taskId);
      let saved = 0;
      savedMap.forEach((v) => (saved += v));
      cb.onPaused(saved);
      return;
    }
    cb.onError(err instanceof Error ? err.message : 'Download error');
  }
}
