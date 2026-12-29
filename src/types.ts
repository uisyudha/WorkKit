export type ToolId =
  | 'videograb'
  | 'compressor'
  | 'editor'
  | 'image-converter'
  | 'health-api'
  | 'smart-browser'
  | 'download-manager';

export type HomeTab = 'browser' | 'tools' | 'queue' | 'logs';

export interface QuickAccessShortcut {
  id: string;
  label: string;
  url: string;
  icon: string;
  brandKey?: 'google' | 'youtube' | 'wikipedia' | 'jkn' | 'custom';
}

export interface ActiveTaskMap {
  videograb: boolean;
  compressor: boolean;
  editor: boolean;
  'image-converter': boolean;
  'health-api': boolean;
  'smart-browser': boolean;
  'download-manager': boolean;
}

export interface VideoGrabItem {
  id: string;
  url: string;
  title: string;
  sourceType: 'youtube' | 'social' | 'direct';
  format: 'mp4' | 'mp3-192' | 'mp3-320' | 'original';
  quality: string;
  progress: number;
  sizeLabel: string;
  status: 'queued' | 'downloading' | 'success' | 'failed';
  errorMessage?: string;
  downloadUrl?: string;
  filename: string;
  createdAt: string;
}

export interface AppLogEntry {
  id: string;
  module:
    | 'VideoGrab'
    | 'Compressor'
    | 'Editor'
    | 'Image Converter'
    | 'API Explorer'
    | 'Smart Browser'
    | 'Download Manager'
    | 'System';
  message: string;
  level: 'info' | 'success' | 'warning' | 'error';
  timestamp: string;
}

export interface RecentTaskSummary {
  label: string;
  sizeLabel?: string;
  status: 'success' | 'running' | 'error';
}

export interface SniffedMediaItem {
  id: string;
  url: string;
  pageUrl: string;
  title: string;
  mimeType: string;
  kind: 'mp4' | 'm3u8' | 'webm' | 'youtube' | 'audio';
  qualityLabel: string;
  sizeBytes?: number | null;
  detectedAt: string;
}

export interface BrowserTabItem {
  id: string;
  title: string;
  url: string;
  openerTabId?: string;
  isPrivate?: boolean;
  canGoBack?: boolean;
  canGoForward?: boolean;
  history: string[];
  historyIndex: number;
  loading: boolean;
  isYoutube: boolean;
  youtubeVideoId?: string | null;
  blockedAds: number;
  blockedTrackers?: number;
  hiddenElements?: number;
  blockedPopups: number;
  blockedRedirects: number;
  detectedMedia: SniffedMediaItem[];
  lastError?: string | null;
}

export type PopupHandlingMode = 'block-suspicious' | 'allow-trusted';
export type RedirectProtectionLevel = 'off' | 'balanced' | 'strict';
export type PrivateSessionCleanupPolicy = 'session-domains' | 'strict-all-site-data';
export type SearchEngineId = 'google' | 'duckduckgo' | 'bing' | 'brave';
export type DohProviderId = 'cloudflare' | 'google' | 'adguard' | 'custom';

export interface DohSettings {
  enabled: boolean;
  provider: DohProviderId;
  customUrl: string;
}

export interface DohTestResult {
  ok: boolean;
  provider: DohProviderId;
  endpoint: string;
  resolvedIps: string[];
  latencyMs: number;
  domain: string;
  mode: 'native-doh' | 'server-doh';
  error?: string;
}

export type FilterListId =
  | 'easylist'
  | 'easyprivacy'
  | 'adguard-base'
  | 'adguard-tracking'
  | 'peter-lowe';

export interface FilterListEntry {
  id: FilterListId;
  name: string;
  description: string;
  category: 'ads' | 'tracking' | 'hosts';
  sourceUrl: string;
  enabled: boolean;
  version: string;
  lastUpdated: number | null;
  ruleCount: number;
  status: 'bundled' | 'cached' | 'updating' | 'error';
  lastError?: string | null;
}

export interface AdBlockEngineSettings {
  adBlockingEnabled: boolean;
  trackerBlockingEnabled: boolean;
  strictTrackingProtection: boolean;
  cosmeticFilteringEnabled: boolean;
  smartScoringEnabled: boolean;
  adSpyglassProtectionEnabled: boolean;
  notificationPromptGuardEnabled: boolean;
  redirectProtectionLevel: RedirectProtectionLevel;
  adBlockDiagnosticMode: boolean;
  perSiteExceptions: string[];
}

export interface AdBlockDiagnosticEvent {
  id: string;
  kind: 'network' | 'tracker' | 'cosmetic' | 'popup' | 'redirect';
  category: 'ad' | 'tracker' | 'popup' | 'redirect' | 'cosmetic' | 'allow';
  domain: string;
  redactedUrl: string;
  resourceType: string;
  matchedRule: string;
  reason: string;
  confidenceScore?: number;
  selector?: string;
  isPrivateSession?: boolean;
  timestamp: string;
}

export interface AdBlockStats {
  blockedRequests: number;
  blockedAds: number;
  blockedTrackers: number;
  hiddenElements: number;
  blockedPopups: number;
  blockedRedirects: number;
}

export interface BrowserProtectionSettings {
  popupProtectionEnabled: boolean;
  popupHandlingMode: PopupHandlingMode;
  duplicateTabProtectionEnabled: boolean;
  cloudflareCompatibilityEnabled: boolean;
  cloudflareChallengeExceptionEnabled: boolean;
  privateSessionPolicy: PrivateSessionCleanupPolicy;
  diagnosticLoggingEnabled: boolean;
}

export type DiagnosticStatus = 'PASS' | 'WARNING' | 'BLOCKED' | 'ERROR' | 'UNKNOWN';

export interface DiagnosticCheckItem {
  id: string;
  label: string;
  status: DiagnosticStatus;
  detail: string;
}

export interface DiagnosticLogEntry {
  id: string;
  category: 'Cloudflare' | 'Popup' | 'Privacy' | 'Navigation';
  message: string;
  level: 'info' | 'warning' | 'error';
  timestamp: string;
}

export interface NativeBrowserDiagnosticsSnapshot {
  platform: 'android-webview' | 'web';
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
  dohProvider?: DohProviderId;
  dohEndpoint?: string;
  dohMode?: 'resolver-bridge' | 'disabled' | 'web-proxy';
}

export interface WebsiteCompatibilityReport {
  generatedAt: string;
  overallStatus: DiagnosticStatus;
  checks: DiagnosticCheckItem[];
  snapshot: NativeBrowserDiagnosticsSnapshot;
  recentLogs: DiagnosticLogEntry[];
}

export interface BrowserHistoryEntry {
  id: string;
  url: string;
  title: string;
  domain: string;
  visitedAt: number;
}

export interface BrowserCookieSummaryItem {
  domain: string;
  cookieCount: number;
  preview: string;
}

export interface YouTubeQueueEntry {
  videoId: string;
  title: string;
  channel: string;
  thumbnailUrl: string;
  url: string;
}

export interface YouTubePlayerSession {
  active: boolean;
  mode: 'inline' | 'pip' | 'island';
  videoId: string;
  title: string;
  channel: string;
  thumbnailUrl: string;
  url: string;
  isPlaying: boolean;
  currentTimeSec: number;
  durationSec: number;
  playlist: YouTubeQueueEntry[];
  playlistIndex: number;
}

export type DownloadCategory = 'all' | 'active' | 'completed' | 'torrent';
export type DownloadSource = 'direct' | 'browser' | 'videograb' | 'torrent';
export type DownloadStatus =
  | 'queued'
  | 'connecting'
  | 'downloading'
  | 'paused'
  | 'completed'
  | 'failed'
  | 'cancelled'
  | 'waiting-wifi';

export interface TorrentFileEntry {
  index: number;
  path: string;
  sizeBytes: number;
  selected: boolean;
  downloadedBytes?: number;
}

export interface TorrentMetaInfo {
  infoHash: string;
  magnetUri?: string;
  isMagnet: boolean;
  name: string;
  totalBytes: number;
  seeds: number;
  peers: number;
  uploadSpeedBps: number;
  pieceLength: number;
  totalPieces: number;
  files: TorrentFileEntry[];
  trackers: string[];
  webSeeds: string[];
  note?: string;
}

export interface DownloadManagerItem {
  id: string;
  title: string;
  filename: string;
  url: string;
  source: DownloadSource;
  status: DownloadStatus;
  progress: number;
  downloadedBytes: number;
  totalBytes: number;
  speedBps: number;
  etaSec: number | null;
  mimeType: string;
  supportsRange: boolean;
  qualityLabel?: string;
  formatMode?: 'mp4' | 'mp3' | 'file' | 'torrent';
  targetDir: string;
  downloadUrl?: string;
  publicPath?: string;
  errorMessage?: string;
  createdAt: string;
  linkedVideoGrabId?: string;
  torrent?: TorrentMetaInfo;
}

export interface DownloadManagerSettings {
  maxConcurrent: number;
  wifiOnly: boolean;
  targetDir: string;
}

export interface VideoMetadata {
  file?: File;
  nativePath?: string;
  objectUrl: string;
  name: string;
  sizeBytes: number;
  width: number;
  height: number;
  durationSec: number;
  codecLabel: string;
  thumbnailUrl?: string;
}

export type CompressionPreset = 'balanced' | 'high-fidelity' | 'custom';

export type CompressorResolutionOption = 'original' | '720' | '480' | '360';
export type CompressorPresetOption = 'balanced' | 'compact' | 'ultra' | 'custom';
export type CompressorCodecOption = 'hevc' | 'h264';
export type CompressorSpeedOption = 'fast' | 'balanced' | 'quality';

export interface MediaQueueItem {
  id: string;
  tool: 'compressor' | 'editor';
  filename: string;
  detailLabel: string;
  progress: number;
  sizeLabel: string;
  status: 'running' | 'success' | 'failed';
  publicPath?: string;
  downloadUrl?: string;
  errorMessage?: string;
  createdAt: string;
}

export interface CompressorSessionState {
  video: VideoMetadata | null;
  resolution: CompressorResolutionOption;
  preset: CompressorPresetOption;
  customTargetMb: string;
  videoCodec: CompressorCodecOption;
  speedMode: CompressorSpeedOption;
  processing: boolean;
  progress: number;
  activeTaskId: string | null;
  outputUrl: string | null;
  outputFilename: string;
  outputSizeBytes: number | null;
  savedPublicPath: string | null;
  encoderInfo: string | null;
  errorMsg: string | null;
}

export type EditorResolutionOption = 'original' | '1080' | '720' | '480' | '360' | 'custom';
export type EditorBitrateMode = 'auto' | 'target-size' | 'custom-bitrate';
export type EditorSpeedOption = 'fast' | 'balanced' | 'quality' | 'copy';

export interface EditorClip extends VideoMetadata {
  uid: string;
  startSec: number;
  endSec: number;
  frames: string[];
}

export interface EditorSessionState {
  clips: EditorClip[];
  selectedIndex: number;
  resolution: EditorResolutionOption;
  customWidth: string;
  customHeight: string;
  bitrateMode: EditorBitrateMode;
  customTargetMb: string;
  customBitrateKbps: string;
  videoCodec: CompressorCodecOption;
  speedMode: EditorSpeedOption;
  processing: boolean;
  progress: number;
  activeTaskId: string | null;
  outputUrl: string | null;
  outputFilename: string;
  outputSizeBytes: number | null;
  savedPublicPath: string | null;
  encoderInfo: string | null;
  errorMsg: string | null;
}

export interface BpjsEnvConfig {
  baseUrl: string;
  consId: string;
  secretKey: string;
  userKey: string;
  kodePpk: string;
  userWs: string;
}

export interface SatuSehatEnvConfig {
  baseUrl: string;
  authUrl: string;
  organizationId: string;
  clientId: string;
  clientSecret: string;
  accessToken: string;
  tokenExpiresAt?: number;
}

export interface WorkKitSettings {
  apiBaseUrl: string;
  videoOutputDir: string;
  audioOutputDir: string;
  autoRegisterGallery: boolean;
  bpjs: {
    dev: BpjsEnvConfig;
    production: BpjsEnvConfig;
  };
  satuSehat: {
    staging: SatuSehatEnvConfig;
    production: SatuSehatEnvConfig;
  };
}
