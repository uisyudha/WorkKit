import React, { useState } from 'react';
import { WorkKitSettings } from '../types';

interface SettingsModalProps {
  settings: WorkKitSettings;
  onSave: (next: WorkKitSettings) => void;
  onClose: () => void;
  initialSatuSehatEnv?: 'staging' | 'production';
  initialBpjsEnv?: 'dev' | 'production';
}

export const SettingsModal: React.FC<SettingsModalProps> = ({
  settings,
  onSave,
  onClose,
  initialSatuSehatEnv = 'production',
  initialBpjsEnv = 'production',
}) => {
  const [draft, setDraft] = useState<WorkKitSettings>(settings);
  const [showSecrets, setShowSecrets] = useState(false);
  const [bpjsEnv, setBpjsEnv] = useState<'dev' | 'production'>(initialBpjsEnv);
  const [ssEnv, setSsEnv] = useState<'staging' | 'production'>(initialSatuSehatEnv);

  const updateBpjsField = (
    field: 'baseUrl' | 'consId' | 'secretKey' | 'userKey' | 'kodePpk' | 'userWs',
    value: string
  ) => {
    setDraft((prev) => ({
      ...prev,
      bpjs: {
        ...prev.bpjs,
        [bpjsEnv]: {
          ...prev.bpjs[bpjsEnv],
          [field]: value,
        },
      },
    }));
  };

  const activeBpjsDraft = draft.bpjs[bpjsEnv];

  const updateSatuSehatField = (
    field: 'baseUrl' | 'authUrl' | 'organizationId' | 'clientId' | 'clientSecret' | 'accessToken',
    value: string
  ) => {
    setDraft((prev) => ({
      ...prev,
      satuSehat: {
        ...prev.satuSehat,
        [ssEnv]: {
          ...prev.satuSehat[ssEnv],
          [field]: value,
        },
      },
    }));
  };

  const activeSsDraft = draft.satuSehat[ssEnv];

  const handleSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    const cleanBpjs = (cfg: WorkKitSettings['bpjs']['production'], fallbackUrl: string) => ({
      baseUrl: cfg.baseUrl.trim().replace(/\/+$/, '') || fallbackUrl,
      consId: cfg.consId.trim(),
      secretKey: cfg.secretKey.trim(),
      userKey: cfg.userKey.trim(),
      kodePpk: cfg.kodePpk.trim(),
      userWs: cfg.userWs.trim(),
    });
    const cleanSs = (cfg: WorkKitSettings['satuSehat']['production']) => ({
      ...cfg,
      baseUrl: cfg.baseUrl.trim().replace(/\/+$/, ''),
      authUrl: cfg.authUrl.trim().replace(/\/+$/, '').replace(/\/accesstoken$/i, ''),
      organizationId: cfg.organizationId.trim(),
      clientId: cfg.clientId.trim(),
      clientSecret: cfg.clientSecret.trim(),
      accessToken: cfg.accessToken.trim(),
    });
    onSave({
      ...draft,
      apiBaseUrl: draft.apiBaseUrl.trim().replace(/\/+$/, ''),
      bpjs: {
        dev: cleanBpjs(
          draft.bpjs.dev,
          'https://apijkn-dev.bpjs-kesehatan.go.id/vclaim-rest-dev'
        ),
        production: cleanBpjs(
          draft.bpjs.production,
          'https://apijkn.bpjs-kesehatan.go.id/vclaim-rest'
        ),
      },
      satuSehat: {
        staging: cleanSs(draft.satuSehat.staging),
        production: cleanSs(draft.satuSehat.production),
      },
    });
    onClose();
  };

  const appVersion =
    typeof __APP_VERSION__ !== 'undefined'
      ? __APP_VERSION__
      : import.meta.env.VITE_APP_VERSION || '1.0.1';
  const appBuild =
    typeof __APP_BUILD__ !== 'undefined'
      ? __APP_BUILD__
      : import.meta.env.VITE_APP_BUILD || 'local';

  const hasBpjsCreds = (cfg: WorkKitSettings['bpjs']['production']) =>
    Boolean(cfg.consId.trim() && cfg.secretKey.trim() && cfg.userKey.trim());

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/60 p-4 pt-safe pb-safe backdrop-blur-xs">
      <div className="max-h-[90vh] w-full max-w-[440px] overflow-y-auto rounded-[20px] border border-light-outline-variant dark:border-dark-outline-variant bg-light-surface-container-low dark:bg-dark-surface-container-low p-5 text-light-on-surface dark:text-dark-on-surface">
        <div className="mb-4 flex items-center justify-between gap-3 border-b border-light-outline-variant dark:border-dark-outline-variant pb-3.5">
          <div className="min-w-0">
            <h2 className="font-headline text-headline-md">Pengaturan</h2>
            <p className="font-mono text-mono-sm text-light-on-surface-variant dark:text-dark-on-surface-variant truncate">
              v{appVersion} ({appBuild}) · Kunci API Kesehatan
            </p>
          </div>
          <button
            type="button"
            onClick={onClose}
            aria-label="Tutup pengaturan"
            className="inline-flex items-center justify-center w-12 h-12 rounded-xl bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant text-light-on-surface-variant dark:text-dark-on-surface-variant hover:text-light-on-surface dark:hover:text-dark-on-surface shrink-0"
          >
            <span className="material-symbols-outlined text-[22px]">close</span>
          </button>
        </div>

        <form onSubmit={handleSubmit} className="space-y-4">
          <div className="space-y-2.5">
            <div className="flex items-center justify-between gap-2">
              <span className="font-label text-label-sm uppercase text-light-on-surface-variant dark:text-dark-on-surface-variant">
                BPJS VClaim
              </span>
              <div className="flex items-center gap-2">
                <div
                  role="group"
                  aria-label="Environment BPJS"
                  className="inline-flex items-center p-0.5 rounded-lg bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant"
                >
                  <button
                    type="button"
                    onClick={() => setBpjsEnv('production')}
                    className={`min-h-[34px] px-2.5 py-1 rounded-md font-label text-label-sm transition-colors ${
                      bpjsEnv === 'production'
                        ? 'bg-light-primary-container dark:bg-dark-primary-container text-light-on-primary-container dark:text-dark-on-primary-container'
                        : 'text-light-on-surface-variant dark:text-dark-on-surface-variant'
                    }`}
                  >
                    Production{hasBpjsCreds(draft.bpjs.production) ? ' ✓' : ''}
                  </button>
                  <button
                    type="button"
                    onClick={() => setBpjsEnv('dev')}
                    className={`min-h-[34px] px-2.5 py-1 rounded-md font-label text-label-sm transition-colors ${
                      bpjsEnv === 'dev'
                        ? 'bg-light-warning-container dark:bg-dark-warning-container text-light-on-warning-container dark:text-dark-on-warning-container'
                        : 'text-light-on-surface-variant dark:text-dark-on-surface-variant'
                    }`}
                  >
                    Dev{hasBpjsCreds(draft.bpjs.dev) ? ' ✓' : ''}
                  </button>
                </div>
                <button
                  type="button"
                  onClick={() => setShowSecrets((s) => !s)}
                  className="min-h-[36px] px-2 rounded-lg font-mono text-[11px] text-light-primary dark:text-dark-primary whitespace-nowrap"
                >
                  {showSecrets ? 'Sembunyikan' : 'Tampilkan'}
                </button>
              </div>
            </div>

            <label className="block space-y-1">
              <span className="block font-mono text-[11px] text-light-on-surface-variant dark:text-dark-on-surface-variant">
                Base URL Endpoint ({bpjsEnv === 'dev' ? 'Dev' : 'Production'})
              </span>
              <input
                type="url"
                placeholder={
                  bpjsEnv === 'dev'
                    ? 'https://apijkn-dev.bpjs-kesehatan.go.id/vclaim-rest-dev'
                    : 'https://apijkn.bpjs-kesehatan.go.id/vclaim-rest'
                }
                value={activeBpjsDraft.baseUrl}
                onChange={(e) => updateBpjsField('baseUrl', e.target.value)}
                className="w-full min-h-[40px] px-gutter-sm rounded bg-light-surface-container dark:bg-dark-surface-container-lowest border border-light-outline-variant dark:border-dark-outline-variant font-mono text-mono-sm"
              />
            </label>

            <div className="grid grid-cols-3 gap-gutter-sm">
              <label className="block space-y-1">
                <span className="block font-mono text-[11px] text-light-on-surface-variant dark:text-dark-on-surface-variant">
                  ConsID
                </span>
                <input
                  type="text"
                  placeholder="ConsID"
                  aria-label="BPJS ConsID"
                  value={activeBpjsDraft.consId}
                  onChange={(e) => updateBpjsField('consId', e.target.value)}
                  className="w-full min-h-[40px] px-gutter-sm rounded bg-light-surface-container dark:bg-dark-surface-container-lowest border border-light-outline-variant dark:border-dark-outline-variant font-mono text-mono-sm"
                />
              </label>
              <label className="block space-y-1">
                <span className="block font-mono text-[11px] text-light-on-surface-variant dark:text-dark-on-surface-variant">
                  SecretKey
                </span>
                <input
                  type={showSecrets ? 'text' : 'password'}
                  placeholder="SecretKey"
                  aria-label="BPJS SecretKey"
                  value={activeBpjsDraft.secretKey}
                  onChange={(e) => updateBpjsField('secretKey', e.target.value)}
                  className="w-full min-h-[40px] px-gutter-sm rounded bg-light-surface-container dark:bg-dark-surface-container-lowest border border-light-outline-variant dark:border-dark-outline-variant font-mono text-mono-sm"
                />
              </label>
              <label className="block space-y-1">
                <span className="block font-mono text-[11px] text-light-on-surface-variant dark:text-dark-on-surface-variant">
                  UserKey
                </span>
                <input
                  type={showSecrets ? 'text' : 'password'}
                  placeholder="UserKey"
                  aria-label="BPJS UserKey"
                  value={activeBpjsDraft.userKey}
                  onChange={(e) => updateBpjsField('userKey', e.target.value)}
                  className="w-full min-h-[40px] px-gutter-sm rounded bg-light-surface-container dark:bg-dark-surface-container-lowest border border-light-outline-variant dark:border-dark-outline-variant font-mono text-mono-sm"
                />
              </label>
            </div>

            <div className="grid grid-cols-2 gap-gutter-sm">
              <label className="block space-y-1">
                <span className="block font-mono text-[11px] text-light-on-surface-variant dark:text-dark-on-surface-variant">
                  Default kode_ppk
                </span>
                <input
                  type="text"
                  placeholder="0301R001"
                  value={activeBpjsDraft.kodePpk}
                  onChange={(e) => updateBpjsField('kodePpk', e.target.value)}
                  className="w-full min-h-[40px] px-gutter-sm rounded bg-light-surface-container dark:bg-dark-surface-container-lowest border border-light-outline-variant dark:border-dark-outline-variant font-mono text-mono-sm"
                />
              </label>
              <label className="block space-y-1">
                <span className="block font-mono text-[11px] text-light-on-surface-variant dark:text-dark-on-surface-variant">
                  Default user_ws
                </span>
                <input
                  type="text"
                  placeholder="Coba Ws"
                  value={activeBpjsDraft.userWs}
                  onChange={(e) => updateBpjsField('userWs', e.target.value)}
                  className="w-full min-h-[40px] px-gutter-sm rounded bg-light-surface-container dark:bg-dark-surface-container-lowest border border-light-outline-variant dark:border-dark-outline-variant font-mono text-mono-sm"
                />
              </label>
            </div>
          </div>

          <div className="space-y-2.5 border-t border-light-outline-variant dark:border-dark-outline-variant pt-4">
            <div className="flex items-center justify-between gap-2">
              <span className="font-label text-label-sm uppercase text-light-on-surface-variant dark:text-dark-on-surface-variant">
                SATUSEHAT FHIR
              </span>
              <div
                role="group"
                aria-label="SATUSEHAT environment"
                className="inline-flex items-center p-0.5 rounded bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant"
              >
                <button
                  type="button"
                  onClick={() => setSsEnv('production')}
                  className={`px-2 py-0.5 rounded-sm font-label text-label-sm transition-colors ${
                    ssEnv === 'production'
                      ? 'bg-light-primary-container dark:bg-dark-primary-container text-light-on-primary-container dark:text-dark-on-primary-container'
                      : 'text-light-on-surface-variant dark:text-dark-on-surface-variant'
                  }`}
                >
                  Production{draft.satuSehat.production.clientId.trim() ? ' ✓' : ''}
                </button>
                <button
                  type="button"
                  onClick={() => setSsEnv('staging')}
                  className={`px-2 py-0.5 rounded-sm font-label text-label-sm transition-colors ${
                    ssEnv === 'staging'
                      ? 'bg-light-warning-container dark:bg-dark-warning-container text-light-on-warning-container dark:text-dark-on-warning-container'
                      : 'text-light-on-surface-variant dark:text-dark-on-surface-variant'
                  }`}
                >
                  Staging{draft.satuSehat.staging.clientId.trim() ? ' ✓' : ''}
                </button>
              </div>
            </div>

            <label className="block space-y-1">
              <span className="block font-mono text-[11px] text-light-on-surface-variant dark:text-dark-on-surface-variant">
                Base URL Endpoint ({ssEnv === 'staging' ? 'Staging' : 'Production'})
              </span>
              <input
                type="url"
                placeholder="https://api-satusehat-stg.dto.kemkes.go.id/fhir-r4/v1"
                value={activeSsDraft.baseUrl}
                onChange={(e) => updateSatuSehatField('baseUrl', e.target.value)}
                className="w-full min-h-[40px] px-gutter-sm rounded bg-light-surface-container dark:bg-dark-surface-container-lowest border border-light-outline-variant dark:border-dark-outline-variant font-mono text-mono-sm"
              />
            </label>

            <label className="block space-y-1">
              <span className="block font-mono text-[11px] text-light-on-surface-variant dark:text-dark-on-surface-variant">
                OAuth2 Auth URL
              </span>
              <input
                type="url"
                placeholder="https://api-satusehat-stg.dto.kemkes.go.id/oauth2/v1"
                value={activeSsDraft.authUrl}
                onChange={(e) => updateSatuSehatField('authUrl', e.target.value)}
                className="w-full min-h-[40px] px-gutter-sm rounded bg-light-surface-container dark:bg-dark-surface-container-lowest border border-light-outline-variant dark:border-dark-outline-variant font-mono text-mono-sm"
              />
            </label>

            <label className="block space-y-1">
              <span className="block font-mono text-[11px] text-light-on-surface-variant dark:text-dark-on-surface-variant">
                Organization ID
              </span>
              <input
                type="text"
                placeholder="Organization ID"
                value={activeSsDraft.organizationId}
                onChange={(e) => updateSatuSehatField('organizationId', e.target.value)}
                className="w-full min-h-[40px] px-gutter-sm rounded bg-light-surface-container dark:bg-dark-surface-container-lowest border border-light-outline-variant dark:border-dark-outline-variant font-mono text-mono-sm"
              />
            </label>

            <div className="grid grid-cols-2 gap-gutter-sm">
              <label className="block space-y-1">
                <span className="block font-mono text-[11px] text-light-on-surface-variant dark:text-dark-on-surface-variant">
                  Client ID
                </span>
                <input
                  type="text"
                  placeholder="Client ID"
                  value={activeSsDraft.clientId}
                  onChange={(e) => updateSatuSehatField('clientId', e.target.value)}
                  className="w-full min-h-[40px] px-gutter-sm rounded bg-light-surface-container dark:bg-dark-surface-container-lowest border border-light-outline-variant dark:border-dark-outline-variant font-mono text-mono-sm"
                />
              </label>
              <label className="block space-y-1">
                <span className="block font-mono text-[11px] text-light-on-surface-variant dark:text-dark-on-surface-variant">
                  Client Secret
                </span>
                <input
                  type={showSecrets ? 'text' : 'password'}
                  placeholder="Client Secret"
                  value={activeSsDraft.clientSecret}
                  onChange={(e) => updateSatuSehatField('clientSecret', e.target.value)}
                  className="w-full min-h-[40px] px-gutter-sm rounded bg-light-surface-container dark:bg-dark-surface-container-lowest border border-light-outline-variant dark:border-dark-outline-variant font-mono text-mono-sm"
                />
              </label>
            </div>

            <label className="block space-y-1">
              <span className="block font-mono text-[11px] text-light-on-surface-variant dark:text-dark-on-surface-variant">
                Bearer Access Token (Opsional / Auto-fetch)
              </span>
              <input
                type={showSecrets ? 'text' : 'password'}
                placeholder="Bearer Access Token"
                value={activeSsDraft.accessToken}
                onChange={(e) => updateSatuSehatField('accessToken', e.target.value)}
                className="w-full min-h-[40px] px-gutter-sm rounded bg-light-surface-container dark:bg-dark-surface-container-lowest border border-light-outline-variant dark:border-dark-outline-variant font-mono text-mono-sm"
              />
            </label>
          </div>

          <div className="flex justify-end gap-2.5 pt-2">
            <button
              type="button"
              onClick={onClose}
              className="min-h-[48px] px-4 rounded-xl bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant font-label text-label-lg"
            >
              Batal
            </button>
            <button
              type="submit"
              className="min-h-[48px] px-5 rounded-xl bg-light-primary dark:bg-dark-primary text-light-on-primary dark:text-dark-on-primary font-label text-label-lg"
            >
              Simpan
            </button>
          </div>
        </form>
      </div>
    </div>
  );
};
