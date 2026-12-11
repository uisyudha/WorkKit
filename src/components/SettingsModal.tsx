import React, { useState } from 'react';
import { WorkKitSettings } from '../types';

interface SettingsModalProps {
  settings: WorkKitSettings;
  onSave: (next: WorkKitSettings) => void;
  onClose: () => void;
}

export const SettingsModal: React.FC<SettingsModalProps> = ({
  settings,
  onSave,
  onClose,
}) => {
  const [draft, setDraft] = useState<WorkKitSettings>(settings);
  const [showSecrets, setShowSecrets] = useState(false);

  const handleSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    onSave(draft);
    onClose();
  };

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/60 p-4 backdrop-blur-xs">
      <div className="max-h-[90vh] w-full max-w-[400px] overflow-y-auto rounded-md border border-light-outline-variant dark:border-dark-outline-variant bg-light-surface-container-low dark:bg-dark-surface-container-low p-gutter-lg text-light-on-surface dark:text-dark-on-surface">
        <div className="mb-4 flex items-center justify-between border-b border-light-outline-variant dark:border-dark-outline-variant pb-3">
          <div>
            <h2 className="font-headline text-headline-md">Settings</h2>
            <p className="font-mono text-mono-sm text-light-on-surface-variant dark:text-dark-on-surface-variant">
              v{__APP_VERSION__} ({__APP_BUILD__}) · Output paths &amp; API keys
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
            <span className="block font-label text-label-sm uppercase text-light-on-surface-variant dark:text-dark-on-surface-variant">
              Output &amp; Proxy
            </span>
            <label className="block space-y-1">
              <span className="font-mono text-mono-sm text-light-on-surface-variant dark:text-dark-on-surface-variant">
                Backend Proxy URL (Optional for APK)
              </span>
              <input
                type="url"
                placeholder="https://your-workkit-server.example.com"
                value={draft.apiBaseUrl}
                onChange={(e) => setDraft({ ...draft, apiBaseUrl: e.target.value.trim() })}
                className="w-full min-h-[40px] px-gutter-sm rounded bg-light-surface-container dark:bg-dark-surface-container-lowest border border-light-outline-variant dark:border-dark-outline-variant font-mono text-mono-sm focus:border-light-primary dark:focus:border-dark-primary focus:outline-none"
              />
            </label>
            <label className="block space-y-1">
              <span className="font-mono text-mono-sm text-light-on-surface-variant dark:text-dark-on-surface-variant">
                Video Output
              </span>
              <input
                type="text"
                value={draft.videoOutputDir}
                onChange={(e) => setDraft({ ...draft, videoOutputDir: e.target.value })}
                className="w-full min-h-[40px] px-gutter-sm rounded bg-light-surface-container dark:bg-dark-surface-container-lowest border border-light-outline-variant dark:border-dark-outline-variant font-mono text-mono-sm focus:border-light-primary dark:focus:border-dark-primary focus:outline-none"
              />
            </label>
            <label className="block space-y-1">
              <span className="font-mono text-mono-sm text-light-on-surface-variant dark:text-dark-on-surface-variant">
                Audio Output
              </span>
              <input
                type="text"
                value={draft.audioOutputDir}
                onChange={(e) => setDraft({ ...draft, audioOutputDir: e.target.value })}
                className="w-full min-h-[40px] px-gutter-sm rounded bg-light-surface-container dark:bg-dark-surface-container-lowest border border-light-outline-variant dark:border-dark-outline-variant font-mono text-mono-sm focus:border-light-primary dark:focus:border-dark-primary focus:outline-none"
              />
            </label>
          </div>

          <div className="space-y-2.5 border-t border-light-outline-variant dark:border-dark-outline-variant pt-4">
            <div className="flex items-center justify-between">
              <span className="font-label text-label-sm uppercase text-light-on-surface-variant dark:text-dark-on-surface-variant">
                BPJS Kesehatan
              </span>
              <button
                type="button"
                onClick={() => setShowSecrets((s) => !s)}
                className="font-mono text-mono-sm text-light-primary dark:text-dark-primary"
              >
                {showSecrets ? 'Hide Keys' : 'Show Keys'}
              </button>
            </div>

            <input
              type="url"
              placeholder="Base URL"
              value={draft.bpjs.baseUrl}
              onChange={(e) =>
                setDraft({ ...draft, bpjs: { ...draft.bpjs, baseUrl: e.target.value } })
              }
              className="w-full min-h-[40px] px-gutter-sm rounded bg-light-surface-container dark:bg-dark-surface-container-lowest border border-light-outline-variant dark:border-dark-outline-variant font-mono text-mono-sm"
            />
            <div className="grid grid-cols-3 gap-gutter-sm">
              <input
                type="text"
                placeholder="ConsID"
                value={draft.bpjs.consId}
                onChange={(e) =>
                  setDraft({ ...draft, bpjs: { ...draft.bpjs, consId: e.target.value } })
                }
                className="w-full min-h-[40px] px-gutter-sm rounded bg-light-surface-container dark:bg-dark-surface-container-lowest border border-light-outline-variant dark:border-dark-outline-variant font-mono text-mono-sm"
              />
              <input
                type={showSecrets ? 'text' : 'password'}
                placeholder="SecretKey"
                value={draft.bpjs.secretKey}
                onChange={(e) =>
                  setDraft({ ...draft, bpjs: { ...draft.bpjs, secretKey: e.target.value } })
                }
                className="w-full min-h-[40px] px-gutter-sm rounded bg-light-surface-container dark:bg-dark-surface-container-lowest border border-light-outline-variant dark:border-dark-outline-variant font-mono text-mono-sm"
              />
              <input
                type={showSecrets ? 'text' : 'password'}
                placeholder="UserKey"
                value={draft.bpjs.userKey}
                onChange={(e) =>
                  setDraft({ ...draft, bpjs: { ...draft.bpjs, userKey: e.target.value } })
                }
                className="w-full min-h-[40px] px-gutter-sm rounded bg-light-surface-container dark:bg-dark-surface-container-lowest border border-light-outline-variant dark:border-dark-outline-variant font-mono text-mono-sm"
              />
            </div>
          </div>

          <div className="space-y-2.5 border-t border-light-outline-variant dark:border-dark-outline-variant pt-4">
            <span className="block font-label text-label-sm uppercase text-light-on-surface-variant dark:text-dark-on-surface-variant">
              SATUSEHAT FHIR
            </span>
            <input
              type="url"
              placeholder="FHIR Base URL"
              value={draft.satuSehat.baseUrl}
              onChange={(e) =>
                setDraft({ ...draft, satuSehat: { ...draft.satuSehat, baseUrl: e.target.value } })
              }
              className="w-full min-h-[40px] px-gutter-sm rounded bg-light-surface-container dark:bg-dark-surface-container-lowest border border-light-outline-variant dark:border-dark-outline-variant font-mono text-mono-sm"
            />
            <input
              type={showSecrets ? 'text' : 'password'}
              placeholder="Bearer Access Token"
              value={draft.satuSehat.accessToken}
              onChange={(e) =>
                setDraft({
                  ...draft,
                  satuSehat: { ...draft.satuSehat, accessToken: e.target.value },
                })
              }
              className="w-full min-h-[40px] px-gutter-sm rounded bg-light-surface-container dark:bg-dark-surface-container-lowest border border-light-outline-variant dark:border-dark-outline-variant font-mono text-mono-sm"
            />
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
