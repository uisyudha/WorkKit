import React, { useEffect, useMemo, useRef, useState } from 'react';
import {
  ALL_VCLAIM_ENDPOINTS,
  TOTAL_VCLAIM_ENDPOINTS,
  TOTAL_VCLAIM_MODULES,
} from '../data/bpjsVclaimCatalog';
import { VClaimEndpoint, VClaimHttpMethod, VClaimModule, VClaimModuleId } from '../types/bpjsVclaim';

export function getMethodBadgeClasses(method: VClaimHttpMethod): string {
  switch (method) {
    case 'GET':
      return 'bg-light-secondary-container dark:bg-dark-secondary-container text-light-primary dark:text-dark-primary';
    case 'POST':
      return 'bg-light-success-container dark:bg-dark-success-container text-light-on-success-container dark:text-dark-on-success-container';
    case 'PUT':
      return 'bg-light-warning-container dark:bg-dark-warning-container text-light-on-warning-container dark:text-dark-on-warning-container';
    case 'DELETE':
      return 'bg-light-error-container dark:bg-dark-error-container text-light-on-error-container dark:text-dark-on-error-container';
  }
}

interface BpjsModuleSheetProps {
  open: boolean;
  modules: VClaimModule[];
  selectedModuleId: VClaimModuleId;
  onSelectModule: (moduleId: VClaimModuleId) => void;
  onClose: () => void;
}

export const BpjsModuleSheet: React.FC<BpjsModuleSheetProps> = ({
  open,
  modules,
  selectedModuleId,
  onSelectModule,
  onClose,
}) => {
  const [filterText, setFilterText] = useState('');
  const searchInputRef = useRef<HTMLInputElement | null>(null);

  useEffect(() => {
    if (!open) {
      setFilterText('');
      return;
    }
    const timer = window.setTimeout(() => {
      searchInputRef.current?.focus();
    }, 20);
    const onKeyDown = (e: KeyboardEvent) => {
      if (e.key === 'Escape') {
        e.preventDefault();
        onClose();
      }
    };
    window.addEventListener('keydown', onKeyDown);
    return () => {
      window.clearTimeout(timer);
      window.removeEventListener('keydown', onKeyDown);
    };
  }, [open, onClose]);

  const filteredModules = useMemo(() => {
    const q = filterText.trim().toLowerCase();
    if (!q) return modules;
    return modules.filter(
      (mod) =>
        mod.name.toLowerCase().includes(q) ||
        mod.shortDesc.toLowerCase().includes(q) ||
        mod.endpoints.some(
          (ep) => ep.title.toLowerCase().includes(q) || ep.path.toLowerCase().includes(q)
        )
    );
  }, [modules, filterText]);

  if (!open) return null;

  return (
    <div
      role="dialog"
      aria-modal="true"
      aria-labelledby="bpjs-module-sheet-title"
      onClick={(e) => {
        if (e.target === e.currentTarget) onClose();
      }}
      className="fixed inset-0 z-50 flex items-end sm:items-center justify-center bg-light-on-surface/40 dark:bg-dark-surface-container-lowest/75 sm:p-gutter-lg"
    >
      <div className="w-full max-w-[440px] bg-light-surface-container-low dark:bg-dark-surface-container-low border-t border-x sm:border border-light-outline-variant dark:border-dark-outline-variant rounded-t-lg sm:rounded-lg flex flex-col max-h-[90dvh] sm:max-h-[82vh] overflow-hidden shadow-xl">
        <div className="shrink-0 bg-light-surface-container-low dark:bg-dark-surface-container-low px-page-margin pt-gutter-sm pb-gutter-md border-b border-light-outline-variant dark:border-dark-outline-variant flex flex-col gap-gutter-md rounded-t-lg">
          <div
            className="w-10 h-1 rounded-full bg-light-outline-variant dark:bg-dark-outline-variant mx-auto sm:hidden"
            aria-hidden="true"
          />
          <div className="flex items-center justify-between gap-gutter-sm">
            <div className="flex items-center gap-gutter-sm min-w-0">
              <h2
                id="bpjs-module-sheet-title"
                className="font-headline text-headline-md text-light-on-surface dark:text-dark-on-surface truncate"
              >
                Select VClaim Module
              </h2>
              <span className="px-gutter-sm py-0.5 rounded-full bg-light-secondary-container dark:bg-dark-secondary-container text-light-on-secondary-container dark:text-dark-on-secondary-container font-mono text-mono-sm tabular-nums shrink-0">
                {TOTAL_VCLAIM_MODULES}
              </span>
            </div>
            <button
              type="button"
              onClick={onClose}
              aria-label="Close module selector"
              className="inline-flex items-center justify-center w-11 h-11 rounded-md bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant text-light-on-surface-variant dark:text-dark-on-surface-variant hover:text-light-on-surface dark:hover:text-dark-on-surface hover:border-light-primary dark:hover:border-dark-primary transition-colors duration-100 shrink-0"
            >
              <span className="material-symbols-outlined text-[20px]">close</span>
            </button>
          </div>

          <div className="flex items-center gap-gutter-sm min-h-[44px] px-gutter-md rounded-md bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant focus-within:border-light-primary dark:focus-within:border-dark-primary">
            <span
              className="material-symbols-outlined text-[18px] text-light-on-surface-variant dark:text-dark-on-surface-variant shrink-0"
              aria-hidden="true"
            >
              search
            </span>
            <input
              ref={searchInputRef}
              type="search"
              value={filterText}
              onChange={(e) => setFilterText(e.target.value)}
              placeholder={`Search ${TOTAL_VCLAIM_MODULES} VClaim FKRTL modules...`}
              aria-label="Filter VClaim modules"
              className="w-full bg-transparent border-0 p-0 font-body text-body-md text-light-on-surface dark:text-dark-on-surface placeholder:text-light-on-surface-variant dark:placeholder:text-dark-on-surface-variant focus:ring-0 focus:outline-none"
            />
            {filterText && (
              <button
                type="button"
                onClick={() => setFilterText('')}
                aria-label="Clear filter"
                className="text-light-on-surface-variant dark:text-dark-on-surface-variant hover:text-light-on-surface dark:hover:text-dark-on-surface shrink-0"
              >
                <span className="material-symbols-outlined text-[16px]">close</span>
              </button>
            )}
          </div>
        </div>

        <div
          role="radiogroup"
          aria-label="VClaim FKRTL modules"
          className="flex-1 min-h-0 overflow-y-auto overscroll-contain px-page-margin py-gutter-md flex flex-col gap-gutter-xs"
        >
          {filteredModules.length === 0 ? (
            <div className="py-gutter-xl flex flex-col items-center justify-center gap-gutter-sm text-center">
              <p className="font-body text-body-sm text-light-on-surface-variant dark:text-dark-on-surface-variant">
                No module matching &quot;{filterText.trim()}&quot;.
              </p>
              <button
                type="button"
                onClick={() => setFilterText('')}
                className="px-gutter-md py-gutter-xs rounded bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant font-label text-label-sm text-light-primary dark:text-dark-primary"
              >
                Reset search
              </button>
            </div>
          ) : (
            filteredModules.map((mod) => {
              const isSelected = mod.id === selectedModuleId;
              return (
                <button
                  key={mod.id}
                  type="button"
                  role="radio"
                  aria-checked={isSelected}
                  onClick={() => {
                    onSelectModule(mod.id);
                    onClose();
                  }}
                  className={
                    isSelected
                      ? 'w-full shrink-0 min-h-[44px] px-gutter-md py-gutter-sm rounded-md border border-light-primary dark:border-dark-primary bg-light-primary-container dark:bg-dark-secondary-container flex items-center justify-between gap-gutter-sm text-left transition-colors duration-100'
                      : 'w-full shrink-0 min-h-[44px] px-gutter-md py-gutter-sm rounded-md border border-light-outline-variant dark:border-dark-outline-variant bg-light-surface-container dark:bg-dark-surface-container hover:border-light-primary dark:hover:border-dark-primary flex items-center justify-between gap-gutter-sm text-left transition-colors duration-100'
                  }
                >
                  <div className="flex items-start gap-gutter-sm min-w-0">
                    <span
                      className={`material-symbols-outlined text-[20px] shrink-0 mt-0.5 ${
                        isSelected
                          ? 'text-light-primary dark:text-dark-primary'
                          : 'text-light-on-surface-variant dark:text-dark-on-surface-variant'
                      }`}
                      aria-hidden="true"
                    >
                      {isSelected ? 'radio_button_checked' : 'radio_button_unchecked'}
                    </span>
                    <div className="flex flex-col min-w-0">
                      <span className="font-title text-title-md text-light-on-surface dark:text-dark-on-surface truncate">
                        {mod.name}
                      </span>
                      <span className="font-body text-body-sm text-light-on-surface-variant dark:text-dark-on-surface-variant line-clamp-2">
                        {mod.shortDesc}
                      </span>
                    </div>
                  </div>
                  <span className="px-gutter-sm py-0.5 rounded-full bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant dark:border-dark-outline-variant font-mono text-mono-sm text-light-on-surface-variant dark:text-dark-on-surface-variant tabular-nums shrink-0 whitespace-nowrap">
                    {mod.endpoints.length}
                  </span>
                </button>
              );
            })
          )}
        </div>
      </div>
    </div>
  );
};

interface BpjsEndpointSheetProps {
  open: boolean;
  activeModule: VClaimModule;
  selectedEndpointId: string;
  initialSearchAll?: boolean;
  onSelectEndpoint: (endpoint: VClaimEndpoint) => void;
  onClose: () => void;
}

export const BpjsEndpointSheet: React.FC<BpjsEndpointSheetProps> = ({
  open,
  activeModule,
  selectedEndpointId,
  initialSearchAll = false,
  onSelectEndpoint,
  onClose,
}) => {
  const [filterText, setFilterText] = useState('');
  const [searchAllModules, setSearchAllModules] = useState(initialSearchAll);
  const searchInputRef = useRef<HTMLInputElement | null>(null);

  useEffect(() => {
    if (!open) {
      setFilterText('');
      return;
    }
    setSearchAllModules(initialSearchAll);
    const timer = window.setTimeout(() => {
      searchInputRef.current?.focus();
    }, 20);
    const onKeyDown = (e: KeyboardEvent) => {
      if (e.key === 'Escape') {
        e.preventDefault();
        onClose();
      }
    };
    window.addEventListener('keydown', onKeyDown);
    return () => {
      window.clearTimeout(timer);
      window.removeEventListener('keydown', onKeyDown);
    };
  }, [open, initialSearchAll, onClose]);

  const filteredEndpoints = useMemo(() => {
    const source = searchAllModules
      ? ALL_VCLAIM_ENDPOINTS
      : activeModule.endpoints.map((ep) => ({ ...ep, moduleName: activeModule.name }));

    const q = filterText.trim().toLowerCase();
    if (!q) return source;
    return source.filter(
      (ep) =>
        ep.title.toLowerCase().includes(q) ||
        ep.path.toLowerCase().includes(q) ||
        ep.method.toLowerCase().includes(q) ||
        ep.moduleName.toLowerCase().includes(q) ||
        ep.description.toLowerCase().includes(q)
    );
  }, [activeModule, filterText, searchAllModules]);

  if (!open) return null;

  return (
    <div
      role="dialog"
      aria-modal="true"
      aria-labelledby="bpjs-endpoint-sheet-title"
      onClick={(e) => {
        if (e.target === e.currentTarget) onClose();
      }}
      className="fixed inset-0 z-50 flex items-end sm:items-center justify-center bg-light-on-surface/40 dark:bg-dark-surface-container-lowest/75 sm:p-gutter-lg"
    >
      <div className="w-full max-w-[480px] bg-light-surface-container-low dark:bg-dark-surface-container-low border-t border-x sm:border border-light-outline-variant dark:border-dark-outline-variant rounded-t-lg sm:rounded-lg flex flex-col max-h-[90dvh] sm:max-h-[82vh] overflow-hidden shadow-xl">
        <div className="shrink-0 bg-light-surface-container-low dark:bg-dark-surface-container-low px-page-margin pt-gutter-sm pb-gutter-md border-b border-light-outline-variant dark:border-dark-outline-variant flex flex-col gap-gutter-sm rounded-t-lg">
          <div
            className="w-10 h-1 rounded-full bg-light-outline-variant dark:bg-dark-outline-variant mx-auto sm:hidden"
            aria-hidden="true"
          />
          <div className="flex items-center justify-between gap-gutter-sm">
            <div className="flex items-center gap-gutter-sm min-w-0">
              <h2
                id="bpjs-endpoint-sheet-title"
                className="font-headline text-headline-md text-light-on-surface dark:text-dark-on-surface truncate"
              >
                {searchAllModules
                  ? `Semua Endpoint VClaim`
                  : `${activeModule.name} Endpoints`}
              </h2>
              <span className="px-gutter-sm py-0.5 rounded-full bg-light-secondary-container dark:bg-dark-secondary-container text-light-on-secondary-container dark:text-dark-on-secondary-container font-mono text-mono-sm tabular-nums shrink-0">
                {filteredEndpoints.length}
              </span>
            </div>
            <button
              type="button"
              onClick={onClose}
              aria-label="Close endpoint selector"
              className="inline-flex items-center justify-center w-11 h-11 rounded-md bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant text-light-on-surface-variant dark:text-dark-on-surface-variant hover:text-light-on-surface dark:hover:text-dark-on-surface hover:border-light-primary dark:hover:border-dark-primary transition-colors duration-100 shrink-0"
            >
              <span className="material-symbols-outlined text-[20px]">close</span>
            </button>
          </div>

          <div className="flex items-center gap-gutter-sm min-h-[44px] px-gutter-md rounded-md bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant focus-within:border-light-primary dark:focus-within:border-dark-primary">
            <span
              className="material-symbols-outlined text-[18px] text-light-on-surface-variant dark:text-dark-on-surface-variant shrink-0"
              aria-hidden="true"
            >
              search
            </span>
            <input
              ref={searchInputRef}
              type="search"
              value={filterText}
              onChange={(e) => setFilterText(e.target.value)}
              placeholder={
                searchAllModules
                  ? `Search ${TOTAL_VCLAIM_ENDPOINTS} endpoints across all modules...`
                  : `Search in ${activeModule.name}...`
              }
              aria-label="Filter VClaim endpoints"
              className="w-full bg-transparent border-0 p-0 font-body text-body-md text-light-on-surface dark:text-dark-on-surface placeholder:text-light-on-surface-variant dark:placeholder:text-dark-on-surface-variant focus:ring-0 focus:outline-none"
            />
            {filterText && (
              <button
                type="button"
                onClick={() => setFilterText('')}
                aria-label="Clear filter"
                className="text-light-on-surface-variant dark:text-dark-on-surface-variant hover:text-light-on-surface dark:hover:text-dark-on-surface shrink-0"
              >
                <span className="material-symbols-outlined text-[16px]">close</span>
              </button>
            )}
          </div>

          {/* Scope switcher: Current Module vs All 87 Endpoints */}
          <div className="flex items-center justify-between gap-gutter-sm pt-0.5">
            <span className="font-mono text-[11px] text-light-on-surface-variant dark:text-dark-on-surface-variant">
              Scope pencarian
            </span>
            <div className="inline-flex items-center p-1 rounded-md bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant">
              <button
                type="button"
                onClick={() => setSearchAllModules(false)}
                className={`min-h-[34px] px-2.5 py-0.5 rounded font-label text-[11px] whitespace-nowrap transition-colors ${
                  !searchAllModules
                    ? 'bg-light-primary-container dark:bg-dark-primary-container text-light-on-primary-container dark:text-dark-on-primary-container'
                    : 'text-light-on-surface-variant dark:text-dark-on-surface-variant'
                }`}
              >
                {activeModule.name} ({activeModule.endpoints.length})
              </button>
              <button
                type="button"
                onClick={() => setSearchAllModules(true)}
                className={`min-h-[34px] px-2.5 py-0.5 rounded font-label text-[11px] whitespace-nowrap transition-colors ${
                  searchAllModules
                    ? 'bg-light-primary-container dark:bg-dark-primary-container text-light-on-primary-container dark:text-dark-on-primary-container'
                    : 'text-light-on-surface-variant dark:text-dark-on-surface-variant'
                }`}
              >
                Semua ({TOTAL_VCLAIM_ENDPOINTS})
              </button>
            </div>
          </div>
        </div>

        <div className="flex-1 min-h-0 overflow-y-auto overscroll-contain px-page-margin py-gutter-md flex flex-col gap-gutter-xs">
          {filteredEndpoints.length === 0 ? (
            <div className="py-gutter-xl flex flex-col items-center justify-center gap-gutter-sm text-center">
              <p className="font-body text-body-sm text-light-on-surface-variant dark:text-dark-on-surface-variant">
                No endpoint matching &quot;{filterText.trim()}&quot;.
              </p>
              <div className="flex items-center gap-gutter-sm">
                {!searchAllModules && (
                  <button
                    type="button"
                    onClick={() => setSearchAllModules(true)}
                    className="px-gutter-md py-gutter-xs rounded bg-light-primary-container dark:bg-dark-primary-container font-label text-label-sm text-light-on-primary-container dark:text-dark-on-primary-container"
                  >
                    Cari di Semua ({TOTAL_VCLAIM_ENDPOINTS})
                  </button>
                )}
                <button
                  type="button"
                  onClick={() => setFilterText('')}
                  className="px-gutter-md py-gutter-xs rounded bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant font-label text-label-sm text-light-primary dark:text-dark-primary"
                >
                  Reset search
                </button>
              </div>
            </div>
          ) : (
            filteredEndpoints.map((ep) => {
              const isSelected = ep.id === selectedEndpointId;
              return (
                <button
                  key={ep.id}
                  type="button"
                  onClick={() => {
                    onSelectEndpoint(ep);
                    onClose();
                  }}
                  className={
                    isSelected
                      ? 'w-full shrink-0 min-h-[44px] px-gutter-md py-gutter-sm rounded-md border border-light-primary dark:border-dark-primary bg-light-primary-container dark:bg-dark-secondary-container flex flex-col gap-1 text-left transition-colors duration-100'
                      : 'w-full shrink-0 min-h-[44px] px-gutter-md py-gutter-sm rounded-md border border-light-outline-variant dark:border-dark-outline-variant bg-light-surface-container dark:bg-dark-surface-container hover:border-light-primary dark:hover:border-dark-primary flex flex-col gap-1 text-left transition-colors duration-100'
                  }
                >
                  <div className="flex items-center justify-between gap-gutter-xs w-full">
                    <div className="flex items-center gap-gutter-xs min-w-0">
                      <span
                        className={`px-1.5 py-0.5 rounded-sm font-mono text-[11px] shrink-0 ${getMethodBadgeClasses(
                          ep.method
                        )}`}
                      >
                        {ep.method}
                      </span>
                      <span className="font-title text-title-md text-light-on-surface dark:text-dark-on-surface truncate">
                        {ep.title}
                      </span>
                    </div>
                    {searchAllModules && (
                      <span className="px-1.5 py-0.5 rounded bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant dark:border-dark-outline-variant font-label text-[10px] text-light-on-surface-variant dark:text-dark-on-surface-variant shrink-0 whitespace-nowrap">
                        {ep.moduleName}
                      </span>
                    )}
                  </div>
                  <span className="font-mono text-mono-sm text-light-on-surface-variant dark:text-dark-on-surface-variant truncate w-full">
                    {ep.path}
                  </span>
                </button>
              );
            })
          )}
        </div>
      </div>
    </div>
  );
};
