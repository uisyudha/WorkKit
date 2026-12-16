import React, { useState } from 'react';
import { WorkKitSettings } from '../types';

interface SettingsModalProps {
  settings: WorkKitSettings;
  onSave: (next: WorkKitSettings) => void;
  onClose: () => void;
  initialSatuSehatEnv?: 'staging' | 'production';
}

export const SettingsModal: React.FC<SettingsModalProps> = ({
  settings,
  onSave,
  onClose,
  initialSatuSehatEnv = 'production',
}) => {
  const [draft, setDraft] = useState<WorkKitSettings>(settings);
  const [showSecrets, setShowSecrets] = useState(false);
  const [ssEnv, setSsEnv] = useState<'staging' | 'production'>(initialSatuSehatEnv);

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
        ...draft.bpjs,
        baseUrl: draft.bpjs.baseUrl.trim().replace(/\/+$/, ''),
        prodBaseUrl: (draft.bpjs.prodBaseUrl || 'https://apijkn.bpjs-kesehatan.go.id/vclaim-rest')
          .trim()
          .replace(/\/+$/, ''),
        consId: draft.bpjs.consId.trim(),
        secretKey: draft.bpjs.secretKey.trim(),
        userKey: draft.bpjs.userKey.trim(),
        kodePpk: (draft.bpjs.kodePpk || '').trim(),
        userWs: (draft.bpjs.userWs || '').trim(),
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

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/60 p-4 backdrop-blur-xs">
      <div className="max-h-[90vh] w-full max-w-[400px] overflow-y-auto rounded-md border border-light-outline-variant dark:border-dark-outline-variant bg-light-surface-container-low dark:bg-dark-surface-container-low p-gutter-lg text-light-on-surface dark:text-dark-on-surface">
        <div className="mb-4 flex items-center justify-between border-b border-light-outline-variant dark:border-dark-outline-variant pb-3">
          <div>
            <h2 className="font-headline text-headline-md">Settings</h2>
            <p className="font-mono text-mono-sm text-light-on-surface-variant dark:text-dark-on-surface-variant">
              v{appVersion} ({appBuild}) · Healthcare API keys
            </p>
          </div>
          <button
            type="button"
            onClick={onClose}
            aria-label="Close settings"
            className="inline-flex items-center justify-center w-9 h-9 rounded bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant text-light-on-surface-variant dark:text-dark-on-surface-variant hover:text-light-on-surface dark:hover:text-dark-on-surface"
          >
            <span className="material-symbols-outlined text-[18px]">close</span>
          </button>
        </div>

        <form onSubmit={handleSubmit} className="space-y-4">
          <div className="space-y-2.5">
            <div className="flex items-center justify-between">
              <span className="font-label text-label-sm uppercase text-light-on-surface-variant dark:text-dark-on-surface-variant">
                BPJS Kesehatan VClaim
              </span>
              <button
                type="button"
                onClick={() => setShowSecrets((s) => !s)}
                className="font-mono text-mono-sm text-light-primary dark:text-dark-primary"
              >
                {showSecrets ? 'Hide Keys' : 'Show Keys'}
              </button>
            </div>

            <label className="block space-y-1">
              <span className="block font-mono text-[11px] text-light-on-surface-variant dark:text-dark-on-surface-variant">
                Dev Base URL
              </span>
              <input
                type="url"
                placeholder="https://apijkn-dev.bpjs-kesehatan.go.id/vclaim-rest-dev"
                value={draft.bpjs.baseUrl}
                onChange={(e) =>
                  setDraft({ ...draft, bpjs: { ...draft.bpjs, baseUrl: e.target.value } })
                }
                className="w-full min-h-[40px] px-gutter-sm rounded bg-light-surface-container dark:bg-dark-surface-container-lowest border border-light-outline-variant dark:border-dark-outline-variant font-mono text-mono-sm"
              />
            </label>

            <label className="block space-y-1">
              <span className="block font-mono text-[11px] text-light-on-surface-variant dark:text-dark-on-surface-variant">
                Prod Base URL
              </span>
              <input
                type="url"
                placeholder="https://apijkn.bpjs-kesehatan.go.id/vclaim-rest"
                value={draft.bpjs.prodBaseUrl ?? 'https://apijkn.bpjs-kesehatan.go.id/vclaim-rest'}
                onChange={(e) =>
                  setDraft({ ...draft, bpjs: { ...draft.bpjs, prodBaseUrl: e.target.value } })
                }
                className="w-full min-h-[40px] px-gutter-sm rounded bg-light-surface-container dark:bg-dark-surface-container-lowest border border-light-outline-variant dark:border-dark-outline-variant font-mono text-mono-sm"
              />
            </label>

            <div className="grid grid-cols-3 gap-gutter-sm">
              <input
                type="text"
                placeholder="ConsID"
                aria-label="BPJS ConsID"
                value={draft.bpjs.consId}
                onChange={(e) =>
                  setDraft({ ...draft, bpjs: { ...draft.bpjs, consId: e.target.value } })
                }
                className="w-full min-h-[40px] px-gutter-sm rounded bg-light-surface-container dark:bg-dark-surface-container-lowest border border-light-outline-variant dark:border-dark-outline-variant font-mono text-mono-sm"
              />
              <input
                type={showSecrets ? 'text' : 'password'}
                placeholder="SecretKey"
                aria-label="BPJS SecretKey"
                value={draft.bpjs.secretKey}
                onChange={(e) =>
                  setDraft({ ...draft, bpjs: { ...draft.bpjs, secretKey: e.target.value } })
                }
                className="w-full min-h-[40px] px-gutter-sm rounded bg-light-surface-container dark:bg-dark-surface-container-lowest border border-light-outline-variant dark:border-dark-outline-variant font-mono text-mono-sm"
              />
              <input
                type={showSecrets ? 'text' : 'password'}
                placeholder="UserKey"
                aria-label="BPJS UserKey"
                value={draft.bpjs.userKey}
                onChange={(e) =>
                  setDraft({ ...draft, bpjs: { ...draft.bpjs, userKey: e.target.value } })
                }
                className="w-full min-h-[40px] px-gutter-sm rounded bg-light-surface-container dark:bg-dark-surface-container-lowest border border-light-outline-variant dark:border-dark-outline-variant font-mono text-mono-sm"
              />
            </div>

            <div className="grid grid-cols-2 gap-gutter-sm">
              <label className="block space-y-1">
                <span className="block font-mono text-[11px] text-light-on-surface-variant dark:text-dark-on-surface-variant">
                  Default kode_ppk
                </span>
                <input
                  type="text"
                  placeholder="0301R001"
                  value={draft.bpjs.kodePpk ?? ''}
                  onChange={(e) =>
                    setDraft({ ...draft, bpjs: { ...draft.bpjs, kodePpk: e.target.value } })
                  }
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
                  value={draft.bpjs.userWs ?? ''}
                  onChange={(e) =>
                    setDraft({ ...draft, bpjs: { ...draft.bpjs, userWs: e.target.value } })
                  }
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

          <div className="flex justify-end gap-gutter-sm pt-2">
            <button
              type="button"
              onClick={onClose}
              className="min-h-[40px] px-gutter-lg rounded bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant font-label text-label-lg"
            >
              Cancel
            </button>
            <button
              type="submit"
              className="min-h-[40px] px-gutter-lg rounded bg-light-primary dark:bg-dark-primary text-light-on-primary dark:text-dark-on-primary font-label text-label-lg"
            >
              Save
            </button>
          </div>
        </form>
      </div>
    </div>
  );
};
