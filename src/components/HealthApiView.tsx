import React, { useEffect, useMemo, useState } from 'react';
import { Capacitor } from '@capacitor/core';
import LZString from 'lz-string';
import { TopBar } from './TopBar';
import { SatuSehatExplorer } from './SatuSehatExplorer';
import { BpjsExecuteResult, BpjsVclaimExplorer } from './BpjsVclaimExplorer';
import { JsonPrettyViewer } from './JsonPrettyViewer';
import { AppLogEntry, RecentTaskSummary, WorkKitSettings } from '../types';
import { VClaimEndpoint } from '../types/bpjsVclaim';
import { isNativeBridgeAvailable, nativeHttpRequest } from '../utils/nativeBridge';

export interface SatuSehatTokenResult {
  token: string | null;
  ok: boolean;
  httpCode: number;
  elapsedMs: number;
  data: unknown;
  targetUrl: string;
}

interface HealthApiViewProps {
  onBack: () => void;
  isDark?: boolean;
  onToggleTheme?: () => void;
  settings: WorkKitSettings;
  onUpdateSettings: (next: WorkKitSettings) => void;
  onOpenSettings: (ssEnv?: 'staging' | 'production', bpjsEnv?: 'dev' | 'production') => void;
  onTaskStateChange: (running: boolean) => void;
  onAddLog: (module: AppLogEntry['module'], message: string, level?: AppLogEntry['level']) => void;
  onUpdateRecentTask: (summary: RecentTaskSummary) => void;
}

type ProviderTab = 'satusehat' | 'bpjs' | 'custom';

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
  isDark,
  onToggleTheme,
  settings,
  onUpdateSettings,
  onOpenSettings,
  onTaskStateChange,
  onAddLog,
  onUpdateRecentTask,
}) => {
  const [env, setEnv] = useState<'sandbox' | 'production'>('production');
  const [provider, setProvider] = useState<ProviderTab>('satusehat');
  const [method, setMethod] = useState<'GET' | 'POST'>('GET');
  const [endpointPath, setEndpointPath] = useState('https://jsonplaceholder.typicode.com/todos/1');
  const [requestBody, setRequestBody] = useState('');
  const bpjsEnv: 'dev' | 'production' = env === 'production' ? 'production' : 'dev';
  const activeBpjs = settings.bpjs[bpjsEnv];
  const ssEnv: 'staging' | 'production' = env === 'production' ? 'production' : 'staging';
  const activeSatuSehat = settings.satuSehat[ssEnv];
  const [orgIdInput, setOrgIdInput] = useState(() => activeSatuSehat.organizationId || '');
  const [fetchingToken, setFetchingToken] = useState(false);
  const [sending, setSending] = useState(false);
  const [statusBadge, setStatusBadge] = useState<string>('Ready');
  const [statusOk, setStatusOk] = useState<boolean | null>(null);
  const [copied, setCopied] = useState(false);
  const [responsePayload, setResponsePayload] = useState<unknown>({
    metaData: { code: '200', message: 'Ready to query' },
    info: 'Configure BPJS or SATUSEHAT (Staging/Production) keys in Settings, then tap Send Request.',
  });

  useEffect(() => {
    setOrgIdInput(activeSatuSehat.organizationId || '');
  }, [ssEnv, activeSatuSehat.organizationId]);

  const handleProviderChange = (next: ProviderTab) => {
    setProvider(next);
    if (next === 'satusehat') {
      setMethod('GET');
      setEndpointPath('/Patient?identifier=https://fhir.kemkes.go.id/id/nik|3201012405900001');
    } else if (next === 'custom') {
      setMethod('GET');
      if (!endpointPath.startsWith('http://') && !endpointPath.startsWith('https://')) {
        setEndpointPath('https://jsonplaceholder.typicode.com/todos/1');
      }
    }
  };

  const effectiveOrgId = orgIdInput.trim() || activeSatuSehat.organizationId.trim();

  const resolvedEndpointPath = useMemo(() => {
    if (provider !== 'satusehat') return endpointPath;
    return endpointPath.replace(/\{\{org_id\}\}/gi, effectiveOrgId || '{org_id}');
  }, [endpointPath, provider, effectiveOrgId]);

  const bpjsActiveBaseUrl = useMemo(() => {
    const fallback =
      bpjsEnv === 'production'
        ? 'https://apijkn.bpjs-kesehatan.go.id/vclaim-rest'
        : 'https://apijkn-dev.bpjs-kesehatan.go.id/vclaim-rest-dev';
    return activeBpjs.baseUrl.trim().replace(/\/+$/, '') || fallback;
  }, [bpjsEnv, activeBpjs.baseUrl]);

  const fullTargetUrl = useMemo(() => {
    if (resolvedEndpointPath.startsWith('http://') || resolvedEndpointPath.startsWith('https://')) {
      return resolvedEndpointPath;
    }
    if (provider === 'bpjs') {
      const normalizedPath = resolvedEndpointPath.startsWith('/')
        ? resolvedEndpointPath
        : `/${resolvedEndpointPath}`;
      return `${bpjsActiveBaseUrl}${normalizedPath}`;
    }
    const ssBase = activeSatuSehat.baseUrl.trim().replace(/\/+$/, '');
    const normalizedPath = resolvedEndpointPath.startsWith('/')
      ? resolvedEndpointPath
      : `/${resolvedEndpointPath}`;
    return `${ssBase}${normalizedPath}`;
  }, [resolvedEndpointPath, provider, bpjsActiveBaseUrl, activeSatuSehat.baseUrl]);

  const executeProxiedOrDirect = async (
    targetUrl: string,
    reqMethod: string,
    reqHeaders: Record<string, string>,
    reqBody?: unknown
  ): Promise<{ httpCode: number; elapsedMs: number; finalData: unknown }> => {
    const apiBase = settings.apiBaseUrl ? settings.apiBaseUrl.trim().replace(/\/+$/, '') : '';
    const shouldTryProxy = !Capacitor.isNativePlatform() || Boolean(apiBase);
    let handled = false;
    let httpCode = 200;
    let elapsedMs = 0;
    let finalData: unknown = null;

    if (shouldTryProxy) {
      try {
        const proxyResp = await fetch(`${apiBase}/api/health/proxy`, {
          method: 'POST',
          headers: { 'Content-Type': 'application/json' },
          body: JSON.stringify({
            url: targetUrl,
            method: reqMethod,
            headers: reqHeaders,
            body: reqBody,
          }),
        });

        const proxyCt = proxyResp.headers.get('content-type') || '';
        if (proxyCt.includes('application/json')) {
          handled = true;
          const payload = await proxyResp.json();
          httpCode = payload.status || proxyResp.status;
          elapsedMs = payload.elapsedMs ?? 0;
          finalData = payload.data ?? payload;
        }
      } catch {
        // Fallback to native Android bridge or direct fetch below
      }
    }

    const serializedBody =
      reqMethod !== 'GET' && reqBody !== undefined
        ? typeof reqBody === 'string'
          ? reqBody
          : JSON.stringify(reqBody)
        : undefined;

    if (!handled && isNativeBridgeAvailable()) {
      const nativeRes = await nativeHttpRequest({
        url: targetUrl,
        method: reqMethod,
        headers: reqHeaders,
        body: serializedBody,
      });
      if (nativeRes) {
        handled = true;
        httpCode = nativeRes.status || (nativeRes.error ? 502 : 200);
        elapsedMs = nativeRes.elapsedMs;
        if (nativeRes.error) {
          finalData = { error: nativeRes.error, status: nativeRes.status, target: targetUrl };
        } else {
          const bodyStr = nativeRes.body ?? '';
          try {
            finalData = JSON.parse(bodyStr);
          } catch {
            finalData = bodyStr;
          }
        }
      }
    }

    if (!handled) {
      const started = performance.now();
      const directResp = await fetch(targetUrl, {
        method: reqMethod,
        headers: reqHeaders,
        body: serializedBody,
      });
      elapsedMs = Math.round(performance.now() - started);
      httpCode = directResp.status;
      const text = await directResp.text();
      try {
        finalData = JSON.parse(text);
      } catch {
        finalData = text;
      }
    }

    return { httpCode, elapsedMs, finalData };
  };

  const fetchSatuSehatToken = async (silent = false): Promise<SatuSehatTokenResult> => {
    const clientId = activeSatuSehat.clientId.trim();
    const clientSecret = activeSatuSehat.clientSecret.trim();
    const authBase = activeSatuSehat.authUrl
      .trim()
      .replace(/\/+$/, '')
      .replace(/\/accesstoken$/i, '');
    const tokenUrl = authBase
      ? `${authBase}/accesstoken?grant_type=client_credentials`
      : 'https://api-satusehat.kemkes.go.id/oauth2/v1/accesstoken?grant_type=client_credentials';

    const otherEnv: 'staging' | 'production' = ssEnv === 'production' ? 'staging' : 'production';
    const otherConfigured = Boolean(
      settings.satuSehat[otherEnv].clientId.trim() &&
        settings.satuSehat[otherEnv].clientSecret.trim()
    );

    if (!clientId || !clientSecret || !authBase) {
      const errData = {
        error: `Client ID, Client Secret, atau Auth URL untuk environment ${
          ssEnv === 'production' ? 'PRODUCTION' : 'STAGING'
        } belum lengkap.`,
        diagnostic: {
          environment: ssEnv,
          targetUrl: tokenUrl,
          clientIdPrefix: clientId ? `${clientId.slice(0, 8)}...` : '(kosong)',
          possibleCauses: [
            `Klik tombol Keys untuk mengisi kredensial SATUSEHAT ${
              ssEnv === 'production' ? 'Production' : 'Staging'
            }.`,
            ...(otherConfigured
              ? [
                  `Kredensial saat ini terdeteksi tersimpan di tab ${
                    otherEnv === 'staging' ? 'Staging' : 'Production'
                  }, bukan ${ssEnv === 'production' ? 'Production' : 'Staging'}.`,
                ]
              : []),
          ],
        },
      };
      if (!silent) {
        setStatusOk(false);
        setStatusBadge('Missing Keys');
        setResponsePayload(errData);
      }
      return {
        token: null,
        ok: false,
        httpCode: 400,
        elapsedMs: 0,
        data: errData,
        targetUrl: tokenUrl,
      };
    }

    setFetchingToken(true);
    if (!silent) {
      onTaskStateChange(true);
    }

    const formBody = `client_id=${encodeURIComponent(clientId)}&client_secret=${encodeURIComponent(
      clientSecret
    )}`;

    try {
      const { httpCode, elapsedMs, finalData } = await executeProxiedOrDirect(
        tokenUrl,
        'POST',
        {
          Accept: 'application/json',
          'Content-Type': 'application/x-www-form-urlencoded',
        },
        formBody
      );

      const tokenObj =
        finalData && typeof finalData === 'object'
          ? (finalData as { access_token?: string; expires_in?: string | number })
          : null;

      if (httpCode >= 200 && httpCode < 300 && tokenObj?.access_token) {
        const expiresInSec = Number(tokenObj.expires_in) || 3599;
        const expiresAt = Date.now() + expiresInSec * 1000;
        const nextSettings: WorkKitSettings = {
          ...settings,
          satuSehat: {
            ...settings.satuSehat,
            [ssEnv]: {
              ...activeSatuSehat,
              authUrl: authBase,
              clientId,
              clientSecret,
              organizationId: effectiveOrgId || activeSatuSehat.organizationId.trim(),
              accessToken: tokenObj.access_token,
              tokenExpiresAt: expiresAt,
            },
          },
        };
        onUpdateSettings(nextSettings);
        onAddLog(
          'API Explorer',
          `SATUSEHAT (${ssEnv}) token refreshed (${elapsedMs}ms)`,
          'success'
        );

        if (!silent) {
          setStatusOk(true);
          setStatusBadge(`${httpCode} TOKEN • ${elapsedMs}ms`);
          setResponsePayload(finalData);
        }
        return {
          token: tokenObj.access_token,
          ok: true,
          httpCode,
          elapsedMs,
          data: finalData,
          targetUrl: tokenUrl,
        };
      }

      const transportLabel =
        Capacitor.isNativePlatform() && !settings.apiBaseUrl.trim()
          ? 'native-android-http'
          : 'server-proxy-or-fetch';

      const diagnostic = {
        environment: ssEnv,
        targetUrl: tokenUrl,
        clientIdPrefix: `${clientId.slice(0, 8)}... (len ${clientId.length})`,
        secretLength: clientSecret.length,
        transport: transportLabel,
        ...(httpCode === 401
          ? {
              possibleCauses: [
                `Pastikan Client ID & Client Secret memang milik environment ${
                  ssEnv === 'production' ? 'PRODUCTION' : 'STAGING'
                } (kredensial Staging tidak berlaku di Production dan sebaliknya).`,
                'SATUSEHAT menerapkan penalti blokir sementara (~1 menit) setelah percobaan 401 — tunggu 60 detik sebelum mencoba Generate Token lagi.',
                'Periksa tidak ada spasi tambahan atau karakter terpotong saat copy-paste Client Secret.',
              ],
            }
          : {}),
      };

      const enrichedData =
        finalData && typeof finalData === 'object' && !Array.isArray(finalData)
          ? { ...(finalData as Record<string, unknown>), diagnostic }
          : {
              error: `HTTP ${httpCode} dari server OAuth2 SATUSEHAT`,
              rawResponse: finalData,
              diagnostic,
            };

      if (!silent) {
        setStatusOk(false);
        setStatusBadge(`${httpCode} ERR • ${elapsedMs}ms`);
        setResponsePayload(enrichedData);
      }
      onAddLog(
        'API Explorer',
        `SATUSEHAT (${ssEnv}) OAuth token failed (${httpCode})`,
        'error'
      );
      return {
        token: null,
        ok: false,
        httpCode,
        elapsedMs,
        data: enrichedData,
        targetUrl: tokenUrl,
      };
    } catch (err) {
      const msg = err instanceof Error ? err.message : 'OAuth token request failed';
      const errData = {
        error: msg,
        diagnostic: {
          environment: ssEnv,
          targetUrl: tokenUrl,
          clientIdPrefix: `${clientId.slice(0, 8)}...`,
        },
      };
      if (!silent) {
        setStatusOk(false);
        setStatusBadge('ERR • Token');
        setResponsePayload(errData);
      }
      onAddLog('API Explorer', msg, 'error');
      return {
        token: null,
        ok: false,
        httpCode: 502,
        elapsedMs: 0,
        data: errData,
        targetUrl: tokenUrl,
      };
    } finally {
      setFetchingToken(false);
      if (!silent) {
        onTaskStateChange(false);
      }
    }
  };

  const handleSendRequest = async () => {
    if (sending || fetchingToken) return;
    setSending(true);
    onTaskStateChange(true);
    onUpdateRecentTask({ label: `${provider.toUpperCase()} API query`, status: 'running' });

    const ts = String(Math.floor(Date.now() / 1000));
    const effectiveConsId = activeBpjs.consId;
    const headers: Record<string, string> = { Accept: 'application/json' };

    try {
      if (provider === 'bpjs') {
        const sig = await computeBpjsSignature(effectiveConsId, activeBpjs.secretKey, ts);
        if (effectiveConsId) headers['X-cons-id'] = effectiveConsId;
        headers['X-timestamp'] = ts;
        if (sig) headers['X-signature'] = sig;
        if (activeBpjs.userKey) headers['user_key'] = activeBpjs.userKey;
      } else if (provider === 'satusehat') {
        headers['Accept'] = 'application/fhir+json';
        if (method === 'POST') {
          headers['Content-Type'] = 'application/fhir+json';
        }
        let token = activeSatuSehat.accessToken;
        const isExpired =
          typeof activeSatuSehat.tokenExpiresAt === 'number' &&
          activeSatuSehat.tokenExpiresAt <= Date.now() + 15_000;
        if ((!token || isExpired) && activeSatuSehat.clientId && activeSatuSehat.clientSecret) {
          const tokenRes = await fetchSatuSehatToken(true);
          if (tokenRes.token) {
            token = tokenRes.token;
          }
        }
        if (token) {
          headers['Authorization'] = `Bearer ${token}`;
        }
      }

      if (provider !== 'satusehat' && method === 'POST') {
        headers['Content-Type'] = 'application/json';
      }

      let parsedPostBody: unknown = undefined;
      if (method === 'POST' && requestBody.trim()) {
        try {
          parsedPostBody = JSON.parse(requestBody);
        } catch {
          parsedPostBody = requestBody;
        }
      }

      const { httpCode, elapsedMs, finalData: rawFinalData } = await executeProxiedOrDirect(
        fullTargetUrl,
        method,
        headers,
        parsedPostBody
      );
      let finalData = rawFinalData;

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
        activeBpjs.secretKey
      ) {
        try {
          const decrypted = await decryptBpjsInBrowser(
            effectiveConsId,
            activeBpjs.secretKey,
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

  const executeSatuSehatRequest = async ({
    targetUrl,
    method: reqMethod,
    body,
    operationName,
  }: {
    targetUrl: string;
    method: string;
    body?: unknown;
    operationName: string;
  }): Promise<{ httpCode: number; elapsedMs: number; data: unknown }> => {
    setSending(true);
    onTaskStateChange(true);
    onUpdateRecentTask({ label: `SATUSEHAT · ${operationName}`, status: 'running' });

    const headers: Record<string, string> = {
      Accept: 'application/fhir+json',
    };
    if (reqMethod === 'PATCH') {
      headers['Content-Type'] = 'application/json-patch+json';
    } else if (['POST', 'PUT'].includes(reqMethod)) {
      headers['Content-Type'] = 'application/fhir+json';
    }

    try {
      let token = activeSatuSehat.accessToken;
      const isExpired =
        typeof activeSatuSehat.tokenExpiresAt === 'number' &&
        activeSatuSehat.tokenExpiresAt <= Date.now() + 15_000;
      if ((!token || isExpired) && activeSatuSehat.clientId && activeSatuSehat.clientSecret) {
        const tokenRes = await fetchSatuSehatToken(true);
        if (tokenRes.token) {
          token = tokenRes.token;
        }
      }
      if (token) {
        headers['Authorization'] = `Bearer ${token}`;
      }

      const { httpCode, elapsedMs, finalData } = await executeProxiedOrDirect(
        targetUrl,
        reqMethod,
        headers,
        body
      );

      const ok = httpCode >= 200 && httpCode < 300;
      onAddLog(
        'API Explorer',
        `${reqMethod} ${targetUrl} -> ${httpCode} (${elapsedMs}ms)`,
        ok ? 'success' : 'error'
      );
      onUpdateRecentTask({
        label: `SATUSEHAT ${httpCode}`,
        sizeLabel: `${elapsedMs}ms`,
        status: ok ? 'success' : 'error',
      });

      return { httpCode, elapsedMs, data: finalData };
    } catch (err) {
      const msg = err instanceof Error ? err.message : 'Request failed';
      onAddLog('API Explorer', msg, 'error');
      onUpdateRecentTask({ label: 'SATUSEHAT request failed', status: 'error' });
      return { httpCode: 502, elapsedMs: 0, data: { error: msg, target: targetUrl } };
    } finally {
      setSending(false);
      onTaskStateChange(false);
    }
  };

  const executeBpjsVclaimRequest = async ({
    endpoint,
    targetUrl,
    bodyString,
    overrideConsId,
    overrideUserKey,
    overrideTimestamp,
  }: {
    endpoint: VClaimEndpoint;
    targetUrl: string;
    bodyString?: string;
    overrideConsId?: string;
    overrideUserKey?: string;
    overrideTimestamp?: string;
  }): Promise<BpjsExecuteResult> => {
    setSending(true);
    onTaskStateChange(true);
    onUpdateRecentTask({ label: `VClaim · ${endpoint.title}`, status: 'running' });

    const ts = overrideTimestamp?.trim() || String(Math.floor(Date.now() / 1000));
    const effectiveConsId = overrideConsId?.trim() || activeBpjs.consId.trim();
    const effectiveSecretKey = activeBpjs.secretKey.trim();
    const effectiveUserKey = overrideUserKey?.trim() || activeBpjs.userKey.trim();

    const sig = await computeBpjsSignature(effectiveConsId, effectiveSecretKey, ts);
    const headers: Record<string, string> = {
      Accept: 'application/json',
      'X-timestamp': ts,
      'Content-Type':
        endpoint.method === 'GET'
          ? 'application/json; charset=utf-8'
          : 'Application/x-www-form-urlencoded',
    };
    if (effectiveConsId) headers['X-cons-id'] = effectiveConsId;
    if (sig) headers['X-signature'] = sig;
    if (effectiveUserKey) headers['user_key'] = effectiveUserKey;

    try {
      const { httpCode, elapsedMs, finalData } = await executeProxiedOrDirect(
        targetUrl,
        endpoint.method,
        headers,
        bodyString
      );

      const rawObj =
        finalData && typeof finalData === 'object' && !Array.isArray(finalData)
          ? (finalData as Record<string, unknown>)
          : null;
      const metaObj =
        (rawObj?.metaData as { code?: string; message?: string } | undefined) ??
        (rawObj?.metadata as { code?: string; message?: string } | undefined) ??
        null;

      let decryptedData: unknown = rawObj ? rawObj.response : finalData;
      let decryptStatus: BpjsExecuteResult['decryptStatus'] = 'plain';
      let decryptError: string | undefined = undefined;

      if (
        rawObj &&
        typeof rawObj.response === 'string' &&
        rawObj.response.trim().length > 0 &&
        effectiveConsId &&
        effectiveSecretKey
      ) {
        try {
          const decrypted = await decryptBpjsInBrowser(
            effectiveConsId,
            effectiveSecretKey,
            ts,
            rawObj.response
          );
          const decompressed = LZString.decompressFromEncodedURIComponent(decrypted);
          const candidateText = decompressed !== null && decompressed !== '' ? decompressed : decrypted;
          if (decompressed === null) {
            // Check if decrypted itself is already JSON or plain string
            try {
              decryptedData = JSON.parse(decrypted);
              decryptStatus = 'decrypted';
            } catch {
              decryptedData = rawObj.response;
              decryptStatus = 'decrypt-failed';
              decryptError = 'LZString decompressFromEncodedURIComponent mengembalikan null.';
            }
          } else {
            try {
              decryptedData = JSON.parse(candidateText);
            } catch {
              decryptedData = candidateText;
            }
            decryptStatus = 'decrypted';
          }
        } catch (err) {
          decryptStatus = 'decrypt-failed';
          decryptError = err instanceof Error ? err.message : 'Gagal mendekripsi response VClaim';
        }
      } else if (!rawObj || rawObj.error) {
        decryptStatus = 'none';
      }

      const ok = httpCode >= 200 && httpCode < 300;
      onAddLog(
        'API Explorer',
        `BPJS ${endpoint.method} ${targetUrl} -> ${httpCode} (${elapsedMs}ms)`,
        ok ? 'success' : 'error'
      );
      onUpdateRecentTask({
        label: `VClaim ${httpCode}`,
        sizeLabel: `${elapsedMs}ms`,
        status: ok ? 'success' : 'error',
      });

      return {
        httpCode,
        elapsedMs,
        rawData: finalData,
        decryptedData,
        metaData: metaObj,
        decryptStatus,
        decryptError,
        sentHeaders: headers,
        targetUrl,
      };
    } catch (err) {
      const msg = err instanceof Error ? err.message : 'VClaim request failed';
      onAddLog('API Explorer', msg, 'error');
      onUpdateRecentTask({ label: 'VClaim request failed', status: 'error' });
      return {
        httpCode: 502,
        elapsedMs: 0,
        rawData: { error: msg, target: targetUrl },
        decryptedData: null,
        metaData: null,
        decryptStatus: 'none',
        sentHeaders: headers,
        targetUrl,
      };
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

  const handleSendCustomRequest = async () => {
    if (sending || fetchingToken) return;
    setSending(true);
    onTaskStateChange(true);
    onUpdateRecentTask({ label: 'Custom API query', status: 'running' });

    const headers: Record<string, string> = { Accept: 'application/json' };
    if (method === 'POST') {
      headers['Content-Type'] = 'application/json';
    }

    try {
      let parsedPostBody: unknown = undefined;
      if (method === 'POST' && requestBody.trim()) {
        try {
          parsedPostBody = JSON.parse(requestBody);
        } catch {
          parsedPostBody = requestBody;
        }
      }

      const { httpCode, elapsedMs, finalData } = await executeProxiedOrDirect(
        fullTargetUrl,
        method,
        headers,
        parsedPostBody
      );
      const elapsed = `${elapsedMs}ms`;
      const ok = httpCode >= 200 && httpCode < 300;
      setStatusOk(ok);
      setStatusBadge(`${httpCode} ${ok ? 'OK' : 'ERR'} • ${elapsed}`);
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

  return (
    <div
      className={`min-h-screen ${
        provider === 'satusehat' || provider === 'bpjs'
          ? 'max-w-[480px] md:max-w-[920px] xl:max-w-[1180px]'
          : 'max-w-[460px]'
      } mx-auto flex flex-col bg-light-surface dark:bg-dark-surface sm:border-x sm:border-light-outline-variant/60 dark:sm:border-dark-outline-variant/60 transition-colors duration-200`}
    >
      <TopBar
        title={
          provider === 'satusehat'
            ? 'SATUSEHAT'
            : provider === 'bpjs'
            ? 'BPJS VClaim'
            : 'API Explorer'
        }
        onBack={onBack}
        isDark={isDark}
        onToggleTheme={onToggleTheme}
        rightSlot={
          <div
            className="inline-flex items-center p-0.5 rounded-full bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant"
            role="group"
            aria-label="Environment"
          >
            <button
              type="button"
              aria-pressed={env === 'production'}
              onClick={() => setEnv('production')}
              className={`min-h-[36px] px-gutter-sm rounded-full font-label text-label-sm transition-colors duration-100 ${
                env === 'production'
                  ? 'bg-light-primary-container dark:bg-dark-primary-container text-light-on-primary-container dark:text-dark-on-primary-container'
                  : 'text-light-on-surface-variant dark:text-dark-on-surface-variant hover:text-light-on-surface dark:hover:text-dark-on-surface'
              }`}
            >
              {provider === 'satusehat' || provider === 'bpjs' ? 'Prod' : 'Prod'}
            </button>
            <button
              type="button"
              aria-pressed={env === 'sandbox'}
              onClick={() => setEnv('sandbox')}
              className={`min-h-[36px] px-gutter-sm rounded-full font-label text-label-sm transition-colors duration-100 ${
                env === 'sandbox'
                  ? 'bg-light-warning-container dark:bg-dark-warning-container text-light-on-warning-container dark:text-dark-on-warning-container'
                  : 'text-light-on-surface-variant dark:text-dark-on-surface-variant hover:text-light-on-surface dark:hover:text-dark-on-surface'
              }`}
            >
              {provider === 'satusehat' ? 'Staging' : provider === 'bpjs' ? 'Dev' : 'Sandbox'}
            </button>
          </div>
        }
      />

      <main
        className={`flex-1 px-page-margin py-gutter-lg flex flex-col gap-gutter-lg ${
          provider !== 'custom' ? 'pb-24 lg:pb-gutter-lg' : ''
        }`}
      >
        {/* Provider Selector */}
        <div
          role="tablist"
          aria-label="API Provider"
          className="grid grid-cols-3 gap-gutter-xs p-1 rounded-md bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant max-w-[460px] w-full"
        >
          {(
            [
              { id: 'satusehat', label: 'SATUSEHAT' },
              { id: 'bpjs', label: 'BPJS' },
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
                className={`min-h-[40px] px-gutter-xs py-gutter-xs rounded font-label text-label-sm truncate transition-colors duration-100 ${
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

        {provider === 'satusehat' ? (
          <SatuSehatExplorer
            ssEnv={ssEnv}
            activeConfig={activeSatuSehat}
            otherEnvConfigured={Boolean(
              settings.satuSehat[ssEnv === 'production' ? 'staging' : 'production'].clientId.trim() &&
                settings.satuSehat[ssEnv === 'production' ? 'staging' : 'production'].clientSecret.trim()
            )}
            sending={sending}
            fetchingToken={fetchingToken}
            onFetchToken={fetchSatuSehatToken}
            onOpenSettings={() => onOpenSettings(ssEnv, bpjsEnv)}
            onExecuteRequest={executeSatuSehatRequest}
          />
        ) : provider === 'bpjs' ? (
          <BpjsVclaimExplorer
            env={env}
            baseUrl={bpjsActiveBaseUrl}
            consId={activeBpjs.consId}
            secretKey={activeBpjs.secretKey}
            userKey={activeBpjs.userKey}
            kodePpk={activeBpjs.kodePpk || '0301R001'}
            userWs={activeBpjs.userWs || 'Coba Ws'}
            sending={sending}
            onOpenSettings={() => onOpenSettings(ssEnv, bpjsEnv)}
            onComputePreviewSignature={computeBpjsSignature}
            onExecuteRequest={executeBpjsVclaimRequest}
          />
        ) : (
          <>
            {/* Custom Endpoint Flow */}
            <section aria-label="Custom endpoint" className="flex flex-col gap-gutter-md">
              <div className="flex items-center gap-gutter-sm min-h-[48px] px-gutter-md rounded-md bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant dark:border-dark-outline-variant focus-within:border-light-primary dark:focus-within:border-dark-primary">
                <button
                  type="button"
                  onClick={() => setMethod((m) => (m === 'GET' ? 'POST' : 'GET'))}
                  className="min-h-[32px] px-gutter-sm py-0.5 rounded-full bg-light-secondary-container dark:bg-dark-secondary-container text-light-on-secondary-container dark:text-dark-on-secondary-container font-mono text-mono-sm shrink-0"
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

              {method === 'POST' && (
                <textarea
                  aria-label="JSON request body"
                  placeholder='{"resourceType": "..."}'
                  rows={4}
                  value={requestBody}
                  onChange={(e) => setRequestBody(e.target.value)}
                  className="w-full p-gutter-md rounded-md bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant dark:border-dark-outline-variant font-mono text-mono-sm text-light-on-surface dark:text-dark-on-surface focus:border-light-primary dark:focus:border-dark-primary focus:outline-none"
                />
              )}
            </section>

            <button
              type="button"
              disabled={sending || fetchingToken}
              onClick={handleSendCustomRequest}
              className="w-full inline-flex items-center justify-center gap-gutter-sm min-h-[48px] px-gutter-lg py-gutter-md rounded-md bg-light-primary dark:bg-dark-primary text-light-on-primary dark:text-dark-on-primary font-label text-label-lg hover:opacity-90 active:scale-[0.99] disabled:opacity-40 focus-visible:outline focus-visible:outline-2 focus-visible:outline-light-primary dark:focus-visible:outline-dark-primary transition-all duration-100"
            >
              <span className="material-symbols-outlined text-[20px]" aria-hidden="true">
                send
              </span>
              <span>{sending ? 'Sending...' : 'Send Request'}</span>
            </button>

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
                  className="inline-flex items-center gap-gutter-xs min-h-[36px] px-gutter-sm py-gutter-xs rounded-md bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant text-light-primary dark:text-dark-primary font-label text-label-sm hover:border-light-primary dark:hover:border-dark-primary transition-colors duration-100"
                >
                  <span className="material-symbols-outlined text-[15px]" aria-hidden="true">
                    content_copy
                  </span>
                  <span>{copied ? 'Copied' : 'Copy JSON'}</span>
                </button>
              </header>

              <JsonPrettyViewer data={responsePayload} maxHeightClass="max-h-80" />
            </article>
          </>
        )}
      </main>
    </div>
  );
};
