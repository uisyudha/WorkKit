export type ToolId = 'videograb' | 'compressor' | 'editor' | 'health-api';

export type HomeTab = 'tools' | 'queue' | 'logs';

export interface ActiveTaskMap {
  videograb: boolean;
  compressor: boolean;
  editor: boolean;
  'health-api': boolean;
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
  module: 'VideoGrab' | 'Compressor' | 'Editor' | 'API Explorer' | 'System';
  message: string;
  level: 'info' | 'success' | 'warning' | 'error';
  timestamp: string;
}

export interface RecentTaskSummary {
  label: string;
  sizeLabel?: string;
  status: 'success' | 'running' | 'error';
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
    baseUrl: string;
    prodBaseUrl?: string;
    consId: string;
    secretKey: string;
    userKey: string;
    kodePpk?: string;
    userWs?: string;
  };
  satuSehat: {
    staging: SatuSehatEnvConfig;
    production: SatuSehatEnvConfig;
  };
}
