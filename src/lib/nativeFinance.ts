// Only a UI mode flag. This file never reads a native database or sends any bank data.
const MODE_KEY = 'nexa-native-workspace';
const INTENT_TAIL = '#Intent;scheme=nexa-finance;package=com.nexa.finance;' +
  'S.browser_fallback_url=https%3A%2F%2Fnexa-mauve-pi.vercel.app%2Fbudget%3Fnative_missing%3D1;end';
export const FINANCE_INTENT = 'intent://open' + INTENT_TAIL;
export const FINANCE_ADD_INTENT = 'intent://open/add' + INTENT_TAIL;
let nativeSession = false;

export function isNativeWorkspace(): boolean {
  if (typeof window === 'undefined' || !/Android/i.test(window.navigator.userAgent)) return false;
  const params = new URLSearchParams(window.location.search);
  if (params.get('nexa_android') === '1' || params.get('native_missing') === '1') {
    nativeSession = true;
    try { window.sessionStorage.setItem(MODE_KEY, '1'); } catch { /* private browsing */ }
    return true;
  }
  if (nativeSession) return true;
  try { return window.sessionStorage.getItem(MODE_KEY) === '1'; } catch { return false; }
}
