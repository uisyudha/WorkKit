import React, { useMemo, useState } from 'react';

interface JsonPrettyViewerProps {
  data: unknown;
  maxHeightClass?: string;
}

type TokenKind = 'key' | 'string' | 'number' | 'boolean' | 'null' | 'punct' | 'plain';

interface JsonToken {
  kind: TokenKind;
  text: string;
}

const TOKEN_CLASSES: Record<TokenKind, string> = {
  key: 'text-light-primary dark:text-dark-primary font-medium',
  string: 'text-emerald-700 dark:text-emerald-300',
  number: 'text-amber-700 dark:text-amber-300',
  boolean: 'text-violet-700 dark:text-violet-300 font-medium',
  null: 'text-slate-500 dark:text-slate-400 italic',
  punct: 'text-light-on-surface-variant dark:text-dark-on-surface-variant',
  plain: 'text-light-on-surface dark:text-dark-on-surface',
};

function tokenizeJsonLine(line: string): JsonToken[] {
  const tokens: JsonToken[] = [];
  const regex =
    /("(?:\\u[a-fA-F0-9]{4}|\\[^u]|[^\\"])*"(?:\s*:)?|\b(?:true|false|null)\b|-?\d+(?:\.\d*)?(?:[eE][+\-]?\d+)?|[{}\[\],:])/g;

  let lastIndex = 0;
  let match: RegExpExecArray | null;

  while ((match = regex.exec(line)) !== null) {
    if (match.index > lastIndex) {
      tokens.push({ kind: 'plain', text: line.slice(lastIndex, match.index) });
    }
    const raw = match[0];
    if (raw.startsWith('"')) {
      if (raw.endsWith(':')) {
        const colonIdx = raw.lastIndexOf(':');
        tokens.push({ kind: 'key', text: raw.slice(0, colonIdx) });
        tokens.push({ kind: 'punct', text: raw.slice(colonIdx) });
      } else {
        tokens.push({ kind: 'string', text: raw });
      }
    } else if (raw === 'true' || raw === 'false') {
      tokens.push({ kind: 'boolean', text: raw });
    } else if (raw === 'null') {
      tokens.push({ kind: 'null', text: raw });
    } else if (/^[{}\[\],:]$/.test(raw)) {
      tokens.push({ kind: 'punct', text: raw });
    } else {
      tokens.push({ kind: 'number', text: raw });
    }
    lastIndex = regex.lastIndex;
  }

  if (lastIndex < line.length) {
    tokens.push({ kind: 'plain', text: line.slice(lastIndex) });
  }

  return tokens;
}

export const JsonPrettyViewer: React.FC<JsonPrettyViewerProps> = ({
  data,
  maxHeightClass = 'max-h-[460px]',
}) => {
  const [searchQuery, setSearchQuery] = useState('');
  const [wrapLines, setWrapLines] = useState(false);

  const prettyText = useMemo(() => {
    if (typeof data === 'string') {
      const trimmed = data.trim();
      if (!trimmed) return '';
      try {
        return JSON.stringify(JSON.parse(trimmed), null, 2);
      } catch {
        return data;
      }
    }
    try {
      return JSON.stringify(data ?? null, null, 2);
    } catch {
      return String(data);
    }
  }, [data]);

  const lines = useMemo(() => prettyText.split('\n'), [prettyText]);

  const normalizedQuery = searchQuery.trim().toLowerCase();
  const matchCount = useMemo(() => {
    if (!normalizedQuery) return 0;
    return lines.reduce(
      (acc, line) => (line.toLowerCase().includes(normalizedQuery) ? acc + 1 : acc),
      0
    );
  }, [lines, normalizedQuery]);

  const handleDownload = () => {
    const blob = new Blob([prettyText], { type: 'application/json;charset=utf-8' });
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    a.download = `satusehat-response-${Date.now()}.json`;
    a.click();
    URL.revokeObjectURL(url);
  };

  return (
    <div className="flex flex-col gap-gutter-sm">
      {/* Toolbar: Search + Wrap + Download */}
      <div className="flex flex-wrap items-center justify-between gap-gutter-sm">
        <div className="relative flex-1 min-w-[160px]">
          <span
            className="material-symbols-outlined text-[16px] text-light-on-surface-variant dark:text-dark-on-surface-variant absolute left-2.5 top-1/2 -translate-y-1/2 pointer-events-none"
            aria-hidden="true"
          >
            search
          </span>
          <input
            type="text"
            value={searchQuery}
            onChange={(e) => setSearchQuery(e.target.value)}
            placeholder="Cari key atau nilai di JSON..."
            aria-label="Filter JSON lines"
            className="w-full min-h-[34px] pl-8 pr-16 py-1 rounded bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant font-mono text-mono-sm text-light-on-surface dark:text-dark-on-surface focus:border-light-primary dark:focus:border-dark-primary focus:outline-none"
          />
          {normalizedQuery && (
            <span className="absolute right-2.5 top-1/2 -translate-y-1/2 font-mono text-[11px] text-light-on-surface-variant dark:text-dark-on-surface-variant tabular-nums">
              {matchCount} baris
            </span>
          )}
        </div>

        <div className="flex items-center gap-gutter-xs shrink-0">
          <button
            type="button"
            onClick={() => setWrapLines((w) => !w)}
            aria-pressed={wrapLines}
            className={`min-h-[34px] px-2.5 py-1 rounded border font-label text-[11px] whitespace-nowrap shrink-0 transition-colors ${
              wrapLines
                ? 'bg-light-primary-container dark:bg-dark-primary-container text-light-on-primary-container dark:text-dark-on-primary-container border-light-primary dark:border-dark-primary'
                : 'bg-light-surface-container dark:bg-dark-surface-container text-light-on-surface-variant dark:text-dark-on-surface-variant border-light-outline-variant dark:border-dark-outline-variant hover:text-light-on-surface dark:hover:text-dark-on-surface'
            }`}
          >
            Wrap
          </button>
          <button
            type="button"
            onClick={handleDownload}
            className="min-h-[34px] inline-flex items-center gap-1 px-2.5 py-1 rounded bg-light-surface-container dark:bg-dark-surface-container border border-light-outline-variant dark:border-dark-outline-variant text-light-on-surface-variant dark:text-dark-on-surface-variant hover:text-light-primary dark:hover:text-dark-primary font-label text-[11px] whitespace-nowrap shrink-0 transition-colors"
          >
            <span className="material-symbols-outlined text-[14px]" aria-hidden="true">
              download
            </span>
            <span>.json</span>
          </button>
        </div>
      </div>

      {/* Syntax-Highlighted Pretty JSON */}
      <div
        className={`${maxHeightClass} overflow-auto rounded bg-light-surface-container dark:bg-dark-surface-container-lowest border border-light-outline-variant dark:border-dark-outline-variant p-gutter-sm font-mono text-mono-sm leading-relaxed`}
      >
        <div className="min-w-fit">
          {lines.map((line, idx) => {
            const isMatch = normalizedQuery ? line.toLowerCase().includes(normalizedQuery) : false;
            const tokens = tokenizeJsonLine(line);
            return (
              <div
                key={idx}
                className={`flex items-start gap-3 px-1.5 rounded-sm ${
                  isMatch
                    ? 'bg-light-warning-container/60 dark:bg-dark-warning-container/50'
                    : 'hover:bg-light-surface-container-high/40 dark:hover:bg-dark-surface-container/60'
                }`}
              >
                <span className="select-none w-8 text-right text-[11px] text-light-outline dark:text-dark-outline tabular-nums shrink-0 pt-[1px]">
                  {idx + 1}
                </span>
                <span
                  className={
                    wrapLines ? 'whitespace-pre-wrap break-all' : 'whitespace-pre'
                  }
                >
                  {tokens.map((tok, tIdx) => (
                    <span key={tIdx} className={TOKEN_CLASSES[tok.kind]}>
                      {tok.text}
                    </span>
                  ))}
                </span>
              </div>
            );
          })}
        </div>
      </div>
    </div>
  );
};
