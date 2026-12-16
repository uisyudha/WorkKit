import React from 'react';

interface BpjsFriendlyViewerProps {
  metaData?: { code?: string; message?: string } | null;
  decryptedData: unknown;
  rawData: unknown;
  decryptStatus: 'decrypted' | 'plain' | 'decrypt-failed' | 'none';
  decryptError?: string;
  endpointTitle: string;
  requestDebug?: {
    targetUrl: string;
    method: string;
    headers: Record<string, string>;
  } | null;
}

type RecordObj = Record<string, unknown>;

function asObj(val: unknown): RecordObj | null {
  return val && typeof val === 'object' && !Array.isArray(val) ? (val as RecordObj) : null;
}

function asStr(val: unknown): string {
  if (val === null || val === undefined || val === '') return '—';
  if (typeof val === 'string' || typeof val === 'number' || typeof val === 'boolean') {
    return String(val);
  }
  return JSON.stringify(val);
}

function joinPair(kode: unknown, nama: unknown): string {
  const k = kode ? String(kode).trim() : '';
  const n = nama ? String(nama).trim() : '';
  if (k && n) return `${k} — ${n}`;
  return k || n || '—';
}

function FieldCell({
  label,
  value,
  mono = false,
  accent = false,
  span2 = false,
}: {
  label: string;
  value: string;
  mono?: boolean;
  accent?: boolean;
  span2?: boolean;
}) {
  return (
    <div className={`flex flex-col gap-0.5 min-w-0 ${span2 ? 'col-span-2' : ''}`}>
      <span className="font-label text-[11px] uppercase tracking-wider text-light-on-surface-variant dark:text-dark-on-surface-variant">
        {label}
      </span>
      <span
        className={`break-words ${
          mono ? 'font-mono text-mono-sm tabular-nums' : 'font-body text-body-md'
        } ${
          accent
            ? 'text-light-primary dark:text-dark-primary'
            : 'text-light-on-surface dark:text-dark-on-surface'
        }`}
      >
        {value}
      </span>
    </div>
  );
}

export const BpjsFriendlyViewer: React.FC<BpjsFriendlyViewerProps> = ({
  metaData,
  decryptedData,
  rawData,
  decryptStatus,
  decryptError,
  endpointTitle,
  requestDebug,
}) => {
  const rawObj = asObj(rawData);
  const effectivePayload =
    decryptedData !== undefined && decryptedData !== null ? decryptedData : rawObj?.response ?? rawData;
  const payloadObj = asObj(effectivePayload);

  const metaCode = metaData?.code ?? asObj(rawObj?.metaData)?.code ?? asObj(rawObj?.metadata)?.code;
  const metaMsg =
    metaData?.message ?? asObj(rawObj?.metaData)?.message ?? asObj(rawObj?.metadata)?.message;
  const isMetaSuccess = String(metaCode ?? '') === '200' || String(metaCode ?? '') === '1';

  // Surface error / CORS / decryption diagnostics cleanly
  const topError = rawObj?.error ? String(rawObj.error) : null;

  // Detect known VClaim decrypted structures
  const pesertaObj = asObj(payloadObj?.peserta);
  const sepObj = asObj(payloadObj?.sep) || (payloadObj?.noSep ? payloadObj : null);
  const rujukanSingle = asObj(payloadObj?.rujukan);
  const rujukanList = Array.isArray(payloadObj?.rujukan) ? (payloadObj?.rujukan as unknown[]) : null;
  const prbSingle = asObj(payloadObj?.prb) && !Array.isArray(asObj(payloadObj?.prb)?.list)
    ? asObj(payloadObj?.prb)
    : null;
  const suratKontrolObj = payloadObj?.noSuratKontrol || payloadObj?.noSPRI ? payloadObj : null;

  // Detect array list structures (Referensi, Monitoring, RencanaKontrol list, LPK list, PRB list, Sep internal)
  const detectedList: Array<{ label: string; items: RecordObj[] }> | null = (() => {
    if (!payloadObj) return null;
    const candidateKeys: Array<[string, string]> = [
      ['list', 'Daftar Item'],
      ['diagnosa', 'Daftar Diagnosa'],
      ['poli', 'Daftar Poli'],
      ['faskes', 'Daftar Fasilitas Kesehatan'],
      ['procedure', 'Daftar Procedure / Tindakan'],
      ['klaim', 'Daftar Klaim'],
      ['histori', 'Histori Pelayanan'],
      ['jaminan', 'Data Jaminan / Jasa Raharja'],
      ['sep', 'Daftar Kunjungan SEP'],
    ];

    for (const [key, label] of candidateKeys) {
      const val = payloadObj[key];
      if (Array.isArray(val)) {
        return [{ label, items: val.filter((x): x is RecordObj => Boolean(asObj(x))) }];
      }
    }

    // Nested .list inside response.lpk.list or response.prb.list
    for (const parentKey of ['lpk', 'prb']) {
      const nested = asObj(payloadObj[parentKey]);
      if (nested && Array.isArray(nested.list)) {
        return [
          {
            label: parentKey.toUpperCase() + ' List',
            items: (nested.list as unknown[]).filter((x): x is RecordObj => Boolean(asObj(x))),
          },
        ];
      }
    }

    if (rujukanList) {
      return [
        {
          label: 'Daftar Rujukan',
          items: rujukanList.filter((x): x is RecordObj => Boolean(asObj(x))),
        },
      ];
    }

    return null;
  })();

  return (
    <div className="flex flex-col gap-gutter-sm">
      {/* MetaData Banner */}
      {(metaCode !== undefined || metaMsg !== undefined) && (
        <div
          className={`px-gutter-md py-gutter-sm rounded border flex items-center justify-between gap-gutter-sm ${
            isMetaSuccess
              ? 'bg-light-success-container/50 dark:bg-dark-success-container/30 border-light-success/40 dark:border-dark-success/40'
              : 'bg-light-warning-container/60 dark:bg-dark-warning-container/40 border-light-warning/40 dark:border-dark-warning/40'
          }`}
        >
          <div className="flex items-center gap-gutter-sm min-w-0">
            <span className="font-mono text-mono-sm font-semibold tabular-nums px-1.5 py-0.5 rounded bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant dark:border-dark-outline-variant shrink-0">
              metaData {asStr(metaCode)}
            </span>
            <span className="font-body text-body-sm text-light-on-surface dark:text-dark-on-surface truncate">
              {asStr(metaMsg)}
            </span>
          </div>
          <span className="font-label text-[11px] uppercase text-light-on-surface-variant dark:text-dark-on-surface-variant shrink-0">
            {decryptStatus === 'decrypted'
              ? 'AES+LZ Decrypted'
              : decryptStatus === 'decrypt-failed'
              ? 'Decrypt Gagal'
              : 'Plain JSON'}
          </span>
        </div>
      )}

      {/* Decrypt Error Banner */}
      {decryptStatus === 'decrypt-failed' && decryptError && (
        <div className="px-gutter-md py-gutter-sm rounded bg-light-error-container/70 dark:bg-dark-error-container/60 border border-light-error/40 dark:border-dark-error/40 flex flex-col gap-1">
          <span className="font-label text-label-sm text-light-on-error-container dark:text-dark-on-error-container">
            Dekripsi AES-256-CBC / LZ-String gagal
          </span>
          <span className="font-mono text-mono-sm text-light-on-error-container dark:text-dark-on-error-container break-words">
            {decryptError}. Pastikan X-cons-id &amp; Secret Key benar dan timestamp cocok.
          </span>
        </div>
      )}

      {/* Network / CORS / Upstream Error Diagnostic Card */}
      {topError && (
        <div className="bg-light-error-container/50 dark:bg-dark-error-container/40 border border-light-error/40 dark:border-dark-error/40 rounded p-gutter-md flex flex-col gap-gutter-sm">
          <div className="flex items-center gap-gutter-xs text-light-error dark:text-dark-error">
            <span className="material-symbols-outlined text-[18px]" aria-hidden="true">
              error_outline
            </span>
            <span className="font-title text-title-md">Request Error / Network Diagnostic</span>
          </div>
          <p className="font-mono text-mono-sm text-light-on-error-container dark:text-dark-on-error-container break-words">
            {topError}
          </p>
          {requestDebug && (
            <div className="pt-gutter-xs border-t border-light-error/25 dark:border-dark-error/25 flex flex-col gap-1 font-mono text-[11px] text-light-on-surface-variant dark:text-dark-on-surface-variant">
              <span className="break-all">
                {requestDebug.method} {requestDebug.targetUrl}
              </span>
              {Object.entries(requestDebug.headers).map(([k, v]) => (
                <span key={k} className="break-all">
                  {k}: {v}
                </span>
              ))}
            </div>
          )}
        </div>
      )}

      {/* 1. Peserta Card */}
      {pesertaObj && (
        <div className="bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant rounded p-gutter-md flex flex-col gap-gutter-sm">
          <div className="flex items-start justify-between gap-gutter-sm border-b border-light-outline-variant dark:border-dark-outline-variant pb-gutter-sm">
            <div className="flex flex-col min-w-0">
              <span className="font-label text-label-sm uppercase text-light-on-surface-variant dark:text-dark-on-surface-variant">
                PESERTA VCLAIM
              </span>
              <span className="font-headline text-headline-md text-light-on-surface dark:text-dark-on-surface truncate">
                {asStr(pesertaObj.nama)}
              </span>
            </div>
            <span
              className={`px-gutter-sm py-0.5 rounded-full font-label text-label-sm shrink-0 ${
                String(asObj(pesertaObj.statusPeserta)?.kode ?? '') === '0'
                  ? 'bg-light-success-container dark:bg-dark-success-container text-light-on-success-container dark:text-dark-on-success-container'
                  : 'bg-light-warning-container dark:bg-dark-warning-container text-light-on-warning-container dark:text-dark-on-warning-container'
              }`}
            >
              {asStr(asObj(pesertaObj.statusPeserta)?.keterangan ?? pesertaObj.sex ?? 'PESERTA')}
            </span>
          </div>

          <div className="grid grid-cols-2 gap-gutter-sm">
            <FieldCell label="No. Kartu" value={asStr(pesertaObj.noKartu)} mono accent />
            <FieldCell label="NIK" value={asStr(pesertaObj.nik)} mono />
            <FieldCell
              label="Hak Kelas"
              value={asStr(asObj(pesertaObj.hakKelas)?.keterangan ?? pesertaObj.hakKelas)}
            />
            <FieldCell
              label="Jenis Peserta"
              value={asStr(asObj(pesertaObj.jenisPeserta)?.keterangan)}
            />
            <FieldCell label="Tgl Lahir / JK" value={`${asStr(pesertaObj.tglLahir)} · ${asStr(pesertaObj.sex)}`} mono />
            <FieldCell
              label="No. MR / Telp"
              value={`${asStr(asObj(pesertaObj.mr)?.noMR)} / ${asStr(asObj(pesertaObj.mr)?.noTelepon)}`}
              mono
            />
            <FieldCell
              label="Faskes Tk. 1 (Prov. Umum)"
              value={joinPair(
                asObj(pesertaObj.provUmum)?.kdProvider,
                asObj(pesertaObj.provUmum)?.nmProvider
              )}
              span2
            />
            {Boolean(asObj(pesertaObj.umur)?.umurSekarang) && (
              <FieldCell
                label="Umur Saat Ini"
                value={asStr(asObj(pesertaObj.umur)?.umurSekarang)}
                span2
              />
            )}
          </div>
        </div>
      )}

      {/* 2. Single SEP Card */}
      {sepObj && !Array.isArray(payloadObj?.sep) && (
        <div className="bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant rounded p-gutter-md flex flex-col gap-gutter-sm">
          <div className="flex items-start justify-between gap-gutter-sm border-b border-light-outline-variant dark:border-dark-outline-variant pb-gutter-sm">
            <div className="flex flex-col min-w-0">
              <span className="font-label text-label-sm uppercase text-light-on-surface-variant dark:text-dark-on-surface-variant">
                SURAT ELIGIBILITAS PESERTA (SEP)
              </span>
              <span className="font-mono text-title-md text-light-primary dark:text-dark-primary tabular-nums truncate">
                {asStr(sepObj.noSep ?? sepObj.noSEP)}
              </span>
            </div>
            <span className="px-gutter-sm py-0.5 rounded-full bg-light-primary-container dark:bg-dark-primary-container text-light-on-primary-container dark:text-dark-on-primary-container font-label text-label-sm shrink-0">
              {asStr(sepObj.jnsPelayanan ?? 'SEP')}
            </span>
          </div>

          <div className="grid grid-cols-2 gap-gutter-sm">
            <FieldCell label="Nama Peserta" value={asStr(asObj(sepObj.peserta)?.nama)} />
            <FieldCell label="No. Kartu" value={asStr(asObj(sepObj.peserta)?.noKartu)} mono />
            <FieldCell label="Tanggal SEP" value={asStr(sepObj.tglSep)} mono />
            <FieldCell label="Poli" value={asStr(sepObj.poli)} />
            <FieldCell label="Kelas Rawat" value={asStr(sepObj.kelasRawat)} />
            <FieldCell label="No. Rujukan" value={asStr(sepObj.noRujukan)} mono />
            <FieldCell label="Diagnosa" value={asStr(sepObj.diagnosa)} span2 />
            {Boolean(sepObj.dpjp) && (
              <FieldCell
                label="DPJP"
                value={joinPair(asObj(sepObj.dpjp)?.kdDPJP, asObj(sepObj.dpjp)?.nmDPJP)}
                span2
              />
            )}
          </div>
        </div>
      )}

      {/* 3. Single Rujukan Card */}
      {rujukanSingle && (
        <div className="bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant rounded p-gutter-md flex flex-col gap-gutter-sm">
          <div className="flex items-start justify-between gap-gutter-sm border-b border-light-outline-variant dark:border-dark-outline-variant pb-gutter-sm">
            <div className="flex flex-col min-w-0">
              <span className="font-label text-label-sm uppercase text-light-on-surface-variant dark:text-dark-on-surface-variant">
                RUJUKAN VCLAIM
              </span>
              <span className="font-mono text-title-md text-light-primary dark:text-dark-primary tabular-nums truncate">
                {asStr(rujukanSingle.noKunjungan ?? rujukanSingle.noRujukan ?? rujukanSingle.norujukan)}
              </span>
            </div>
            <span className="px-gutter-sm py-0.5 rounded-full bg-light-secondary-container dark:bg-dark-secondary-container text-light-on-secondary-container dark:text-dark-on-secondary-container font-label text-label-sm shrink-0">
              {asStr(asObj(rujukanSingle.pelayanan)?.nama ?? rujukanSingle.namaTipeRujukan ?? 'Rujukan')}
            </span>
          </div>

          <div className="grid grid-cols-2 gap-gutter-sm">
            <FieldCell
              label="Peserta"
              value={asStr(asObj(rujukanSingle.peserta)?.nama ?? rujukanSingle.nama ?? rujukanSingle.nmpst)}
            />
            <FieldCell
              label="No. Kartu"
              value={asStr(asObj(rujukanSingle.peserta)?.noKartu ?? rujukanSingle.noKartu ?? rujukanSingle.nokapst)}
              mono
            />
            <FieldCell
              label="Tgl Kunjungan / Rujukan"
              value={asStr(rujukanSingle.tglKunjungan ?? rujukanSingle.tglRujukan)}
              mono
            />
            <FieldCell
              label="Poli Rujukan"
              value={joinPair(
                asObj(rujukanSingle.poliRujukan)?.kode ?? rujukanSingle.poliRujukan,
                asObj(rujukanSingle.poliRujukan)?.nama ?? rujukanSingle.namaPoliRujukan
              )}
            />
            <FieldCell
              label="Diagnosa"
              value={joinPair(
                asObj(rujukanSingle.diagnosa)?.kode ?? rujukanSingle.diagRujukan ?? rujukanSingle.diagppk,
                asObj(rujukanSingle.diagnosa)?.nama ?? rujukanSingle.namaDiagRujukan
              )}
              span2
            />
            <FieldCell
              label="Perujuk / Tujuan"
              value={joinPair(
                asObj(rujukanSingle.provPerujuk)?.kode ?? rujukanSingle.ppkDirujuk,
                asObj(rujukanSingle.provPerujuk)?.nama ?? rujukanSingle.namaPpkDirujuk
              )}
              span2
            />
          </div>
        </div>
      )}

      {/* 4. Surat Kontrol / SPRI Card */}
      {suratKontrolObj && (
        <div className="bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant rounded p-gutter-md flex flex-col gap-gutter-sm">
          <div className="flex items-start justify-between gap-gutter-sm border-b border-light-outline-variant dark:border-dark-outline-variant pb-gutter-sm">
            <div className="flex flex-col min-w-0">
              <span className="font-label text-label-sm uppercase text-light-on-surface-variant dark:text-dark-on-surface-variant">
                {suratKontrolObj.noSPRI ? 'SPRI (RAWAT INAP)' : 'SURAT RENCANA KONTROL'}
              </span>
              <span className="font-mono text-title-md text-light-primary dark:text-dark-primary tabular-nums truncate">
                {asStr(suratKontrolObj.noSuratKontrol ?? suratKontrolObj.noSPRI)}
              </span>
            </div>
            <span className="px-gutter-sm py-0.5 rounded-full bg-light-success-container dark:bg-dark-success-container text-light-on-success-container dark:text-dark-on-success-container font-label text-label-sm shrink-0">
              {asStr(suratKontrolObj.namaJnsKontrol ?? suratKontrolObj.tglRencanaKontrol)}
            </span>
          </div>

          <div className="grid grid-cols-2 gap-gutter-sm">
            <FieldCell label="Tgl Rencana Kontrol" value={asStr(suratKontrolObj.tglRencanaKontrol)} mono accent />
            <FieldCell label="Tgl Terbit" value={asStr(suratKontrolObj.tglTerbit)} mono />
            <FieldCell
              label="Dokter"
              value={joinPair(suratKontrolObj.kodeDokter, suratKontrolObj.namaDokter)}
              span2
            />
            <FieldCell
              label="Poli Tujuan"
              value={joinPair(suratKontrolObj.poliTujuan, suratKontrolObj.namaPoliTujuan)}
            />
            <FieldCell
              label="Peserta"
              value={asStr(suratKontrolObj.nama ?? asObj(asObj(suratKontrolObj.sep)?.peserta)?.nama)}
            />
          </div>
        </div>
      )}

      {/* 5. Single PRB Card */}
      {prbSingle && (
        <div className="bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant rounded p-gutter-md flex flex-col gap-gutter-sm">
          <div className="flex items-start justify-between gap-gutter-sm border-b border-light-outline-variant dark:border-dark-outline-variant pb-gutter-sm">
            <div className="flex flex-col min-w-0">
              <span className="font-label text-label-sm uppercase text-light-on-surface-variant dark:text-dark-on-surface-variant">
                PROGRAM RUJUK BALIK (PRB)
              </span>
              <span className="font-mono text-title-md text-light-primary dark:text-dark-primary tabular-nums truncate">
                SRB {asStr(prbSingle.noSRB)}
              </span>
            </div>
            <span className="font-mono text-mono-sm text-light-on-surface-variant dark:text-dark-on-surface-variant tabular-nums">
              {asStr(prbSingle.tglSRB)}
            </span>
          </div>
          <div className="grid grid-cols-2 gap-gutter-sm">
            <FieldCell label="No. SEP" value={asStr(prbSingle.noSEP)} mono />
            <FieldCell label="Peserta" value={asStr(asObj(prbSingle.peserta)?.nama)} />
            <FieldCell
              label="Program PRB"
              value={joinPair(asObj(prbSingle.programPRB)?.kode, asObj(prbSingle.programPRB)?.nama ?? prbSingle.programPRB)}
              span2
            />
            <FieldCell label="Saran" value={asStr(prbSingle.saran)} span2 />
          </div>
        </div>
      )}

      {/* 6. Array List Card (Referensi / Monitoring / Rencana Kontrol / LPK / PRB) */}
      {detectedList &&
        detectedList.map((group) => (
          <div
            key={group.label}
            className="bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant rounded p-gutter-md flex flex-col gap-gutter-sm"
          >
            <div className="flex items-center justify-between border-b border-light-outline-variant dark:border-dark-outline-variant pb-gutter-xs">
              <span className="font-label text-label-sm uppercase text-light-on-surface-variant dark:text-dark-on-surface-variant">
                {group.label}
              </span>
              <span className="px-gutter-sm py-0.5 rounded-full bg-light-secondary-container dark:bg-dark-secondary-container text-light-on-secondary-container dark:text-dark-on-secondary-container font-mono text-mono-sm tabular-nums">
                {group.items.length} item
              </span>
            </div>

            {group.items.length === 0 ? (
              <p className="font-body text-body-sm text-light-on-surface-variant dark:text-dark-on-surface-variant">
                Data kosong (0 records).
              </p>
            ) : (
              <div className="max-h-72 overflow-y-auto flex flex-col gap-gutter-xs pr-0.5">
                {group.items.slice(0, 50).map((item, idx) => {
                  const primaryCode =
                    item.kode ??
                    item.noSep ??
                    item.noSEP ??
                    item.noSuratKontrol ??
                    item.noRujukan ??
                    item.noSRB ??
                    item.noKartu ??
                    asObj(item.sep)?.noSEP ??
                    `#${idx + 1}`;
                  const primaryName =
                    item.nama ??
                    item.namaDokter ??
                    item.namaPoli ??
                    item.namaSpesialis ??
                    item.NamaPeserta ??
                    item.diagnosa ??
                    asObj(asObj(item.sep)?.peserta)?.nama ??
                    asObj(item.peserta)?.nama ??
                    item.status ??
                    '';
                  const secondaryInfo = Object.entries(item)
                    .filter(
                      ([k, v]) =>
                        v !== null &&
                        v !== '' &&
                        typeof v !== 'object' &&
                        !['kode', 'nama', 'noSep', 'noSEP', 'noSuratKontrol', 'noRujukan'].includes(k)
                    )
                    .slice(0, 4)
                    .map(([k, v]) => `${k}: ${String(v)}`)
                    .join(' · ');

                  return (
                    <div
                      key={`${String(primaryCode)}_${idx}`}
                      className="px-gutter-sm py-gutter-xs rounded bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant/80 dark:border-dark-outline-variant/80 flex flex-col gap-0.5"
                    >
                      <div className="flex items-center justify-between gap-gutter-sm">
                        <span className="font-mono text-mono-sm text-light-primary dark:text-dark-primary tabular-nums truncate">
                          {String(primaryCode)}
                        </span>
                        {primaryName && (
                          <span className="font-body text-body-sm font-medium text-light-on-surface dark:text-dark-on-surface truncate text-right">
                            {String(primaryName)}
                          </span>
                        )}
                      </div>
                      {secondaryInfo && (
                        <span className="font-mono text-[11px] text-light-on-surface-variant dark:text-dark-on-surface-variant truncate">
                          {secondaryInfo}
                        </span>
                      )}
                    </div>
                  );
                })}
                {group.items.length > 50 && (
                  <span className="font-mono text-[11px] text-light-on-surface-variant dark:text-dark-on-surface-variant text-center py-1">
                    +{group.items.length - 50} baris lainnya — lihat tab Decrypted JSON untuk lengkapnya
                  </span>
                )}
              </div>
            )}
          </div>
        ))}

      {/* 7. Plain String / Generic Object Fallback (when not matched by specialized card above) */}
      {!pesertaObj &&
        !(sepObj && !Array.isArray(payloadObj?.sep)) &&
        !rujukanSingle &&
        !suratKontrolObj &&
        !prbSingle &&
        !detectedList &&
        !topError && (
          <div className="bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant rounded p-gutter-md flex flex-col gap-gutter-sm">
            <div className="flex items-center justify-between border-b border-light-outline-variant dark:border-dark-outline-variant pb-gutter-xs">
              <span className="font-label text-label-sm uppercase text-light-on-surface-variant dark:text-dark-on-surface-variant">
                {endpointTitle}
              </span>
            </div>

            {typeof effectivePayload === 'string' || typeof effectivePayload === 'number' || typeof effectivePayload === 'boolean' ? (
              <div className="px-gutter-sm py-gutter-sm rounded bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant dark:border-dark-outline-variant font-mono text-mono-md text-light-primary dark:text-dark-primary break-all tabular-nums">
                {String(effectivePayload)}
              </div>
            ) : payloadObj ? (
              <div className="grid grid-cols-2 gap-gutter-sm">
                {Object.entries(payloadObj).map(([k, v]) => (
                  <FieldCell
                    key={k}
                    label={k}
                    value={asStr(v)}
                    mono={typeof v !== 'string' || /^[\d\-.:/]+$/.test(v)}
                    span2={typeof v === 'object' || String(v).length > 36}
                  />
                ))}
              </div>
            ) : (
              <p className="font-body text-body-sm text-light-on-surface-variant dark:text-dark-on-surface-variant">
                Response kosong (`null`).
              </p>
            )}
          </div>
        )}
    </div>
  );
};
