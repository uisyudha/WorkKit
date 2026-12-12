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
    consId: string;
    secretKey: string;
    userKey: string;
  };
  satuSehat: {
    staging: SatuSehatEnvConfig;
    production: SatuSehatEnvConfig;
  };
}
