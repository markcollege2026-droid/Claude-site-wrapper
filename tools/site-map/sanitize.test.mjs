import test from 'node:test';
import assert from 'node:assert/strict';
import {
  sanitizeUrl, sanitizeHar, parseSetCookie, sanitizeHeader, parseCsp, extractFromBundle, redactTextSecrets,
  deepRedactStrings,
} from './sanitize.mjs';

test('sanitizeUrl strips userinfo, fragments, UUIDs, and redacts sensitive query values', () => {
  const out = sanitizeUrl('https://user:pass@Claude.ai:443/chat/123e4567-e89b-12d3-a456-426614174000?code=SECRET&response_type=code&redirect_uri=https%3A%2F%2Fclaude.ai%2Fapi%2Foauth%2Fcallback%3Fstate%3DXYZ#frag');
  assert.ok(!out.includes('user:pass'));
  assert.ok(!out.includes('user@'));
  assert.ok(!out.includes(':pass'));
  assert.ok(!out.includes('SECRET'));
  assert.ok(!out.includes('XYZ'));
  assert.ok(!out.includes('frag'));
  assert.ok(out.includes('https://claude.ai/chat/:uuid'));
  assert.ok(out.includes('response_type=code'));
});

test('sanitizeUrl keeps parameter names while hiding unknown values', () => {
  const out = sanitizeUrl('https://accounts.google.com/o/oauth2/v2/auth?client_id=abcdefghijklmnop.apps.googleusercontent.com&nonce=ABC123&scope=openid%20email');
  assert.ok(out.includes('nonce=[REDACTED]'));
  assert.ok(!out.includes('ABC123'));
  assert.ok(out.includes('client_id=abcdefghijkl...('));
});

test('non-http schemes never leak payloads', () => {
  assert.equal(sanitizeUrl('data:text/html;base64,PHNjcmlwdD5zZWNyZXQ8L3NjcmlwdD4='), 'data:<omitted>');
  assert.equal(sanitizeUrl('javascript:alert(document.cookie)'), 'javascript:<omitted>');
  assert.equal(sanitizeUrl('intent://evil/#Intent;scheme=https;package=x;end'), 'intent:<omitted>');
  assert.equal(sanitizeUrl('blob:https://claude.ai/123e4567-e89b-12d3-a456-426614174000'), 'blob:https://claude.ai/<uuid>');
});

test('set-cookie parsing keeps only names and attributes, never values', () => {
  const parsed = parseSetCookie('sessionKey=sk-ant-sid01-VERYSECRET; Path=/; Domain=.claude.ai; Secure; HttpOnly; SameSite=Lax; Max-Age=3600');
  const s = JSON.stringify(parsed);
  assert.equal(parsed.name, 'sessionKey');
  assert.equal(parsed.value, '[REDACTED]');
  assert.equal(parsed.attributes.domain, '.claude.ai');
  assert.equal(parsed.attributes.httpOnly, true);
  assert.ok(!s.includes('VERYSECRET'));
});

test('header sanitizer redacts cookie/auth/token headers and sanitizes location/referer', () => {
  assert.equal(sanitizeHeader('Cookie', 'sessionKey=abc; other=def'), '[REDACTED]');
  assert.equal(sanitizeHeader('Authorization', 'Bearer abc.def.ghi'), '[REDACTED]');
  assert.equal(sanitizeHeader('X-Session-Token', 'secret'), '[REDACTED]', 'request');
  const loc = sanitizeHeader('Location', 'https://claude.ai/oauth/callback?code=TOPSECRET&state=STATE123', 'response');
  assert.ok(!loc.includes('TOPSECRET'));
  assert.ok(!loc.includes('STATE123'));
  const csp = sanitizeHeader('Content-Security-Policy', "script-src 'self' 'nonce-ABC123' https://challenges.cloudflare.com", 'response');
  assert.ok(!csp.includes('ABC123'));
  assert.ok(csp.includes('https://challenges.cloudflare.com'));
});

test('HAR sanitizer removes bodies, cookie values, tokens, and query values end-to-end', () => {
  const har = {
    log: {
      version: '1.2',
      creator: { name: 'Playwright', version: '1.65.2', comment: 'drop me' },
      pages: [{ id: 'p1', title: 'Claude' }],
      entries: [{
        pageref: 'p1',
        startedDateTime: '2026-12-08T00:00:00Z',
        time: 10,
        request: {
          method: 'POST',
          url: 'https://claude.ai/api/auth/login?email=someone@example.com&token=tok',
          headers: [
            { name: 'Cookie', value: 'sessionKey=supersecret' },
            { name: 'Authorization', value: 'Bearer eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiIxIn0.sig' },
            { name: 'Content-Type', value: 'application/json' },
          ],
          cookies: [{ name: 'sessionKey', value: 'supersecret' }],
          queryString: [{ name: 'email', value: 'someone@example.com' }],
          postData: { mimeType: 'application/json', text: '{"email":"someone@example.com","password":"hunter2"}' },
        },
        response: {
          status: 200,
          statusText: 'OK',
          headers: [
            { name: 'Set-Cookie', value: 'sessionKey=supersecret; HttpOnly; Secure; Path=/' },
            { name: 'Content-Type', value: 'application/json' },
          ],
          cookies: [{ name: 'sessionKey', value: 'supersecret', httpOnly: true, secure: true, path: '/' }],
          redirectURL: '',
          content: { size: 100, mimeType: 'application/json', text: '{"token":"supersecret","sk":"sk-ant-api03-abcdef123456"}' },
        },
      }],
    },
  };
  const clean = sanitizeHar(har);
  const serialized = JSON.stringify(clean);
  for (const forbidden of ['supersecret', 'someone@example.com', 'hunter2', 'sk-ant-api03-abcdef', 'eyJhbGci', 'drop me']) {
    assert.ok(!serialized.includes(forbidden), `leaked ${forbidden}`);
  }
  assert.equal(clean.log.entries[0].request.postData.text, '[REDACTED_BODY]');
  assert.equal(clean.log.entries[0].response.content.text, undefined);
});

test('redactTextSecrets catches API keys, JWTs, Bearer tokens and OAuth codes', () => {
  const s = redactTextSecrets('key=sk-ant-api03-abcdefghijk jwt=eyJaaaaaa.eyJbbbbbb.cccc auth=Bearer abcdef123456 code=4/0Aabcdefghijklmnopqrstuv');
  assert.ok(!s.includes('abcdefghijk'));
  assert.ok(!s.includes('eyJaaaaaa'));
  assert.ok(!s.includes('abcdef123456'));
  assert.ok(!s.includes('4/0A'));
});

test('CSP parser extracts directives and strips nonces', () => {
  const csp = parseCsp("default-src 'self'; connect-src 'self' https://api.anthropic.com wss://featuregates.org; script-src 'nonce-XYZ' https://js.stripe.com");
  assert.deepEqual(csp['connect-src'], ['\'self\'', 'https://api.anthropic.com', 'wss://featuregates.org']);
  assert.equal(csp['script-src'][0], "'nonce-[REDACTED]'");
});

test('bundle extractor finds origins, API routes and provider signals without throwing on minified JS', () => {
  const js = 'const a="https://statsigapi.net/v1/initialize",b="https://challenges.cloudflare.com/turnstile/v0/api.js",c="/api/auth/google",d="/api/organizations/{organization_uuid}/integrations",e="https://accounts.google.com/o/oauth2/auth?client_id=x",f="https://js.stripe.com/v3";fetch(c);fetch(d);';
  const out = extractFromBundle(js);
  const origins = out.origins.map((o) => o.origin);
  assert.ok(origins.includes('https://statsigapi.net'));
  assert.ok(origins.includes('https://challenges.cloudflare.com'));
  assert.ok(origins.includes('https://accounts.google.com'));
  assert.ok(origins.includes('https://js.stripe.com'));
  assert.ok(out.apiRoutes.includes('/api/auth/google'));
  assert.ok(out.providerSignals.includes('google-oauth'));
  assert.ok(out.providerSignals.includes('cloudflare-turnstile'));
  assert.ok(out.providerSignals.includes('stripe'));
});

test('bundle extractor catches domain literals, bare /api routes and lazy Vite chunks', () => {
  const js = 'const idp="appleid.apple.com",sg="statsigapi.net",sentry="o123.ingest.us.sentry.io",wild="*.claudemcpcontent.com",ep="/api/auth/apple",lazy="./connectors-aB3dEf12.js";import(lazy);';
  const out = extractFromBundle(js);
  assert.ok(out.domainLiterals.includes('appleid.apple.com'));
  assert.ok(out.domainLiterals.includes('statsigapi.net'));
  assert.ok(out.domainLiterals.includes('*.claudemcpcontent.com'));
  assert.ok(out.apiRoutes.includes('/api/auth/apple'));
  assert.ok(out.lazyChunks.includes('./connectors-aB3dEf12.js'));
  assert.ok(out.providerSignals.includes('apple-oauth'));
  assert.ok(out.providerSignals.includes('statsig'));
  assert.ok(out.providerSignals.includes('sentry'));
});

test('deepRedactStrings survives cyclic graphs and refuses to walk class instances', () => {
  class FakePage { constructor() { this.self = this; this.secret = 'sk-ant-api03-shouldnotwalk'; } }
  const cyclic = { name: 'flow', url: 'https://claude.ai/cb?code=TOPSECRET' };
  cyclic.me = cyclic;
  cyclic.page = new FakePage();
  const out = deepRedactStrings(cyclic);
  const s = JSON.stringify(out);
  assert.ok(!s.includes('TOPSECRET'));
  assert.ok(!s.includes('shouldnotwalk'));
  assert.equal(out.me, '[circular omitted]');
  assert.equal(out.page, '[non-plain object omitted]');
});
