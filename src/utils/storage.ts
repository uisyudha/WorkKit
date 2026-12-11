import { WorkKitSettings } from '../types';

const SETTINGS_KEY = 'workkit_settings_v1';

export const DEFAULT_SETTINGS: WorkKitSettings = {
  apiBaseUrl: '',
  videoOutputDir: '/Movies/WorkKit',
  audioOutputDir: '/Music/WorkKit',
  autoRegisterGallery: true,
  bpjs: {
    baseUrl: 'https://apijkn-dev.bpjs-kesehatan.go.id/vclaim-rest-dev',
    consId: '',
    secretKey: '',
    userKey: '',
  },
  satuSehat: {
    baseUrl: 'https://api-satusehat-stg.dto.kemkes.go.id/fhir-r4/v1',
    clientId: '',
    clientSecret: '',
    accessToken: '',
  },
};

export function loadSettings(): WorkKitSettings {
  try {
    const raw = localStorage.getItem(SETTINGS_KEY);
    if (!raw) return DEFAULT_SETTINGS;
    const parsed = JSON.parse(raw) as Partial<WorkKitSettings>;
    return {
      ...DEFAULT_SETTINGS,
      ...parsed,
      bpjs: { ...DEFAULT_SETTINGS.bpjs, ...(parsed.bpjs || {}) },
      satuSehat: { ...DEFAULT_SETTINGS.satuSehat, ...(parsed.satuSehat || {}) },
    };
  } catch {
    return DEFAULT_SETTINGS;
  }
}

export function saveSettings(settings: WorkKitSettings): void {
  try {
    localStorage.setItem(SETTINGS_KEY, JSON.stringify(settings));
  } catch {
    // Ignore storage quota errors
  }
}
