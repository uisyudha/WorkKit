import React from 'react';

interface TopBarProps {
  title: string;
  onBack: () => void;
  rightSlot?: React.ReactNode;
  isDark?: boolean;
  onToggleTheme?: () => void;
}

export const TopBar: React.FC<TopBarProps> = ({
  title,
  onBack,
  rightSlot,
  isDark,
  onToggleTheme,
}) => {
  return (
    <header className="sticky top-0 z-20 pt-safe bg-light-surface-container-low/95 dark:bg-dark-surface-container-low/95 backdrop-blur-md border-b border-light-outline-variant dark:border-dark-outline-variant shrink-0 transition-colors duration-200">
      <div className="min-h-[60px] px-4 sm:px-5 py-1.5 flex items-center justify-between gap-3">
        <div className="flex items-center gap-3 min-w-0">
          <button
            type="button"
            onClick={onBack}
            aria-label="Kembali ke WorkBench"
            className="inline-flex items-center justify-center w-12 h-12 rounded-xl bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant text-light-on-surface dark:text-dark-on-surface hover:border-light-primary dark:hover:border-dark-primary active:scale-95 transition-all duration-150 shrink-0"
          >
            <span className="material-symbols-outlined text-[22px]" aria-hidden="true">
              arrow_back
            </span>
          </button>
          <h1 className="font-headline text-headline-lg-mobile text-light-on-surface dark:text-dark-on-surface truncate">
            {title}
          </h1>
        </div>

        {(rightSlot || onToggleTheme) && (
          <div className="flex items-center gap-2 shrink-0">
            {rightSlot}
            {onToggleTheme && (
              <button
                type="button"
                onClick={onToggleTheme}
                aria-label={isDark ? 'Aktifkan mode terang' : 'Aktifkan mode gelap'}
                className="inline-flex items-center justify-center w-12 h-12 rounded-xl bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant text-light-on-surface dark:text-dark-on-surface hover:border-light-primary dark:hover:border-dark-primary active:scale-95 transition-all duration-150 shrink-0"
              >
                <span className="material-symbols-outlined text-[22px]" aria-hidden="true">
                  {isDark ? 'light_mode' : 'dark_mode'}
                </span>
              </button>
            )}
          </div>
        )}
      </div>
    </header>
  );
};
