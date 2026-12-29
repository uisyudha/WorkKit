import { Capacitor, registerPlugin, type PluginListenerHandle } from '@capacitor/core';
import type { BrowserCookieSummaryItem, VideoMetadata } from '../types';
import { inferCodecLabelFromMeta, readVideoMetadataFromSource } from './media';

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
  encoderInfo?: string;
  error?: string;
}

export interface NativePickedFile {
  name: string;
  path: string;
  size: number;
  mimeType: string;
  width?: number;
  height?: number;
  durationSec?: number;
  codecLabel?: string;
  thumbnailDataUrl?: string;
  probeError?: string;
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
    convertToMp3?: boolean;
    audioBitrate?: number;
  }): Promise<NativeDownloadResult>;
  cancelTask(options: { taskId: string }): Promise<{ cancelled: boolean }>;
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
  finishStageMedia(options: { uploadId: string }): Promise<{ stagedPath: string }>;
  transformMedia(options: {
    taskId: string;
    clipsJson: string;
    targetWidth?: number;
    targetHeight: number;
    bitrate: number;
    audioBitrate?: number;
    videoCodec?: 'h264' | 'hevc';
    speedMode?: 'fast' | 'balanced' | 'quality' | 'copy';
    forceTranscode?: boolean;
    filename: string;
    targetDir: string;
    title: string;
  }): Promise<{
    ok: boolean;
    publicPath: string;
    filename: string;
    sizeBytes: number;
    mimeType: string;
    encoderInfo?: string;
  }>;
  pickFromFiles(options: { multiple?: boolean; kind?: 'video' | 'image' }): Promise<{
    cancelled: boolean;
    files: NativePickedFile[];
  }>;
  pickFromGallery(options: { multiple?: boolean; kind?: 'video' | 'image' }): Promise<{
    cancelled: boolean;
    files: NativePickedFile[];
  }>;
  probeVideoMetadata(options: { path: string }): Promise<NativePickedFile>;
  addListener(
    eventName: 'videograbProgress',
    listenerFunc: (event: {
      taskId: string;
      progress: number;
      downloadedBytes: number;
      totalBytes: number;
    }) => void
  ): Promise<PluginListenerHandle>;
  addListener(
    eventName: 'smartBrowserEvent',
    listenerFunc: (event: {
      type:
        | 'blocked_intent'
        | 'blocked_ad'
        | 'blocked_tracker'
        | 'blocked_popup'
        | 'blocked_redirect'
        | 'blocked_duplicate'
        | 'cosmetic_hidden'
        | 'adblock_diag'
        | 'adblock_recovered'
        | 'media_detected'
        | 'page_started'
        | 'page_progress'
        | 'page_loaded'
        | 'media_state'
        | 'open_new_tab'
        | 'desktop_mode_changed'
        | 'fullscreen_changed'
        | 'diag_log'
        | 'link_context_menu';
      tabId?: string;
      detail?: string;
      url?: string;
      mimeType?: string;
      title?: string;
      imageUrl?: string;
      kind?: string;
      artist?: string;
      playing?: boolean;
      progress?: number;
      canGoBack?: boolean;
      canGoForward?: boolean;
      canAllow?: boolean;
      desktopMode?: boolean;
      inFullscreen?: boolean;
      isPrivate?: boolean;
      rule?: string;
      selector?: string;
      reason?: string;
      resourceType?: string;
      score?: number;
      suppressToast?: boolean;
      category?: 'Cloudflare' | 'Popup' | 'Privacy' | 'Navigation' | 'ad' | 'tracker' | 'popup' | 'redirect' | 'cosmetic' | 'allow';
      level?: 'info' | 'warning' | 'error';
    }) => void
  ): Promise<PluginListenerHandle>;
  addListener(
    eventName: 'pictureInPictureChanged',
    listenerFunc: (event: { inPip: boolean }) => void
  ): Promise<PluginListenerHandle>;
  addListener(
    eventName: 'mediaPlaybackAction',
    listenerFunc: (event: { action: 'play' | 'pause' | 'next' | 'stop' }) => void
  ): Promise<PluginListenerHandle>;
  openSmartBrowser(options: {
    url: string;
    adShield?: boolean;
  }): Promise<{
    finalUrl: string;
    title?: string;
    detectedMedia?: Array<{ url: string; mimeType?: string }>;
  }>;
  openEmbeddedBrowser(options: {
    tabId?: string;
    url: string;
    adShield?: boolean;
    desktopMode?: boolean;
    privacyMode?: boolean;
    x: number;
    y: number;
    width: number;
    height: number;
    visible?: boolean;
  }): Promise<{ ok: boolean }>;
  switchEmbeddedTab(options: {
    tabId: string;
    url: string;
    adShield?: boolean;
    desktopMode?: boolean;
    privacyMode?: boolean;
  }): Promise<{
    ok: boolean;
    canGoBack?: boolean;
    canGoForward?: boolean;
    currentUrl?: string;
    currentTitle?: string;
    isPrivate?: boolean;
  }>;
  closeEmbeddedTab(options: { tabId: string }): Promise<{ ok: boolean }>;
  closePrivateSession(options?: {
    tabIds?: string[];
    strictAllSiteData?: boolean;
  }): Promise<{ ok: boolean; clearedDomains?: number }>;
  navigateEmbeddedBrowser(options: { url: string; tabId?: string }): Promise<{ ok: boolean }>;
  exitEmbeddedFullscreen(): Promise<{ exited: boolean }>;
  embeddedBrowserBack(options?: { tabId?: string }): Promise<{
    ok: boolean;
    wentBack?: boolean;
    canGoBack?: boolean;
    canGoForward?: boolean;
  }>;
  embeddedBrowserForward(options?: { tabId?: string }): Promise<{
    ok: boolean;
    wentForward?: boolean;
    canGoBack?: boolean;
    canGoForward?: boolean;
  }>;
  embeddedBrowserReload(options?: { tabId?: string }): Promise<{ ok: boolean }>;
  embeddedBrowserStop?(options?: { tabId?: string }): Promise<{ ok: boolean }>;
  setEmbeddedBrowserVisible(options: {
    visible: boolean;
    x?: number;
    y?: number;
    width?: number;
    height?: number;
  }): Promise<{ ok: boolean }>;
  setEmbeddedBrowserAdShield(options: { adShield: boolean }): Promise<{ ok: boolean }>;
  setEmbeddedDesktopMode(options: { desktopMode: boolean; manual?: boolean }): Promise<{ ok: boolean }>;
  setEmbeddedPrivacyMode(options: { privacyMode: boolean }): Promise<{ ok: boolean; privacyMode: boolean }>;
  setEmbeddedBrowserConfig(options: {
    popupProtectionEnabled?: boolean;
    popupHandlingMode?: 'block-suspicious' | 'allow-trusted';
    duplicateTabProtectionEnabled?: boolean;
    cloudflareCompatibilityEnabled?: boolean;
    cloudflareChallengeExceptionEnabled?: boolean;
    privateSessionPolicy?: 'session-domains' | 'strict-all-site-data';
    diagnosticLoggingEnabled?: boolean;
    adBlockingEnabled?: boolean;
    trackerBlockingEnabled?: boolean;
    strictTrackingProtection?: boolean;
    cosmeticFilteringEnabled?: boolean;
    smartScoringEnabled?: boolean;
    adSpyglassProtectionEnabled?: boolean;
    notificationPromptGuardEnabled?: boolean;
    redirectProtectionLevel?: 'off' | 'balanced' | 'strict';
    adBlockDiagnosticMode?: boolean;
  }): Promise<{ ok: boolean }>;
  syncAdBlockRules(options: {
    blockedDomainsJson: string;
    trackerDomainsJson: string;
    exceptionDomainsJson: string;
    urlPatternsJson: string;
    importantPatternsJson: string;
    genericCosmeticSelectorsJson: string;
    domainCosmeticRulesJson: string;
    cosmeticExceptionRulesJson: string;
    perSiteExceptionsJson: string;
    domShieldScript: string;
    configJson?: string;
  }): Promise<{ ok: boolean; syncedRules?: number; skippedBecauseBusy?: boolean; error?: string }>;
  clearAdBlockRuntimeState(options?: { tabId?: string }): Promise<{ ok: boolean }>;
  setDohConfig?(options: {
    enabled: boolean;
    provider: 'cloudflare' | 'google' | 'adguard' | 'custom';
    customUrl?: string;
  }): Promise<{
    ok: boolean;
    enabled?: boolean;
    provider?: string;
    endpoint?: string;
    mode?: string;
    proxyActive?: boolean;
    proxyPort?: number;
    lastError?: string;
    error?: string;
  }>;
  getDohStatus?(): Promise<{
    ok: boolean;
    enabled: boolean;
    provider: string;
    customUrl?: string;
    endpoint: string;
    mode: string;
    proxyActive?: boolean;
    proxyPort?: number;
    resolvedCount?: number;
    lastError?: string;
    lastResolved?: string;
    summary?: string;
  }>;
  resolveDoh?(options: { domain: string }): Promise<{
    ok: boolean;
    domain: string;
    resolvedIps: string[];
    endpoint?: string;
  }>;
  testDohConnection?(options: {
    provider: 'cloudflare' | 'google' | 'adguard' | 'custom';
    endpoint?: string;
    domain?: string;
  }): Promise<{
    ok: boolean;
    provider: string;
    endpoint: string;
    domain: string;
    resolvedIps: string[];
    latencyMs: number;
    error?: string;
  }>;
  getBrowserDiagnostics(options?: { tabId?: string }): Promise<{
    platform: 'android-webview';
    webViewVersion: string;
    userAgent: string;
    userAgentConsistent: boolean;
    javascriptEnabled: boolean;
    domStorageEnabled: boolean;
    cookiesEnabled: boolean;
    thirdPartyCookiesEnabled: boolean;
    adShieldEnabled: boolean;
    popupProtectionEnabled: boolean;
    duplicateTabProtectionEnabled: boolean;
    cloudflareCompatibilityEnabled: boolean;
    cloudflareChallengeExceptionEnabled: boolean;
    cloudflareChallengeRequestsAllowed: number;
    cloudflareChallengeRequestsBlocked: number;
    cloudflareChallengePageDetected: boolean;
    cloudflareLoopDetected: boolean;
    cloudflareLastStatus: string;
    popupBlockedCount: number;
    duplicateTabBlockedCount: number;
    trackerBlockedCount?: number;
    redirectBlockedCount?: number;
    hiddenElementCount?: number;
    activeTabId: string;
    activeTabUrl: string;
    activeTabPrivate: boolean;
    canGoBack: boolean;
    canGoForward: boolean;
    activeRedirectHops: number;
    privateTabsCount: number;
    privateSessionActive: boolean;
    dohEnabled?: boolean;
    dohProvider?: 'cloudflare' | 'google' | 'adguard' | 'custom';
    dohEndpoint?: string;
    dohMode?: 'resolver-bridge' | 'disabled' | 'web-proxy';
    dohProxyActive?: boolean;
    dohProxyPort?: number;
    dohResolvedCount?: number;
    dohLastError?: string;
    dohLastResolved?: string;
  }>;
  getBrowserCookies(options: { urls?: string[] }): Promise<{
    hasCookies: boolean;
    domains: BrowserCookieSummaryItem[];
  }>;
  clearBrowserCookies(options?: { domain?: string }): Promise<{ ok: boolean }>;
  clearBrowserSiteData(): Promise<{ ok: boolean }>;
  closeEmbeddedBrowser(): Promise<{ ok: boolean }>;
  enterPictureInPicture(): Promise<{ supported: boolean }>;
  setMediaPlaybackState(options: {
    title: string;
    artist?: string;
    isPlaying: boolean;
    autoPip?: boolean;
  }): Promise<{ ok: boolean }>;
  stopMediaPlaybackService(): Promise<{ ok: boolean }>;
  httpRequest(options: {
    url: string;
    method: string;
    headers?: Record<string, string>;
    body?: string;
  }): Promise<{
    status: number;
    statusText: string;
    elapsedMs: number;
    body?: string;
    error?: string;
  }>;
}

export const WorkKitNative = registerPlugin<WorkKitNativePlugin>('WorkKitNative');

export function isNativeBridgeAvailable(): boolean {
  return Capacitor.isNativePlatform() && Capacitor.isPluginAvailable('WorkKitNative');
}

export async function pickNativeFilesMetadata(
  multiple = false
): Promise<Array<NativePickedFile & { objectUrl: string }> | null> {
  if (!isNativeBridgeAvailable()) return null;

  const res = await WorkKitNative.pickFromFiles({ multiple });
  if (res.cancelled || !res.files || res.files.length === 0) {
    return [];
  }

  return res.files.map((item) => ({
    ...item,
    objectUrl: Capacitor.convertFileSrc(item.path),
  }));
}

export async function pickNativeGalleryMetadata(
  multiple = false
): Promise<Array<NativePickedFile & { objectUrl: string }> | null> {
  if (!isNativeBridgeAvailable()) return null;

  const res = await WorkKitNative.pickFromGallery({ multiple });
  if (res.cancelled || !res.files || res.files.length === 0) {
    return [];
  }

  return res.files.map((item) => ({
    ...item,
    objectUrl: Capacitor.convertFileSrc(item.path),
  }));
}

export async function resolveNativePickedVideoMetadata(
  item: NativePickedFile & { objectUrl: string }
): Promise<VideoMetadata> {
  let candidate = item;

  const hasValidNativeProbe = (c: NativePickedFile) =>
    typeof c.width === 'number' &&
    c.width > 0 &&
    typeof c.height === 'number' &&
    c.height > 0 &&
    typeof c.durationSec === 'number' &&
    c.durationSec > 0;

  if (!hasValidNativeProbe(candidate) && candidate.path && isNativeBridgeAvailable()) {
    try {
      const reprobed = await WorkKitNative.probeVideoMetadata({ path: candidate.path });
      candidate = {
        ...candidate,
        width: reprobed.width ?? candidate.width,
        height: reprobed.height ?? candidate.height,
        durationSec: reprobed.durationSec ?? candidate.durationSec,
        codecLabel: reprobed.codecLabel ?? candidate.codecLabel,
        thumbnailDataUrl: reprobed.thumbnailDataUrl ?? candidate.thumbnailDataUrl,
        probeError: reprobed.probeError ?? candidate.probeError,
      };
    } catch {
      // Fall through to WebView <video> fallback
    }
  }

  if (
    hasValidNativeProbe(candidate)
  ) {
    return {
      nativePath: candidate.path,
      objectUrl: candidate.objectUrl,
      name: candidate.name,
      sizeBytes: candidate.size,
      width: candidate.width!,
      height: candidate.height!,
      durationSec: candidate.durationSec!,
      codecLabel: candidate.codecLabel || inferCodecLabelFromMeta(candidate.mimeType, candidate.name),
      thumbnailUrl: candidate.thumbnailDataUrl || undefined,
    };
  }

  return readVideoMetadataFromSource({
    objectUrl: candidate.objectUrl,
    name: candidate.name,
    sizeBytes: candidate.size,
    mimeType: candidate.mimeType,
    nativePath: candidate.path,
    probeError: candidate.probeError,
  });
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

export async function pickNativeImagesAsWebFiles(
  source: 'files' | 'gallery',
  multiple = true
): Promise<File[] | null> {
  if (!isNativeBridgeAvailable()) return null;

  const res =
    source === 'files'
      ? await WorkKitNative.pickFromFiles({ multiple, kind: 'image' })
      : await WorkKitNative.pickFromGallery({ multiple, kind: 'image' });

  if (res.cancelled || !res.files || res.files.length === 0) {
    return [];
  }

  const out: File[] = [];
  for (const item of res.files) {
    const srcUrl = Capacitor.convertFileSrc(item.path);
    const resp = await fetch(srcUrl);
    if (!resp.ok) {
      throw new Error(`Gagal membaca berkas gambar: ${item.name}`);
    }
    const blob = await resp.blob();
    out.push(
      new File([blob], item.name, {
        type: item.mimeType || blob.type || 'application/octet-stream',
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

export async function stageBlobToNativeCache(
  file: Blob,
  filename: string,
  onProgress?: (fraction: number) => void
): Promise<string> {
  const { uploadId } = await WorkKitNative.beginSaveMedia({ filename });
  const chunkSize = 2 * 1024 * 1024;
  const totalSize = Math.max(1, file.size);
  for (let offset = 0; offset < file.size; offset += chunkSize) {
    const end = Math.min(file.size, offset + chunkSize);
    const slice = file.slice(offset, end);
    const buf = await slice.arrayBuffer();
    const chunkBase64 = arrayBufferToBase64(buf);
    await WorkKitNative.appendSaveMediaChunk({ uploadId, chunkBase64 });
    onProgress?.(Math.min(1, end / totalSize));
  }
  const { stagedPath } = await WorkKitNative.finishStageMedia({ uploadId });
  return stagedPath;
}

export async function runNativeVideoTransform(options: {
  taskId?: string;
  clips: Array<{
    name: string;
    file?: Blob;
    nativePath?: string;
    startMs?: number;
    endMs?: number;
  }>;
  targetWidth?: number;
  targetHeight: number;
  bitrate: number;
  audioBitrate?: number;
  videoCodec?: 'h264' | 'hevc';
  speedMode?: 'fast' | 'balanced' | 'quality' | 'copy';
  forceTranscode?: boolean;
  filename: string;
  targetDir: string;
  title: string;
  onProgress: (pct: number) => void;
  onTaskId?: (taskId: string) => void;
  onClipStaged?: (index: number, nativePath: string) => void;
}): Promise<{ publicPath: string; filename: string; sizeBytes: number; mimeType: string; encoderInfo?: string }> {
  const taskId = options.taskId || `tr_${Date.now()}_${Math.random().toString(36).slice(2, 7)}`;
  options.onTaskId?.(taskId);

  const clipsToStage = options.clips.filter((c) => !c.nativePath).length;
  let stagedCount = 0;
  let lastReportedPct = 0;
  const emitPct = (pct: number) => {
    const clamped = Math.max(lastReportedPct, Math.min(99, Math.round(pct)));
    if (clamped !== lastReportedPct) {
      lastReportedPct = clamped;
      options.onProgress(clamped);
    }
  };

  const resolvedClips: Array<{ path: string; startMs?: number; endMs?: number }> = [];
  for (let i = 0; i < options.clips.length; i++) {
    const c = options.clips[i];
    let nativePath = c.nativePath;
    if (!nativePath) {
      if (!c.file) {
        throw new Error(`Missing source file for ${c.name}`);
      }
      const clipIndex = stagedCount;
      nativePath = await stageBlobToNativeCache(c.file, c.name, (fraction) => {
        const overall = (clipIndex + fraction) / Math.max(1, clipsToStage);
        emitPct(Math.max(1, Math.round(overall * 8)));
      });
      stagedCount += 1;
      options.onClipStaged?.(i, nativePath);
    }
    resolvedClips.push({
      path: nativePath,
      startMs: c.startMs,
      endMs: c.endMs,
    });
  }

  const baseOffset = clipsToStage > 0 ? 8 : 0;
  let listenerHandle: PluginListenerHandle | null = null;
  try {
    listenerHandle = await WorkKitNative.addListener('videograbProgress', (ev) => {
      if (ev.taskId === taskId) {
        const mapped =
          baseOffset > 0
            ? baseOffset + Math.round((ev.progress * (99 - baseOffset)) / 100)
            : ev.progress;
        emitPct(mapped);
      }
    });

    const res = await WorkKitNative.transformMedia({
      taskId,
      clipsJson: JSON.stringify(resolvedClips),
      targetWidth: options.targetWidth ?? 0,
      targetHeight: options.targetHeight,
      bitrate: options.bitrate,
      audioBitrate: options.audioBitrate,
      videoCodec: options.videoCodec,
      speedMode: options.speedMode ?? 'fast',
      forceTranscode: options.forceTranscode,
      filename: options.filename,
      targetDir: options.targetDir,
      title: options.title,
    });
    return {
      publicPath: res.publicPath,
      filename: res.filename,
      sizeBytes: res.sizeBytes,
      mimeType: res.mimeType || 'video/mp4',
      encoderInfo: res.encoderInfo || undefined,
    };
  } finally {
    if (listenerHandle) {
      await listenerHandle.remove();
    }
  }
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

export async function nativeHttpRequest(options: {
  url: string;
  method: string;
  headers?: Record<string, string>;
  body?: string;
}): Promise<{ status: number; statusText: string; elapsedMs: number; body?: string; error?: string } | null> {
  if (!isNativeBridgeAvailable()) return null;
  return WorkKitNative.httpRequest(options);
}
