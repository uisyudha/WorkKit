import React from 'react';

interface FhirFriendlyViewerProps {
  data: unknown;
  onUseVariable?: (varName: string, value: string) => void;
}

type FhirRecord = Record<string, unknown>;

interface SummaryField {
  label: string;
  value: string;
  mono?: boolean;
  highlight?: boolean;
}

interface ResourceSummary {
  resourceType: string;
  id?: string;
  title: string;
  subtitle?: string;
  statusLabel?: string;
  statusTone?: 'success' | 'warning' | 'error' | 'neutral';
  fields: SummaryField[];
  suggestedVarName?: string;
}

function asObj(val: unknown): FhirRecord | null {
  return val && typeof val === 'object' && !Array.isArray(val) ? (val as FhirRecord) : null;
}

function asArr(val: unknown): unknown[] {
  return Array.isArray(val) ? val : [];
}

function str(val: unknown): string {
  if (typeof val === 'string') return val;
  if (typeof val === 'number' || typeof val === 'boolean') return String(val);
  return '';
}

function formatCoding(codingObj: unknown): string {
  const c = asObj(codingObj);
  if (!c) return '';
  const code = str(c.code);
  const display = str(c.display);
  if (code && display) return `${code} · ${display}`;
  return display || code;
}

function formatCodeableConcept(ccVal: unknown): string {
  const cc = asObj(ccVal);
  if (!cc) return '';
  const text = str(cc.text);
  const codings = asArr(cc.coding).map(formatCoding).filter(Boolean);
  if (text && codings.length > 0 && !codings[0].includes(text)) {
    return `${text} (${codings[0]})`;
  }
  return codings[0] || text;
}

function formatHumanName(nameVal: unknown): string {
  const list = asArr(nameVal);
  const first = asObj(list[0]);
  if (!first) return '';
  if (str(first.text)) return str(first.text);
  const prefix = asArr(first.prefix).map(str).filter(Boolean).join(' ');
  const given = asArr(first.given).map(str).filter(Boolean).join(' ');
  const family = str(first.family);
  const suffix = asArr(first.suffix).map(str).filter(Boolean).join(' ');
  return [prefix, given, family, suffix].filter(Boolean).join(' ');
}

function formatReference(refVal: unknown): string {
  const ref = asObj(refVal);
  if (!ref) return '';
  const reference = str(ref.reference);
  const display = str(ref.display);
  if (display && reference) return `${display} (${reference})`;
  return display || reference;
}

function shortSystemName(system: string): string {
  if (!system) return 'ID';
  const last = system.split('/').filter(Boolean).pop() || system;
  return last;
}

function mapSuggestedVar(resourceType: string): string | undefined {
  const map: Record<string, string> = {
    Patient: 'Patient_id',
    Practitioner: 'Practitioner_id',
    Organization: 'Org_id',
    Location: 'Location_id',
    Encounter: 'Encounter_uuid',
    Condition: 'Condition_id',
    Observation: 'Observation_id',
    AllergyIntolerance: 'AllergyIntolerance_id',
    DiagnosticReport: 'DiagnosticReport_id',
    CarePlan: 'CarePlan_id',
    ServiceRequest: 'ServiceRequest_id',
    Coverage: 'Coverage_id',
    CoverageEligibilityRequest: 'CoverageEligibilityRequest_id',
    Account: 'Account_id',
    Claim: 'Claim_id',
    ClaimResponse: 'ClaimResponse_id',
    Invoice: 'Invoice_id',
    PaymentReconciliation: 'PaymentReconciliation_id',
  };
  return map[resourceType];
}

function summarizeResource(res: FhirRecord): ResourceSummary {
  const resourceType = str(res.resourceType) || 'Resource';
  const id = str(res.id) || undefined;
  const meta = asObj(res.meta);
  const lastUpdated = meta ? str(meta.lastUpdated).slice(0, 19).replace('T', ' ') : '';
  const identifiers = asArr(res.identifier)
    .map((item) => {
      const o = asObj(item);
      if (!o) return null;
      return {
        label: shortSystemName(str(o.system)),
        value: str(o.value),
      };
    })
    .filter((x): x is { label: string; value: string } => Boolean(x && x.value));

  const fields: SummaryField[] = [];
  if (id) {
    fields.push({
      label: resourceType === 'Patient' || resourceType === 'Practitioner' ? 'IHS Number / ID' : 'Resource ID',
      value: id,
      mono: true,
      highlight: true,
    });
  }

  let title = resourceType;
  let subtitle = '';
  let statusLabel = '';
  let statusTone: ResourceSummary['statusTone'] = 'neutral';

  if (typeof res.active === 'boolean') {
    statusLabel = res.active ? 'Active' : 'Inactive';
    statusTone = res.active ? 'success' : 'warning';
  } else if (str(res.status)) {
    statusLabel = str(res.status);
    const s = statusLabel.toLowerCase();
    if (['finished', 'final', 'completed', 'active', 'complete'].includes(s)) statusTone = 'success';
    else if (['arrived', 'in-progress', 'preliminary', 'draft'].includes(s)) statusTone = 'warning';
    else if (['cancelled', 'entered-in-error', 'stopped'].includes(s)) statusTone = 'error';
  }

  switch (resourceType) {
    case 'Patient':
    case 'Practitioner':
    case 'RelatedPerson': {
      title = formatHumanName(res.name) || id || resourceType;
      if (str(res.gender)) fields.push({ label: 'Gender', value: str(res.gender) });
      if (str(res.birthDate)) fields.push({ label: 'Birthdate', value: str(res.birthDate), mono: true });
      for (const ident of identifiers.slice(0, 3)) {
        fields.push({ label: ident.label.toUpperCase(), value: ident.value, mono: true });
      }
      const addr = asObj(asArr(res.address)[0]);
      if (addr && str(addr.city)) fields.push({ label: 'Kota', value: str(addr.city) });
      break;
    }

    case 'Organization': {
      title = str(res.name) || id || 'Organization';
      const typeLabel = formatCodeableConcept(asArr(res.type)[0]);
      if (typeLabel) subtitle = typeLabel;
      for (const ident of identifiers.slice(0, 2)) {
        fields.push({ label: ident.label, value: ident.value, mono: true });
      }
      if (formatReference(res.partOf)) {
        fields.push({ label: 'Part Of', value: formatReference(res.partOf) });
      }
      break;
    }

    case 'Location': {
      title = str(res.name) || id || 'Location';
      if (str(res.description)) subtitle = str(res.description);
      const phys = formatCodeableConcept(res.physicalType);
      if (phys) fields.push({ label: 'Tipe Fisik', value: phys });
      if (formatReference(res.managingOrganization)) {
        fields.push({ label: 'Organisasi', value: formatReference(res.managingOrganization) });
      }
      for (const ident of identifiers.slice(0, 2)) {
        fields.push({ label: ident.label, value: ident.value, mono: true });
      }
      break;
    }

    case 'Encounter': {
      const cls = formatCoding(res.class);
      title = formatReference(res.subject) || `Encounter ${id || ''}`;
      subtitle = cls || 'Kunjungan';
      const period = asObj(res.period);
      if (period && str(period.start)) {
        fields.push({ label: 'Mulai', value: str(period.start), mono: true });
      }
      if (period && str(period.end)) {
        fields.push({ label: 'Selesai', value: str(period.end), mono: true });
      }
      const part0 = asObj(asArr(res.participant)[0]);
      if (part0 && formatReference(part0.individual)) {
        fields.push({ label: 'Dokter / Nakes', value: formatReference(part0.individual) });
      }
      const loc0 = asObj(asArr(res.location)[0]);
      if (loc0 && formatReference(loc0.location)) {
        fields.push({ label: 'Lokasi', value: formatReference(loc0.location) });
      }
      break;
    }

    case 'Condition': {
      title = formatCodeableConcept(res.code) || 'Condition';
      subtitle = formatCodeableConcept(res.clinicalStatus) || '';
      if (formatReference(res.subject)) {
        fields.push({ label: 'Pasien', value: formatReference(res.subject) });
      }
      if (formatReference(res.encounter)) {
        fields.push({ label: 'Encounter', value: formatReference(res.encounter), mono: true });
      }
      if (str(res.onsetDateTime)) {
        fields.push({ label: 'Onset', value: str(res.onsetDateTime), mono: true });
      }
      break;
    }

    case 'Observation': {
      title = formatCodeableConcept(res.code) || 'Observation';
      const vq = asObj(res.valueQuantity);
      if (vq) {
        const valText = `${str(vq.value)} ${str(vq.unit || vq.code)}`.trim();
        fields.push({ label: 'Hasil Ukur', value: valText, mono: true, highlight: true });
      } else if (formatCodeableConcept(res.valueCodeableConcept)) {
        fields.push({ label: 'Hasil', value: formatCodeableConcept(res.valueCodeableConcept) });
      } else if (str(res.valueString)) {
        fields.push({ label: 'Hasil', value: str(res.valueString) });
      }
      if (formatReference(res.subject)) {
        fields.push({ label: 'Pasien', value: formatReference(res.subject) });
      }
      if (str(res.effectiveDateTime)) {
        fields.push({ label: 'Waktu Ukur', value: str(res.effectiveDateTime), mono: true });
      }
      break;
    }

    case 'Immunization': {
      title = formatCodeableConcept(res.vaccineCode) || 'Immunization';
      if (str(res.occurrenceDateTime)) {
        fields.push({ label: 'Tanggal Vaksin', value: str(res.occurrenceDateTime), mono: true });
      }
      if (str(res.lotNumber)) {
        fields.push({ label: 'Lot Number', value: str(res.lotNumber), mono: true });
      }
      if (formatReference(res.patient)) {
        fields.push({ label: 'Pasien', value: formatReference(res.patient) });
      }
      break;
    }

    case 'Medication':
    case 'MedicationRequest':
    case 'MedicationDispense': {
      title =
        formatCodeableConcept(res.code) ||
        formatCodeableConcept(res.medicationCodeableConcept) ||
        formatReference(res.medicationReference) ||
        resourceType;
      if (formatReference(res.subject)) {
        fields.push({ label: 'Pasien', value: formatReference(res.subject) });
      }
      if (formatReference(res.requester)) {
        fields.push({ label: 'Peresep', value: formatReference(res.requester) });
      }
      if (str(res.authoredOn)) {
        fields.push({ label: 'Tanggal Resep', value: str(res.authoredOn), mono: true });
      }
      break;
    }

    case 'OperationOutcome': {
      const issues = asArr(res.issue).map(asObj).filter((x): x is FhirRecord => Boolean(x));
      const first = issues[0];
      title = first ? str(first.code) || 'OperationOutcome' : 'OperationOutcome';
      statusLabel = first ? str(first.severity) : 'info';
      statusTone =
        statusLabel === 'error' || statusLabel === 'fatal'
          ? 'error'
          : statusLabel === 'warning'
            ? 'warning'
            : 'neutral';
      issues.forEach((iss, i) => {
        const detailObj = asObj(iss.details);
        const msg = str(iss.diagnostics) || (detailObj ? str(detailObj.text) : '') || str(iss.code);
        if (msg) {
          fields.push({
            label: `Issue ${i + 1} (${str(iss.severity) || 'info'})`,
            value: msg,
          });
        }
      });
      break;
    }

    default: {
      title =
        str(res.name) ||
        str(res.title) ||
        formatCodeableConcept(res.code) ||
        formatCodeableConcept(res.type) ||
        formatReference(res.subject) ||
        formatReference(res.patient) ||
        resourceType;
      if (formatReference(res.subject) && title !== formatReference(res.subject)) {
        fields.push({ label: 'Subject', value: formatReference(res.subject) });
      }
      if (formatReference(res.patient) && title !== formatReference(res.patient)) {
        fields.push({ label: 'Patient', value: formatReference(res.patient) });
      }
      if (formatReference(res.encounter)) {
        fields.push({ label: 'Encounter', value: formatReference(res.encounter), mono: true });
      }
      for (const ident of identifiers.slice(0, 2)) {
        fields.push({ label: ident.label, value: ident.value, mono: true });
      }
      break;
    }
  }

  if (lastUpdated) {
    fields.push({ label: 'Last Updated', value: `${lastUpdated} UTC`, mono: true });
  }

  return {
    resourceType,
    id,
    title,
    subtitle,
    statusLabel,
    statusTone,
    fields,
    suggestedVarName: id ? mapSuggestedVar(resourceType) : undefined,
  };
}

function statusClass(tone: ResourceSummary['statusTone']): string {
  switch (tone) {
    case 'success':
      return 'text-light-success dark:text-dark-success';
    case 'warning':
      return 'text-light-warning dark:text-dark-warning';
    case 'error':
      return 'text-light-error dark:text-dark-error';
    default:
      return 'text-light-on-surface-variant dark:text-dark-on-surface-variant';
  }
}

export const FhirFriendlyViewer: React.FC<FhirFriendlyViewerProps> = ({ data, onUseVariable }) => {
  const obj = asObj(data);

  if (!obj) {
    return (
      <div className="rounded bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant p-gutter-md font-mono text-mono-sm text-light-on-surface dark:text-dark-on-surface whitespace-pre-wrap">
        {typeof data === 'string' ? data : JSON.stringify(data, null, 2)}
      </div>
    );
  }

  // OAuth2 Token response
  if (typeof obj.access_token === 'string') {
    const expiresMin = obj.expires_in ? Math.round(Number(obj.expires_in) / 60) : null;
    return (
      <div className="rounded bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant p-gutter-md flex flex-col gap-gutter-md">
        <div className="flex items-start justify-between gap-gutter-sm">
          <div className="min-w-0">
            <p className="font-body text-body-sm text-light-on-surface-variant dark:text-dark-on-surface-variant">
              OAuth2 Access Token
            </p>
            <h3 className="font-title text-title-md text-light-on-surface dark:text-dark-on-surface truncate">
              {str(obj.organization_name) || str(obj.application_name) || 'SATUSEHAT Token Active'}
            </h3>
          </div>
          <span className="font-label text-label-sm text-light-success dark:text-dark-success shrink-0">
            {str(obj.status) || 'Approved'}
          </span>
        </div>

        <div className="grid grid-cols-2 gap-gutter-md pt-gutter-sm border-t border-light-outline-variant dark:border-dark-outline-variant">
          <div className="flex flex-col gap-0.5 col-span-2">
            <span className="font-body text-body-sm text-light-on-surface-variant dark:text-dark-on-surface-variant">
              Token Preview
            </span>
            <span className="font-mono text-mono-sm text-light-primary dark:text-dark-primary break-all">
              {obj.access_token.slice(0, 36)}...
            </span>
          </div>
          {expiresMin !== null && (
            <div className="flex flex-col gap-0.5">
              <span className="font-body text-body-sm text-light-on-surface-variant dark:text-dark-on-surface-variant">
                Masa Berlaku
              </span>
              <span className="font-mono text-mono-sm text-light-on-surface dark:text-dark-on-surface tabular-nums">
                {expiresMin} menit ({str(obj.expires_in)}s)
              </span>
            </div>
          )}
          {str(obj.client_id) && (
            <div className="flex flex-col gap-0.5">
              <span className="font-body text-body-sm text-light-on-surface-variant dark:text-dark-on-surface-variant">
                Client ID
              </span>
              <span className="font-mono text-mono-sm text-light-on-surface dark:text-dark-on-surface truncate">
                {str(obj.client_id)}
              </span>
            </div>
          )}
        </div>
      </div>
    );
  }

  // Generic / OAuth2 / Gateway error wrapper
  const faultObj = asObj(obj.fault);
  const faultDetail = faultObj ? asObj(faultObj.detail) : null;
  const diagnosticObj = asObj(obj.diagnostic);
  const hasOAuthOrGenericError =
    !obj.resourceType &&
    (typeof obj.error === 'string' ||
      typeof obj.Error === 'string' ||
      typeof obj.ErrorCode === 'string' ||
      Boolean(faultObj));

  if (hasOAuthOrGenericError) {
    const primaryMsg =
      str(obj.error_description) ||
      (faultObj ? str(faultObj.faultstring) : '') ||
      str(obj.Error) ||
      str(obj.error) ||
      'Terjadi kesalahan saat menghubungi server.';
    const errorCode =
      (faultDetail ? str(faultDetail.errorcode) : '') ||
      str(obj.ErrorCode) ||
      (typeof obj.error === 'string' && obj.error !== primaryMsg ? obj.error : '');
    const targetText = str(obj.target) || (diagnosticObj ? str(diagnosticObj.targetUrl) : '');
    const causes = diagnosticObj ? asArr(diagnosticObj.possibleCauses).map(str).filter(Boolean) : [];

    return (
      <div className="rounded bg-light-error-container/50 dark:bg-dark-error-container/40 border border-light-error/40 dark:border-dark-error/40 p-gutter-md flex flex-col gap-gutter-sm">
        <div className="flex items-start justify-between gap-2">
          <p className="font-title text-title-md text-light-on-error-container dark:text-dark-on-error-container">
            Permintaan Gagal
          </p>
          {errorCode && (
            <span className="font-mono text-[11px] px-2 py-0.5 rounded-sm bg-light-error/15 dark:bg-dark-error/20 text-light-on-error-container dark:text-dark-on-error-container">
              {errorCode}
            </span>
          )}
        </div>

        <p className="font-body text-body-sm text-light-on-error-container dark:text-dark-on-error-container">
          {primaryMsg}
        </p>

        {targetText && (
          <p className="font-mono text-mono-sm text-light-on-surface-variant dark:text-dark-on-surface-variant break-all">
            {targetText}
          </p>
        )}

        {diagnosticObj && (
          <div className="pt-gutter-xs border-t border-light-error/25 dark:border-dark-error/25 flex flex-col gap-1.5 text-[12px]">
            <div className="flex flex-wrap gap-x-4 gap-y-1 font-mono text-[11px] text-light-on-surface-variant dark:text-dark-on-surface-variant">
              {str(diagnosticObj.environment) && (
                <span>Env: {str(diagnosticObj.environment).toUpperCase()}</span>
              )}
              {str(diagnosticObj.clientIdPrefix) && (
                <span>Client ID: {str(diagnosticObj.clientIdPrefix)}</span>
              )}
              {str(diagnosticObj.transport) && (
                <span>Transport: {str(diagnosticObj.transport)}</span>
              )}
            </div>
            {causes.length > 0 && (
              <ul className="list-disc pl-4 flex flex-col gap-0.5 font-body text-[12px] text-light-on-error-container dark:text-dark-on-error-container">
                {causes.map((c, idx) => (
                  <li key={idx}>{c}</li>
                ))}
              </ul>
            )}
          </div>
        )}
      </div>
    );
  }

  // FHIR Bundle
  if (obj.resourceType === 'Bundle') {
    const entries = asArr(obj.entry)
      .map((e) => asObj(asObj(e)?.resource))
      .filter((r): r is FhirRecord => Boolean(r));
    const total = typeof obj.total === 'number' ? obj.total : entries.length;

    if (entries.length === 0) {
      return (
        <div className="rounded bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant p-gutter-lg text-center flex flex-col gap-gutter-xs">
          <span className="material-symbols-outlined text-[24px] text-light-on-surface-variant dark:text-dark-on-surface-variant">
            search_off
          </span>
          <p className="font-title text-title-md text-light-on-surface dark:text-dark-on-surface">
            Data Tidak Ditemukan (0 Entry)
          </p>
          <p className="font-body text-body-sm text-light-on-surface-variant dark:text-dark-on-surface-variant">
            FHIR Bundle berhasil dikembalikan (total: {total}), namun belum ada resource yang cocok dengan parameter pencarian.
          </p>
        </div>
      );
    }

    return (
      <div className="flex flex-col gap-gutter-sm">
        <div className="flex items-center justify-between text-body-sm text-light-on-surface-variant dark:text-dark-on-surface-variant">
          <span className="tabular-nums">
            FHIR Bundle · {entries.length} ditampilkan {typeof obj.total === 'number' ? `(total ${obj.total})` : ''}
          </span>
          {str(obj.type) && <span className="font-mono text-mono-sm">{str(obj.type)}</span>}
        </div>

        <div className="flex flex-col gap-gutter-sm max-h-[460px] overflow-y-auto pr-0.5">
          {entries.map((res, idx) => {
            const summary = summarizeResource(res);
            return (
              <div
                key={`${summary.id || idx}`}
                className="bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant rounded p-gutter-md flex flex-col gap-gutter-md"
              >
                <div className="flex items-start justify-between gap-gutter-sm">
                  <div className="flex flex-col gap-0.5 min-w-0">
                    <div className="flex items-center gap-1.5 text-body-sm text-light-on-surface-variant dark:text-dark-on-surface-variant">
                      <span>{summary.resourceType} Resource</span>
                      {summary.subtitle && (
                        <>
                          <span aria-hidden="true">·</span>
                          <span className="truncate">{summary.subtitle}</span>
                        </>
                      )}
                    </div>
                    <h3 className="font-title text-title-md text-light-on-surface dark:text-dark-on-surface truncate">
                      {summary.title}
                    </h3>
                  </div>

                  <div className="flex items-center gap-2 shrink-0">
                    {summary.statusLabel && (
                      <span className={`font-label text-label-sm ${statusClass(summary.statusTone)}`}>
                        {summary.statusLabel}
                      </span>
                    )}
                    {summary.id && summary.suggestedVarName && onUseVariable && (
                      <button
                        type="button"
                        onClick={() => onUseVariable(summary.suggestedVarName!, summary.id!)}
                        title={`Simpan sebagai {{${summary.suggestedVarName}}}`}
                        className="px-2 py-1 rounded-sm bg-light-surface-container-low dark:bg-dark-surface-container-high border border-light-outline-variant dark:border-dark-outline-variant text-light-primary dark:text-dark-primary font-mono text-[11px] whitespace-nowrap shrink-0 hover:border-light-primary dark:hover:border-dark-primary transition-colors"
                      >
                        Pakai ID
                      </button>
                    )}
                  </div>
                </div>

                {summary.fields.length > 0 && (
                  <div className="grid grid-cols-1 sm:grid-cols-2 gap-gutter-sm pt-gutter-sm border-t border-light-outline-variant dark:border-dark-outline-variant">
                    {summary.fields.map((f, fIdx) => (
                      <div key={fIdx} className="flex flex-col gap-0.5 min-w-0">
                        <span className="font-body text-[12px] text-light-on-surface-variant dark:text-dark-on-surface-variant">
                          {f.label}
                        </span>
                        <span
                          className={`${
                            f.mono ? 'font-mono text-mono-sm tabular-nums' : 'font-body text-body-sm'
                          } ${
                            f.highlight
                              ? 'text-light-primary dark:text-dark-primary font-medium'
                              : 'text-light-on-surface dark:text-dark-on-surface'
                          } break-words`}
                        >
                          {f.value}
                        </span>
                      </div>
                    ))}
                  </div>
                )}
              </div>
            );
          })}
        </div>
      </div>
    );
  }

  // Single FHIR Resource or OperationOutcome
  const summary = summarizeResource(obj);
  return (
    <div className="bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant rounded p-gutter-md flex flex-col gap-gutter-md">
      <div className="flex items-start justify-between gap-gutter-sm">
        <div className="flex flex-col gap-0.5 min-w-0">
          <div className="flex items-center gap-1.5 text-body-sm text-light-on-surface-variant dark:text-dark-on-surface-variant">
            <span>{summary.resourceType} Resource</span>
            {summary.subtitle && (
              <>
                <span aria-hidden="true">·</span>
                <span className="truncate">{summary.subtitle}</span>
              </>
            )}
          </div>
          <h3 className="font-title text-title-md text-light-on-surface dark:text-dark-on-surface break-words">
            {summary.title}
          </h3>
        </div>

        <div className="flex items-center gap-2 shrink-0">
          {summary.statusLabel && (
            <span className={`font-label text-label-sm ${statusClass(summary.statusTone)}`}>
              {summary.statusLabel}
            </span>
          )}
          {summary.id && summary.suggestedVarName && onUseVariable && (
            <button
              type="button"
              onClick={() => onUseVariable(summary.suggestedVarName!, summary.id!)}
              title={`Simpan sebagai {{${summary.suggestedVarName}}}`}
              className="px-2 py-1 rounded-sm bg-light-surface-container-low dark:bg-dark-surface-container-high border border-light-outline-variant dark:border-dark-outline-variant text-light-primary dark:text-dark-primary font-mono text-[11px] whitespace-nowrap shrink-0 hover:border-light-primary dark:hover:border-dark-primary transition-colors"
            >
              Pakai ID
            </button>
          )}
        </div>
      </div>

      {summary.fields.length > 0 && (
        <div className="grid grid-cols-1 sm:grid-cols-2 gap-gutter-sm pt-gutter-sm border-t border-light-outline-variant dark:border-dark-outline-variant">
          {summary.fields.map((f, fIdx) => (
            <div key={fIdx} className="flex flex-col gap-0.5 min-w-0">
              <span className="font-body text-[12px] text-light-on-surface-variant dark:text-dark-on-surface-variant">
                {f.label}
              </span>
              <span
                className={`${
                  f.mono ? 'font-mono text-mono-sm tabular-nums' : 'font-body text-body-sm'
                } ${
                  f.highlight
                    ? 'text-light-primary dark:text-dark-primary font-medium'
                    : 'text-light-on-surface dark:text-dark-on-surface'
                } break-words`}
              >
                {f.value}
              </span>
            </div>
          ))}
        </div>
      )}
    </div>
  );
};
