import React, { useEffect, useMemo, useRef, useState } from 'react';

export interface FhirResourceItem {
  name: string;
  endpoints: number;
}

export interface FhirResourceGroup {
  category: string;
  items: FhirResourceItem[];
}

export const FHIR_GROUP_DEFINITIONS: Array<{ category: string; resources: string[] }> = [
  {
    category: 'Core & Identity',
    resources: ['Patient', 'Practitioner', 'Organization', 'Location', 'RelatedPerson'],
  },
  {
    category: 'Clinical & Encounters',
    resources: [
      'Encounter',
      'Condition',
      'Observation - TTV',
      'Composition',
      'Procedure',
      'AllergyIntolerance',
      'ClinicalImpression',
      'Immunization',
      'EpisodeOfCare',
      'CarePlan',
      'QuestionnaireResponse',
    ],
  },
  {
    category: 'Medication & Diagnostics',
    resources: [
      'Medication',
      'MedicationRequest',
      'MedicationDispense',
      'DiagnosticReport',
      'ImagingStudy',
      'ServiceRequest',
      'Specimen',
    ],
  },
  {
    category: 'Billing & Coverage',
    resources: [
      'Coverage',
      'CoverageEligibilityRequest',
      'CoverageEligibilityResponse',
      'Account',
      'ChargeItem',
      'Invoice',
      'Claim',
      'ClaimResponse',
      'PaymentReconciliation',
      'PaymentNotice',
    ],
  },
  {
    category: 'Auth & Utilities',
    resources: ['O-Auth2', 'Error Response'],
  },
];

interface FhirResourceSheetProps {
  open: boolean;
  groups: FhirResourceGroup[];
  totalModules: number;
  selectedResource: string;
  onSelectResource: (resourceName: string) => void;
  onClose: () => void;
}

export const FhirResourceSheet: React.FC<FhirResourceSheetProps> = ({
  open,
  groups,
  totalModules,
  selectedResource,
  onSelectResource,
  onClose,
}) => {
  const [filterText, setFilterText] = useState('');
  const searchInputRef = useRef<HTMLInputElement | null>(null);

  useEffect(() => {
    if (!open) {
      setFilterText('');
      return;
    }
    const focusTimer = window.setTimeout(() => {
      searchInputRef.current?.focus();
    }, 20);

    const handleKeyDown = (e: KeyboardEvent) => {
      if (e.key === 'Escape') {
        e.preventDefault();
        onClose();
      }
    };
    window.addEventListener('keydown', handleKeyDown);
    return () => {
      window.clearTimeout(focusTimer);
      window.removeEventListener('keydown', handleKeyDown);
    };
  }, [open, onClose]);

  const filteredGroups = useMemo(() => {
    const q = filterText.trim().toLowerCase();
    if (!q) return groups;
    return groups
      .map((group) => {
        const categoryMatch = group.category.toLowerCase().includes(q);
        const items = categoryMatch
          ? group.items
          : group.items.filter((item) => item.name.toLowerCase().includes(q));
        return { ...group, items };
      })
      .filter((group) => group.items.length > 0);
  }, [groups, filterText]);

  if (!open) return null;

  return (
    <div
      id="resource-sheet-modal"
      role="dialog"
      aria-modal="true"
      aria-labelledby="sheet-title"
      onClick={(e) => {
        if (e.target === e.currentTarget) {
          onClose();
        }
      }}
      className="fixed inset-0 z-50 flex items-end sm:items-center justify-center bg-light-on-surface/40 dark:bg-dark-surface-container-lowest/75 sm:p-gutter-lg"
    >
      <div className="w-full max-w-[420px] bg-light-surface-container-low dark:bg-dark-surface-container-low border-t border-x sm:border border-light-outline-variant dark:border-dark-outline-variant rounded-t-lg sm:rounded-lg flex flex-col max-h-[90dvh] sm:max-h-[82vh] overflow-hidden shadow-xl">
        {/* Sheet Handle & Sticky Header + Search */}
        <div className="shrink-0 bg-light-surface-container-low dark:bg-dark-surface-container-low px-page-margin pt-gutter-sm pb-gutter-md border-b border-light-outline-variant dark:border-dark-outline-variant flex flex-col gap-gutter-md rounded-t-lg">
          <div
            className="w-10 h-1 rounded-full bg-light-outline-variant dark:bg-dark-outline-variant mx-auto sm:hidden"
            aria-hidden="true"
          />
          <div className="flex items-center justify-between gap-gutter-sm">
            <div className="flex items-center gap-gutter-sm min-w-0">
              <h2
                id="sheet-title"
                className="font-headline text-headline-md text-light-on-surface dark:text-dark-on-surface truncate"
              >
                Select FHIR Resource
              </h2>
              <span className="px-gutter-sm py-0.5 rounded-full bg-light-secondary-container dark:bg-dark-secondary-container text-light-on-secondary-container dark:text-dark-on-secondary-container font-mono text-mono-sm tabular-nums shrink-0">
                {totalModules}
              </span>
            </div>
            <button
              type="button"
              onClick={onClose}
              aria-label="Close resource selector"
              className="inline-flex items-center justify-center w-11 h-11 rounded-md bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant text-light-on-surface-variant dark:text-dark-on-surface-variant hover:text-light-on-surface dark:hover:text-dark-on-surface hover:border-light-primary dark:hover:border-dark-primary transition-colors duration-100 shrink-0"
            >
              <span className="material-symbols-outlined text-[20px]">close</span>
            </button>
          </div>

          {/* Sticky Search Bar */}
          <div className="flex items-center gap-gutter-sm min-h-[44px] px-gutter-md rounded-md bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant focus-within:border-light-primary dark:focus-within:border-dark-primary">
            <span
              className="material-symbols-outlined text-[18px] text-light-on-surface-variant dark:text-dark-on-surface-variant shrink-0"
              aria-hidden="true"
            >
              search
            </span>
            <input
              ref={searchInputRef}
              id="resource-search-input"
              type="search"
              value={filterText}
              onChange={(e) => setFilterText(e.target.value)}
              placeholder={`Search ${totalModules} FHIR resources...`}
              aria-label="Filter FHIR resources"
              className="w-full bg-transparent border-0 p-0 font-body text-body-md text-light-on-surface dark:text-dark-on-surface placeholder:text-light-on-surface-variant dark:placeholder:text-dark-on-surface-variant focus:ring-0 focus:outline-none"
            />
            {filterText && (
              <button
                type="button"
                onClick={() => setFilterText('')}
                aria-label="Clear resource filter"
                className="text-light-on-surface-variant dark:text-dark-on-surface-variant hover:text-light-on-surface dark:hover:text-dark-on-surface shrink-0"
              >
                <span className="material-symbols-outlined text-[16px]">close</span>
              </button>
            )}
          </div>
        </div>

        {/* Scrollable Grouped Resource List */}
        <div
          id="resource-list-container"
          className="flex-1 min-h-0 overflow-y-auto overscroll-contain px-page-margin py-gutter-md flex flex-col gap-gutter-lg"
        >
          {filteredGroups.length === 0 ? (
            <div className="py-gutter-xl flex flex-col items-center justify-center gap-gutter-sm text-center">
              <p className="font-body text-body-sm text-light-on-surface-variant dark:text-dark-on-surface-variant">
                No FHIR resource matching &quot;{filterText.trim()}&quot;.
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
            filteredGroups.map((group) => (
              <div key={group.category} className="shrink-0 flex flex-col gap-gutter-xs">
                <span className="font-label text-label-sm uppercase text-light-on-surface-variant dark:text-dark-on-surface-variant px-gutter-xs">
                  {group.category}
                </span>
                <div
                  role="radiogroup"
                  aria-label={group.category}
                  className="flex flex-col gap-gutter-xs"
                >
                  {group.items.map((item) => {
                    const isSelected = item.name === selectedResource;
                    return (
                      <button
                        key={item.name}
                        type="button"
                        role="radio"
                        aria-checked={isSelected}
                        onClick={() => {
                          onSelectResource(item.name);
                          onClose();
                        }}
                        className={
                          isSelected
                            ? 'w-full shrink-0 min-h-[44px] px-gutter-md py-gutter-sm rounded-md border border-light-primary dark:border-dark-primary bg-light-primary-container dark:bg-dark-secondary-container flex items-center justify-between gap-gutter-sm text-left transition-colors duration-100'
                            : 'w-full shrink-0 min-h-[44px] px-gutter-md py-gutter-sm rounded-md border border-light-outline-variant dark:border-dark-outline-variant bg-light-surface-container dark:bg-dark-surface-container hover:border-light-primary dark:hover:border-dark-primary flex items-center justify-between gap-gutter-sm text-left transition-colors duration-100'
                        }
                      >
                        <div className="flex items-center gap-gutter-sm min-w-0">
                          <span
                            className={`material-symbols-outlined text-[20px] shrink-0 ${
                              isSelected
                                ? 'text-light-primary dark:text-dark-primary'
                                : 'text-light-on-surface-variant dark:text-dark-on-surface-variant'
                            }`}
                            aria-hidden="true"
                          >
                            {isSelected ? 'radio_button_checked' : 'radio_button_unchecked'}
                          </span>
                          <span className="font-title text-title-md text-light-on-surface dark:text-dark-on-surface truncate">
                            {item.name}
                          </span>
                        </div>
                        <span className="font-mono text-mono-sm text-light-on-surface-variant dark:text-dark-on-surface-variant tabular-nums shrink-0">
                          {item.endpoints} {item.endpoints === 1 ? 'endpoint' : 'endpoints'}
                        </span>
                      </button>
                    );
                  })}
                </div>
              </div>
            ))
          )}
        </div>
      </div>
    </div>
  );
};
