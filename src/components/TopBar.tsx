import React from 'react';

interface TopBarProps {
  title: string;
  onBack: () => void;
  rightSlot?: React.ReactNode;
}

export const TopBar: React.FC<TopBarProps> = ({ title, onBack, rightSlot }) => {
  return (
    <header className="px-page-margin h-14 flex items-center justify-between border-b border-light-outline-variant dark:border-dark-outline-variant shrink-0 bg-light-surface dark:bg-dark-surface">
      <div className="flex items-center gap-gutter-md min-w-0">
        <button
          type="button"
          onClick={onBack}
          aria-label="Back to WorkBench"
          className="inline-flex items-center justify-center w-9 h-9 rounded bg-light-surface-container-low dark:bg-dark-surface-container-low border border-light-outline-variant dark:border-dark-outline-variant text-light-on-surface dark:text-dark-on-surface hover:bg-light-surface-container dark:hover:bg-dark-surface-container transition-colors duration-100 shrink-0"
        >
          <span className="material-symbols-outlined text-[20px]">arrow_back</span>
        </button>
        <h1 className="font-headline text-headline-lg-mobile text-light-on-surface dark:text-dark-on-surface truncate">
          {title}
        </h1>
      </div>

      {rightSlot && <div className="shrink-0">{rightSlot}</div>}
    </header>
  );
};
