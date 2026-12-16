import type { TorrentFileEntry, TorrentMetaInfo } from '../types';

interface BencodeResult {
  value: unknown;
  nextOffset: number;
  infoStart?: number;
  infoEnd?: number;
}

const UTF8_DECODER = new TextDecoder('utf-8', { fatal: false });

function decodeBencodeAt(
  bytes: Uint8Array,
  offset: number,
  captureInfoKey = false
): BencodeResult {
  if (offset >= bytes.length) {
    throw new Error('Unexpected end of bencode stream');
  }

  const ch = bytes[offset];
  // Integer: i<num>e
  if (ch === 0x69) {
    const end = bytes.indexOf(0x65, offset + 1);
    if (end === -1) throw new Error('Invalid bencode integer');
    const numStr = UTF8_DECODER.decode(bytes.subarray(offset + 1, end));
    return { value: Number(numStr), nextOffset: end + 1 };
  }

  // List: l...e
  if (ch === 0x6c) {
    const arr: unknown[] = [];
    let cur = offset + 1;
    let infoStart: number | undefined;
    let infoEnd: number | undefined;
    while (cur < bytes.length && bytes[cur] !== 0x65) {
      const item = decodeBencodeAt(bytes, cur, captureInfoKey);
      arr.push(item.value);
      cur = item.nextOffset;
      if (item.infoStart !== undefined) {
        infoStart = item.infoStart;
        infoEnd = item.infoEnd;
      }
    }
    if (cur >= bytes.length) throw new Error('Unterminated bencode list');
    return { value: arr, nextOffset: cur + 1, infoStart, infoEnd };
  }

  // Dictionary: d...e
  if (ch === 0x64) {
    const dict: Record<string, unknown> = {};
    let cur = offset + 1;
    let infoStart: number | undefined;
    let infoEnd: number | undefined;
    while (cur < bytes.length && bytes[cur] !== 0x65) {
      const keyRes = decodeBencodeAt(bytes, cur, false);
      const keyBytes = keyRes.value as Uint8Array;
      const key = UTF8_DECODER.decode(keyBytes);
      cur = keyRes.nextOffset;
      const valStart = cur;
      const valRes = decodeBencodeAt(bytes, cur, captureInfoKey && key === 'info');
      cur = valRes.nextOffset;
      dict[key] = valRes.value;
      if (captureInfoKey && key === 'info') {
        infoStart = valStart;
        infoEnd = cur;
      } else if (valRes.infoStart !== undefined) {
        infoStart = valRes.infoStart;
        infoEnd = valRes.infoEnd;
      }
    }
    if (cur >= bytes.length) throw new Error('Unterminated bencode dict');
    return { value: dict, nextOffset: cur + 1, infoStart, infoEnd };
  }

  // Byte string: <len>:<bytes>
  if (ch >= 0x30 && ch <= 0x39) {
    const colon = bytes.indexOf(0x3a, offset);
    if (colon === -1) throw new Error('Invalid bencode string');
    const len = Number(UTF8_DECODER.decode(bytes.subarray(offset, colon)));
    if (!Number.isFinite(len) || len < 0) throw new Error('Invalid bencode length');
    const start = colon + 1;
    const end = start + len;
    if (end > bytes.length) throw new Error('Bencode string out of bounds');
    return { value: bytes.subarray(start, end), nextOffset: end };
  }

  throw new Error(`Unexpected bencode token at ${offset}`);
}

function asUtf8(val: unknown): string {
  if (val instanceof Uint8Array) return UTF8_DECODER.decode(val);
  if (typeof val === 'string') return val;
  return '';
}

function bytesToHex(bytes: ArrayBuffer | Uint8Array): string {
  const arr = bytes instanceof Uint8Array ? bytes : new Uint8Array(bytes);
  let hex = '';
  for (let i = 0; i < arr.length; i++) {
    hex += arr[i].toString(16).padStart(2, '0');
  }
  return hex;
}

function base32ToHex(base32: string): string {
  const alphabet = 'ABCDEFGHIJKLMNOPQRSTUVWXYZ234567';
  let bits = 0;
  let value = 0;
  const out: number[] = [];
  for (const rawChar of base32.toUpperCase()) {
    const idx = alphabet.indexOf(rawChar);
    if (idx === -1) continue;
    value = (value << 5) | idx;
    bits += 5;
    if (bits >= 8) {
      out.push((value >>> (bits - 8)) & 0xff);
      bits -= 8;
    }
  }
  return out.map((b) => b.toString(16).padStart(2, '0')).join('');
}

export async function parseTorrentBuffer(buffer: ArrayBuffer, fileNameFallback = 'torrent_download'): Promise<TorrentMetaInfo> {
  const bytes = new Uint8Array(buffer);
  const decoded = decodeBencodeAt(bytes, 0, true);
  const root = decoded.value as Record<string, unknown>;
  const info = (root.info || {}) as Record<string, unknown>;

  let infoHash = '';
  if (decoded.infoStart !== undefined && decoded.infoEnd !== undefined) {
    const infoSlice = bytes.subarray(decoded.infoStart, decoded.infoEnd);
    const hashBuf = await crypto.subtle.digest('SHA-1', infoSlice);
    infoHash = bytesToHex(hashBuf);
  }

  const name = asUtf8(info.name) || fileNameFallback.replace(/\.torrent$/i, '');
  const pieceLength = Number(info['piece length'] || 262144);
  const piecesRaw = info.pieces instanceof Uint8Array ? info.pieces : new Uint8Array(0);
  const totalPieces = Math.floor(piecesRaw.length / 20);

  const files: TorrentFileEntry[] = [];
  if (Array.isArray(info.files)) {
    info.files.forEach((f, idx) => {
      const rec = f as Record<string, unknown>;
      const pathArr = Array.isArray(rec.path) ? rec.path.map(asUtf8).filter(Boolean) : [];
      const sizeBytes = Number(rec.length || 0);
      files.push({
        index: idx,
        path: pathArr.join('/') || `${name}_file_${idx + 1}`,
        sizeBytes: Number.isFinite(sizeBytes) ? sizeBytes : 0,
        selected: true,
        downloadedBytes: 0,
      });
    });
  } else {
    const len = Number(info.length || 0);
    files.push({
      index: 0,
      path: name,
      sizeBytes: Number.isFinite(len) ? len : 0,
      selected: true,
      downloadedBytes: 0,
    });
  }

  const totalBytes = files.reduce((acc, f) => acc + f.sizeBytes, 0);

  const trackers = new Set<string>();
  const primaryAnnounce = asUtf8(root.announce);
  if (primaryAnnounce) trackers.add(primaryAnnounce);
  if (Array.isArray(root['announce-list'])) {
    for (const tier of root['announce-list']) {
      if (Array.isArray(tier)) {
        for (const tr of tier) {
          const s = asUtf8(tr);
          if (s) trackers.add(s);
        }
      }
    }
  }

  const webSeeds = new Set<string>();
  const urlList = root['url-list'];
  if (Array.isArray(urlList)) {
    for (const item of urlList) {
      const s = asUtf8(item);
      if (s.startsWith('http://') || s.startsWith('https://')) webSeeds.add(s);
    }
  } else {
    const s = asUtf8(urlList);
    if (s.startsWith('http://') || s.startsWith('https://')) webSeeds.add(s);
  }

  const magnetUri = infoHash
    ? `magnet:?xt=urn:btih:${infoHash}&dn=${encodeURIComponent(name)}`
    : undefined;

  return {
    infoHash,
    magnetUri,
    isMagnet: false,
    name,
    totalBytes,
    seeds: 0,
    peers: 0,
    uploadSpeedBps: 0,
    pieceLength: Number.isFinite(pieceLength) ? pieceLength : 262144,
    totalPieces,
    files,
    trackers: Array.from(trackers),
    webSeeds: Array.from(webSeeds),
  };
}

export function parseMagnetUri(magnetUri: string): TorrentMetaInfo | null {
  const trimmed = magnetUri.trim();
  if (!trimmed.toLowerCase().startsWith('magnet:?')) return null;

  const query = trimmed.slice('magnet:?'.length);
  const params = new URLSearchParams(query);

  let infoHash = '';
  const xts = params.getAll('xt');
  for (const xt of xts) {
    const match = /^urn:btih:([a-zA-Z0-9]+)$/i.exec(xt.trim());
    if (match) {
      const token = match[1];
      if (/^[a-fA-F0-9]{40}$/.test(token)) {
        infoHash = token.toLowerCase();
      } else if (token.length === 32) {
        infoHash = base32ToHex(token);
      }
      break;
    }
  }
  if (!infoHash) return null;

  const name = params.get('dn')?.trim() || `Torrent_${infoHash.slice(0, 8)}`;
  const xl = Number(params.get('xl') || 0);
  const totalBytes = Number.isFinite(xl) && xl > 0 ? xl : 0;

  const trackers = Array.from(
    new Set(params.getAll('tr').map((s) => s.trim()).filter(Boolean))
  );
  const webSeeds = Array.from(
    new Set(
      params
        .getAll('ws')
        .map((s) => s.trim())
        .filter((s) => s.startsWith('http://') || s.startsWith('https://'))
    )
  );

  return {
    infoHash,
    magnetUri: trimmed,
    isMagnet: true,
    name,
    totalBytes,
    seeds: 0,
    peers: 0,
    uploadSpeedBps: 0,
    pieceLength: 262144,
    totalPieces: totalBytes > 0 ? Math.ceil(totalBytes / 262144) : 0,
    files: [
      {
        index: 0,
        path: name,
        sizeBytes: totalBytes,
        selected: true,
        downloadedBytes: 0,
      },
    ],
    trackers,
    webSeeds,
  };
}
