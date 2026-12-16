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
    <header className="sticky top-0 z-20 h-14 px-page-margin flex items-center justify-between gap-gutter-sm bg-light-surface-container-low/95 dark:bg-dark-surface-container-low/95 backdrop-blur border-b border-light-outline-variant dark:border-dark-outline-variant shrink-0 transition-colors duration-200">
      <div className="flex items-center gap-gutter-sm min-w-0">
        <button
          type="button"
          onClick={onBack}
          aria-label="Kembali ke WorkBench"
          className="inline-flex items-center justify-center w-11 h-11 rounded-md bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant text-light-on-surface dark:text-dark-on-surface hover:border-light-primary dark:hover:border-dark-primary active:scale-95 transition-all duration-100 shrink-0"
        >
          <span className="material-symbols-outlined text-[20px]" aria-hidden="true">
            arrow_back
          </span>
        </button>
        <h1 className="font-headline text-headline-lg-mobile text-light-on-surface dark:text-dark-on-surface truncate">
          {title}
        </h1>
      </div>

      {(rightSlot || onToggleTheme) && (
        <div className="flex items-center gap-gutter-xs shrink-0">
          {rightSlot}
          {onToggleTheme && (
            <button
              type="button"
              onClick={onToggleTheme}
              aria-label="Ubah tema terang atau gelap"
              className="inline-flex items-center justify-center w-11 h-11 rounded-md bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant text-light-on-surface dark:text-dark-on-surface hover:border-light-primary dark:hover:border-dark-primary active:scale-95 transition-all duration-100 shrink-0"
            >
              <span className="material-symbols-outlined text-[20px]" aria-hidden="true">
                {isDark ? 'light_mode' : 'dark_mode'}
              </span>
            </button>
          )}
        </div>
      )}
    </header>
  );
};
