import { test } from 'node:test';
import assert from 'node:assert/strict';

async function moduleFor(userAgent, search, store = new Map()) {
  globalThis.window = {
    navigator: { userAgent },
    location: { search },
    sessionStorage: { getItem: k => store.get(k) ?? null, setItem: (k,v) => store.set(k,v) },
  };
  return import(`../src/lib/nativeFinance.ts?case=${Math.random()}`);
}
test('Android launcher enters native Budget mode and persists across navigation', async () => {
  const m = await moduleFor('Android Chrome', '?nexa_android=1');
  assert.equal(m.isNativeWorkspace(),true);
  window.location.search = '';
  assert.equal(m.isNativeWorkspace(),true);
  assert.match(m.FINANCE_INTENT,/^intent:\/\/open#Intent;scheme=nexa-finance;package=com\.nexa\.finance;/);
  assert.match(m.FINANCE_ADD_INTENT,/^intent:\/\/open\/add#Intent;/);
});
test('regular web or mobile visits retain legacy online budget', async () => {
  const a = await moduleFor('Android Chrome', '');
  assert.equal(a.isNativeWorkspace(),false);
  const b = await moduleFor('Desktop Chrome', '?nexa_android=1');
  assert.equal(b.isNativeWorkspace(),false);
});
test('missing Android app falls back to install information, not cloud transactions',async () => {
  const m = await moduleFor('Android Chrome','?native_missing=1');
  assert.equal(m.isNativeWorkspace(),true);
  assert.ok(m.FINANCE_INTENT.includes('native_missing%3D1'));
});
