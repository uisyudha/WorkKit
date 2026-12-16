import React, { useEffect, useMemo, useState } from 'react';
import {
  ALL_VCLAIM_ENDPOINTS,
  buildEndpointBodyWithDefaults,
  resolveVClaimPath,
  TOTAL_VCLAIM_ENDPOINTS,
  VCLAIM_MODULES,
} from '../data/bpjsVclaimCatalog';
import { VClaimEndpoint, VClaimModule, VClaimModuleId } from '../types/bpjsVclaim';
import {
  BpjsEndpointSheet,
  BpjsModuleSheet,
  getMethodBadgeClasses,
} from './BpjsVclaimSheet';
import { BpjsFriendlyViewer } from './BpjsFriendlyViewer';
import { JsonPrettyViewer } from './JsonPrettyViewer';

export interface BpjsExecuteResult {
  httpCode: number;
  elapsedMs: number;
  rawData: unknown;
  decryptedData: unknown;
  metaData: { code?: string; message?: string } | null;
  decryptStatus: 'decrypted' | 'plain' | 'decrypt-failed' | 'none';
  decryptError?: string;
  sentHeaders: Record<string, string>;
  targetUrl: string;
}

interface BpjsVclaimExplorerProps {
  env: 'sandbox' | 'production';
  baseUrl: string;
  consId: string;
  secretKey: string;
  userKey: string;
  kodePpk: string;
  userWs: string;
  sending: boolean;
  onOpenSettings: () => void;
  onComputePreviewSignature: (
    consId: string,
    secretKey: string,
    timestamp: string
  ) => Promise<string>;
  onExecuteRequest: (params: {
    endpoint: VClaimEndpoint;
    targetUrl: string;
    bodyString?: string;
    overrideConsId?: string;
    overrideUserKey?: string;
    overrideTimestamp?: string;
  }) => Promise<BpjsExecuteResult>;
}

const DEFAULT_MODULE = VCLAIM_MODULES[0];
const DEFAULT_ENDPOINT = DEFAULT_MODULE.endpoints[0];

function buildInitialParams(endpoint: VClaimEndpoint): Record<string, string> {
  const out: Record<string, string> = {};
  for (const p of endpoint.params) {
    out[p.key] = p.defaultValue;
  }
  return out;
}

export const BpjsVclaimExplorer: React.FC<BpjsVclaimExplorerProps> = ({
  env,
  baseUrl,
  consId,
  secretKey,
  userKey,
  kodePpk,
  userWs,
  sending,
  onOpenSettings,
  onComputePreviewSignature,
  onExecuteRequest,
}) => {
  const [selectedModuleId, setSelectedModuleId] = useState<VClaimModuleId>(DEFAULT_MODULE.id);
  const [selectedEndpointId, setSelectedEndpointId] = useState<string>(DEFAULT_ENDPOINT.id);
  const [paramValues, setParamValues] = useState<Record<string, string>>(() =>
    buildInitialParams(DEFAULT_ENDPOINT)
  );
  const [bodyText, setBodyText] = useState<string>('');
  const [authExpanded, setAuthExpanded] = useState(false);

  // Quick overrides inside Auth Drawer (pre-populated from Settings)
  const [consIdOverride, setConsIdOverride] = useState(consId);
  const [userKeyOverride, setUserKeyOverride] = useState(userKey);
  const [kodePpkInput, setKodePpkInput] = useState(kodePpk || '0301R001');
  const [userWsInput, setUserWsInput] = useState(userWs || 'Coba Ws');
  const [customTimestamp, setCustomTimestamp] = useState('');
  const [previewTimestamp, setPreviewTimestamp] = useState(() =>
    String(Math.floor(Date.now() / 1000))
  );
  const [previewSignature, setPreviewSignature] = useState('');

  // Sheets
  const [moduleSheetOpen, setModuleSheetOpen] = useState(false);
  const [endpointSheetOpen, setEndpointSheetOpen] = useState(false);
  const [endpointSheetSearchAll, setEndpointSheetSearchAll] = useState(false);

  // Response UI state
  const [mobileSectionTab, setMobileSectionTab] = useState<'params' | 'headers' | 'body' | 'response'>('params');
  const [responseTab, setResponseTab] = useState<'friendly' | 'decrypted' | 'raw'>('friendly');
  const [urlCopied, setUrlCopied] = useState(false);
  const [jsonCopied, setJsonCopied] = useState(false);
  const [statusBadge, setStatusBadge] = useState('Ready');
  const [statusOk, setStatusOk] = useState<boolean | null>(null);
  const [lastResult, setLastResult] = useState<BpjsExecuteResult | null>(null);

  useEffect(() => {
    setConsIdOverride(consId);
  }, [consId]);

  useEffect(() => {
    setUserKeyOverride(userKey);
  }, [userKey]);

  useEffect(() => {
    setKodePpkInput(kodePpk || '0301R001');
  }, [kodePpk, env]);

  useEffect(() => {
    setUserWsInput(userWs || 'Coba Ws');
  }, [userWs, env]);

  const activeModule: VClaimModule = useMemo(
    () => VCLAIM_MODULES.find((m) => m.id === selectedModuleId) ?? DEFAULT_MODULE,
    [selectedModuleId]
  );

  const activeEndpoint: VClaimEndpoint = useMemo(
    () =>
      activeModule.endpoints.find((ep) => ep.id === selectedEndpointId) ??
      ALL_VCLAIM_ENDPOINTS.find((ep) => ep.id === selectedEndpointId) ??
      activeModule.endpoints[0],
    [activeModule, selectedEndpointId]
  );

  // Recompute preview HMAC-SHA256 signature when auth panel opens or keys change
  const effectiveConsId = consIdOverride.trim() || consId.trim();
  const effectiveUserKey = userKeyOverride.trim() || userKey.trim();
  const effectiveTs = customTimestamp.trim() || previewTimestamp;

  useEffect(() => {
    if (!authExpanded && mobileSectionTab !== 'headers') return;
    if (!customTimestamp.trim()) {
      setPreviewTimestamp(String(Math.floor(Date.now() / 1000)));
    }
  }, [authExpanded, mobileSectionTab, customTimestamp]);

  useEffect(() => {
    let active = true;
    void onComputePreviewSignature(effectiveConsId, secretKey.trim(), effectiveTs).then((sig) => {
      if (active) setPreviewSignature(sig);
    });
    return () => {
      active = false;
    };
  }, [effectiveConsId, secretKey, effectiveTs, onComputePreviewSignature]);

  const selectEndpoint = (ep: VClaimEndpoint) => {
    setSelectedModuleId(ep.moduleId);
    setSelectedEndpointId(ep.id);
    setParamValues(buildInitialParams(ep));
    setBodyText(
      ep.method === 'GET' ? '' : buildEndpointBodyWithDefaults(ep, kodePpkInput, userWsInput)
    );
  };

  const handleSelectModule = (moduleId: VClaimModuleId) => {
    const mod = VCLAIM_MODULES.find((m) => m.id === moduleId);
    if (!mod || mod.endpoints.length === 0) return;
    selectEndpoint(mod.endpoints[0]);
  };

  const resolvedPath = useMemo(
    () => resolveVClaimPath(activeEndpoint.path, paramValues),
    [activeEndpoint.path, paramValues]
  );

  const cleanBaseUrl = baseUrl.trim().replace(/\/+$/, '');
  const fullTargetUrl = `${cleanBaseUrl}${resolvedPath.startsWith('/') ? '' : '/'}${resolvedPath}`;

  // JSON validation for POST / PUT / DELETE bodies
  const jsonValidation = useMemo(() => {
    if (activeEndpoint.method === 'GET') {
      return { valid: true, error: null as string | null };
    }
    const trimmed = bodyText.trim();
    if (!trimmed) {
      return { valid: false, error: 'Request JSON body wajib diisi untuk method ' + activeEndpoint.method };
    }
    try {
      JSON.parse(trimmed);
      return { valid: true, error: null as string | null };
    } catch (err) {
      return {
        valid: false,
        error: err instanceof Error ? err.message : 'Format JSON tidak valid',
      };
    }
  }, [activeEndpoint.method, bodyText]);

  const missingKeys = !effectiveConsId || !secretKey.trim() || !effectiveUserKey;

  const handleCopyUrl = async () => {
    try {
      await navigator.clipboard.writeText(fullTargetUrl);
      setUrlCopied(true);
      window.setTimeout(() => setUrlCopied(false), 1400);
    } catch {
      // ignore clipboard errors
    }
  };

  const handleFormatJson = () => {
    try {
      const parsed = JSON.parse(bodyText);
      setBodyText(JSON.stringify(parsed, null, 2));
    } catch {
      // ignore invalid JSON; validation message already shows exact error
    }
  };

  const handleResetTemplate = () => {
    setBodyText(buildEndpointBodyWithDefaults(activeEndpoint, kodePpkInput, userWsInput));
  };

  const handleSend = async () => {
    if (sending) return;
    if (activeEndpoint.method !== 'GET' && !jsonValidation.valid) return;

    // Compact JSON to raw string when sending over Application/x-www-form-urlencoded
    let bodyToSend: string | undefined = undefined;
    if (activeEndpoint.method !== 'GET' && bodyText.trim()) {
      try {
        bodyToSend = JSON.stringify(JSON.parse(bodyText));
      } catch {
        bodyToSend = bodyText.trim();
      }
    }

    const result = await onExecuteRequest({
      endpoint: activeEndpoint,
      targetUrl: fullTargetUrl,
      bodyString: bodyToSend,
      overrideConsId: consIdOverride.trim() || undefined,
      overrideUserKey: userKeyOverride.trim() || undefined,
      overrideTimestamp: customTimestamp.trim() || undefined,
    });

    setLastResult(result);
    const metaCode = result.metaData?.code;
    const httpOk = result.httpCode >= 200 && result.httpCode < 300;
    const isOk = httpOk && (metaCode === undefined || String(metaCode) === '200' || String(metaCode) === '1');
    setStatusOk(isOk);
    setStatusBadge(`${result.httpCode} ${httpOk ? 'OK' : 'ERR'} • ${result.elapsedMs}ms`);
    setMobileSectionTab('response');
  };

  const decryptedCombinedJson = useMemo(() => {
    if (!lastResult) {
      return {
        metaData: { code: '200', message: 'Ready' },
        info: 'Pilih modul & endpoint VClaim FKRTL, lalu klik Send VClaim Request. Response terenkripsi akan otomatis didekripsi (AES-256-CBC + LZ-String).',
      };
    }
    if (
      lastResult.rawData &&
      typeof lastResult.rawData === 'object' &&
      !Array.isArray(lastResult.rawData)
    ) {
      const rawObj = lastResult.rawData as Record<string, unknown>;
      if (lastResult.decryptStatus === 'decrypted') {
        return {
          ...rawObj,
          response: lastResult.decryptedData,
        };
      }
      return rawObj;
    }
    return lastResult.decryptedData ?? lastResult.rawData;
  }, [lastResult]);

  const activeJsonForViewer =
    responseTab === 'raw' ? lastResult?.rawData ?? decryptedCombinedJson : decryptedCombinedJson;

  const handleCopyJson = async () => {
    try {
      const serialized =
        typeof activeJsonForViewer === 'string'
          ? activeJsonForViewer
          : JSON.stringify(activeJsonForViewer, null, 2);
      await navigator.clipboard.writeText(serialized);
      setJsonCopied(true);
      window.setTimeout(() => setJsonCopied(false), 1500);
    } catch {
      // ignore clipboard errors
    }
  };

  return (
    <div className="flex flex-col gap-gutter-lg">
      <div className="grid grid-cols-1 lg:grid-cols-12 gap-gutter-lg items-start">
        {/* Left Column: Selector + Params/Auth + Send */}
        <div className="lg:col-span-5 flex flex-col gap-gutter-md">
          {/* Zone 1: VClaim FKRTL Module & Endpoint Selector */}
          <section aria-label="VClaim FKRTL Module and Endpoint" className="flex flex-col gap-gutter-sm">
            <div className="flex items-center justify-between gap-gutter-sm">
              <span className="font-label text-label-sm uppercase text-light-on-surface-variant dark:text-dark-on-surface-variant">
                VCLAIM (FKRTL) MODULE
              </span>
              {missingKeys ? (
                <button
                  type="button"
                  onClick={onOpenSettings}
                  className="inline-flex items-center gap-1 px-gutter-sm py-0.5 rounded-full bg-light-warning-container dark:bg-dark-warning-container text-light-on-warning-container dark:text-dark-on-warning-container font-label text-label-sm shrink-0 hover:opacity-90"
                >
                  <span className="w-1.5 h-1.5 rounded-full bg-light-warning dark:bg-dark-warning" aria-hidden="true" />
                  <span>Set Keys ({env === 'production' ? 'Prod' : 'Dev'})</span>
                </button>
              ) : (
                <span className="inline-flex items-center gap-1 px-gutter-sm py-0.5 rounded-full bg-light-success-container dark:bg-dark-success-container text-light-on-success-container dark:text-dark-on-success-container font-label text-label-sm shrink-0">
                  <span className="w-1.5 h-1.5 rounded-full bg-light-success dark:bg-dark-success" aria-hidden="true" />
                  <span>{env === 'production' ? 'Prod' : 'Dev'} · HMAC-SHA256</span>
                </span>
              )}
            </div>

            {/* Module Selector Trigger + Global Quick Search */}
            <div className="flex items-stretch gap-gutter-xs">
              <button
                type="button"
                onClick={() => setModuleSheetOpen(true)}
                aria-haspopup="dialog"
                aria-expanded={moduleSheetOpen}
                className="flex-1 min-w-0 min-h-12 px-gutter-md py-gutter-sm rounded-md bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant dark:border-dark-outline-variant hover:border-light-primary dark:hover:border-dark-primary flex items-center justify-between gap-gutter-sm text-left transition-colors duration-100"
              >
                <div className="flex items-center gap-gutter-sm min-w-0">
                  <span className="inline-flex items-center justify-center w-8 h-8 rounded bg-light-primary-container dark:bg-dark-primary-container text-light-primary dark:text-dark-primary shrink-0">
                    <span className="material-symbols-outlined text-[18px]" aria-hidden="true">
                      folder_open
                    </span>
                  </span>
                  <span className="font-title text-title-md text-light-on-surface dark:text-dark-on-surface truncate">
                    {activeModule.name}
                  </span>
                </div>
                <div className="flex items-center gap-gutter-sm shrink-0">
                  <span className="px-gutter-sm py-0.5 rounded-full bg-light-secondary-container dark:bg-dark-secondary-container text-light-on-secondary-container dark:text-dark-on-secondary-container font-mono text-mono-sm tabular-nums whitespace-nowrap">
                    {activeModule.endpoints.length} endpoints
                  </span>
                  <span
                    className="material-symbols-outlined text-[20px] text-light-on-surface-variant dark:text-dark-on-surface-variant"
                    aria-hidden="true"
                  >
                    expand_more
                  </span>
                </div>
              </button>

              <button
                type="button"
                onClick={() => {
                  setEndpointSheetSearchAll(true);
                  setEndpointSheetOpen(true);
                }}
                title={`Cari dari semua ${TOTAL_VCLAIM_ENDPOINTS} endpoint VClaim`}
                aria-label={`Cari semua ${TOTAL_VCLAIM_ENDPOINTS} endpoint`}
                className="min-w-12 min-h-12 px-gutter-sm rounded-md bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant dark:border-dark-outline-variant hover:border-light-primary dark:hover:border-dark-primary inline-flex items-center justify-center text-light-primary dark:text-dark-primary shrink-0 transition-colors duration-100"
              >
                <span className="material-symbols-outlined text-[20px]" aria-hidden="true">
                  manage_search
                </span>
              </button>
            </div>

            {/* Full-Width Endpoint Selector Trigger */}
            <button
              type="button"
              onClick={() => {
                setEndpointSheetSearchAll(false);
                setEndpointSheetOpen(true);
              }}
              aria-haspopup="dialog"
              aria-expanded={endpointSheetOpen}
              className="w-full px-gutter-md py-gutter-sm rounded-md bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant dark:border-dark-outline-variant hover:border-light-primary dark:hover:border-dark-primary flex flex-col gap-1 text-left transition-colors duration-100"
            >
              <div className="flex items-center justify-between gap-gutter-sm w-full">
                <div className="flex items-center gap-gutter-sm min-w-0">
                  <span
                    className={`px-gutter-sm py-0.5 rounded-sm font-mono text-mono-sm shrink-0 ${getMethodBadgeClasses(
                      activeEndpoint.method
                    )}`}
                  >
                    {activeEndpoint.method}
                  </span>
                  <span className="font-title text-title-md text-light-on-surface dark:text-dark-on-surface truncate">
                    {activeEndpoint.title}
                  </span>
                </div>
                <span
                  className="material-symbols-outlined text-[20px] text-light-on-surface-variant dark:text-dark-on-surface-variant shrink-0"
                  aria-hidden="true"
                >
                  expand_more
                </span>
              </div>
              <span className="font-mono text-mono-sm text-light-on-surface-variant dark:text-dark-on-surface-variant truncate w-full">
                {resolvedPath}
              </span>
            </button>

            {/* Live Full Target URL Preview + Salin URL */}
            <div className="px-gutter-sm py-gutter-xs rounded bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant/80 dark:border-dark-outline-variant/80 flex items-center justify-between gap-gutter-sm">
              <div className="flex flex-col min-w-0">
                <span className="font-label text-[10px] uppercase tracking-wider text-light-on-surface-variant dark:text-dark-on-surface-variant">
                  {env === 'production' ? 'Prod Base URL' : 'Dev Base URL'} · {activeEndpoint.contentType}
                </span>
                <span className="font-mono text-[11px] text-light-on-surface dark:text-dark-on-surface truncate">
                  {fullTargetUrl}
                </span>
              </div>
              <button
                type="button"
                onClick={handleCopyUrl}
                className="inline-flex items-center gap-1 px-gutter-sm py-1 rounded-sm bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant dark:border-dark-outline-variant text-light-primary dark:text-dark-primary font-label text-[11px] shrink-0 whitespace-nowrap hover:border-light-primary dark:hover:border-dark-primary"
              >
                <span className="material-symbols-outlined text-[13px]" aria-hidden="true">
                  content_copy
                </span>
                <span>{urlCopied ? 'Disalin' : 'Salin URL'}</span>
              </button>
            </div>
          </section>

          {/* Mobile Segmented Control 4 Tab: Params | Headers | Body | Response */}
          <div
            role="tablist"
            aria-label="Bagian permintaan VClaim"
            className="lg:hidden grid grid-cols-4 gap-1 p-1 rounded-md bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant"
          >
            {(
              [
                { id: 'params', label: 'Params' },
                { id: 'headers', label: 'Headers' },
                { id: 'body', label: 'Body' },
                { id: 'response', label: 'Response' },
              ] as const
            ).map((tab) => {
              const selected = mobileSectionTab === tab.id;
              return (
                <button
                  key={tab.id}
                  type="button"
                  role="tab"
                  aria-selected={selected}
                  onClick={() => setMobileSectionTab(tab.id)}
                  className={`min-h-[44px] px-1 rounded font-label text-label-sm transition-colors duration-100 ${
                    selected
                      ? 'bg-light-primary-container dark:bg-dark-primary-container text-light-on-primary-container dark:text-dark-on-primary-container'
                      : 'bg-transparent text-light-on-surface-variant dark:text-dark-on-surface-variant'
                  }`}
                >
                  {tab.label}
                </button>
              );
            })}
          </div>

          {/* Zone 2: Parameters & VClaim Auth */}
          <section
            aria-label="Parameters and VClaim Auth"
            className={`${
              mobileSectionTab === 'params'
                ? 'flex'
                : mobileSectionTab === 'headers' || mobileSectionTab === 'body'
                ? 'flex'
                : 'hidden lg:flex'
            } bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant dark:border-dark-outline-variant rounded-md p-gutter-md flex-col gap-gutter-md`}
          >
            <div className="hidden lg:flex items-center justify-between gap-gutter-sm">
              <span className="font-label text-label-sm uppercase text-light-on-surface-variant dark:text-dark-on-surface-variant">
                PARAMETERS &amp; AUTH
              </span>
              <div className="flex items-center gap-gutter-sm">
                <button
                  type="button"
                  onClick={onOpenSettings}
                  className="font-mono text-[11px] text-light-on-surface-variant dark:text-dark-on-surface-variant hover:text-light-primary dark:hover:text-dark-primary hover:underline"
                >
                  Settings
                </button>
                <button
                  type="button"
                  aria-expanded={authExpanded}
                  onClick={() => setAuthExpanded((prev) => !prev)}
                  className="inline-flex items-center gap-1 font-label text-label-sm text-light-primary dark:text-dark-primary hover:underline whitespace-nowrap"
                >
                  <span className="material-symbols-outlined text-[15px]" aria-hidden="true">
                    vpn_key
                  </span>
                  <span>{authExpanded ? 'Hide Auth (4)' : 'Auth Headers (4)'}</span>
                </button>
              </div>
            </div>

            {/* Collapsible VClaim Auth Headers (Desktop toggle or Mobile Headers tab) */}
            {(authExpanded || mobileSectionTab === 'headers') && (
              <div
                className={`${
                  mobileSectionTab === 'headers'
                    ? 'grid'
                    : authExpanded
                    ? 'hidden lg:grid'
                    : 'hidden'
                } grid-cols-2 gap-gutter-sm lg:p-gutter-sm lg:rounded lg:bg-light-surface-container lg:dark:bg-dark-surface-container lg:border lg:border-light-outline-variant lg:dark:border-dark-outline-variant`}
              >
                <label className="flex flex-col gap-1">
                  <span className="font-label text-[11px] text-light-on-surface-variant dark:text-dark-on-surface-variant">
                    X-cons-id
                  </span>
                  <input
                    type="text"
                    value={consIdOverride}
                    onChange={(e) => setConsIdOverride(e.target.value)}
                    placeholder="ConsID"
                    className="w-full min-h-9 px-gutter-sm py-1 rounded bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant dark:border-dark-outline-variant font-mono text-mono-sm text-light-on-surface dark:text-dark-on-surface tabular-nums focus:border-light-primary dark:focus:border-dark-primary focus:outline-none"
                  />
                </label>

                <label className="flex flex-col gap-1">
                  <span className="font-label text-[11px] text-light-on-surface-variant dark:text-dark-on-surface-variant">
                    X-timestamp (UTC s)
                  </span>
                  <input
                    type="text"
                    value={customTimestamp}
                    onChange={(e) => setCustomTimestamp(e.target.value)}
                    placeholder={`Auto (${previewTimestamp})`}
                    className="w-full min-h-9 px-gutter-sm py-1 rounded bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant dark:border-dark-outline-variant font-mono text-mono-sm text-light-on-surface dark:text-dark-on-surface tabular-nums focus:border-light-primary dark:focus:border-dark-primary focus:outline-none"
                  />
                </label>

                <label className="col-span-2 flex flex-col gap-1">
                  <span className="font-label text-[11px] text-light-on-surface-variant dark:text-dark-on-surface-variant">
                    user_key
                  </span>
                  <input
                    type="text"
                    value={userKeyOverride}
                    onChange={(e) => setUserKeyOverride(e.target.value)}
                    placeholder="BPJS VClaim user_key"
                    className="w-full min-h-9 px-gutter-sm py-1 rounded bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant dark:border-dark-outline-variant font-mono text-mono-sm text-light-on-surface dark:text-dark-on-surface focus:border-light-primary dark:focus:border-dark-primary focus:outline-none"
                  />
                </label>

                <label className="flex flex-col gap-1">
                  <span className="font-label text-[11px] text-light-on-surface-variant dark:text-dark-on-surface-variant">
                    Default kode_ppk
                  </span>
                  <input
                    type="text"
                    value={kodePpkInput}
                    onChange={(e) => setKodePpkInput(e.target.value)}
                    placeholder="0301R001"
                    className="w-full min-h-9 px-gutter-sm py-1 rounded bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant dark:border-dark-outline-variant font-mono text-mono-sm text-light-on-surface dark:text-dark-on-surface tabular-nums focus:border-light-primary dark:focus:border-dark-primary focus:outline-none"
                  />
                </label>

                <label className="flex flex-col gap-1">
                  <span className="font-label text-[11px] text-light-on-surface-variant dark:text-dark-on-surface-variant">
                    Default user_ws
                  </span>
                  <input
                    type="text"
                    value={userWsInput}
                    onChange={(e) => setUserWsInput(e.target.value)}
                    placeholder="Coba Ws"
                    className="w-full min-h-9 px-gutter-sm py-1 rounded bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant dark:border-dark-outline-variant font-mono text-mono-sm text-light-on-surface dark:text-dark-on-surface focus:border-light-primary dark:focus:border-dark-primary focus:outline-none"
                  />
                </label>

                <div className="col-span-2 flex items-center justify-between gap-gutter-sm pt-2 border-t border-light-outline-variant dark:border-dark-outline-variant">
                  <span className="font-mono text-[11px] text-light-on-surface-variant dark:text-dark-on-surface-variant truncate">
                    X-signature: {previewSignature || '(lengkapi ConsID & SecretKey)'}
                  </span>
                  <div className="flex items-center gap-2 shrink-0">
                    <button
                      type="button"
                      onClick={onOpenSettings}
                      className="lg:hidden font-label text-[11px] text-light-primary dark:text-dark-primary hover:underline"
                    >
                      Settings
                    </button>
                    <span className="px-2 py-0.5 rounded-full bg-light-success-container dark:bg-dark-success-container text-light-on-success-container dark:text-dark-on-success-container font-label text-[10px] shrink-0">
                      Auto LZ+AES
                    </span>
                  </div>
                </div>
              </div>
            )}

            {/* Dynamic Parameters for GET / Path Params */}
            {activeEndpoint.params.length > 0 && (
              <div
                className={`${
                  mobileSectionTab === 'params' ? 'flex' : 'hidden lg:flex'
                } flex-col gap-gutter-sm`}
              >
                {activeEndpoint.params.map((param) => {
                  const val = paramValues[param.key] ?? '';
                  if (param.kind === 'select' && param.options) {
                    return (
                      <label key={param.key} className="flex flex-col gap-gutter-xs">
                        <span className="font-label text-label-sm text-light-on-surface-variant dark:text-dark-on-surface-variant">
                          {param.label}
                        </span>
                        <select
                          value={val}
                          onChange={(e) =>
                            setParamValues((prev) => ({ ...prev, [param.key]: e.target.value }))
                          }
                          className="w-full min-h-10 px-gutter-sm py-gutter-xs rounded bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant font-mono text-mono-sm text-light-on-surface dark:text-dark-on-surface focus:border-light-primary dark:focus:border-dark-primary focus:outline-none"
                        >
                          {param.options.map((opt) => (
                            <option key={opt.value} value={opt.value}>
                              {opt.label}
                            </option>
                          ))}
                        </select>
                      </label>
                    );
                  }

                  if (param.kind === 'date') {
                    return (
                      <label key={param.key} className="flex flex-col gap-gutter-xs">
                        <span className="font-label text-label-sm text-light-on-surface-variant dark:text-dark-on-surface-variant">
                          {param.label}
                        </span>
                        <div className="flex items-center gap-gutter-xs">
                          <input
                            type="text"
                            value={val}
                            placeholder={param.placeholder || 'yyyy-MM-dd'}
                            onChange={(e) =>
                              setParamValues((prev) => ({ ...prev, [param.key]: e.target.value }))
                            }
                            className="flex-1 min-w-0 min-h-10 px-gutter-sm py-gutter-xs rounded bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant font-mono text-mono-sm text-light-on-surface dark:text-dark-on-surface tabular-nums focus:border-light-primary dark:focus:border-dark-primary focus:outline-none"
                          />
                          <input
                            type="date"
                            aria-label={`Pilih ${param.label}`}
                            value={/^\d{4}-\d{2}-\d{2}$/.test(val) ? val : ''}
                            onChange={(e) => {
                              if (e.target.value) {
                                setParamValues((prev) => ({
                                  ...prev,
                                  [param.key]: e.target.value,
                                }));
                              }
                            }}
                            className="min-h-10 px-gutter-xs rounded bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant font-mono text-mono-sm text-light-on-surface dark:text-dark-on-surface focus:border-light-primary dark:focus:border-dark-primary focus:outline-none"
                          />
                        </div>
                      </label>
                    );
                  }

                  return (
                    <label key={param.key} className="flex flex-col gap-gutter-xs">
                      <span className="font-label text-label-sm text-light-on-surface-variant dark:text-dark-on-surface-variant">
                        {param.label}
                      </span>
                      <input
                        type="text"
                        value={val}
                        placeholder={param.placeholder}
                        onChange={(e) =>
                          setParamValues((prev) => ({ ...prev, [param.key]: e.target.value }))
                        }
                        className="w-full min-h-10 px-gutter-sm py-gutter-xs rounded bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant font-mono text-mono-sm text-light-on-surface dark:text-dark-on-surface tabular-nums focus:border-light-primary dark:focus:border-dark-primary focus:outline-none"
                      />
                    </label>
                  );
                })}
              </div>
            )}

            {/* Empty GET notice */}
            {activeEndpoint.method === 'GET' && activeEndpoint.params.length === 0 && (
              <div
                className={`${
                  mobileSectionTab === 'params' ? 'block' : 'hidden lg:block'
                } px-gutter-sm py-gutter-xs rounded-md bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant font-body text-body-sm text-light-on-surface-variant dark:text-dark-on-surface-variant`}
              >
                {activeEndpoint.description} (Tanpa parameter URL).
              </div>
            )}

            {/* Mobile Empty GET Body Notice */}
            {activeEndpoint.method === 'GET' && (
              <div
                className={`${
                  mobileSectionTab === 'body' ? 'flex' : 'hidden'
                } lg:hidden flex-col gap-gutter-xs`}
              >
                <span className="font-body text-body-sm text-light-on-surface-variant dark:text-dark-on-surface-variant">
                  Muatan JSON Permintaan
                </span>
                <p className="p-gutter-md rounded-md bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant font-mono text-mono-sm text-light-on-surface-variant dark:text-dark-on-surface-variant">
                  Tidak ada body JSON untuk metode GET.
                </p>
              </div>
            )}

            {/* JSON Request Body Builder for POST / PUT / DELETE */}
            {activeEndpoint.method !== 'GET' && (
              <div
                className={`${
                  mobileSectionTab === 'body' ? 'flex' : 'hidden lg:flex'
                } flex-col gap-gutter-xs`}
              >
                <div className="flex flex-wrap items-center justify-between gap-gutter-xs">
                  <span className="font-label text-label-sm text-light-on-surface-variant dark:text-dark-on-surface-variant">
                    JSON Body ({activeEndpoint.contentType})
                  </span>
                  <div className="flex items-center gap-gutter-xs">
                    <button
                      type="button"
                      onClick={handleFormatJson}
                      className="min-h-[32px] px-gutter-sm py-1 rounded bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant font-label text-[11px] text-light-primary dark:text-dark-primary hover:border-light-primary dark:hover:border-dark-primary whitespace-nowrap"
                    >
                      Format JSON
                    </button>
                    <button
                      type="button"
                      onClick={handleResetTemplate}
                      className="min-h-[32px] px-gutter-sm py-1 rounded bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant font-label text-[11px] text-light-on-surface-variant dark:text-dark-on-surface-variant hover:text-light-on-surface dark:hover:text-dark-on-surface whitespace-nowrap"
                    >
                      Reset Template
                    </button>
                  </div>
                </div>

                {activeEndpoint.bodyNotes && (
                  <p className="font-body text-[12px] text-light-on-surface-variant dark:text-dark-on-surface-variant">
                    {activeEndpoint.bodyNotes}
                  </p>
                )}

                <textarea
                  aria-label="VClaim JSON payload"
                  spellCheck={false}
                  rows={11}
                  value={bodyText}
                  onChange={(e) => setBodyText(e.target.value)}
                  className={`w-full p-gutter-md rounded-md bg-light-surface-container dark:bg-dark-surface-container-lowest border font-mono text-mono-sm text-light-on-surface dark:text-dark-on-surface focus:outline-none ${
                    jsonValidation.valid
                      ? 'border-light-outline-variant dark:border-dark-outline-variant focus:border-light-primary dark:focus:border-dark-primary'
                      : 'border-light-error dark:border-dark-error focus:border-light-error dark:focus:border-dark-error'
                  }`}
                />

                {!jsonValidation.valid && jsonValidation.error && (
                  <p className="font-mono text-[11px] text-light-error dark:text-dark-error">
                    JSON tidak valid: {jsonValidation.error}
                  </p>
                )}
              </div>
            )}
          </section>

          {/* Desktop Send Request Button */}
          <button
            type="button"
            disabled={sending || (activeEndpoint.method !== 'GET' && !jsonValidation.valid)}
            onClick={handleSend}
            className="hidden lg:inline-flex w-full items-center justify-center gap-gutter-sm min-h-[48px] px-gutter-lg py-gutter-md rounded-md bg-light-primary dark:bg-dark-primary text-light-on-primary dark:text-dark-on-primary font-label text-label-lg hover:opacity-90 active:opacity-80 disabled:opacity-40 focus-visible:outline focus-visible:outline-2 focus-visible:outline-light-primary dark:focus-visible:outline-dark-primary transition-colors duration-100"
          >
            <span className="material-symbols-outlined text-[20px]" aria-hidden="true">
              send
            </span>
            <span>{sending ? 'Sending & Decrypting...' : 'Send VClaim Request'}</span>
          </button>
        </div>

        {/* Right Column: Zone 3 Friendly View & Decrypted / Raw JSON Response Card */}
        <article
          className={`${
            mobileSectionTab === 'response' ? 'flex' : 'hidden lg:flex'
          } lg:col-span-7 bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant dark:border-dark-outline-variant rounded-md p-gutter-md flex-col gap-gutter-md`}
        >
          <header className="flex items-center justify-between gap-gutter-sm">
            <div className="flex items-center gap-gutter-xs min-w-0">
              <span
                className={`px-gutter-sm py-0.5 rounded-full font-mono text-mono-sm tabular-nums shrink-0 ${
                  statusOk === false
                    ? 'bg-light-error-container dark:bg-dark-error-container text-light-on-error-container dark:text-dark-on-error-container'
                    : 'bg-light-success-container dark:bg-dark-success-container text-light-on-success-container dark:text-dark-on-success-container'
                }`}
              >
                {statusBadge}
              </span>
              <span className="font-label text-label-sm text-light-on-surface-variant dark:text-dark-on-surface-variant truncate">
                {lastResult?.decryptStatus === 'decrypted'
                  ? 'Decrypted'
                  : lastResult?.decryptStatus === 'decrypt-failed'
                  ? 'Decrypt Error'
                  : 'AES-256 + LZString'}
              </span>
            </div>

            <button
              type="button"
              onClick={handleCopyJson}
              className="inline-flex items-center gap-gutter-xs px-gutter-sm py-gutter-xs rounded-sm bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant text-light-primary dark:text-dark-primary font-label text-label-sm hover:bg-light-surface-container-high dark:hover:bg-dark-surface-container-high transition-colors duration-100 shrink-0"
            >
              <span className="material-symbols-outlined text-[15px]" aria-hidden="true">
                content_copy
              </span>
              <span>{jsonCopied ? 'Copied' : 'Copy JSON'}</span>
            </button>
          </header>

          {/* 3-Tab Switcher: Friendly View / Decrypted JSON / Raw Response */}
          <div
            role="tablist"
            aria-label="Response format"
            className="grid grid-cols-3 gap-gutter-xs p-1 rounded-md bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant"
          >
            {(
              [
                { id: 'friendly', label: 'Friendly View' },
                { id: 'decrypted', label: 'Decrypted JSON' },
                { id: 'raw', label: 'Raw Response' },
              ] as const
            ).map((tab) => {
              const selected = responseTab === tab.id;
              return (
                <button
                  key={tab.id}
                  type="button"
                  role="tab"
                  aria-selected={selected}
                  onClick={() => setResponseTab(tab.id)}
                  className={`min-h-[44px] px-gutter-xs py-1 rounded font-label text-label-sm truncate transition-colors duration-100 ${
                    selected
                      ? 'bg-light-primary-container dark:bg-dark-primary-container text-light-on-primary-container dark:text-dark-on-primary-container'
                      : 'bg-transparent text-light-on-surface-variant dark:text-dark-on-surface-variant hover:text-light-on-surface dark:hover:text-dark-on-surface'
                  }`}
                >
                  {tab.label}
                </button>
              );
            })}
          </div>

          {responseTab === 'friendly' ? (
            <BpjsFriendlyViewer
              metaData={lastResult?.metaData ?? null}
              decryptedData={
                lastResult
                  ? lastResult.decryptedData
                  : {
                      info: 'Pilih modul & endpoint VClaim FKRTL, lengkapi parameter atau payload JSON, lalu tekan Send VClaim Request.',
                    }
              }
              rawData={lastResult?.rawData ?? null}
              decryptStatus={lastResult?.decryptStatus ?? 'none'}
              decryptError={lastResult?.decryptError}
              endpointTitle={activeEndpoint.title}
              requestDebug={
                lastResult
                  ? {
                      targetUrl: lastResult.targetUrl,
                      method: activeEndpoint.method,
                      headers: lastResult.sentHeaders,
                    }
                  : null
              }
            />
          ) : (
            <div className="flex flex-col gap-gutter-sm">
              {lastResult && (
                <div className="px-gutter-sm py-gutter-xs rounded-md bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant font-mono text-[11px] text-light-on-surface-variant dark:text-dark-on-surface-variant flex flex-col gap-0.5">
                  <span className="break-all text-light-on-surface dark:text-dark-on-surface">
                    {activeEndpoint.method} {lastResult.targetUrl}
                  </span>
                  <span>
                    X-cons-id: {lastResult.sentHeaders['X-cons-id'] || '-'} · X-timestamp:{' '}
                    {lastResult.sentHeaders['X-timestamp'] || '-'} · Content-Type:{' '}
                    {lastResult.sentHeaders['Content-Type'] || '-'}
                  </span>
                </div>
              )}
              <JsonPrettyViewer data={activeJsonForViewer} maxHeightClass="max-h-[480px]" />
            </div>
          )}
        </article>
      </div>

      {/* Mobile Thumb-Friendly Sticky Bottom Action */}
      <div className="lg:hidden sticky bottom-0 z-20 -mx-page-margin px-page-margin pt-3 pb-[max(0.75rem,env(safe-area-inset-bottom))] bg-light-surface-container-low/95 dark:bg-dark-surface-container-low/95 backdrop-blur-md border-t border-light-outline-variant dark:border-dark-outline-variant">
        <button
          type="button"
          disabled={sending || (activeEndpoint.method !== 'GET' && !jsonValidation.valid)}
          onClick={handleSend}
          className="w-full inline-flex items-center justify-center gap-gutter-sm min-h-[48px] px-gutter-lg rounded-xl bg-light-primary dark:bg-dark-primary text-light-on-primary dark:text-dark-on-primary font-label text-label-lg hover:opacity-90 active:scale-[0.99] disabled:opacity-40 focus-visible:outline focus-visible:outline-2 focus-visible:outline-light-primary dark:focus-visible:outline-dark-primary transition-all duration-100"
        >
          <span className="material-symbols-outlined text-[20px]" aria-hidden="true">
            send
          </span>
          <span>{sending ? 'Sending & Decrypting...' : 'Send VClaim Request'}</span>
        </button>
      </div>

      {/* Module Selector Sheet */}
      <BpjsModuleSheet
        open={moduleSheetOpen}
        modules={VCLAIM_MODULES}
        selectedModuleId={activeModule.id}
        onSelectModule={handleSelectModule}
        onClose={() => setModuleSheetOpen(false)}
      />

      {/* Endpoint Selector Sheet */}
      <BpjsEndpointSheet
        open={endpointSheetOpen}
        activeModule={activeModule}
        selectedEndpointId={activeEndpoint.id}
        initialSearchAll={endpointSheetSearchAll}
        onSelectEndpoint={selectEndpoint}
        onClose={() => setEndpointSheetOpen(false)}
      />
    </div>
  );
};
