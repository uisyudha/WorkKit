import React, { useEffect, useMemo, useState } from 'react';
import LZString from 'lz-string';
import {
  Send,
  Copy,
  Check,
  Download,
  Search,
  KeyRound,
  Loader2,
  ShieldCheck,
  AlertTriangle,
} from 'lucide-react';
import { TopBar } from './TopBar';
import { WorkKitSettings } from '../types';

interface HealthApiViewProps {
  onBack: () => void;
  settings: WorkKitSettings;
  onOpenSettings: () => void;
  onTaskStateChange: (running: boolean) => void;
}

interface EndpointDef {
  id: string;
  provider: 'bpjs' | 'satusehat';
  group: 'VClaim' | 'Antrean' | 'Patient' | 'Encounter';
  label: string;
  method: 'GET' | 'POST';
  pathTemplate: string;
  defaultParams: Record<string, string>;
  sampleBody?: Record<string, unknown>;
}

const ENDPOINT_CATALOG: EndpointDef[] = [
  {
    id: 'vclaim-peserta-nik',
    provider: 'bpjs',
    group: 'VClaim',
    label: 'Cari Peserta by NIK',
    method: 'GET',
    pathTemplate: '/Peserta/nik/{nik}/tglSEP/{tglSEP}',
    defaultParams: {
      nik: '3201012301900001',
      tglSEP: new Date().toISOString().slice(0, 10),
    },
  },
  {
    id: 'vclaim-rujukan',
    provider: 'bpjs',
    group: 'VClaim',
    label: 'Cek Rujukan FKTP',
    method: 'GET',
    pathTemplate: '/Rujukan/{noRujukan}',
    defaultParams: {
      noRujukan: '030107010217Y000123',
    },
  },
  {
    id: 'antrean-poli',
    provider: 'bpjs',
    group: 'Antrean',
    label: 'Referensi Poli',
    method: 'GET',
    pathTemplate: '/ref/poli',
    defaultParams: {},
  },
  {
    id: 'antrean-jadwal',
    provider: 'bpjs',
    group: 'Antrean',
    label: 'Jadwal Dokter HFIS',
    method: 'GET',
    pathTemplate: '/jadwaldokter/kodepoli/{kodePoli}/tanggal/{tanggal}',
    defaultParams: {
      kodePoli: 'INT',
      tanggal: new Date().toISOString().slice(0, 10),
    },
  },
  {
    id: 'satusehat-patient',
    provider: 'satusehat',
    group: 'Patient',
    label: 'Search Patient by NIK',
    method: 'GET',
    pathTemplate: '/Patient?identifier=https://fhir.kemkes.go.id/id/nik|{nik}',
    defaultParams: {
      nik: '3201012301900001',
    },
  },
  {
    id: 'satusehat-encounter',
    provider: 'satusehat',
    group: 'Encounter',
    label: 'Get Encounter by ID',
    method: 'GET',
    pathTemplate: '/Encounter/{encounterId}',
    defaultParams: {
      encounterId: 'enc-9a81-4b11-9023',
    },
  },
];

async function computeBpjsSignature(consId: string, secretKey: string, timestamp: string): Promise<string> {
  if (!consId || !secretKey) return '<set ConsID & SecretKey in Settings>';
  const encoder = new TextEncoder();
  const keyData = encoder.encode(secretKey);
  const cryptoKey = await crypto.subtle.importKey(
    'raw',
    keyData,
    { name: 'HMAC', hash: 'SHA-256' },
    false,
    ['sign']
  );
  const payload = encoder.encode(`${consId}&${timestamp}`);
  const sigBuffer = await crypto.subtle.sign('HMAC', cryptoKey, payload);
  const bytes = new Uint8Array(sigBuffer);
  let binary = '';
  for (let i = 0; i < bytes.byteLength; i++) {
    binary += String.fromCharCode(bytes[i]);
  }
  return btoa(binary);
}

export const HealthApiView: React.FC<HealthApiViewProps> = ({
  onBack,
  settings,
  onOpenSettings,
  onTaskStateChange,
}) => {
  const [selectedId, setSelectedId] = useState<string>(ENDPOINT_CATALOG[0].id);
  const selectedEndpoint = useMemo(
    () => ENDPOINT_CATALOG.find((e) => e.id === selectedId) || ENDPOINT_CATALOG[0],
    [selectedId]
  );

  const [params, setParams] = useState<Record<string, string>>(ENDPOINT_CATALOG[0].defaultParams);
  const [activeTab, setActiveTab] = useState<'params' | 'headers' | 'response'>('params');
  const [timestamp, setTimestamp] = useState<string>(() => String(Math.floor(Date.now() / 1000)));
  const [signature, setSignature] = useState<string>('');
  const [sending, setSending] = useState(false);
  const [responseStatus, setResponseStatus] = useState<number | null>(null);
  const [elapsedMs, setElapsedMs] = useState<number | null>(null);
  const [responseData, setResponseData] = useState<unknown>(null);
  const [responseError, setResponseError] = useState<string | null>(null);
  const [searchQuery, setSearchQuery] = useState('');
  const [copied, setCopied] = useState(false);

  // Sync params when endpoint changes
  useEffect(() => {
    setParams({ ...selectedEndpoint.defaultParams });
    setResponseError(null);
  }, [selectedEndpoint]);

  // Recompute BPJS HMAC-SHA256 signature automatically
  useEffect(() => {
    let active = true;
    computeBpjsSignature(settings.bpjs.consId, settings.bpjs.secretKey, timestamp)
      .then((sig) => {
        if (active) setSignature(sig);
      })
      .catch(() => {
        if (active) setSignature('ERROR_SIGNING');
      });
    return () => {
      active = false;
    };
  }, [settings.bpjs.consId, settings.bpjs.secretKey, timestamp]);

  const resolvedUrl = useMemo(() => {
    const base =
      selectedEndpoint.provider === 'bpjs'
        ? settings.bpjs.baseUrl.replace(/\/$/, '')
        : settings.satuSehat.baseUrl.replace(/\/$/, '');

    let path = selectedEndpoint.pathTemplate;
    for (const [k, v] of Object.entries(params)) {
      path = path.replace(`{${k}}`, encodeURIComponent(v || ''));
    }
    return `${base}${path}`;
  }, [selectedEndpoint, params, settings.bpjs.baseUrl, settings.satuSehat.baseUrl]);

  const autoHeaders = useMemo<Record<string, string>>(() => {
    if (selectedEndpoint.provider === 'bpjs') {
      const bpjsHeaders: Record<string, string> = {
        'X-cons-id': settings.bpjs.consId || '<ConsID>',
        'X-timestamp': timestamp,
        'X-signature': signature || '<HMAC-SHA256>',
        user_key: settings.bpjs.userKey || '<UserKey>',
        Accept: 'application/json',
      };
      return bpjsHeaders;
    }
    const ssHeaders: Record<string, string> = {
      Authorization: settings.satuSehat.accessToken
        ? `Bearer ${settings.satuSehat.accessToken}`
        : 'Bearer <OAuth2_Access_Token>',
      Accept: 'application/fhir+json',
    };
    return ssHeaders;
  }, [selectedEndpoint.provider, settings.bpjs, settings.satuSehat, timestamp, signature]);

  const handleSendRequest = async () => {
    setSending(true);
    setResponseError(null);
    onTaskStateChange(true);

    const freshTs = String(Math.floor(Date.now() / 1000));
    setTimestamp(freshTs);

    try {
      const freshSig = await computeBpjsSignature(
        settings.bpjs.consId,
        settings.bpjs.secretKey,
        freshTs
      );
      setSignature(freshSig);

      const headersToSend: Record<string, string> =
        selectedEndpoint.provider === 'bpjs'
          ? {
              'X-cons-id': settings.bpjs.consId,
              'X-timestamp': freshTs,
              'X-signature': freshSig,
              user_key: settings.bpjs.userKey,
              Accept: 'application/json',
            }
          : {
              Authorization: `Bearer ${settings.satuSehat.accessToken}`,
              Accept: 'application/fhir+json',
            };

      const resp = await fetch('/api/health/proxy', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({
          url: resolvedUrl,
          method: selectedEndpoint.method,
          headers: headersToSend,
        }),
      });

      const payload = await resp.json();
      setResponseStatus(payload.status || resp.status);
      setElapsedMs(payload.elapsedMs ?? null);

      if (payload.error) {
        setResponseError(payload.error);
        setResponseData(payload);
      } else {
        let finalData = payload.data;
        // Auto-decrypt BPJS encrypted string response if ConsID & SecretKey are present
        if (
          selectedEndpoint.provider === 'bpjs' &&
          finalData &&
          typeof finalData === 'object' &&
          typeof (finalData as { response?: unknown }).response === 'string' &&
          settings.bpjs.consId &&
          settings.bpjs.secretKey
        ) {
          const decResp = await fetch('/api/health/decrypt-bpjs', {
            method: 'POST',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({
              consId: settings.bpjs.consId,
              secretKey: settings.bpjs.secretKey,
              timestamp: freshTs,
              encryptedPayload: (finalData as { response: string }).response,
            }),
          });
          if (decResp.ok) {
            const { decrypted } = (await decResp.json()) as { decrypted: string };
            const decompressed = LZString.decompressFromEncodedURIComponent(decrypted);
            try {
              finalData = {
                ...finalData,
                decryptedResponse: decompressed ? JSON.parse(decompressed) : decrypted,
              };
            } catch {
              finalData = { ...finalData, decryptedResponse: decompressed || decrypted };
            }
          }
        }
        setResponseData(finalData);
      }

      setActiveTab('response');
    } catch (err) {
      setResponseError(err instanceof Error ? err.message : 'Request failed');
      setActiveTab('response');
    } finally {
      setSending(false);
      onTaskStateChange(false);
    }
  };

  const formattedJson = useMemo(() => {
    if (responseData === null || responseData === undefined) return '';
    const str =
      typeof responseData === 'string' ? responseData : JSON.stringify(responseData, null, 2);
    if (!searchQuery.trim()) return str;
    const q = searchQuery.toLowerCase();
    return str
      .split('\n')
      .filter((line) => line.toLowerCase().includes(q))
      .join('\n');
  }, [responseData, searchQuery]);

  const handleCopyJson = async () => {
    if (!formattedJson) return;
    await navigator.clipboard.writeText(formattedJson);
    setCopied(true);
    setTimeout(() => setCopied(false), 1800);
  };

  const handleSaveJson = () => {
    if (!formattedJson) return;
    const blob = new Blob([formattedJson], { type: 'application/json' });
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    a.download = `${selectedEndpoint.id}_${Date.now()}.json`;
    a.click();
    URL.revokeObjectURL(url);
  };

  const groups: Array<EndpointDef['group']> = ['VClaim', 'Antrean', 'Patient', 'Encounter'];

  return (
    <div className="mx-auto flex min-h-screen w-full max-w-4xl flex-col bg-[#0F1115]">
      <TopBar
        title="Health API Client"
        subtitle="BPJS & SATUSEHAT EXPLORER"
        onBack={onBack}
        onReset={() => {
          setResponseData(null);
          setResponseStatus(null);
          setResponseError(null);
          setSearchQuery('');
        }}
        rightSlot={
          <button
            type="button"
            onClick={onOpenSettings}
            className="flex h-9 items-center gap-1.5 rounded-lg border border-[#2D323B] bg-[#181B20] px-3 text-[12px] font-medium text-[#F3F4F6] hover:border-[#3B82F6]"
          >
            <KeyRound className="h-3.5 w-3.5 text-[#3B82F6]" />
            Env Keys
          </button>
        }
      />

      <div className="flex flex-1 flex-col gap-4 p-4 sm:p-6">
        {/* ZONE 1: Endpoint Catalog & URL Bar */}
        <section className="rounded-[12px] border border-[#2D323B] bg-[#181B20] p-4">
          <div className="mb-3 flex flex-wrap items-center justify-between gap-2">
            <span className="text-[12px] font-bold uppercase tracking-[0.08em] text-[#9CA3AF]">
              1. Endpoint Catalog
            </span>
            <span className="flex items-center gap-1.5 font-mono text-[11px] text-[#10B981]">
              <ShieldCheck className="h-3.5 w-3.5" />
              {selectedEndpoint.provider === 'bpjs'
                ? settings.bpjs.consId
                  ? `BPJS ConsID: ${settings.bpjs.consId}`
                  : 'BPJS Keys Unconfigured'
                : settings.satuSehat.clientId
                  ? `SatuSehat Client Configured`
                  : 'SatuSehat Token Unconfigured'}
            </span>
          </div>

          <div className="grid grid-cols-1 gap-2 sm:grid-cols-2">
            {groups.map((grp) => {
              const items = ENDPOINT_CATALOG.filter((e) => e.group === grp);
              return (
                <div key={grp} className="rounded-lg border border-[#2D323B] bg-[#0F1115] p-2.5">
                  <div className="mb-1.5 font-mono text-[10px] font-bold uppercase tracking-[0.08em] text-[#9CA3AF]">
                    {grp}
                  </div>
                  <div className="space-y-1">
                    {items.map((ep) => (
                      <button
                        key={ep.id}
                        type="button"
                        onClick={() => setSelectedId(ep.id)}
                        className={`flex w-full items-center justify-between rounded px-2 py-1.5 text-left text-[12px] transition-colors ${
                          ep.id === selectedId
                            ? 'bg-[#3B82F6]/15 text-[#F3F4F6] ring-1 ring-[#3B82F6]/60'
                            : 'text-[#9CA3AF] hover:bg-[#181B20] hover:text-[#F3F4F6]'
                        }`}
                      >
                        <span className="truncate font-medium">{ep.label}</span>
                        <span className="ml-2 shrink-0 rounded bg-[#181B20] px-1.5 py-0.5 font-mono text-[10px] text-[#3B82F6]">
                          {ep.method}
                        </span>
                      </button>
                    ))}
                  </div>
                </div>
              );
            })}
          </div>

          <div className="mt-3 rounded-lg border border-[#2D323B] bg-[#0F1115] px-3 py-2 font-mono text-[11px] text-[#F3F4F6] break-all">
            <span className="mr-2 font-bold text-[#3B82F6]">{selectedEndpoint.method}</span>
            {resolvedUrl}
          </div>
        </section>

        {/* ZONE 2: Compact Horizontal Tabs (DESIGN.md Section 5.3) */}
        <section className="flex flex-1 flex-col rounded-[12px] border border-[#2D323B] bg-[#181B20] p-4">
          <div className="mb-3 flex items-center justify-between border-b border-[#2D323B] pb-2">
            <div className="flex gap-1">
              {(
                [
                  { id: 'params', label: 'Params' },
                  { id: 'headers', label: 'Headers (Auto)' },
                  { id: 'response', label: 'Response' },
                ] as const
              ).map((tab) => (
                <button
                  key={tab.id}
                  type="button"
                  onClick={() => setActiveTab(tab.id)}
                  className={`rounded-md px-3 py-1.5 text-[12px] font-medium transition-colors ${
                    activeTab === tab.id
                      ? 'bg-[#22262E] text-[#F3F4F6] border border-[#2D323B]'
                      : 'text-[#9CA3AF] hover:text-[#F3F4F6]'
                  }`}
                >
                  {tab.label}
                </button>
              ))}
            </div>

            {responseStatus !== null && (
              <div className="flex items-center gap-2 font-mono text-[11px]">
                <span
                  className={`rounded px-2 py-0.5 ${
                    responseStatus >= 200 && responseStatus < 300
                      ? 'bg-[#10B981]/15 text-[#10B981]'
                      : 'bg-[#EF4444]/15 text-[#EF4444]'
                  }`}
                >
                  HTTP {responseStatus}
                </span>
                {elapsedMs !== null && <span className="text-[#9CA3AF]">{elapsedMs}ms</span>}
              </div>
            )}
          </div>

          {activeTab === 'params' && (
            <div className="space-y-2.5">
              {Object.keys(params).length === 0 ? (
                <p className="rounded-lg border border-[#2D323B] bg-[#0F1115] p-4 font-mono text-[12px] text-[#9CA3AF]">
                  No path/query parameters required for this endpoint.
                </p>
              ) : (
                Object.entries(params).map(([key, val]) => (
                  <div key={key} className="grid grid-cols-1 gap-1.5 sm:grid-cols-3 sm:items-center">
                    <label className="font-mono text-[12px] text-[#9CA3AF]">{key}</label>
                    <input
                      type="text"
                      value={val}
                      onChange={(e) => setParams((prev) => ({ ...prev, [key]: e.target.value }))}
                      className="sm:col-span-2 h-9 rounded border border-[#2D323B] bg-[#0F1115] px-3 font-mono text-[12px] text-[#F3F4F6] focus:border-[#3B82F6] focus:outline-none"
                    />
                  </div>
                ))
              )}
            </div>
          )}

          {activeTab === 'headers' && (
            <div className="space-y-2">
              <div className="flex items-center justify-between">
                <span className="font-mono text-[11px] text-[#9CA3AF]">
                  UTC TIMESTAMP & HMAC-SHA256 AUTO-GENERATED
                </span>
                <button
                  type="button"
                  onClick={() => setTimestamp(String(Math.floor(Date.now() / 1000)))}
                  className="font-mono text-[11px] text-[#3B82F6] hover:underline"
                >
                  Refresh Signature
                </button>
              </div>
              <div className="rounded-lg border border-[#2D323B] bg-[#0F1115] p-3 font-mono text-[12px] space-y-1.5">
                {Object.entries(autoHeaders).map(([k, v]) => (
                  <div key={k} className="flex flex-wrap justify-between gap-2 border-b border-[#2D323B]/50 pb-1 last:border-none last:pb-0">
                    <span className="text-[#3B82F6]">{k}:</span>
                    <span className="break-all text-[#F3F4F6]">{v}</span>
                  </div>
                ))}
              </div>
            </div>
          )}

          {activeTab === 'response' && (
            <div className="flex flex-1 flex-col gap-2.5">
              <div className="flex flex-wrap items-center gap-2">
                <div className="relative flex-1">
                  <Search className="absolute left-2.5 top-1/2 h-3.5 w-3.5 -translate-y-1/2 text-[#9CA3AF]" />
                  <input
                    type="text"
                    value={searchQuery}
                    onChange={(e) => setSearchQuery(e.target.value)}
                    placeholder="Filter JSON keys or values..."
                    className="h-8 w-full rounded border border-[#2D323B] bg-[#0F1115] pl-8 pr-3 font-mono text-[12px] text-[#F3F4F6] focus:border-[#3B82F6] focus:outline-none"
                  />
                </div>
                <button
                  type="button"
                  disabled={!formattedJson}
                  onClick={handleSaveJson}
                  className="flex h-8 items-center gap-1.5 rounded border border-[#2D323B] bg-[#0F1115] px-2.5 font-mono text-[11px] text-[#F3F4F6] hover:border-[#3B82F6] disabled:opacity-40"
                >
                  <Download className="h-3.5 w-3.5" />
                  Save .json
                </button>
              </div>

              {responseError && (
                <div className="flex items-center gap-2 rounded-lg border border-[#EF4444]/40 bg-[#EF4444]/10 p-2.5 font-mono text-[11px] text-[#EF4444]">
                  <AlertTriangle className="h-4 w-4 shrink-0" />
                  <span>{responseError}</span>
                </div>
              )}

              {/* JSON code block with floating top-right copy icon button (DESIGN.md Section 5.3) */}
              <div className="relative flex-1 min-h-[180px] rounded-lg border border-[#2D323B] bg-[#0F1115] p-3">
                {formattedJson && (
                  <button
                    type="button"
                    onClick={handleCopyJson}
                    title="Copy JSON"
                    className="absolute right-2.5 top-2.5 flex h-8 w-8 items-center justify-center rounded-md border border-[#2D323B] bg-[#181B20] text-[#F3F4F6] hover:border-[#3B82F6]"
                  >
                    {copied ? (
                      <Check className="h-3.5 w-3.5 text-[#10B981]" />
                    ) : (
                      <Copy className="h-3.5 w-3.5" />
                    )}
                  </button>
                )}

                <pre className="max-h-72 overflow-auto pr-10 font-mono text-[12px] leading-relaxed text-[#F3F4F6]">
                  {formattedJson || '// Send a request to inspect the JSON response.'}
                </pre>
              </div>
            </div>
          )}
        </section>

        {/* ZONE 3: Full-width Primary Action */}
        <button
          type="button"
          disabled={sending}
          onClick={handleSendRequest}
          className="flex h-12 w-full items-center justify-center gap-2 rounded-[8px] bg-[#3B82F6] text-[14px] font-medium text-white transition-colors hover:bg-[#2563EB] disabled:opacity-40"
        >
          {sending ? (
            <>
              <Loader2 className="h-4 w-4 animate-spin" />
              Executing Request...
            </>
          ) : (
            <>
              <Send className="h-4 w-4" />
              Send Request
            </>
          )}
        </button>
      </div>
    </div>
  );
};
