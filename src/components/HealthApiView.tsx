import React, { useMemo, useState } from 'react';
import LZString from 'lz-string';
import { TopBar } from './TopBar';
import { AppLogEntry, RecentTaskSummary, WorkKitSettings } from '../types';

interface HealthApiViewProps {
  onBack: () => void;
  settings: WorkKitSettings;
  onOpenSettings: () => void;
  onTaskStateChange: (running: boolean) => void;
  onAddLog: (module: AppLogEntry['module'], message: string, level?: AppLogEntry['level']) => void;
  onUpdateRecentTask: (summary: RecentTaskSummary) => void;
}

type ProviderTab = 'bpjs' | 'satusehat' | 'custom';

async function computeBpjsSignature(consId: string, secretKey: string, timestamp: string): Promise<string> {
  if (!consId || !secretKey) return '';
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

async function decryptBpjsInBrowser(
  consId: string,
  secretKey: string,
  timestamp: string,
  encryptedBase64: string
): Promise<string> {
  const keySeed = new TextEncoder().encode(`${consId}${secretKey}${timestamp}`);
  const hashBuffer = await crypto.subtle.digest('SHA-256', keySeed);
  const iv = new Uint8Array(hashBuffer.slice(0, 16));
  const aesKey = await crypto.subtle.importKey('raw', hashBuffer, { name: 'AES-CBC' }, false, ['decrypt']);

  const binaryStr = atob(encryptedBase64);
  const cipherBytes = new Uint8Array(binaryStr.length);
  for (let i = 0; i < binaryStr.length; i++) {
    cipherBytes[i] = binaryStr.charCodeAt(i);
  }

  const plainBuffer = await crypto.subtle.decrypt({ name: 'AES-CBC', iv }, aesKey, cipherBytes);
  return new TextDecoder().decode(plainBuffer);
}

export const HealthApiView: React.FC<HealthApiViewProps> = ({
  onBack,
  settings,
  onOpenSettings,
  onTaskStateChange,
  onAddLog,
  onUpdateRecentTask,
}) => {
  const [env, setEnv] = useState<'sandbox' | 'production'>('sandbox');
  const [provider, setProvider] = useState<ProviderTab>('bpjs');
  const [method, setMethod] = useState<'GET' | 'POST'>('GET');
  const [endpointPath, setEndpointPath] = useState('/Peserta/nik/3201012405900001/tglSEP/2026-12-10');
  const [consIdInput, setConsIdInput] = useState(() => settings.bpjs.consId || '29481');
  const [tglSepInput, setTglSepInput] = useState('2026-12-10');
  const [sending, setSending] = useState(false);
  const [statusBadge, setStatusBadge] = useState<string>('Ready');
  const [statusOk, setStatusOk] = useState<boolean | null>(null);
  const [copied, setCopied] = useState(false);
  const [responsePayload, setResponsePayload] = useState<unknown>({
    metaData: { code: '200', message: 'Ready to query' },
    info: 'Configure ConsID/SecretKey or SATUSEHAT token in Settings, then tap Send Request.',
  });

  const handleProviderChange = (next: ProviderTab) => {
    setProvider(next);
    if (next === 'bpjs') {
      setMethod('GET');
      setEndpointPath(`/Peserta/nik/3201012405900001/tglSEP/${tglSepInput}`);
    } else if (next === 'satusehat') {
      setMethod('GET');
      setEndpointPath('/Patient?identifier=https://fhir.kemkes.go.id/id/nik|3201012405900001');
    } else {
      setMethod('GET');
      setEndpointPath('https://jsonplaceholder.typicode.com/todos/1');
    }
  };

  const fullTargetUrl = useMemo(() => {
    if (endpointPath.startsWith('http://') || endpointPath.startsWith('https://')) {
      return endpointPath;
    }
    if (provider === 'bpjs') {
      const base =
        env === 'production'
          ? 'https://apijkn.bpjs-kesehatan.go.id/vclaim-rest'
          : settings.bpjs.baseUrl.replace(/\/$/, '');
      const normalizedPath = endpointPath.startsWith('/') ? endpointPath : `/${endpointPath}`;
      return `${base}${normalizedPath}`;
    }
    const ssBase =
      env === 'production'
        ? 'https://api-satusehat.kemkes.go.id/fhir-r4/v1'
        : settings.satuSehat.baseUrl.replace(/\/$/, '');
    const normalizedPath = endpointPath.startsWith('/') ? endpointPath : `/${endpointPath}`;
    return `${ssBase}${normalizedPath}`;
  }, [endpointPath, provider, env, settings.bpjs.baseUrl, settings.satuSehat.baseUrl]);

  const handleSendRequest = async () => {
    if (sending) return;
    setSending(true);
    onTaskStateChange(true);
    onUpdateRecentTask({ label: `${provider.toUpperCase()} API query`, status: 'running' });

    const ts = String(Math.floor(Date.now() / 1000));
    const effectiveConsId = consIdInput.trim() || settings.bpjs.consId;
    const headers: Record<string, string> = { Accept: 'application/json' };
    const apiBase = settings.apiBaseUrl ? settings.apiBaseUrl.replace(/\/$/, '') : '';

    try {
      if (provider === 'bpjs') {
        const sig = await computeBpjsSignature(effectiveConsId, settings.bpjs.secretKey, ts);
        if (effectiveConsId) headers['X-cons-id'] = effectiveConsId;
        headers['X-timestamp'] = ts;
        if (sig) headers['X-signature'] = sig;
        if (settings.bpjs.userKey) headers['user_key'] = settings.bpjs.userKey;
      } else if (provider === 'satusehat') {
        headers['Accept'] = 'application/fhir+json';
        if (settings.satuSehat.accessToken) {
          headers['Authorization'] = `Bearer ${settings.satuSehat.accessToken}`;
        }
      }

      let httpCode = 200;
      let elapsedMs = 0;
      let finalData: unknown = null;
      let usedProxy = false;

      // Try backend proxy first; safely ignore HTML SPA fallbacks in standalone APK
      try {
        const proxyResp = await fetch(`${apiBase}/api/health/proxy`, {
          method: 'POST',
          headers: { 'Content-Type': 'application/json' },
          body: JSON.stringify({
            url: fullTargetUrl,
            method,
            headers,
          }),
        });

        const proxyCt = proxyResp.headers.get('content-type') || '';
        if (proxyCt.includes('application/json')) {
          usedProxy = true;
          const payload = await proxyResp.json();
          httpCode = payload.status || proxyResp.status;
          elapsedMs = payload.elapsedMs ?? 0;
          finalData = payload.data ?? payload;
        }
      } catch {
        // Fallback to direct request below
      }

      // Direct client-side request fallback when running standalone in Capacitor APK
      if (!usedProxy) {
        const started = performance.now();
        const directResp = await fetch(fullTargetUrl, { method, headers });
        elapsedMs = Math.round(performance.now() - started);
        httpCode = directResp.status;
        const text = await directResp.text();
        try {
          finalData = JSON.parse(text);
        } catch {
          finalData = text;
        }
      }

      const elapsed = `${elapsedMs}ms`;
      const ok = httpCode >= 200 && httpCode < 300;
      setStatusOk(ok);
      setStatusBadge(`${httpCode} ${ok ? 'OK' : 'ERR'} • ${elapsed}`);

      if (
        provider === 'bpjs' &&
        finalData &&
        typeof finalData === 'object' &&
        typeof (finalData as { response?: unknown }).response === 'string' &&
        effectiveConsId &&
        settings.bpjs.secretKey
      ) {
        try {
          const decrypted = await decryptBpjsInBrowser(
            effectiveConsId,
            settings.bpjs.secretKey,
            ts,
            (finalData as { response: string }).response
          );
          const decompressed = LZString.decompressFromEncodedURIComponent(decrypted);
          try {
            finalData = {
              ...(finalData as Record<string, unknown>),
              decryptedResponse: decompressed ? JSON.parse(decompressed) : decrypted,
            };
          } catch {
            finalData = {
              ...(finalData as Record<string, unknown>),
              decryptedResponse: decompressed || decrypted,
            };
          }
        } catch {
          // Keep encrypted payload if key/timestamp doesn't match
        }
      }

      setResponsePayload(finalData);
      onAddLog('API Explorer', `${method} ${fullTargetUrl} -> ${httpCode} (${elapsed})`, ok ? 'success' : 'error');
      onUpdateRecentTask({
        label: `API ${httpCode}`,
        sizeLabel: elapsed,
        status: ok ? 'success' : 'error',
      });
    } catch (err) {
      const msg = err instanceof Error ? err.message : 'Request failed';
      setStatusOk(false);
      setStatusBadge('ERR • Failed');
      setResponsePayload({ error: msg, target: fullTargetUrl });
      onAddLog('API Explorer', msg, 'error');
      onUpdateRecentTask({ label: 'API request failed', status: 'error' });
    } finally {
      setSending(false);
      onTaskStateChange(false);
    }
  };

  const formattedJson = useMemo(() => {
    return typeof responsePayload === 'string'
      ? responsePayload
      : JSON.stringify(responsePayload, null, 2);
  }, [responsePayload]);

  const handleCopyJson = async () => {
    try {
      await navigator.clipboard.writeText(formattedJson);
      setCopied(true);
      setTimeout(() => setCopied(false), 1500);
    } catch {
      // Ignore clipboard failures
    }
  };

  return (
    <div className="min-h-screen max-w-[420px] mx-auto flex flex-col bg-light-surface dark:bg-dark-surface sm:border-x sm:border-light-outline-variant/60 dark:sm:border-dark-outline-variant/60 transition-colors duration-200">
      <TopBar
        title="API Explorer"
        onBack={onBack}
        rightSlot={
          <div
            className="inline-flex items-center p-0.5 rounded-full bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant"
            role="group"
            aria-label="Environment"
          >
            <button
              type="button"
              aria-pressed={env === 'sandbox'}
              onClick={() => setEnv('sandbox')}
              className={`px-gutter-sm py-0.5 rounded-full font-label text-label-sm transition-colors duration-100 ${
                env === 'sandbox'
                  ? 'bg-light-warning-container dark:bg-dark-warning-container text-light-on-warning-container dark:text-dark-on-warning-container'
                  : 'text-light-on-surface-variant dark:text-dark-on-surface-variant hover:text-light-on-surface dark:hover:text-dark-on-surface'
              }`}
            >
              Sandbox
            </button>
            <button
              type="button"
              aria-pressed={env === 'production'}
              onClick={() => setEnv('production')}
              className={`px-gutter-sm py-0.5 rounded-full font-label text-label-sm transition-colors duration-100 ${
                env === 'production'
                  ? 'bg-light-primary-container dark:bg-dark-primary-container text-light-on-primary-container dark:text-dark-on-primary-container'
                  : 'text-light-on-surface-variant dark:text-dark-on-surface-variant hover:text-light-on-surface dark:hover:text-dark-on-surface'
              }`}
            >
              Production
            </button>
          </div>
        }
      />

      <main className="flex-1 px-page-margin py-gutter-lg flex flex-col gap-gutter-lg">
        {/* Zone 1: Provider Selector & Endpoint Bar */}
        <section aria-label="Provider and endpoint" className="flex flex-col gap-gutter-md">
          <div
            role="tablist"
            aria-label="API Provider"
            className="grid grid-cols-3 gap-gutter-xs p-gutter-xs rounded bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant"
          >
            {(
              [
                { id: 'bpjs', label: 'BPJS' },
                { id: 'satusehat', label: 'SATUSEHAT' },
                { id: 'custom', label: 'Custom Endpoint' },
              ] as const
            ).map((tab) => {
              const selected = provider === tab.id;
              return (
                <button
                  key={tab.id}
                  type="button"
                  role="tab"
                  aria-selected={selected}
                  onClick={() => handleProviderChange(tab.id)}
                  className={`min-h-[36px] px-gutter-xs py-gutter-xs rounded-sm font-label text-label-sm truncate transition-colors duration-100 ${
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

          {/* Request Method + Endpoint Bar */}
          <div className="flex items-center gap-gutter-sm min-h-[44px] px-gutter-md rounded bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant dark:border-dark-outline-variant focus-within:border-light-primary dark:focus-within:border-dark-primary">
            <button
              type="button"
              onClick={() => setMethod((m) => (m === 'GET' ? 'POST' : 'GET'))}
              className="px-gutter-sm py-0.5 rounded-sm bg-light-secondary-container dark:bg-dark-secondary-container text-light-primary dark:text-dark-primary font-mono text-mono-sm shrink-0"
            >
              {method}
            </button>
            <input
              type="text"
              aria-label="Endpoint path"
              value={endpointPath}
              onChange={(e) => setEndpointPath(e.target.value)}
              className="w-full bg-transparent border-0 p-0 font-mono text-mono-md text-light-on-surface dark:text-dark-on-surface focus:ring-0 focus:outline-none"
            />
          </div>
        </section>

        {/* Zone 2: Parameter & Header Inputs */}
        <section aria-label="Parameters and headers" className="grid grid-cols-2 gap-gutter-sm">
          <label className="flex flex-col gap-gutter-xs">
            <div className="flex items-center justify-between">
              <span className="font-label text-label-sm uppercase text-light-on-surface-variant dark:text-dark-on-surface-variant">
                X-cons-id
              </span>
              <button
                type="button"
                onClick={onOpenSettings}
                className="font-mono text-[11px] text-light-primary dark:text-dark-primary hover:underline"
              >
                Keys
              </button>
            </div>
            <input
              type="text"
              value={consIdInput}
              onChange={(e) => setConsIdInput(e.target.value)}
              className="w-full min-h-[40px] px-gutter-sm py-gutter-xs rounded bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant dark:border-dark-outline-variant font-mono text-mono-sm text-light-on-surface dark:text-dark-on-surface focus:border-light-primary dark:focus:border-dark-primary focus:ring-1 focus:ring-light-primary dark:focus:ring-dark-primary focus:outline-none"
            />
          </label>
          <label className="flex flex-col gap-gutter-xs">
            <span className="font-label text-label-sm uppercase text-light-on-surface-variant dark:text-dark-on-surface-variant">
              tglSEP
            </span>
            <input
              type="text"
              value={tglSepInput}
              onChange={(e) => setTglSepInput(e.target.value)}
              className="w-full min-h-[40px] px-gutter-sm py-gutter-xs rounded bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant dark:border-dark-outline-variant font-mono text-mono-sm text-light-on-surface dark:text-dark-on-surface tabular-nums focus:border-light-primary dark:focus:border-dark-primary focus:ring-1 focus:ring-light-primary dark:focus:ring-dark-primary focus:outline-none"
            />
          </label>
        </section>

        {/* Send Request Button */}
        <button
          type="button"
          disabled={sending}
          onClick={handleSendRequest}
          className="w-full inline-flex items-center justify-center gap-gutter-sm min-h-[48px] px-gutter-lg py-gutter-md rounded bg-light-primary dark:bg-dark-primary text-light-on-primary dark:text-dark-on-primary font-label text-label-lg hover:opacity-90 active:opacity-80 disabled:opacity-40 focus-visible:outline focus-visible:outline-2 focus-visible:outline-light-primary dark:focus-visible:outline-dark-primary transition-colors duration-100"
        >
          <span className="material-symbols-outlined text-[20px]" aria-hidden="true">
            send
          </span>
          <span>{sending ? 'Sending...' : 'Send Request'}</span>
        </button>

        {/* Zone 3: Monospace Response Viewer Card */}
        <article className="flex-1 bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant dark:border-dark-outline-variant rounded-md p-gutter-md flex flex-col gap-gutter-sm">
          <header className="flex items-center justify-between gap-gutter-sm">
            <span
              className={`px-gutter-sm py-0.5 rounded-full font-mono text-mono-sm tabular-nums ${
                statusOk === false
                  ? 'bg-light-error-container dark:bg-dark-error-container text-light-on-error-container dark:text-dark-on-error-container'
                  : 'bg-light-success-container dark:bg-dark-success-container text-light-on-success-container dark:text-dark-on-success-container'
              }`}
            >
              {statusBadge}
            </span>
            <button
              type="button"
              onClick={handleCopyJson}
              className="inline-flex items-center gap-gutter-xs px-gutter-sm py-gutter-xs rounded-sm bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant text-light-primary dark:text-dark-primary font-label text-label-sm hover:bg-light-surface-container-high dark:hover:bg-dark-surface-container-high transition-colors duration-100"
            >
              <span className="material-symbols-outlined text-[15px]" aria-hidden="true">
                content_copy
              </span>
              <span>{copied ? 'Copied' : 'Copy JSON'}</span>
            </button>
          </header>

          <pre className="flex-1 max-h-72 bg-light-surface-container dark:bg-dark-surface-container-lowest border border-light-outline-variant dark:border-dark-outline-variant rounded p-gutter-md font-mono text-mono-sm text-light-on-surface dark:text-dark-on-surface overflow-auto leading-relaxed">
            <code>{formattedJson}</code>
          </pre>
        </article>
      </main>
    </div>
  );
};
