import React, { useState } from 'react';
import { X, Save, Eye, EyeOff } from 'lucide-react';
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
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/70 p-4 backdrop-blur-xs">
      <div className="max-h-[90vh] w-full max-w-xl overflow-y-auto rounded-[12px] border border-[#2D323B] bg-[#181B20] p-5">
        <div className="mb-4 flex items-center justify-between border-b border-[#2D323B] pb-3">
          <div>
            <h2 className="text-[18px] font-semibold text-[#F3F4F6]">WorkKit Settings</h2>
            <p className="font-mono text-[11px] text-[#9CA3AF]">
              OUTPUT PATHS & HEALTH API CREDENTIALS
            </p>
          </div>
          <button
            type="button"
            onClick={onClose}
            className="rounded-lg border border-[#2D323B] bg-[#0F1115] p-1.5 text-[#9CA3AF] hover:text-[#F3F4F6]"
          >
            <X className="h-4 w-4" />
          </button>
        </div>

        <form onSubmit={handleSubmit} className="space-y-5">
          {/* Output Folder Settings */}
          <div className="space-y-3">
            <span className="block text-[12px] font-bold uppercase tracking-[0.08em] text-[#9CA3AF]">
              Output Preferences
            </span>
            <div className="grid grid-cols-1 gap-3 sm:grid-cols-2">
              <div>
                <label className="mb-1 block font-mono text-[11px] text-[#9CA3AF]">
                  VIDEO OUTPUT FOLDER
                </label>
                <input
                  type="text"
                  value={draft.videoOutputDir}
                  onChange={(e) => setDraft({ ...draft, videoOutputDir: e.target.value })}
                  className="h-9 w-full rounded border border-[#2D323B] bg-[#0F1115] px-2.5 font-mono text-[12px] text-[#F3F4F6] focus:border-[#3B82F6] focus:outline-none"
                />
              </div>
              <div>
                <label className="mb-1 block font-mono text-[11px] text-[#9CA3AF]">
                  AUDIO OUTPUT FOLDER
                </label>
                <input
                  type="text"
                  value={draft.audioOutputDir}
                  onChange={(e) => setDraft({ ...draft, audioOutputDir: e.target.value })}
                  className="h-9 w-full rounded border border-[#2D323B] bg-[#0F1115] px-2.5 font-mono text-[12px] text-[#F3F4F6] focus:border-[#3B82F6] focus:outline-none"
                />
              </div>
            </div>
          </div>

          {/* BPJS Environment */}
          <div className="space-y-3 border-t border-[#2D323B] pt-4">
            <div className="flex items-center justify-between">
              <span className="text-[12px] font-bold uppercase tracking-[0.08em] text-[#9CA3AF]">
                BPJS Kesehatan Credentials
              </span>
              <button
                type="button"
                onClick={() => setShowSecrets((s) => !s)}
                className="flex items-center gap-1 font-mono text-[11px] text-[#3B82F6]"
              >
                {showSecrets ? <EyeOff className="h-3.5 w-3.5" /> : <Eye className="h-3.5 w-3.5" />}
                {showSecrets ? 'Hide Keys' : 'Show Keys'}
              </button>
            </div>

            <div>
              <label className="mb-1 block font-mono text-[11px] text-[#9CA3AF]">BASE URL</label>
              <input
                type="url"
                value={draft.bpjs.baseUrl}
                onChange={(e) =>
                  setDraft({ ...draft, bpjs: { ...draft.bpjs, baseUrl: e.target.value } })
                }
                className="h-9 w-full rounded border border-[#2D323B] bg-[#0F1115] px-2.5 font-mono text-[12px] text-[#F3F4F6]"
              />
            </div>

            <div className="grid grid-cols-1 gap-3 sm:grid-cols-3">
              <div>
                <label className="mb-1 block font-mono text-[11px] text-[#9CA3AF]">CONS ID</label>
                <input
                  type="text"
                  value={draft.bpjs.consId}
                  onChange={(e) =>
                    setDraft({ ...draft, bpjs: { ...draft.bpjs, consId: e.target.value } })
                  }
                  className="h-9 w-full rounded border border-[#2D323B] bg-[#0F1115] px-2.5 font-mono text-[12px] text-[#F3F4F6]"
                />
              </div>
              <div>
                <label className="mb-1 block font-mono text-[11px] text-[#9CA3AF]">SECRET KEY</label>
                <input
                  type={showSecrets ? 'text' : 'password'}
                  value={draft.bpjs.secretKey}
                  onChange={(e) =>
                    setDraft({ ...draft, bpjs: { ...draft.bpjs, secretKey: e.target.value } })
                  }
                  className="h-9 w-full rounded border border-[#2D323B] bg-[#0F1115] px-2.5 font-mono text-[12px] text-[#F3F4F6]"
                />
              </div>
              <div>
                <label className="mb-1 block font-mono text-[11px] text-[#9CA3AF]">USER KEY</label>
                <input
                  type={showSecrets ? 'text' : 'password'}
                  value={draft.bpjs.userKey}
                  onChange={(e) =>
                    setDraft({ ...draft, bpjs: { ...draft.bpjs, userKey: e.target.value } })
                  }
                  className="h-9 w-full rounded border border-[#2D323B] bg-[#0F1115] px-2.5 font-mono text-[12px] text-[#F3F4F6]"
                />
              </div>
            </div>
          </div>

          {/* SatuSehat Environment */}
          <div className="space-y-3 border-t border-[#2D323B] pt-4">
            <span className="block text-[12px] font-bold uppercase tracking-[0.08em] text-[#9CA3AF]">
              SatuSehat OAuth2 / FHIR
            </span>

            <div>
              <label className="mb-1 block font-mono text-[11px] text-[#9CA3AF]">FHIR BASE URL</label>
              <input
                type="url"
                value={draft.satuSehat.baseUrl}
                onChange={(e) =>
                  setDraft({ ...draft, satuSehat: { ...draft.satuSehat, baseUrl: e.target.value } })
                }
                className="h-9 w-full rounded border border-[#2D323B] bg-[#0F1115] px-2.5 font-mono text-[12px] text-[#F3F4F6]"
              />
            </div>

            <div className="grid grid-cols-1 gap-3 sm:grid-cols-2">
              <div>
                <label className="mb-1 block font-mono text-[11px] text-[#9CA3AF]">CLIENT ID</label>
                <input
                  type="text"
                  value={draft.satuSehat.clientId}
                  onChange={(e) =>
                    setDraft({
                      ...draft,
                      satuSehat: { ...draft.satuSehat, clientId: e.target.value },
                    })
                  }
                  className="h-9 w-full rounded border border-[#2D323B] bg-[#0F1115] px-2.5 font-mono text-[12px] text-[#F3F4F6]"
                />
              </div>
              <div>
                <label className="mb-1 block font-mono text-[11px] text-[#9CA3AF]">
                  CLIENT SECRET
                </label>
                <input
                  type={showSecrets ? 'text' : 'password'}
                  value={draft.satuSehat.clientSecret}
                  onChange={(e) =>
                    setDraft({
                      ...draft,
                      satuSehat: { ...draft.satuSehat, clientSecret: e.target.value },
                    })
                  }
                  className="h-9 w-full rounded border border-[#2D323B] bg-[#0F1115] px-2.5 font-mono text-[12px] text-[#F3F4F6]"
                />
              </div>
            </div>

            <div>
              <label className="mb-1 block font-mono text-[11px] text-[#9CA3AF]">
                BEARER ACCESS TOKEN
              </label>
              <input
                type={showSecrets ? 'text' : 'password'}
                value={draft.satuSehat.accessToken}
                onChange={(e) =>
                  setDraft({
                    ...draft,
                    satuSehat: { ...draft.satuSehat, accessToken: e.target.value },
                  })
                }
                placeholder="Paste OAuth2 Bearer token..."
                className="h-9 w-full rounded border border-[#2D323B] bg-[#0F1115] px-2.5 font-mono text-[12px] text-[#F3F4F6]"
              />
            </div>
          </div>

          <div className="flex justify-end gap-2 border-t border-[#2D323B] pt-4">
            <button
              type="button"
              onClick={onClose}
              className="h-10 rounded-lg border border-[#2D323B] bg-[#0F1115] px-4 text-[13px] font-medium text-[#9CA3AF] hover:text-[#F3F4F6]"
            >
              Cancel
            </button>
            <button
              type="submit"
              className="flex h-10 items-center gap-1.5 rounded-lg bg-[#3B82F6] px-4 text-[13px] font-medium text-white hover:bg-[#2563EB]"
            >
              <Save className="h-4 w-4" />
              Save Settings
            </button>
          </div>
        </form>
      </div>
    </div>
  );
};
