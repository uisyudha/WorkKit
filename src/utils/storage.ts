import { WorkKitSettings } from '../types';

const SETTINGS_KEY = 'workkit_settings_v1';

export const DEFAULT_SETTINGS: WorkKitSettings = {
  apiBaseUrl: '',
  videoOutputDir: '/Movies/WorkKit',
  audioOutputDir: '/Music/WorkKit',
  autoRegisterGallery: true,
  bpjs: {
    dev: {
      baseUrl: 'https://apijkn-dev.bpjs-kesehatan.go.id/vclaim-rest-dev',
      consId: '',
      secretKey: '',
      userKey: '',
      kodePpk: '0301R001',
      userWs: 'Coba Ws',
    },
    production: {
      baseUrl: 'https://apijkn.bpjs-kesehatan.go.id/vclaim-rest',
      consId: '',
      secretKey: '',
      userKey: '',
      kodePpk: '0301R001',
      userWs: 'Coba Ws',
    },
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
    const parsed = JSON.parse(raw) as Omit<Partial<WorkKitSettings>, 'satuSehat' | 'bpjs'> & {
      bpjs?: unknown;
      satuSehat?: unknown;
    };

    const rawBpjs =
      parsed.bpjs && typeof parsed.bpjs === 'object'
        ? (parsed.bpjs as Record<string, unknown>)
        : undefined;
    const isNestedBpjs = Boolean(rawBpjs && ('dev' in rawBpjs || 'production' in rawBpjs));

    const legacyBpjsShared =
      !isNestedBpjs && rawBpjs
        ? {
            consId: typeof rawBpjs.consId === 'string' ? rawBpjs.consId : '',
            secretKey: typeof rawBpjs.secretKey === 'string' ? rawBpjs.secretKey : '',
            userKey: typeof rawBpjs.userKey === 'string' ? rawBpjs.userKey : '',
            kodePpk:
              typeof rawBpjs.kodePpk === 'string' && rawBpjs.kodePpk
                ? rawBpjs.kodePpk
                : DEFAULT_SETTINGS.bpjs.dev.kodePpk,
            userWs:
              typeof rawBpjs.userWs === 'string' && rawBpjs.userWs
                ? rawBpjs.userWs
                : DEFAULT_SETTINGS.bpjs.dev.userWs,
          }
        : {};

    const legacyBpjsDev =
      !isNestedBpjs && rawBpjs
        ? {
            ...legacyBpjsShared,
            baseUrl:
              typeof rawBpjs.baseUrl === 'string' && rawBpjs.baseUrl
                ? rawBpjs.baseUrl
                : DEFAULT_SETTINGS.bpjs.dev.baseUrl,
          }
        : {};

    const legacyBpjsProd =
      !isNestedBpjs && rawBpjs
        ? {
            ...legacyBpjsShared,
            baseUrl:
              typeof rawBpjs.prodBaseUrl === 'string' && rawBpjs.prodBaseUrl
                ? rawBpjs.prodBaseUrl
                : DEFAULT_SETTINGS.bpjs.production.baseUrl,
          }
        : {};

    const nestedBpjs = isNestedBpjs
      ? (rawBpjs as Partial<WorkKitSettings['bpjs']>)
      : {};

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
      bpjs: {
        dev: {
          ...DEFAULT_SETTINGS.bpjs.dev,
          ...legacyBpjsDev,
          ...(nestedBpjs.dev || {}),
        },
        production: {
          ...DEFAULT_SETTINGS.bpjs.production,
          ...legacyBpjsProd,
          ...(nestedBpjs.production || {}),
        },
      },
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

import type { DownloadManagerItem, DownloadManagerSettings } from '../types';

const DOWNLOAD_SETTINGS_KEY = 'workkit_dl_settings_v1';
const DOWNLOAD_QUEUE_KEY = 'workkit_dl_queue_v1';

export const DEFAULT_DOWNLOAD_SETTINGS: DownloadManagerSettings = {
  maxConcurrent: 3,
  wifiOnly: false,
  targetDir: '/Download/WorkKit',
};

export function loadDownloadSettings(): DownloadManagerSettings {
  try {
    const raw = localStorage.getItem(DOWNLOAD_SETTINGS_KEY);
    if (!raw) return DEFAULT_DOWNLOAD_SETTINGS;
    const parsed = JSON.parse(raw) as Partial<DownloadManagerSettings>;
    const maxConcurrent = Number(parsed.maxConcurrent);
    return {
      maxConcurrent:
        Number.isFinite(maxConcurrent) && maxConcurrent >= 1 && maxConcurrent <= 6
          ? Math.round(maxConcurrent)
          : DEFAULT_DOWNLOAD_SETTINGS.maxConcurrent,
      wifiOnly: Boolean(parsed.wifiOnly),
      targetDir:
        typeof parsed.targetDir === 'string' && parsed.targetDir.trim()
          ? parsed.targetDir.trim()
          : DEFAULT_DOWNLOAD_SETTINGS.targetDir,
    };
  } catch {
    return DEFAULT_DOWNLOAD_SETTINGS;
  }
}

export function saveDownloadSettings(next: DownloadManagerSettings): void {
  try {
    localStorage.setItem(DOWNLOAD_SETTINGS_KEY, JSON.stringify(next));
  } catch {
    // Ignore storage quota errors
  }
}

export function loadDownloadQueue(): DownloadManagerItem[] {
  try {
    const raw = localStorage.getItem(DOWNLOAD_QUEUE_KEY);
    if (!raw) return [];
    const parsed = JSON.parse(raw) as DownloadManagerItem[];
    if (!Array.isArray(parsed)) return [];
    return parsed.map((item) => {
      // Running transfers from a previous page session resume in 'paused' state so user can Continue cleanly
      if (item.status === 'downloading' || item.status === 'connecting') {
        return {
          ...item,
          status: 'paused',
          speedBps: 0,
          etaSec: null,
          downloadUrl: item.downloadUrl?.startsWith('blob:') ? undefined : item.downloadUrl,
        };
      }
      return {
        ...item,
        speedBps: 0,
        downloadUrl: item.downloadUrl?.startsWith('blob:') ? undefined : item.downloadUrl,
      };
    });
  } catch {
    return [];
  }
}

export function saveDownloadQueue(items: DownloadManagerItem[]): void {
  try {
    const serializable = items.map((item) => ({
      ...item,
      speedBps: 0,
      downloadUrl: item.downloadUrl?.startsWith('blob:') ? undefined : item.downloadUrl,
    }));
    localStorage.setItem(DOWNLOAD_QUEUE_KEY, JSON.stringify(serializable.slice(0, 60)));
  } catch {
    // Ignore storage quota errors
  }
}
