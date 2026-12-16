import { WorkKitSettings } from '../types';

const SETTINGS_KEY = 'workkit_settings_v1';

export const DEFAULT_SETTINGS: WorkKitSettings = {
  apiBaseUrl: '',
  videoOutputDir: '/Movies/WorkKit',
  audioOutputDir: '/Music/WorkKit',
  autoRegisterGallery: true,
  bpjs: {
    baseUrl: 'https://apijkn-dev.bpjs-kesehatan.go.id/vclaim-rest-dev',
    prodBaseUrl: 'https://apijkn.bpjs-kesehatan.go.id/vclaim-rest',
    consId: '',
    secretKey: '',
    userKey: '',
    kodePpk: '0301R001',
    userWs: 'Coba Ws',
  },
  satuSehat: {
    staging: {
      baseUrl: 'https://api-satusehat-stg.dto.kemkes.go.id/fhir-r4/v1',
      authUrl: 'https://api-satusehat-stg.dto.kemkes.go.id/oauth2/v1',
      organizationId: '',
      clientId: '',
      clientSecret: '',
      accessToken: '',
    },
    production: {
      baseUrl: 'https://api-satusehat.kemkes.go.id/fhir-r4/v1',
      authUrl: 'https://api-satusehat.kemkes.go.id/oauth2/v1',
      organizationId: '',
      clientId: '',
      clientSecret: '',
      accessToken: '',
    },
  },
};

export function loadSettings(): WorkKitSettings {
  try {
    const raw = localStorage.getItem(SETTINGS_KEY);
    if (!raw) return DEFAULT_SETTINGS;
    const parsed = JSON.parse(raw) as Omit<Partial<WorkKitSettings>, 'satuSehat'> & {
      satuSehat?: unknown;
    };

    const rawSs =
      parsed.satuSehat && typeof parsed.satuSehat === 'object'
        ? (parsed.satuSehat as Record<string, unknown>)
        : undefined;
    const isNestedSs = Boolean(rawSs && ('staging' in rawSs || 'production' in rawSs));

    const legacyStaging =
      !isNestedSs && rawSs
        ? {
            baseUrl:
              typeof rawSs.baseUrl === 'string' && rawSs.baseUrl
                ? rawSs.baseUrl
                : DEFAULT_SETTINGS.satuSehat.staging.baseUrl,
            clientId: typeof rawSs.clientId === 'string' ? rawSs.clientId : '',
            clientSecret: typeof rawSs.clientSecret === 'string' ? rawSs.clientSecret : '',
            accessToken: typeof rawSs.accessToken === 'string' ? rawSs.accessToken : '',
            organizationId:
              typeof rawSs.organizationId === 'string' ? rawSs.organizationId : '',
          }
        : {};

    const nestedSs = isNestedSs
      ? (rawSs as Partial<WorkKitSettings['satuSehat']>)
      : {};

    return {
      ...DEFAULT_SETTINGS,
      ...parsed,
      bpjs: { ...DEFAULT_SETTINGS.bpjs, ...(parsed.bpjs || {}) },
      satuSehat: {
        staging: {
          ...DEFAULT_SETTINGS.satuSehat.staging,
          ...legacyStaging,
          ...(nestedSs.staging || {}),
        },
        production: {
          ...DEFAULT_SETTINGS.satuSehat.production,
          ...(nestedSs.production || {}),
        },
      },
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
