export type ToolId = 'videograb' | 'compressor' | 'editor' | 'health-api';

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
  progress: number;
  sizeLabel: string;
  status: 'queued' | 'downloading' | 'success' | 'failed';
  errorMessage?: string;
  downloadUrl?: string;
  filename: string;
  createdAt: string;
}

export interface VideoMetadata {
  file: File;
  objectUrl: string;
  name: string;
  sizeBytes: number;
  width: number;
  height: number;
  durationSec: number;
  codecLabel: string;
}

export type CompressionPreset = 'balanced' | 'high-fidelity' | 'custom';

export interface WorkKitSettings {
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
    baseUrl: string;
    clientId: string;
    clientSecret: string;
    accessToken: string;
  };
}
