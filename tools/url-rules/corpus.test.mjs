// Local, zero-dependency cross-check of the shared URL-policy TSV corpus consumed by JVM JUnit
// (CorpusDrivenUrlPolicyTest). Run: `node --test tools/url-rules/corpus.test.mjs`.
//
// What Node independently verifies:
//  1. Corpus schema, unique IDs, exact column count, valid surfaces & booleans, no control chars.
//  2. Required coverage: allowed pass, denied fail, lookalikes, userinfo, non-HTTPS, javascript:,
//     intent:, open redirects, path boundaries, data:/blob: popups, tunnels.
//  3. Host-identity agreement with WHATWG `new URL()` for standard ASCII HTTPS URLs (our Kotlin
//     parser deliberately refuses inputs WHATWG normalizes dangerously: backslashes, userinfo,
//     non-ASCII/IDN hosts, control chars, non-443 ports, encoded dot/slash path separators).
//  4. No real credentials, deliverable email addresses, or plausible session tokens in fixtures.
import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const here = path.dirname(fileURLToPath(import.meta.url));
const tsvPath = path.resolve(here, '../../app/src/test/resources/url-policy-cases.tsv');
const SURFACES = new Set(['PRIMARY_DOCUMENT', 'AUTH_WINDOW_DOCUMENT', 'SUBDOCUMENT', 'SUBRESOURCE', 'TUNNEL']);

function loadCorpus() {
  const lines = readFileSync(tsvPath, 'utf8').split('\n');
  return lines
    .filter((l) => l.trim() !== '' && !l.startsWith('#'))
    .map((line, idx) => {
      const cols = line.split('\t');
      assert.equal(cols.length, 8, `line ${idx + 1} must have 8 tab-separated columns`);
      const [id, category, surface, gesture, expectAllowed, reasonContains, expectedHost, url] = cols;
      return {
        id: id.trim(), category: category.trim(), surface: surface.trim(),
        gesture: gesture.trim() === 'true', expectAllowed: expectAllowed.trim() === 'true',
        reasonContains: reasonContains === '-' ? null : reasonContains,
        expectedHost: expectedHost === '-' ? null : expectedHost,
        url,
      };
    });
}

test('corpus schema, unique IDs and required attack/allow coverage', () => {
  const cases = loadCorpus();
  assert.ok(cases.length >= 85, `expected >=85 cases, got ${cases.length}`);
  assert.equal(new Set(cases.map((c) => c.id)).size, cases.length, 'duplicate case id');
  const categories = new Set(cases.map((c) => c.category));
  for (const req of ['allowed', 'lookalike', 'userinfo', 'non-https', 'javascript', 'intent', 'open-redirect', 'path-boundary', 'data-blob-popup', 'tunnel']) {
    assert.ok(categories.has(req), `missing category ${req}`);
  }
  assert.ok(cases.some((c) => c.expectAllowed), 'must include allowed-pass cases');
  assert.ok(cases.some((c) => !c.expectAllowed), 'must include denied-fail cases');
  for (const c of cases) {
    assert.ok(SURFACES.has(c.surface), `${c.id}: bad surface ${c.surface}`);
    assert.ok(!/[\u0000-\u0008\u000b\u000c\u000e-\u001f\u007f]/.test(c.url), `${c.id}: raw control char in TSV`);
    assert.ok(!/[\t\r\n]/.test(c.id), `${c.id}: control char in id`);
    if (c.expectAllowed) assert.match(c.reasonContains || '', /^ALLOW:/, `${c.id}: allowed case expects ALLOW:`);
    if (!c.expectAllowed) assert.match(c.reasonContains || '', /^DENY:/, `${c.id}: denied case expects DENY:`);
  }
});

test('WHATWG URL host extraction agrees on canonical ASCII https inputs', () => {
  let crossChecked = 0;
  for (const c of loadCorpus()) {
    if (!c.url.startsWith('https://') && !c.url.startsWith('HTTPS://')) {
      if (!c.url.includes('://') || !/^https:/i.test(c.url)) continue;
    }
    // Inputs our strict parser intentionally refuses before host comparison:
    if (c.reasonContains && /userinfo|backslash|non-canonical|ip-literal|control-or-space|malformed-port|non-default-port|percent-in-host|non-ascii|missing-scheme|empty-host|bad-percent|cleartext|forbidden-scheme|non-web-scheme/.test(c.reasonContains)) continue;
    if (/[\\\s\u0080-\uffff]/.test(c.url) || c.url.includes('@')) continue;
    let u;
    try { u = new URL(c.url); } catch { continue; }
    if (/%[0-9a-f]{2}/i.test(u.host)) continue;
    const canonical = u.hostname.toLowerCase().replace(/\.$/, '');
    if (c.expectedHost) {
      assert.equal(canonical, c.expectedHost, `${c.id}: WHATWG host ${canonical} != ${c.expectedHost}`);
      crossChecked++;
    }
    if (c.reasonContains === 'DENY:host-not-allowlisted') {
      assert.notEqual(canonical, 'claude.ai', `${c.id}: lookalike must not canonicalize to claude.ai`);
    }
  }
  assert.ok(crossChecked >= 40, `expected >=40 independent WHATWG host cross-checks, got ${crossChecked}`);
});

test('fixtures never contain deliverable emails or real tokens', () => {
  for (const c of loadCorpus()) {
    if (c.category === 'userinfo') continue; // `host@evil` authority attack fixtures are not emails.
    const emails = c.url.match(/[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}/g) || [];
    for (const e of emails) {
      const decoded = decodeURIComponent(e);
      assert.ok(decoded.endsWith('.invalid') || decoded.endsWith('@example.com'), `${c.id}: non-test email ${decoded}`);
    }
    assert.ok(!/Bearer\s+[A-Za-z0-9_-]{12,}/i.test(c.url), `${c.id}: bearer token in fixture`);
    assert.ok(!/eyJ[A-Za-z0-9_-]{10,}\.[A-Za-z0-9_-]{10,}\./.test(c.url), `${c.id}: JWT in fixture`);
  }
});
