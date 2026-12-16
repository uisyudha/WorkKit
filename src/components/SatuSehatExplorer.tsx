import React, { useEffect, useMemo, useRef, useState } from 'react';
import catalogData from '../data/satusehatCatalog.json';
import {
  SatuSehatCatalog,
  SatuSehatExampleItem,
  SatuSehatOperation,
  SessionVarsMap,
} from '../types/satusehat';
import { SatuSehatEnvConfig } from '../types';
import type { SatuSehatTokenResult } from './HealthApiView';
import { FhirFriendlyViewer } from './FhirFriendlyViewer';
import { JsonPrettyViewer } from './JsonPrettyViewer';
import {
  FHIR_GROUP_DEFINITIONS,
  FhirResourceGroup,
  FhirResourceSheet,
} from './FhirResourceSheet';

const CATALOG = catalogData as SatuSehatCatalog;

const RESOURCE_ENDPOINT_COUNTS: Record<string, number> = (() => {
  const counts: Record<string, number> = {};
  for (const op of CATALOG.operations) {
    counts[op.resource] = (counts[op.resource] || 0) + 1;
  }
  return counts;
})();

const FHIR_RESOURCE_GROUPS: FhirResourceGroup[] = (() => {
  const seen = new Set<string>();
  const groups: FhirResourceGroup[] = [];

  for (const def of FHIR_GROUP_DEFINITIONS) {
    const items = def.resources
      .filter((res) => (RESOURCE_ENDPOINT_COUNTS[res] || 0) > 0)
      .map((res) => {
        seen.add(res);
        return { name: res, endpoints: RESOURCE_ENDPOINT_COUNTS[res] };
      });
    if (items.length > 0) {
      groups.push({ category: def.category, items });
    }
  }

  const remaining = CATALOG.resources
    .filter((res) => !seen.has(res) && (RESOURCE_ENDPOINT_COUNTS[res] || 0) > 0)
    .map((res) => ({ name: res, endpoints: RESOURCE_ENDPOINT_COUNTS[res] }));
  if (remaining.length > 0) {
    groups.push({ category: 'Other Resources', items: remaining });
  }

  return groups;
})();

const TOTAL_FHIR_MODULES = FHIR_RESOURCE_GROUPS.reduce((sum, g) => sum + g.items.length, 0);

const IDENTIFIER_PREFIX_OPTIONS = [
  { label: 'NIK', prefix: 'https://fhir.kemkes.go.id/id/nik|' },
  { label: 'NIK Ibu', prefix: 'https://fhir.kemkes.go.id/id/nik-ibu|' },
  { label: 'Passport', prefix: 'https://fhir.kemkes.go.id/id/passport|' },
  { label: 'IHS', prefix: 'https://fhir.kemkes.go.id/id/ihs-number|' },
];

const SESSION_VARS_KEY = 'workkit_satusehat_vars_v1';

function loadSessionVars(): SessionVarsMap {
  try {
    const raw = localStorage.getItem(SESSION_VARS_KEY);
    if (!raw) return {};
    const parsed = JSON.parse(raw);
    return parsed && typeof parsed === 'object' ? (parsed as SessionVarsMap) : {};
  } catch {
    return {};
  }
}

function saveSessionVars(vars: SessionVarsMap): void {
  try {
    localStorage.setItem(SESSION_VARS_KEY, JSON.stringify(vars));
  } catch {
    // ignore storage quota
  }
}

interface QueryRowState {
  id: string;
  key: string;
  value: string;
  systemPrefix?: string;
  enabled: boolean;
  isCustom?: boolean;
}

interface QuickBodyField {
  path: string;
  label: string;
  value: string;
  inputType: 'text' | 'select' | 'date';
  options?: string[];
}

function getAtPath(obj: unknown, path: string): unknown {
  const parts = path.split('.');
  let cur: unknown = obj;
  for (const part of parts) {
    if (cur === null || cur === undefined || typeof cur !== 'object') return undefined;
    const arrMatch = /^([^\[]+)\[(\d+)\]$/.exec(part);
    if (arrMatch) {
      const rec = cur as Record<string, unknown>;
      const arr = rec[arrMatch[1]];
      if (!Array.isArray(arr)) return undefined;
      cur = arr[Number(arrMatch[2])];
    } else {
      cur = (cur as Record<string, unknown>)[part];
    }
  }
  return cur;
}

function setAtPath(obj: unknown, path: string, nextValue: unknown): unknown {
  const cloned = JSON.parse(JSON.stringify(obj));
  const parts = path.split('.');
  let cur: unknown = cloned;
  for (let i = 0; i < parts.length - 1; i++) {
    const part = parts[i];
    if (cur === null || cur === undefined || typeof cur !== 'object') return cloned;
    const arrMatch = /^([^\[]+)\[(\d+)\]$/.exec(part);
    if (arrMatch) {
      const rec = cur as Record<string, unknown>;
      const arr = rec[arrMatch[1]];
      if (!Array.isArray(arr)) return cloned;
      cur = arr[Number(arrMatch[2])];
    } else {
      cur = (cur as Record<string, unknown>)[part];
    }
  }
  const last = parts[parts.length - 1];
  const arrMatch = /^([^\[]+)\[(\d+)\]$/.exec(last);
  if (arrMatch && cur && typeof cur === 'object') {
    const rec = cur as Record<string, unknown>;
    const arr = rec[arrMatch[1]];
    if (Array.isArray(arr)) {
      arr[Number(arrMatch[2])] = nextValue;
    }
  } else if (cur && typeof cur === 'object') {
    (cur as Record<string, unknown>)[last] = nextValue;
  }
  return cloned;
}

const CANDIDATE_QUICK_PATHS: Array<{
  path: string;
  label: string;
  inputType?: 'text' | 'select' | 'date';
  options?: string[];
}> = [
  { path: 'id', label: 'Resource ID' },
  { path: 'identifier[0].value', label: 'Identifier / NIK / Kode' },
  { path: 'name[0].text', label: 'Nama Lengkap' },
  { path: 'name', label: 'Nama Resource' },
  { path: 'gender', label: 'Gender', inputType: 'select', options: ['female', 'male'] },
  { path: 'birthDate', label: 'Tanggal Lahir', inputType: 'date' },
  { path: 'status', label: 'Status' },
  { path: 'subject.reference', label: 'Subject (Patient Ref)' },
  { path: 'subject.display', label: 'Nama Pasien' },
  { path: 'patient.reference', label: 'Patient Ref' },
  { path: 'encounter.reference', label: 'Encounter Ref' },
  { path: 'participant[0].individual.reference', label: 'Practitioner Ref' },
  { path: 'participant[0].individual.display', label: 'Nama Dokter / Nakes' },
  { path: 'location[0].location.reference', label: 'Location Ref' },
  { path: 'serviceProvider.reference', label: 'Organization Ref' },
  { path: 'managingOrganization.reference', label: 'Managing Organization' },
  { path: 'period.start', label: 'Waktu Mulai (ISO)' },
  { path: 'period.end', label: 'Waktu Selesai (ISO)' },
  { path: 'effectiveDateTime', label: 'Waktu Pengukuran (ISO)' },
  { path: 'occurrenceDateTime', label: 'Waktu Kejadian (ISO)' },
  { path: 'code.coding[0].code', label: 'Kode Klinis' },
  { path: 'code.coding[0].display', label: 'Nama Kode Klinis' },
  { path: 'valueQuantity.value', label: 'Nilai Ukur' },
  { path: 'valueQuantity.unit', label: 'Satuan' },
];

function extractQuickBodyFields(bodyText: string): QuickBodyField[] {
  if (!bodyText.trim()) return [];
  try {
    const parsed = JSON.parse(bodyText);
    if (!parsed || typeof parsed !== 'object' || Array.isArray(parsed)) return [];
    const fields: QuickBodyField[] = [];
    for (const candidate of CANDIDATE_QUICK_PATHS) {
      const val = getAtPath(parsed, candidate.path);
      if (typeof val === 'string' || typeof val === 'number') {
        fields.push({
          path: candidate.path,
          label: candidate.label,
          value: String(val),
          inputType: candidate.inputType || 'text',
          options: candidate.options,
        });
      }
    }
    return fields;
  } catch {
    return [];
  }
}

export interface SatuSehatExplorerProps {
  ssEnv: 'staging' | 'production';
  activeConfig: SatuSehatEnvConfig;
  otherEnvConfigured?: boolean;
  sending: boolean;
  fetchingToken: boolean;
  onFetchToken: (silent?: boolean) => Promise<SatuSehatTokenResult>;
  onOpenSettings: () => void;
  onExecuteRequest: (params: {
    targetUrl: string;
    method: string;
    body?: unknown;
    operationName: string;
  }) => Promise<{ httpCode: number; elapsedMs: number; data: unknown }>;
}

export const SatuSehatExplorer: React.FC<SatuSehatExplorerProps> = ({
  ssEnv,
  activeConfig,
  otherEnvConfigured = false,
  sending,
  fetchingToken,
  onFetchToken,
  onOpenSettings,
  onExecuteRequest,
}) => {
  const [searchTerm, setSearchTerm] = useState('');
  const [selectedResource, setSelectedResource] = useState<string>('Patient');
  const [selectedOpId, setSelectedOpId] = useState<string>('005-patient-patient-bayi-search-nik-ibu');
  const [resourceSheetOpen, setResourceSheetOpen] = useState(false);

  const [sessionVars, setSessionVars] = useState<SessionVarsMap>(() => loadSessionVars());
  const [showVarsDrawer, setShowVarsDrawer] = useState(false);

  const [pathVarValues, setPathVarValues] = useState<Record<string, string>>({});
  const [queryRows, setQueryRows] = useState<QueryRowState[]>([]);
  const [bodyText, setBodyText] = useState('');
  const [bodyEditorMode, setBodyEditorMode] = useState<'quick' | 'raw'>('quick');

  const [responseTab, setResponseTab] = useState<'friendly' | 'json'>('friendly');
  const [mobileSectionTab, setMobileSectionTab] = useState<'params' | 'headers' | 'body' | 'response'>('params');
  const [responseStatusBadge, setResponseStatusBadge] = useState<string>('Contoh Koleksi · 200 OK');
  const [responseTone, setResponseTone] = useState<'success' | 'warning' | 'error'>('success');
  const [responseSource, setResponseSource] = useState<'example' | 'live'>('example');
  const [responseData, setResponseData] = useState<unknown>(null);
  const [selectedExampleIdx, setSelectedExampleIdx] = useState<number>(0);
  const [examplesCache, setExamplesCache] = useState<Record<string, SatuSehatExampleItem[]> | null>(
    null
  );
  const [loadingExample, setLoadingExample] = useState(false);
  const [copiedJson, setCopiedJson] = useState(false);
  const [copiedUrl, setCopiedUrl] = useState(false);
  const [varToast, setVarToast] = useState<string | null>(null);

  const examplesFetchRef = useRef<Promise<Record<string, SatuSehatExampleItem[]>> | null>(null);
  const resourcePickerBtnRef = useRef<HTMLButtonElement | null>(null);

  // Sync Org_id from Settings whenever it changes
  const effectiveVars = useMemo<SessionVarsMap>(() => {
    return {
      ...sessionVars,
      ...(activeConfig.organizationId.trim() ? { Org_id: activeConfig.organizationId.trim() } : {}),
    };
  }, [sessionVars, activeConfig.organizationId]);

  const resourceOps = useMemo(
    () => CATALOG.operations.filter((op) => op.resource === selectedResource),
    [selectedResource]
  );

  const groupedOps = useMemo(() => {
    const groups: Array<{ label: string; ops: SatuSehatOperation[] }> = [];
    const byName = new Map<string, SatuSehatOperation[]>();
    for (const op of resourceOps) {
      const key = op.subGroup || '';
      if (!byName.has(key)) {
        const arr: SatuSehatOperation[] = [];
        byName.set(key, arr);
        groups.push({ label: key, ops: arr });
      }
      byName.get(key)!.push(op);
    }
    return groups;
  }, [resourceOps]);

  const currentOp = useMemo<SatuSehatOperation>(() => {
    return (
      CATALOG.operations.find((op) => op.id === selectedOpId) ||
      resourceOps[0] ||
      CATALOG.operations[0]
    );
  }, [selectedOpId, resourceOps]);

  const searchResults = useMemo(() => {
    const q = searchTerm.trim().toLowerCase();
    if (!q) return [];
    return CATALOG.operations
      .filter(
        (op) =>
          op.name.toLowerCase().includes(q) ||
          op.resource.toLowerCase().includes(q) ||
          op.pathTemplate.toLowerCase().includes(q) ||
          op.method.toLowerCase() === q
      )
      .slice(0, 14);
  }, [searchTerm]);

  // Lazy-load Postman example responses from public/data/satusehatExamples.json
  const ensureExamplesLoaded = async (): Promise<Record<string, SatuSehatExampleItem[]>> => {
    if (examplesCache) return examplesCache;
    if (!examplesFetchRef.current) {
      setLoadingExample(true);
      examplesFetchRef.current = fetch('/data/satusehatExamples.json')
        .then((r) => (r.ok ? r.json() : {}))
        .then((json) => {
          const map = (json || {}) as Record<string, SatuSehatExampleItem[]>;
          setExamplesCache(map);
          return map;
        })
        .catch(() => ({}))
        .finally(() => setLoadingExample(false));
    }
    return examplesFetchRef.current;
  };

  const applyExampleForOp = async (op: SatuSehatOperation, exIndex = 0) => {
    if (op.exampleRefs.length === 0) {
      setResponseSource('example');
      setResponseTone('warning');
      setResponseStatusBadge('Belum ada contoh');
      setResponseData({
        info: `Endpoint "${op.name}" siap dikirim ke ${ssEnv === 'staging' ? 'Staging' : 'Production'}.`,
      });
      return;
    }
    const map = await ensureExamplesLoaded();
    const list = map[op.id] || [];
    const ex = list[exIndex] || list[0];
    if (!ex) return;
    setSelectedExampleIdx(ex.index);
    setResponseSource('example');
    const ok = ex.code >= 200 && ex.code < 300;
    setResponseTone(ok ? 'success' : 'error');
    setResponseStatusBadge(`Contoh Koleksi · ${ex.code} ${ex.status}`);
    setResponseData(ex.body);
  };

  // Initialize parameter inputs whenever operation changes
  useEffect(() => {
    const nextPathVars: Record<string, string> = {};
    for (const pv of currentOp.pathVars) {
      nextPathVars[pv.key] = pv.defaultValue;
    }
    setPathVarValues(nextPathVars);

    setQueryRows(
      currentOp.queryParams.map((qp, idx) => ({
        id: `${currentOp.id}-q-${idx}`,
        key: qp.key,
        value: qp.defaultValue,
        systemPrefix: qp.systemPrefix,
        enabled: qp.enabled,
      }))
    );

    setBodyText(currentOp.bodyTemplate || '');
    const quick = extractQuickBodyFields(currentOp.bodyTemplate || '');
    setBodyEditorMode(quick.length > 0 ? 'quick' : 'raw');

    setSelectedExampleIdx(0);
    void applyExampleForOp(currentOp, 0);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [currentOp.id]);

  const resolveVariables = (raw: string): string => {
    return raw.replace(/\{\{([^}]+)\}\}/g, (full, varName: string) => {
      const val = effectiveVars[varName];
      return val !== undefined && val !== '' ? val : full;
    });
  };

  const resolvedPath = useMemo(() => {
    if (currentOp.isExampleOnly) return '';
    let p = currentOp.pathTemplate;
    for (const pv of currentOp.pathVars) {
      const val = resolveVariables(pathVarValues[pv.key] ?? pv.defaultValue);
      p = p.replace(`:${pv.key}`, encodeURIComponent(val || `:${pv.key}`));
    }
    return resolveVariables(p);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [currentOp, pathVarValues, effectiveVars]);

  const resolvedQueryString = useMemo(() => {
    const active = queryRows.filter((r) => r.enabled && r.key.trim() !== '');
    if (active.length === 0) return '';
    const pairs = active.map((r) => {
      const fullVal = resolveVariables(`${r.systemPrefix || ''}${r.value}`);
      return `${r.key.trim()}=${fullVal}`;
    });
    return `?${pairs.join('&')}`;
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [queryRows, effectiveVars]);

  const fullTargetUrl = useMemo(() => {
    if (currentOp.isExampleOnly) return 'Contoh Response Dokumentasi (Offline)';
    const base = currentOp.isAuthEndpoint
      ? activeConfig.authUrl.trim().replace(/\/+$/, '').replace(/\/accesstoken$/i, '')
      : activeConfig.baseUrl.trim().replace(/\/+$/, '');
    return `${base}${resolvedPath}${resolvedQueryString}`;
  }, [currentOp, activeConfig.authUrl, activeConfig.baseUrl, resolvedPath, resolvedQueryString]);

  const previewRelativeUrl = useMemo(() => {
    if (currentOp.isExampleOnly) return 'Dokumentasi Error Response';
    const prefix = currentOp.isAuthEndpoint ? '{{auth_url}}' : '{{base_url}}';
    return `${prefix}${resolvedPath}${resolvedQueryString}`;
  }, [currentOp, resolvedPath, resolvedQueryString]);

  const quickBodyFields = useMemo(() => extractQuickBodyFields(bodyText), [bodyText]);

  const handleQuickBodyChange = (fieldPath: string, nextVal: string) => {
    try {
      const parsed = JSON.parse(bodyText);
      const updated = setAtPath(parsed, fieldPath, nextVal);
      setBodyText(JSON.stringify(updated, null, 2));
    } catch {
      // ignore if user left invalid JSON
    }
  };

  const handleApplyVarsToBody = () => {
    setBodyText((prev) => resolveVariables(prev));
  };

  const handleFormatBody = () => {
    try {
      const parsed = JSON.parse(bodyText);
      setBodyText(JSON.stringify(parsed, null, 2));
    } catch {
      // ignore invalid JSON
    }
  };

  const handleUpdateVar = (key: string, value: string) => {
    setSessionVars((prev) => {
      const next = { ...prev, [key]: value };
      saveSessionVars(next);
      return next;
    });
  };

  const handleCaptureVar = (varName: string, value: string) => {
    handleUpdateVar(varName, value);
    setVarToast(`{{${varName}}} diset ke ${value}`);
    setTimeout(() => setVarToast(null), 2400);
  };

  const handleSelectResource = (res: string) => {
    setSelectedResource(res);
    const first = CATALOG.operations.find((op) => op.resource === res);
    if (first) setSelectedOpId(first.id);
  };

  const handleAddQueryRow = () => {
    setQueryRows((prev) => [
      ...prev,
      {
        id: `custom-${Date.now()}`,
        key: '',
        value: '',
        enabled: true,
        isCustom: true,
      },
    ]);
  };

  const handleFetchTokenWithViewer = async () => {
    const res = await onFetchToken(false);
    setResponseSource('live');
    setResponseTone(res.ok ? 'success' : 'error');
    setResponseStatusBadge(
      `${res.httpCode} ${res.ok ? 'TOKEN READY' : 'ERR'} · ${res.elapsedMs}ms`
    );
    setResponseData(res.data);
    setMobileSectionTab('response');
  };

  const handleSend = async () => {
    if (currentOp.isExampleOnly) {
      await applyExampleForOp(currentOp, selectedExampleIdx);
      setMobileSectionTab('response');
      return;
    }

    if (currentOp.isAuthEndpoint) {
      await handleFetchTokenWithViewer();
      return;
    }

    let parsedBody: unknown = undefined;
    if (['POST', 'PUT', 'PATCH'].includes(currentOp.method) && bodyText.trim()) {
      const resolvedBodyStr = resolveVariables(bodyText);
      try {
        parsedBody = JSON.parse(resolvedBodyStr);
      } catch {
        parsedBody = resolvedBodyStr;
      }
    }

    const result = await onExecuteRequest({
      targetUrl: fullTargetUrl,
      method: currentOp.method,
      body: parsedBody,
      operationName: currentOp.name,
    });

    const ok = result.httpCode >= 200 && result.httpCode < 300;
    setResponseSource('live');
    setResponseTone(ok ? 'success' : 'error');
    setResponseStatusBadge(`${result.httpCode} ${ok ? 'OK' : 'ERR'} · ${result.elapsedMs}ms`);
    setResponseData(result.data);
    setMobileSectionTab('response');
  };

  const formattedJson = useMemo(() => {
    if (typeof responseData === 'string') return responseData;
    try {
      return JSON.stringify(responseData ?? {}, null, 2);
    } catch {
      return String(responseData);
    }
  }, [responseData]);

  const handleCopyJson = async () => {
    try {
      await navigator.clipboard.writeText(formattedJson);
      setCopiedJson(true);
      setTimeout(() => setCopiedJson(false), 1500);
    } catch {
      // ignore
    }
  };

  const handleCopyUrl = async () => {
    try {
      await navigator.clipboard.writeText(fullTargetUrl);
      setCopiedUrl(true);
      setTimeout(() => setCopiedUrl(false), 1500);
    } catch {
      // ignore
    }
  };

  const tokenActive = Boolean(
    activeConfig.accessToken &&
      (!activeConfig.tokenExpiresAt || activeConfig.tokenExpiresAt > Date.now() + 10_000)
  );

  const entryCountLabel = useMemo(() => {
    if (!responseData || typeof responseData !== 'object') return null;
    const obj = responseData as Record<string, unknown>;
    if (obj.resourceType === 'Bundle' && Array.isArray(obj.entry)) {
      return `${obj.entry.length} entry`;
    }
    if (typeof obj.resourceType === 'string') {
      return obj.resourceType;
    }
    return null;
  }, [responseData]);

  const methodColor = (method: string) => {
    switch (method) {
      case 'POST':
        return 'bg-light-success-container dark:bg-dark-success-container text-light-on-success-container dark:text-dark-on-success-container';
      case 'PUT':
      case 'PATCH':
        return 'bg-light-warning-container dark:bg-dark-warning-container text-light-on-warning-container dark:text-dark-on-warning-container';
      default:
        return 'bg-light-secondary-container dark:bg-dark-secondary-container text-light-primary dark:text-dark-primary';
    }
  };

  const unresolvedVars = useMemo(() => {
    return currentOp.templateVars.filter((v) => !effectiveVars[v]);
  }, [currentOp.templateVars, effectiveVars]);

  return (
    <div className="flex flex-col gap-gutter-lg">
      {/* Search + Auth Status Strip */}
      <div className="flex flex-col md:flex-row md:items-center justify-between gap-gutter-sm">
        <div className="relative flex-1">
          <span
            className="material-symbols-outlined text-[18px] text-light-on-surface-variant dark:text-dark-on-surface-variant absolute left-3 top-1/2 -translate-y-1/2 pointer-events-none"
            aria-hidden="true"
          >
            search
          </span>
          <input
            type="text"
            value={searchTerm}
            onChange={(e) => setSearchTerm(e.target.value)}
            placeholder="Cari 193 endpoint Postman (mis. nik ibu, encounter, ttv, vaksin)..."
            aria-label="Cari endpoint SATUSEHAT"
            className="w-full min-h-[44px] pl-9 pr-9 rounded-md bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant dark:border-dark-outline-variant font-body text-body-sm text-light-on-surface dark:text-dark-on-surface focus:border-light-primary dark:focus:border-dark-primary focus:outline-none"
          />
          {searchTerm && (
            <button
              type="button"
              onClick={() => setSearchTerm('')}
              aria-label="Hapus pencarian"
              className="w-8 h-8 inline-flex items-center justify-center rounded right-1.5 top-1/2 -translate-y-1/2 absolute text-light-on-surface-variant dark:text-dark-on-surface-variant hover:text-light-on-surface dark:hover:text-dark-on-surface"
            >
              <span className="material-symbols-outlined text-[18px]">close</span>
            </button>
          )}

          {searchResults.length > 0 && (
            <div className="absolute left-0 right-0 top-[48px] z-30 max-h-72 overflow-y-auto rounded-md bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant dark:border-dark-outline-variant shadow-lg divide-y divide-light-outline-variant/40 dark:divide-dark-outline-variant/40">
              {searchResults.map((op) => (
                <button
                  key={op.id}
                  type="button"
                  onClick={() => {
                    setSelectedResource(op.resource);
                    setSelectedOpId(op.id);
                    setSearchTerm('');
                  }}
                  className="w-full min-h-[44px] text-left px-gutter-md py-gutter-sm hover:bg-light-surface-container dark:hover:bg-dark-surface-container flex items-center justify-between gap-gutter-sm transition-colors"
                >
                  <div className="min-w-0">
                    <p className="font-body text-body-sm font-medium text-light-on-surface dark:text-dark-on-surface truncate">
                      {op.name}
                    </p>
                    <p className="font-mono text-[11px] text-light-on-surface-variant dark:text-dark-on-surface-variant truncate">
                      {op.resource} · {op.pathTemplate || 'Example'}
                    </p>
                  </div>
                  <span
                    className={`px-2 py-0.5 rounded-sm font-mono text-[11px] shrink-0 ${methodColor(
                      op.method
                    )}`}
                  >
                    {op.method}
                  </span>
                </button>
              ))}
            </div>
          )}
        </div>

        <div className="flex items-center justify-between md:justify-end gap-gutter-xs shrink-0">
          <button
            type="button"
            disabled={fetchingToken || sending}
            onClick={() => void handleFetchTokenWithViewer()}
            className="min-h-[40px] inline-flex items-center gap-1 px-2.5 py-1 rounded-md bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant dark:border-dark-outline-variant text-light-primary dark:text-dark-primary hover:border-light-primary dark:hover:border-dark-primary font-label text-[12px] whitespace-nowrap shrink-0 transition-colors disabled:opacity-50"
          >
            <span className="material-symbols-outlined text-[15px]" aria-hidden="true">
              sync
            </span>
            <span>{fetchingToken ? 'Mengambil...' : tokenActive ? 'Refresh Token' : 'Ambil Token'}</span>
          </button>

          <button
            type="button"
            onClick={() => setShowVarsDrawer((s) => !s)}
            className="min-h-[40px] inline-flex items-center gap-1 px-2.5 py-1 rounded-md bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant dark:border-dark-outline-variant text-light-on-surface-variant dark:text-dark-on-surface-variant hover:border-light-primary dark:hover:border-dark-primary font-label text-[12px] whitespace-nowrap shrink-0 transition-colors"
          >
            <span className="material-symbols-outlined text-[15px]" aria-hidden="true">
              tune
            </span>
            <span>Variabel</span>
          </button>

          <button
            type="button"
            onClick={onOpenSettings}
            className="min-h-[40px] inline-flex items-center gap-1 px-2.5 py-1 rounded-md bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant dark:border-dark-outline-variant text-light-primary dark:text-dark-primary hover:border-light-primary dark:hover:border-dark-primary font-label text-[12px] whitespace-nowrap shrink-0 transition-colors"
          >
            <span className="material-symbols-outlined text-[15px]" aria-hidden="true">
              key
            </span>
            <span>Keys</span>
          </button>
        </div>
      </div>

      {/* Collapsible Session Variables Drawer */}
      {showVarsDrawer && (
        <section
          aria-label="Variabel Sesi Postman"
          className="bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant dark:border-dark-outline-variant rounded-md p-gutter-md flex flex-col gap-gutter-sm"
        >
          <div className="flex items-center justify-between gap-2">
            <div>
              <h2 className="font-title text-title-md text-light-on-surface dark:text-dark-on-surface">
                Variabel Sesi ({'{{Org_id}}, {{Patient_id}}, {{Encounter_uuid}}'})
              </h2>
              <p className="font-body text-body-sm text-light-on-surface-variant dark:text-dark-on-surface-variant">
                Otomatis mengisi placeholder Postman di URL dan JSON body. Anda juga bisa menekan &quot;Pakai ID&quot; di hasil response.
              </p>
            </div>
            <button
              type="button"
              onClick={() => setShowVarsDrawer(false)}
              className="text-light-on-surface-variant dark:text-dark-on-surface-variant hover:text-light-on-surface dark:hover:text-dark-on-surface"
            >
              <span className="material-symbols-outlined text-[18px]">close</span>
            </button>
          </div>
          <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-3 gap-gutter-sm">
            {[
              { key: 'Org_id', label: 'Org_id (Organization ID)' },
              { key: 'Patient_id', label: 'Patient_id (IHS Pasien)' },
              { key: 'Practitioner_id', label: 'Practitioner_id (IHS Nakes)' },
              { key: 'Location_id', label: 'Location_id (UUID Lokasi)' },
              { key: 'Encounter_uuid', label: 'Encounter_uuid (UUID)' },
              { key: 'Account_id', label: 'Account_id' },
            ].map((item) => (
              <label key={item.key} className="flex flex-col gap-1">
                <span className="font-mono text-[11px] text-light-on-surface-variant dark:text-dark-on-surface-variant">
                  {item.label}
                </span>
                <input
                  type="text"
                  value={effectiveVars[item.key] || ''}
                  onChange={(e) => handleUpdateVar(item.key, e.target.value)}
                  placeholder={`{{${item.key}}}`}
                  className="w-full min-h-[36px] px-gutter-sm rounded bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant font-mono text-mono-sm text-light-on-surface dark:text-dark-on-surface focus:border-light-primary dark:focus:border-dark-primary focus:outline-none"
                />
              </label>
            ))}
          </div>
        </section>
      )}

      {/* Main Responsive Split: Left = Zone 1 & 2 Request Builder, Right = Zone 3 Dual-Mode Response Viewer */}
      <div className="grid grid-cols-1 lg:grid-cols-12 gap-gutter-lg items-start">
        {/* LEFT COLUMN: Zone 1 (FHIR Resource & Operation Picker) + Zone 2 (Parameters & Send) */}
        <div className="lg:col-span-5 flex flex-col gap-gutter-md">
          {/* Zone 1: FHIR Resource & Operation Picker */}
          <section aria-label="FHIR Resource selector" className="flex flex-col gap-gutter-sm">
            <div className="flex items-center justify-between gap-gutter-sm">
              <span className="font-label text-label-sm uppercase text-light-on-surface-variant dark:text-dark-on-surface-variant">
                FHIR R4 Resource
              </span>
              <span
                role="status"
                className={`inline-flex items-center gap-gutter-xs px-gutter-sm py-0.5 rounded-full font-label text-label-sm ${
                  tokenActive
                    ? 'bg-light-success-container dark:bg-dark-success-container text-light-on-success-container dark:text-dark-on-success-container'
                    : 'bg-light-warning-container dark:bg-dark-warning-container text-light-on-warning-container dark:text-dark-on-warning-container'
                }`}
              >
                <span
                  className={`w-1.5 h-1.5 rounded-full ${
                    tokenActive
                      ? 'bg-light-success dark:bg-dark-success'
                      : 'bg-light-warning dark:bg-dark-warning'
                  }`}
                  aria-hidden="true"
                />
                <span>{tokenActive ? 'OAuth2 Active' : 'OAuth2 Belum Aktif'}</span>
              </span>
            </div>

            {/* Full-Width Resource Selector Trigger */}
            <button
              ref={resourcePickerBtnRef}
              type="button"
              id="resource-picker-btn"
              aria-haspopup="dialog"
              aria-expanded={resourceSheetOpen}
              aria-controls="resource-sheet-modal"
              onClick={() => setResourceSheetOpen(true)}
              className="w-full min-h-[48px] px-gutter-md py-gutter-sm rounded-md bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant dark:border-dark-outline-variant hover:border-light-primary dark:hover:border-dark-primary focus-visible:outline focus-visible:outline-2 focus-visible:outline-light-primary dark:focus-visible:outline-dark-primary flex items-center justify-between gap-gutter-sm transition-colors duration-100"
            >
              <div className="flex items-center gap-gutter-sm min-w-0">
                <span className="w-9 h-9 rounded-md bg-light-primary-container dark:bg-dark-secondary-container text-light-primary dark:text-dark-primary flex items-center justify-center shrink-0">
                  <span className="material-symbols-outlined text-[18px]" aria-hidden="true">
                    folder_data
                  </span>
                </span>
                <span
                  id="selected-resource-name"
                  className="font-title text-title-md text-light-on-surface dark:text-dark-on-surface truncate"
                >
                  {selectedResource}
                </span>
              </div>
              <div className="flex items-center gap-gutter-sm shrink-0">
                <span
                  id="selected-resource-count"
                  className="inline-flex items-center px-gutter-sm py-1 rounded-full bg-light-secondary-container dark:bg-dark-secondary-container text-light-on-secondary-container dark:text-dark-on-secondary-container font-label text-label-sm tabular-nums"
                >
                  {resourceOps.length} {resourceOps.length === 1 ? 'endpoint' : 'endpoints'}
                </span>
                <span
                  className="material-symbols-outlined text-[20px] text-light-on-surface-variant dark:text-dark-on-surface-variant"
                  aria-hidden="true"
                >
                  expand_more
                </span>
              </div>
            </button>

            {/* Operation Selector + Endpoint Preview */}
            <div className="bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant dark:border-dark-outline-variant rounded-md p-gutter-md flex flex-col gap-gutter-sm">
              <div className="flex items-center justify-between gap-gutter-sm">
                <span
                  className={`px-gutter-sm py-0.5 rounded-full font-mono text-mono-sm shrink-0 ${methodColor(
                    currentOp.method
                  )}`}
                >
                  {currentOp.method}
                </span>
                <select
                  aria-label="Pilih operasi Postman"
                  value={currentOp.id}
                  onChange={(e) => setSelectedOpId(e.target.value)}
                  className="w-full min-h-[44px] bg-transparent border-0 p-0 font-title text-title-md text-light-on-surface dark:text-dark-on-surface focus:ring-0 focus:outline-none truncate"
                >
                  {groupedOps.map((grp) =>
                    grp.label ? (
                      <optgroup key={grp.label} label={grp.label}>
                        {grp.ops.map((op) => (
                          <option
                            key={op.id}
                            value={op.id}
                            className="bg-light-surface dark:bg-dark-surface-container"
                          >
                            [{op.method}] {op.name}
                          </option>
                        ))}
                      </optgroup>
                    ) : (
                      grp.ops.map((op) => (
                        <option
                          key={op.id}
                          value={op.id}
                          className="bg-light-surface dark:bg-dark-surface-container"
                        >
                          [{op.method}] {op.name}
                        </option>
                      ))
                    )
                  )}
                </select>
              </div>

              <div className="flex items-center justify-between gap-2 pt-1 border-t border-light-outline-variant/60 dark:border-dark-outline-variant/60">
                <p
                  title={fullTargetUrl}
                  className="font-mono text-mono-sm text-light-on-surface-variant dark:text-dark-on-surface-variant truncate"
                >
                  {previewRelativeUrl}
                </p>
                <button
                  type="button"
                  onClick={handleCopyUrl}
                  className="font-mono text-[11px] text-light-primary dark:text-dark-primary hover:underline whitespace-nowrap shrink-0"
                >
                  {copiedUrl ? 'Disalin' : 'Salin URL'}
                </button>
              </div>
            </div>
          </section>

          {/* Mobile Segmented Control 4 Tab: Params | Headers | Body | Response */}
          <div
            role="tablist"
            aria-label="Bagian permintaan FHIR"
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

          {/* Zone 2: Easy Parameter Input Card */}
          <section
            aria-label="Parameter Input"
            className={`${
              mobileSectionTab === 'params' ? 'flex' : 'hidden lg:flex'
            } bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant dark:border-dark-outline-variant rounded-md p-gutter-md flex-col gap-gutter-md`}
          >
            <div className="flex items-center justify-between gap-2">
              <span className="font-label text-label-sm uppercase text-light-on-surface-variant dark:text-dark-on-surface-variant">
                Parameters
              </span>
              <span className="font-body text-body-sm text-light-on-surface-variant dark:text-dark-on-surface-variant">
                Auto-formatted URI
              </span>
            </div>

            {/* Required Template Variables Inline Alert / Quick Fill */}
            {currentOp.templateVars.length > 0 && (
              <div className="rounded bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant p-gutter-sm flex flex-col gap-gutter-sm">
                <div className="flex items-center justify-between gap-2">
                  <span className="font-body text-[12px] font-medium text-light-on-surface dark:text-dark-on-surface">
                    Variabel Endpoint ({currentOp.templateVars.length})
                  </span>
                  {unresolvedVars.length > 0 && (
                    <span className="font-mono text-[11px] text-light-warning dark:text-dark-warning">
                      {unresolvedVars.length} belum diisi
                    </span>
                  )}
                </div>
                <div className="grid grid-cols-1 sm:grid-cols-2 gap-gutter-xs">
                  {currentOp.templateVars.slice(0, 6).map((varName) => (
                    <label key={varName} className="flex flex-col gap-0.5">
                      <span className="font-mono text-[11px] text-light-on-surface-variant dark:text-dark-on-surface-variant">
                        {`{{${varName}}}`}
                      </span>
                      <input
                        type="text"
                        value={effectiveVars[varName] || ''}
                        onChange={(e) => handleUpdateVar(varName, e.target.value)}
                        placeholder={varName}
                        className="w-full min-h-[34px] px-2 rounded bg-light-surface-container-low dark:bg-dark-surface-container-lowest border border-light-outline-variant dark:border-dark-outline-variant font-mono text-[12px] text-light-on-surface dark:text-dark-on-surface focus:border-light-primary dark:focus:border-dark-primary focus:outline-none"
                      />
                    </label>
                  ))}
                </div>
              </div>
            )}

            {/* Path Variables */}
            {currentOp.pathVars.length > 0 && (
              <div className="flex flex-col gap-gutter-sm">
                {currentOp.pathVars.map((pv) => (
                  <label key={pv.key} className="flex flex-col gap-gutter-xs">
                    <span className="font-body text-body-sm text-light-on-surface-variant dark:text-dark-on-surface-variant">
                      Path Variable (:{pv.key})
                    </span>
                    <input
                      type="text"
                      value={pathVarValues[pv.key] ?? pv.defaultValue}
                      onChange={(e) =>
                        setPathVarValues((prev) => ({ ...prev, [pv.key]: e.target.value }))
                      }
                      placeholder={`Masukkan ${pv.key}`}
                      className="w-full min-h-[40px] px-gutter-sm rounded bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant font-mono text-mono-sm text-light-on-surface dark:text-dark-on-surface focus:border-light-primary dark:focus:border-dark-primary focus:outline-none"
                    />
                  </label>
                ))}
              </div>
            )}

            {/* Query Parameters */}
            {queryRows.length > 0 && (
              <div className="flex flex-col gap-gutter-sm">
                {queryRows.map((row) => {
                  const isGender = row.key.toLowerCase() === 'gender';
                  const isDate =
                    row.key.toLowerCase() === 'birthdate' ||
                    row.key.toLowerCase() === 'date' ||
                    row.key.toLowerCase() === 'collected';
                  const isIdentifierWithKemkes =
                    row.key === 'identifier' &&
                    row.systemPrefix &&
                    row.systemPrefix.includes('fhir.kemkes.go.id/id/');

                  return (
                    <div key={row.id} className="flex flex-col gap-1.5">
                      <div className="flex items-center justify-between gap-2">
                        <label className="inline-flex items-center gap-2 cursor-pointer">
                          <input
                            type="checkbox"
                            checked={row.enabled}
                            onChange={(e) =>
                              setQueryRows((prev) =>
                                prev.map((r) =>
                                  r.id === row.id ? { ...r, enabled: e.target.checked } : r
                                )
                              )
                            }
                            className="rounded border-light-outline dark:border-dark-outline text-light-primary dark:text-dark-primary focus:ring-0"
                          />
                          {row.isCustom ? (
                            <input
                              type="text"
                              value={row.key}
                              placeholder="nama_param"
                              onChange={(e) =>
                                setQueryRows((prev) =>
                                  prev.map((r) =>
                                    r.id === row.id ? { ...r, key: e.target.value } : r
                                  )
                                )
                              }
                              className="w-32 px-1.5 py-0.5 rounded bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant font-mono text-[12px]"
                            />
                          ) : (
                            <span className="font-body text-body-sm text-light-on-surface-variant dark:text-dark-on-surface-variant">
                              {row.key === 'identifier' && row.systemPrefix?.includes('nik-ibu')
                                ? 'NIK Ibu (Identifier)'
                                : row.key === 'identifier' && row.systemPrefix?.includes('/nik|')
                                  ? 'NIK (Identifier)'
                                  : row.key.charAt(0).toUpperCase() + row.key.slice(1)}
                            </span>
                          )}
                        </label>

                        {row.isCustom && (
                          <button
                            type="button"
                            onClick={() =>
                              setQueryRows((prev) => prev.filter((r) => r.id !== row.id))
                            }
                            className="font-mono text-[11px] text-light-error dark:text-dark-error hover:underline"
                          >
                            Hapus
                          </button>
                        )}
                      </div>

                      {row.enabled && isGender ? (
                        <div className="grid grid-cols-2 gap-gutter-xs p-0.5 min-h-[40px] rounded bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant">
                          {(['female', 'male'] as const).map((g) => {
                            const active = row.value.toLowerCase() === g;
                            return (
                              <button
                                key={g}
                                type="button"
                                aria-pressed={active}
                                onClick={() =>
                                  setQueryRows((prev) =>
                                    prev.map((r) => (r.id === row.id ? { ...r, value: g } : r))
                                  )
                                }
                                className={`rounded-sm font-label text-label-sm transition-colors ${
                                  active
                                    ? 'bg-light-primary-container dark:bg-dark-primary-container text-light-on-primary-container dark:text-dark-on-primary-container'
                                    : 'text-light-on-surface-variant dark:text-dark-on-surface-variant'
                                }`}
                              >
                                {g === 'female' ? 'Female' : 'Male'}
                              </button>
                            );
                          })}
                        </div>
                      ) : row.enabled && isDate ? (
                        <div className="flex items-center gap-gutter-xs">
                          <input
                            type="text"
                            value={row.value}
                            placeholder="YYYY-MM-DD"
                            onChange={(e) =>
                              setQueryRows((prev) =>
                                prev.map((r) =>
                                  r.id === row.id ? { ...r, value: e.target.value } : r
                                )
                              )
                            }
                            className="flex-1 min-h-[40px] px-gutter-sm rounded bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant font-mono text-mono-sm text-light-on-surface dark:text-dark-on-surface tabular-nums focus:border-light-primary dark:focus:border-dark-primary focus:outline-none"
                          />
                          <input
                            type="date"
                            aria-label={`Pilih tanggal ${row.key}`}
                            value={/^\d{4}-\d{2}-\d{2}$/.test(row.value) ? row.value : ''}
                            onChange={(e) =>
                              setQueryRows((prev) =>
                                prev.map((r) =>
                                  r.id === row.id ? { ...r, value: e.target.value } : r
                                )
                              )
                            }
                            className="w-[42px] min-h-[40px] px-1.5 rounded bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant text-light-on-surface dark:text-dark-on-surface focus:border-light-primary dark:focus:border-dark-primary focus:outline-none"
                          />
                        </div>
                      ) : row.enabled && row.systemPrefix ? (
                        <div className="flex items-center gap-gutter-xs min-h-[40px] px-gutter-sm rounded bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant focus-within:border-light-primary dark:focus-within:border-dark-primary">
                          {isIdentifierWithKemkes ? (
                            <select
                              aria-label="Jenis Identifier"
                              value={row.systemPrefix}
                              onChange={(e) =>
                                setQueryRows((prev) =>
                                  prev.map((r) =>
                                    r.id === row.id ? { ...r, systemPrefix: e.target.value } : r
                                  )
                                )
                              }
                              className="px-1.5 py-0.5 rounded-sm bg-light-surface-container-low dark:bg-dark-surface-container-high border border-light-outline-variant dark:border-dark-outline-variant font-mono text-[11px] text-light-on-surface-variant dark:text-dark-on-surface-variant shrink-0 focus:outline-none"
                            >
                              {IDENTIFIER_PREFIX_OPTIONS.map((opt) => (
                                <option key={opt.prefix} value={opt.prefix}>
                                  {opt.label}|
                                </option>
                              ))}
                              {!IDENTIFIER_PREFIX_OPTIONS.some(
                                (o) => o.prefix === row.systemPrefix
                              ) && (
                                <option value={row.systemPrefix}>{row.systemPrefix}</option>
                              )}
                            </select>
                          ) : (
                            <span
                              title={row.systemPrefix}
                              className="max-w-[140px] truncate px-1.5 py-0.5 rounded-sm bg-light-surface-container-low dark:bg-dark-surface-container-high border border-light-outline-variant dark:border-dark-outline-variant font-mono text-[11px] text-light-on-surface-variant dark:text-dark-on-surface-variant shrink-0"
                            >
                              {row.systemPrefix.split('/').pop()}
                            </span>
                          )}
                          <input
                            type="text"
                            value={row.value}
                            onChange={(e) =>
                              setQueryRows((prev) =>
                                prev.map((r) =>
                                  r.id === row.id ? { ...r, value: e.target.value } : r
                                )
                              )
                            }
                            placeholder="Masukkan nilai..."
                            className="w-full bg-transparent border-0 p-0 font-mono text-mono-md text-light-on-surface dark:text-dark-on-surface tabular-nums focus:ring-0 focus:outline-none"
                          />
                        </div>
                      ) : row.enabled ? (
                        <input
                          type="text"
                          value={row.value}
                          onChange={(e) =>
                            setQueryRows((prev) =>
                              prev.map((r) =>
                                r.id === row.id ? { ...r, value: e.target.value } : r
                              )
                            )
                          }
                          placeholder={`Masukkan ${row.key || 'nilai'}...`}
                          className="w-full min-h-[40px] px-gutter-sm rounded bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant font-mono text-mono-sm text-light-on-surface dark:text-dark-on-surface focus:border-light-primary dark:focus:border-dark-primary focus:outline-none"
                        />
                      ) : null}
                    </div>
                  );
                })}
              </div>
            )}

            {!currentOp.isExampleOnly && !currentOp.isAuthEndpoint && (
              <div className="flex items-center justify-between pt-1">
                <button
                  type="button"
                  onClick={handleAddQueryRow}
                  className="inline-flex items-center gap-1 font-label text-[12px] text-light-primary dark:text-dark-primary hover:underline"
                >
                  <span className="material-symbols-outlined text-[15px]" aria-hidden="true">
                    add
                  </span>
                  <span>Tambah Parameter</span>
                </button>
              </div>
            )}

            {/* O-Auth2 Info */}
            {currentOp.isAuthEndpoint && (
              <div className="rounded bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant p-gutter-sm flex flex-col gap-1.5 text-body-sm">
                <div className="flex items-center justify-between gap-2">
                  <p className="font-medium text-light-on-surface dark:text-dark-on-surface">
                    Kredensial OAuth2 ({ssEnv === 'staging' ? 'Staging' : 'Production'})
                  </p>
                  <button
                    type="button"
                    onClick={onOpenSettings}
                    className="font-label text-[11px] text-light-primary dark:text-dark-primary hover:underline shrink-0"
                  >
                    Atur Keys
                  </button>
                </div>
                <p className="font-mono text-[11px] text-light-on-surface-variant dark:text-dark-on-surface-variant break-all">
                  Endpoint: {activeConfig.authUrl.trim().replace(/\/+$/, '').replace(/\/accesstoken$/i, '')}/accesstoken?grant_type=client_credentials
                </p>
                <p className="font-mono text-mono-sm text-light-on-surface-variant dark:text-dark-on-surface-variant">
                  Client ID:{' '}
                  {activeConfig.clientId.trim()
                    ? `${activeConfig.clientId.trim().slice(0, 12)}... (Secret: ${
                        activeConfig.clientSecret.trim() ? 'terisi' : 'kosong'
                      })`
                    : 'Belum diisi (klik Atur Keys)'}
                </p>
                {!activeConfig.clientId.trim() && otherEnvConfigured && (
                  <p className="font-body text-[12px] text-light-warning dark:text-dark-warning">
                    Kredensial saat ini terdeteksi hanya terisi di tab{' '}
                    {ssEnv === 'production' ? 'Staging' : 'Production'}. Buka Keys lalu isi tab{' '}
                    {ssEnv === 'production' ? 'Production' : 'Staging'}.
                  </p>
                )}
              </div>
            )}

            {currentOp.isExampleOnly && (
              <p className="font-body text-body-sm text-light-on-surface-variant dark:text-dark-on-surface-variant">
                Folder ini berisi contoh struktur response error resmi dari SATUSEHAT Postman Collection. Pilih salah satu skenario contoh di bawah untuk melihat format OperationOutcome.
              </p>
            )}

            {!currentOp.isExampleOnly &&
              !currentOp.isAuthEndpoint &&
              currentOp.pathVars.length === 0 &&
              queryRows.length === 0 &&
              currentOp.templateVars.length === 0 && (
                <p className="font-body text-body-sm text-light-on-surface-variant dark:text-dark-on-surface-variant">
                  Operasi ini tidak memerlukan parameter URL tambahan.
                </p>
              )}
          </section>

          {/* Mobile Headers & Session Variables Panel */}
          <section
            aria-label="Headers dan OAuth2 SATUSEHAT"
            className={`${
              mobileSectionTab === 'headers' ? 'flex' : 'hidden'
            } lg:hidden bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant dark:border-dark-outline-variant rounded-md p-gutter-md flex-col gap-gutter-md`}
          >
            <div className="flex items-center justify-between gap-2">
              <span className="font-label text-label-sm uppercase text-light-on-surface-variant dark:text-dark-on-surface-variant">
                Headers &amp; OAuth2
              </span>
              <button
                type="button"
                onClick={onOpenSettings}
                className="font-label text-[12px] text-light-primary dark:text-dark-primary hover:underline"
              >
                Atur Keys
              </button>
            </div>

            <div className="flex flex-col gap-1">
              <span className="font-body text-body-sm text-light-on-surface-variant dark:text-dark-on-surface-variant">
                Authorization (Bearer Token)
              </span>
              <div className="min-h-[44px] px-gutter-md py-2 rounded-md bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant flex items-center justify-between gap-2">
                <span className="font-mono text-mono-sm text-light-on-surface dark:text-dark-on-surface truncate">
                  {activeConfig.accessToken
                    ? `Bearer ${activeConfig.accessToken.slice(0, 22)}...`
                    : 'Belum ada token aktif'}
                </span>
                <button
                  type="button"
                  disabled={fetchingToken || sending}
                  onClick={() => void handleFetchTokenWithViewer()}
                  className="px-2.5 py-1 rounded bg-light-primary-container dark:bg-dark-primary-container text-light-on-primary-container dark:text-dark-on-primary-container font-label text-[11px] shrink-0"
                >
                  {fetchingToken ? '...' : tokenActive ? 'Refresh' : 'Ambil'}
                </button>
              </div>
            </div>

            <div className="flex flex-col gap-1">
              <span className="font-body text-body-sm text-light-on-surface-variant dark:text-dark-on-surface-variant">
                Content-Type / Accept
              </span>
              <div className="min-h-[44px] px-gutter-md flex items-center rounded-md bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant font-mono text-mono-sm text-light-on-surface dark:text-dark-on-surface">
                {currentOp.method === 'PATCH'
                  ? 'application/json-patch+json'
                  : 'application/fhir+json'}
              </div>
            </div>

            <div className="pt-gutter-sm border-t border-light-outline-variant dark:border-dark-outline-variant grid grid-cols-1 sm:grid-cols-2 gap-gutter-sm">
              {[
                { key: 'Org_id', label: 'Org_id' },
                { key: 'Patient_id', label: 'Patient_id' },
                { key: 'Practitioner_id', label: 'Practitioner_id' },
                { key: 'Location_id', label: 'Location_id' },
                { key: 'Encounter_uuid', label: 'Encounter_uuid' },
              ].map((item) => (
                <label key={item.key} className="flex flex-col gap-1">
                  <span className="font-mono text-[11px] text-light-on-surface-variant dark:text-dark-on-surface-variant">
                    {`{{${item.key}}}`}
                  </span>
                  <input
                    type="text"
                    value={effectiveVars[item.key] || ''}
                    onChange={(e) => handleUpdateVar(item.key, e.target.value)}
                    placeholder={`{{${item.key}}}`}
                    className="w-full min-h-[40px] px-gutter-sm rounded-md bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant font-mono text-mono-sm text-light-on-surface dark:text-dark-on-surface focus:border-light-primary dark:focus:border-dark-primary focus:outline-none"
                  />
                </label>
              ))}
            </div>
          </section>

          {/* Body Editor Card (Visible in Body tab on mobile, always visible for write methods on desktop) */}
          {['POST', 'PUT', 'PATCH'].includes(currentOp.method) && !currentOp.isAuthEndpoint ? (
            <section
              aria-label="Payload FHIR R4"
              className={`${
                mobileSectionTab === 'body' ? 'flex' : 'hidden lg:flex'
              } bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant dark:border-dark-outline-variant rounded-md p-gutter-md flex-col gap-gutter-sm`}
            >
              <div className="flex items-center justify-between gap-2">
                <span className="font-label text-label-sm uppercase text-light-on-surface-variant dark:text-dark-on-surface-variant">
                  Request Body
                </span>
                <div className="inline-flex items-center gap-1 p-0.5 rounded-md bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant">
                  <button
                    type="button"
                    onClick={() => setBodyEditorMode('quick')}
                    className={`min-h-[32px] px-2.5 py-0.5 rounded font-label text-[11px] whitespace-nowrap transition-colors ${
                      bodyEditorMode === 'quick'
                        ? 'bg-light-primary-container dark:bg-dark-primary-container text-light-on-primary-container dark:text-dark-on-primary-container'
                        : 'text-light-on-surface-variant dark:text-dark-on-surface-variant'
                    }`}
                  >
                    Form Cepat
                  </button>
                  <button
                    type="button"
                    onClick={() => setBodyEditorMode('raw')}
                    className={`min-h-[32px] px-2.5 py-0.5 rounded font-label text-[11px] whitespace-nowrap transition-colors ${
                      bodyEditorMode === 'raw'
                        ? 'bg-light-primary-container dark:bg-dark-primary-container text-light-on-primary-container dark:text-dark-on-primary-container'
                        : 'text-light-on-surface-variant dark:text-dark-on-surface-variant'
                    }`}
                  >
                    JSON Body
                  </button>
                </div>
              </div>

              {bodyEditorMode === 'quick' && quickBodyFields.length > 0 ? (
                <div className="grid grid-cols-1 sm:grid-cols-2 gap-gutter-sm">
                  {quickBodyFields.map((field) => (
                    <label key={field.path} className="flex flex-col gap-1">
                      <span className="font-body text-[12px] text-light-on-surface-variant dark:text-dark-on-surface-variant">
                        {field.label}
                      </span>
                      {field.inputType === 'select' && field.options ? (
                        <select
                          value={field.value}
                          onChange={(e) => handleQuickBodyChange(field.path, e.target.value)}
                          className="w-full min-h-[40px] px-2 rounded-md bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant font-mono text-mono-sm text-light-on-surface dark:text-dark-on-surface focus:border-light-primary dark:focus:border-dark-primary focus:outline-none"
                        >
                          {field.options.map((opt) => (
                            <option key={opt} value={opt}>
                              {opt}
                            </option>
                          ))}
                        </select>
                      ) : (
                        <input
                          type="text"
                          value={field.value}
                          onChange={(e) => handleQuickBodyChange(field.path, e.target.value)}
                          className="w-full min-h-[40px] px-2 rounded-md bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant font-mono text-mono-sm text-light-on-surface dark:text-dark-on-surface focus:border-light-primary dark:focus:border-dark-primary focus:outline-none"
                        />
                      )}
                    </label>
                  ))}
                </div>
              ) : (
                <div className="flex flex-col gap-1.5">
                  <div className="flex items-center justify-end gap-3">
                    {currentOp.templateVars.length > 0 && (
                      <button
                        type="button"
                        onClick={handleApplyVarsToBody}
                        className="font-mono text-[11px] text-light-primary dark:text-dark-primary hover:underline"
                      >
                        Isi Variabel
                      </button>
                    )}
                    <button
                      type="button"
                      onClick={handleFormatBody}
                      className="font-mono text-[11px] text-light-primary dark:text-dark-primary hover:underline"
                    >
                      Rapikan JSON
                    </button>
                    <button
                      type="button"
                      onClick={() => setBodyText(currentOp.bodyTemplate || '')}
                      className="font-mono text-[11px] text-light-on-surface-variant dark:text-dark-on-surface-variant hover:underline"
                    >
                      Reset
                    </button>
                  </div>
                  <textarea
                    aria-label="JSON Request Body"
                    rows={9}
                    value={bodyText}
                    onChange={(e) => setBodyText(e.target.value)}
                    className="w-full p-gutter-md rounded-md bg-light-surface-container dark:bg-dark-surface-container-lowest border border-light-outline-variant dark:border-dark-outline-variant font-mono text-mono-sm text-light-on-surface dark:text-dark-on-surface focus:border-light-primary dark:focus:border-dark-primary focus:outline-none"
                  />
                </div>
              )}
            </section>
          ) : (
            <section
              aria-label="Payload FHIR R4"
              className={`${
                mobileSectionTab === 'body' ? 'flex' : 'hidden'
              } lg:hidden bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant dark:border-dark-outline-variant rounded-md p-gutter-md flex-col gap-gutter-sm`}
            >
              <span className="font-body text-body-sm text-light-on-surface-variant dark:text-dark-on-surface-variant">
                Payload FHIR R4 (JSON)
              </span>
              <p className="p-gutter-md rounded-md bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant font-mono text-mono-sm text-light-on-surface-variant dark:text-dark-on-surface-variant">
                {currentOp.isAuthEndpoint
                  ? 'Permintaan OAuth2 mengirim client_id & client_secret sebagai application/x-www-form-urlencoded.'
                  : `Tidak ada body JSON untuk metode ${currentOp.method}.`}
              </p>
            </section>
          )}

          {/* Send Button + Postman Example Picker */}
          <div className="flex flex-col gap-gutter-sm">
            <button
              type="button"
              disabled={sending || fetchingToken}
              onClick={handleSend}
              className="hidden lg:inline-flex w-full items-center justify-center gap-gutter-sm min-h-[48px] px-gutter-lg py-gutter-md rounded-md bg-light-primary dark:bg-dark-primary text-light-on-primary dark:text-dark-on-primary font-label text-label-lg hover:opacity-90 active:opacity-80 disabled:opacity-40 focus-visible:outline focus-visible:outline-2 focus-visible:outline-light-primary dark:focus-visible:outline-dark-primary transition-colors duration-100"
            >
              <span className="material-symbols-outlined text-[20px]" aria-hidden="true">
                {currentOp.isExampleOnly ? 'visibility' : 'send'}
              </span>
              <span>
                {sending || fetchingToken
                  ? 'Mengirim...'
                  : currentOp.isExampleOnly
                    ? 'Tampilkan Contoh Error'
                    : currentOp.isAuthEndpoint
                      ? 'Generate OAuth2 Token'
                      : 'Send FHIR Request'}
              </span>
            </button>

            {currentOp.exampleRefs.length > 0 && (
              <div
                className={`${
                  mobileSectionTab === 'params' || mobileSectionTab === 'response'
                    ? 'flex'
                    : 'hidden lg:flex'
                } items-center justify-between gap-2 min-h-[44px] px-gutter-md py-2 rounded-md bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant dark:border-dark-outline-variant`}
              >
                <span className="font-body text-[12px] text-light-on-surface-variant dark:text-dark-on-surface-variant shrink-0">
                  Contoh Postman:
                </span>
                <select
                  aria-label="Pilih contoh response Postman"
                  value={selectedExampleIdx}
                  onChange={(e) => {
                    void applyExampleForOp(currentOp, Number(e.target.value));
                    setMobileSectionTab('response');
                  }}
                  className="w-full bg-transparent border-0 p-0 font-mono text-[12px] text-light-primary dark:text-dark-primary focus:ring-0 focus:outline-none truncate"
                >
                  {currentOp.exampleRefs.map((ex) => (
                    <option key={ex.index} value={ex.index} className="bg-light-surface dark:bg-dark-surface-container">
                      [{ex.code}] {ex.name}
                    </option>
                  ))}
                </select>
                {responseSource === 'live' && (
                  <button
                    type="button"
                    onClick={() => {
                      void applyExampleForOp(currentOp, selectedExampleIdx);
                      setMobileSectionTab('response');
                    }}
                    className="font-label text-[11px] text-light-primary dark:text-dark-primary hover:underline whitespace-nowrap shrink-0"
                  >
                    Preview
                  </button>
                )}
              </div>
            )}
          </div>
        </div>

        {/* RIGHT COLUMN: Zone 3 Dual-Mode Response Viewer */}
        <article
          className={`${
            mobileSectionTab === 'response' ? 'flex' : 'hidden lg:flex'
          } lg:col-span-7 bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant dark:border-dark-outline-variant rounded-md p-gutter-md flex-col gap-gutter-md`}
        >
          {/* Response Header: Status + Entry Count + Copy JSON */}
          <header className="flex flex-wrap items-center justify-between gap-gutter-sm">
            <div className="flex items-center gap-gutter-sm min-w-0">
              <span
                className={`px-gutter-sm py-1 rounded-full font-mono text-mono-sm tabular-nums ${
                  responseTone === 'error'
                    ? 'bg-light-error-container dark:bg-dark-error-container text-light-on-error-container dark:text-dark-on-error-container'
                    : responseTone === 'warning'
                      ? 'bg-light-warning-container dark:bg-dark-warning-container text-light-on-warning-container dark:text-dark-on-warning-container'
                      : 'bg-light-success-container dark:bg-dark-success-container text-light-on-success-container dark:text-dark-on-success-container'
                }`}
              >
                {responseStatusBadge}
              </span>
              {entryCountLabel && (
                <span className="font-mono text-mono-sm text-light-on-surface-variant dark:text-dark-on-surface-variant tabular-nums">
                  {entryCountLabel}
                </span>
              )}
            </div>

            <button
              type="button"
              onClick={handleCopyJson}
              className="inline-flex items-center gap-gutter-xs min-h-[40px] px-gutter-sm py-gutter-xs rounded-md bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant text-light-primary dark:text-dark-primary font-label text-label-sm hover:border-light-primary dark:hover:border-dark-primary whitespace-nowrap shrink-0 transition-colors"
            >
              <span className="material-symbols-outlined text-[16px]" aria-hidden="true">
                content_copy
              </span>
              <span>{copiedJson ? 'Copied' : 'Copy JSON'}</span>
            </button>
          </header>

          {varToast && (
            <div
              role="status"
              className="px-gutter-sm py-1.5 rounded-md bg-light-primary-container dark:bg-dark-primary-container/20 text-light-on-primary-container dark:text-dark-primary font-mono text-mono-sm"
            >
              {varToast}
            </div>
          )}

          {/* View Mode Tabs: Friendly View / Pretty JSON */}
          <div
            role="tablist"
            aria-label="Mode tampilan response"
            className="grid grid-cols-2 gap-gutter-xs p-1 rounded-md bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant"
          >
            <button
              type="button"
              role="tab"
              aria-selected={responseTab === 'friendly'}
              onClick={() => setResponseTab('friendly')}
              className={`min-h-[44px] px-gutter-sm py-gutter-xs rounded font-label text-label-sm whitespace-nowrap transition-colors ${
                responseTab === 'friendly'
                  ? 'bg-light-primary-container dark:bg-dark-primary-container text-light-on-primary-container dark:text-dark-on-primary-container'
                  : 'bg-transparent text-light-on-surface-variant dark:text-dark-on-surface-variant hover:text-light-on-surface dark:hover:text-dark-on-surface'
              }`}
            >
              Friendly View
            </button>
            <button
              type="button"
              role="tab"
              aria-selected={responseTab === 'json'}
              onClick={() => setResponseTab('json')}
              className={`min-h-[44px] px-gutter-sm py-gutter-xs rounded font-label text-label-sm whitespace-nowrap transition-colors ${
                responseTab === 'json'
                  ? 'bg-light-primary-container dark:bg-dark-primary-container text-light-on-primary-container dark:text-dark-on-primary-container'
                  : 'bg-transparent text-light-on-surface-variant dark:text-dark-on-surface-variant hover:text-light-on-surface dark:hover:text-dark-on-surface'
              }`}
            >
              Pretty JSON
            </button>
          </div>

          {loadingExample ? (
            <div className="p-gutter-xl text-center font-body text-body-sm text-light-on-surface-variant dark:text-dark-on-surface-variant">
              Memuat contoh response Postman...
            </div>
          ) : responseTab === 'friendly' ? (
            <FhirFriendlyViewer data={responseData} onUseVariable={handleCaptureVar} />
          ) : (
            <JsonPrettyViewer data={responseData} />
          )}
        </article>
      </div>

      {/* Mobile Thumb-Friendly Sticky Bottom Action */}
      <div className="lg:hidden sticky bottom-0 z-20 -mx-page-margin px-page-margin pt-3 pb-[max(0.75rem,env(safe-area-inset-bottom))] bg-light-surface-container-low/95 dark:bg-dark-surface-container-low/95 backdrop-blur-md border-t border-light-outline-variant dark:border-dark-outline-variant">
        <button
          type="button"
          disabled={sending || fetchingToken}
          onClick={handleSend}
          className="w-full inline-flex items-center justify-center gap-gutter-sm min-h-[48px] px-gutter-lg rounded-xl bg-light-primary dark:bg-dark-primary text-light-on-primary dark:text-dark-on-primary font-label text-label-lg hover:opacity-90 active:scale-[0.99] disabled:opacity-40 focus-visible:outline focus-visible:outline-2 focus-visible:outline-light-primary dark:focus-visible:outline-dark-primary transition-all duration-100"
        >
          <span className="material-symbols-outlined text-[20px]" aria-hidden="true">
            {currentOp.isExampleOnly ? 'visibility' : 'send'}
          </span>
          <span>
            {sending || fetchingToken
              ? 'Mengirim...'
              : currentOp.isExampleOnly
                ? 'Tampilkan Contoh Error'
                : currentOp.isAuthEndpoint
                  ? 'Generate OAuth2 Token'
                  : 'Send FHIR Request'}
          </span>
        </button>
      </div>

      {/* Bottom Sheet Modal: 35 FHIR R4 Modules */}
      <FhirResourceSheet
        open={resourceSheetOpen}
        groups={FHIR_RESOURCE_GROUPS}
        totalModules={TOTAL_FHIR_MODULES}
        selectedResource={selectedResource}
        onSelectResource={handleSelectResource}
        onClose={() => {
          setResourceSheetOpen(false);
          resourcePickerBtnRef.current?.focus();
        }}
      />
    </div>
  );
};
