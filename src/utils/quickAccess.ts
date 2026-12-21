import { QuickAccessShortcut } from '../types';
import { normalizeBrowserInput } from './adShield';

const QUICK_ACCESS_STORAGE_KEY = 'workkit_quick_access_shortcuts_v1';

export const DEFAULT_QUICK_ACCESS_SHORTCUTS: QuickAccessShortcut[] = [
  {
    id: 'qa_google',
    label: 'Google',
    url: 'https://www.google.com',
    icon: 'travel_explore',
    brandKey: 'google',
  },
  {
    id: 'qa_youtube',
    label: 'YouTube',
    url: 'https://m.youtube.com',
    icon: 'smart_display',
    brandKey: 'youtube',
  },
  {
    id: 'qa_wikipedia',
    label: 'Wikipedia',
    url: 'https://id.wikipedia.org',
    icon: 'menu_book',
    brandKey: 'wikipedia',
  },
  {
    id: 'qa_jkn',
    label: 'Portal JKN',
    url: 'https://bpjs-kesehatan.go.id',
    icon: 'local_hospital',
    brandKey: 'jkn',
  },
];

export function loadQuickAccessShortcuts(): QuickAccessShortcut[] {
  if (typeof localStorage === 'undefined') {
    return DEFAULT_QUICK_ACCESS_SHORTCUTS;
  }
  try {
    const raw = localStorage.getItem(QUICK_ACCESS_STORAGE_KEY);
    if (!raw) return DEFAULT_QUICK_ACCESS_SHORTCUTS;
    const parsed = JSON.parse(raw) as unknown;
    if (!Array.isArray(parsed)) return DEFAULT_QUICK_ACCESS_SHORTCUTS;
    const valid = parsed.filter(
      (item): item is QuickAccessShortcut =>
        Boolean(item) &&
        typeof item === 'object' &&
        typeof (item as QuickAccessShortcut).id === 'string' &&
        typeof (item as QuickAccessShortcut).label === 'string' &&
        typeof (item as QuickAccessShortcut).url === 'string' &&
        (item as QuickAccessShortcut).label.trim().length > 0 &&
        (item as QuickAccessShortcut).url.trim().length > 0
    );
    return valid.length > 0 ? valid : DEFAULT_QUICK_ACCESS_SHORTCUTS;
  } catch {
    return DEFAULT_QUICK_ACCESS_SHORTCUTS;
  }
}

export function saveQuickAccessShortcuts(shortcuts: QuickAccessShortcut[]): void {
  if (typeof localStorage === 'undefined') return;
  try {
    localStorage.setItem(QUICK_ACCESS_STORAGE_KEY, JSON.stringify(shortcuts));
  } catch {
    // Ignore storage quota or private mode failures
  }
}

export function normalizeShortcutUrl(rawInput: string): string {
  const normalized = normalizeBrowserInput(rawInput);
  return normalized.startsWith('http://') || normalized.startsWith('https://')
    ? normalized
    : `https://${normalized}`;
}

export function extractDomainDisplay(rawUrl: string): string {
  try {
    return new URL(rawUrl).hostname.replace(/^www\./i, '');
  } catch {
    return rawUrl.replace(/^https?:\/\//i, '').split('/')[0] || rawUrl;
  }
}
