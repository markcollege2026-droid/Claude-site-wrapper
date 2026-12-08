// Pure, dependency-free sanitization and extraction helpers for the claude.ai dependency mapper.
// Design rule: preserve *structure* (origins, paths, parameter names, cookie attributes) and never
// preserve credential material (cookie values, tokens, codes, request/response bodies).

const BENIGN_QUERY_KEYS = new Set([
  'response_type', 'scope', 'prompt', 'hl', 'theme', 'ux_mode', 'flowName', 'access_type',
  'include_granted_scopes', 'login_flow', 'app', 'platform', 'next', 'returnTo', 'return_to',
  'signup', 'mode', 'type', 'provider', 'source', 'v', 'ver', 'version',
]);

const REDACTED = '[REDACTED]';
const UUID_RE = /[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}/gi;

export function redactTextSecrets(input) {
  if (typeof input !== 'string') return input;
  return input
    .replace(/sk-ant-[A-Za-z0-9_\-]{8,}/g, 'sk-ant-[REDACTED]')
    .replace(/\bBearer\s+[A-Za-z0-9._~+/=-]{8,}/gi, 'Bearer [REDACTED]')
    .replace(/\beyJ[A-Za-z0-9_-]{6,}\.[A-Za-z0-9_-]{6,}\.[A-Za-z0-9_-]*\b/g, '[JWT_REDACTED]')
    .replace(/([?&#](?:code|state|nonce|token|access_token|id_token|refresh_token|session|sessionkey|session_key|key|ticket|login_hint|email|o2code|cf_chl_tk)=)[^&#\s]*/gi, `$1${REDACTED}`)
    .replace(/(4\/[0-9A-Za-z_-]{20,})/g, '[OAUTH_CODE_REDACTED]');
}

export function sanitizePath(pathname) {
  if (!pathname) return '/';
  return pathname
    .replace(UUID_RE, ':uuid')
    .split('/')
    .map((seg) => (seg.length > 64 ? `<opaque:${seg.length}>` : redactTextSecrets(seg)))
    .join('/')
    .slice(0, 300);
}

export function sanitizeQuery(searchParams, depth = 0) {
  const out = {};
  for (const [key, value] of searchParams.entries()) {
    const lower = key.toLowerCase();
    if (out[key] === undefined) {
      if ((lower === 'redirect_uri' || lower === 'continue' || lower === 'return_url' || lower === 'url') && depth < 2) {
        out[key] = sanitizeUrl(value, depth + 1);
      } else if (lower === 'client_id') {
        // Public OAuth client identifier: keep prefix + length so apps can be distinguished without
        // copying full identifiers into reports.
        out[key] = value.length <= 24 ? value : `${value.slice(0, 12)}...(${value.length} chars)`;
      } else if (BENIGN_QUERY_KEYS.has(key) || BENIGN_QUERY_KEYS.has(lower)) {
        out[key] = redactTextSecrets(String(value)).slice(0, 120);
      } else {
        out[key] = REDACTED;
      }
    }
  }
  return out;
}

export function sanitizeUrl(raw, depth = 0) {
  if (!raw || typeof raw !== 'string') return String(raw ?? '');
  const text = raw.trim();
  if (/^(data|blob|about|javascript|intent|content|file):/i.test(text)) {
    const colon = text.indexOf(':');
    const scheme = text.slice(0, colon).toLowerCase();
    if (scheme === 'blob') {
      const inner = text.slice(colon + 1);
      const originMatch = inner.match(/^(https?:\/\/[^/]+)\//i);
      return originMatch ? `blob:${originMatch[1].toLowerCase()}/<uuid>` : 'blob:<opaque>';
    }
    return `${scheme}:<omitted>`;
  }
  try {
    const u = new URL(text);
    const hasUserinfo = Boolean(u.username || u.password);
    const port = u.port ? `:${u.port}` : '';
    const origin = `${u.protocol.toLowerCase()}//${u.hostname.toLowerCase()}${port}`;
    const path = sanitizePath(u.pathname);
    const query = u.search ? sanitizeQuery(u.searchParams, depth) : undefined;
    const qKeys = [...new Set([...u.searchParams.keys()])];
    const displayQuery = qKeys.length
      ? `?${qKeys.map((k) => {
        const v = query[k];
        return v === REDACTED ? `${encodeURIComponent(k)}=${REDACTED}` : `${encodeURIComponent(k)}=${encodeURIComponent(String(v))}`;
      }).join('&')}`
      : '';
    return redactTextSecrets(`${origin}${path}${displayQuery}${hasUserinfo ? ' [userinfo-removed]' : ''}`);
  } catch {
    return redactTextSecrets(text.slice(0, 160));
  }
}

export function describeUrl(raw) {
  try {
    const u = new URL(raw);
    return {
      scheme: u.protocol.replace(':', '').toLowerCase(),
      host: u.hostname.toLowerCase(),
      port: u.port || (u.protocol === 'https:' || u.protocol === 'wss:' ? '443' : u.protocol === 'http:' || u.protocol === 'ws:' ? '80' : ''),
      origin: `${u.protocol.toLowerCase()}//${u.host.toLowerCase()}`,
      path: sanitizePath(u.pathname),
      queryKeys: [...new Set([...u.searchParams.keys()])].sort(),
      sanitizedUrl: sanitizeUrl(raw),
      hasFragment: Boolean(u.hash),
      hasUserinfo: Boolean(u.username || u.password),
    };
  } catch {
    return {
      scheme: raw?.split(':')[0]?.toLowerCase() || '',
      host: null,
      origin: null,
      path: null,
      queryKeys: [],
      sanitizedUrl: sanitizeUrl(raw),
      hasFragment: false,
      hasUserinfo: false,
    };
  }
}

const DROP_REQUEST_HEADERS = new Set([
  'cookie', 'authorization', 'proxy-authorization', 'x-api-key', 'anthropic-api-key',
  'x-auth-token', 'x-csrf-token', 'x-csrf', 'x-xsrf-token', 'x-session-token',
]);
const DROP_RESPONSE_HEADERS = new Set([
  'authorization', 'proxy-authenticate', 'x-api-key',
]);

export function parseSetCookie(line) {
  if (typeof line !== 'string') return { name: '', value: REDACTED, attributes: {} };
  const parts = line.split(';').map((p) => p.trim()).filter(Boolean);
  const first = parts.shift() || '';
  const eq = first.indexOf('=');
  const name = eq >= 0 ? first.slice(0, eq) : first;
  const attributes = {};
  for (const part of parts) {
    const i = part.indexOf('=');
    const k = (i >= 0 ? part.slice(0, i) : part).trim().toLowerCase();
    const normalizedKey = { 'max-age': 'maxAge', samesite: 'sameSite', httponly: 'httpOnly' }[k] || k;
    if (k === 'expires' || k === 'max-age') {
      attributes[normalizedKey] = 'present';
    } else if (k === 'domain' || k === 'path' || k === 'samesite' || k === 'partitioned' || k === 'priority') {
      attributes[normalizedKey] = i >= 0 ? part.slice(i + 1).trim() : true;
    } else if (k === 'secure' || k === 'httponly') {
      attributes[normalizedKey] = true;
    } else {
      attributes[normalizedKey] = 'present';
    }
  }
  return { name: redactTextSecrets(name).slice(0, 80), value: REDACTED, attributes };
}

export function sanitizeHeader(name, rawValue, kind = 'request') {
  const lower = String(name).toLowerCase();
  const value = Array.isArray(rawValue) ? rawValue.join('\n') : String(rawValue ?? '');
  if (lower === 'set-cookie') {
    return JSON.stringify(value.split(/\n(?=[^;,=\s]+=)/).map(parseSetCookie));
  }
  if (kind === 'request' && DROP_REQUEST_HEADERS.has(lower)) return REDACTED;
  if (kind === 'response' && DROP_RESPONSE_HEADERS.has(lower)) return REDACTED;
  if (lower === 'location' || lower === 'referer' || lower === 'origin') return sanitizeUrl(value);
  if (lower.includes('csp') || lower.includes('content-security-policy')) {
    return value.replace(/'nonce-[^']+'/gi, "'nonce-[REDACTED]'").slice(0, 12000);
  }
  // Unknown x-* headers can carry signed tokens (e.g. signed upload URLs); redact token-like ones.
  if (/token|secret|signature|credential|session|auth/i.test(lower) && lower !== 'www-authenticate') {
    return REDACTED;
  }
  return redactTextSecrets(value).slice(0, 4000);
}

export function sanitizeHeaderList(headers, kind = 'request') {
  return (headers || []).map((h) => ({
    name: h.name,
    value: sanitizeHeader(h.name, h.value, kind),
  }));
}

export function sanitizeCookie(c) {
  return {
    name: redactTextSecrets(String(c.name || '')).slice(0, 80),
    value: REDACTED,
    domain: c.domain || '',
    path: c.path || '/',
    expires: c.expires && c.expires > 0 ? 'present' : -1,
    httpOnly: Boolean(c.httpOnly),
    secure: Boolean(c.secure),
    sameSite: c.sameSite || '',
  };
}

export function sanitizeHar(har) {
  const log = har?.log || {};
  const entries = (log.entries || []).map((e) => {
    const req = e.request || {};
    const res = e.response || {};
    return {
      pageref: e.pageref,
      startedDateTime: e.startedDateTime,
      time: e.time,
      request: {
        method: req.method,
        url: sanitizeUrl(req.url),
        httpVersion: req.httpVersion,
        cookies: (req.cookies || []).map((c) => ({ name: c.name, value: REDACTED })),
        headers: sanitizeHeaderList(req.headers, 'request'),
        queryString: (req.queryString || []).map((q) => ({ name: q.name, value: REDACTED })),
        headersSize: req.headersSize ?? -1,
        bodySize: req.bodySize ?? -1,
        ...(req.postData ? {
          postData: {
            mimeType: req.postData.mimeType || '',
            size: req.postData.text ? req.postData.text.length : (req.bodySize ?? -1),
            text: '[REDACTED_BODY]',
            ...(req.postData.params ? { params: req.postData.params.map((p) => ({ name: p.name, value: REDACTED })) } : {}),
          },
        } : {}),
      },
      response: {
        status: res.status,
        statusText: res.statusText,
        httpVersion: res.httpVersion,
        cookies: (res.cookies || []).map(sanitizeCookie),
        headers: sanitizeHeaderList(res.headers, 'response'),
        redirectURL: res.redirectURL ? sanitizeUrl(res.redirectURL) : '',
        headersSize: res.headersSize ?? -1,
        bodySize: res.bodySize ?? -1,
        content: {
          size: res.content?.size ?? 0,
          mimeType: res.content?.mimeType || '',
          // Response bodies are intentionally never persisted in HAR artifacts.
        },
      },
      cache: {},
      timings: e.timings || {},
      serverIPAddress: undefined,
      _resourceType: e._resourceType,
    };
  });
  const clean = {
    log: {
      version: '1.2',
      creator: { name: 'claude-wrapper-site-map (sanitized)', version: '1.0.0' },
      browser: log.browser ? { name: log.browser.name, version: log.browser.version } : undefined,
      pages: (log.pages || []).map((p) => ({
        id: p.id,
        startedDateTime: p.startedDateTime,
        title: redactTextSecrets(String(p.title || '')).slice(0, 120),
        pageTimings: p.pageTimings || {},
      })),
      entries,
    },
  };
  return deepRedactStrings(clean);
}

/**
 * Walk string values (never serialized JSON text) so escaping can never be corrupted by regex edits.
 * Cycle-safe, depth-bounded, and restricted to plain objects/arrays so live library handles (e.g. a
 * Playwright Page) are never traversed.
 */
export function deepRedactStrings(value, seen = new WeakSet(), depth = 0) {
  if (typeof value === 'string') return redactTextSecrets(value);
  if (value === null || typeof value !== 'object') return value;
  if (depth > 40) return '[max-depth]';
  if (seen.has(value)) return '[circular omitted]';
  if (Array.isArray(value)) {
    seen.add(value);
    const out = value.map((v) => deepRedactStrings(v, seen, depth + 1));
    seen.delete(value);
    return out;
  }
  const proto = Object.getPrototypeOf(value);
  if (proto !== Object.prototype && proto !== null) return '[non-plain object omitted]';
  seen.add(value);
  const out = {};
  for (const [k, v] of Object.entries(value)) {
    if (v !== undefined) out[k] = deepRedactStrings(v, seen, depth + 1);
  }
  seen.delete(value);
  return out;
}

export function parseCsp(headerValue) {
  if (!headerValue) return {};
  const directives = {};
  for (const part of headerValue.split(';')) {
    const trimmed = part.trim();
    if (!trimmed) continue;
    const [name, ...rest] = trimmed.split(/\s+/);
    directives[name.toLowerCase()] = rest.map((s) => s.replace(/^'nonce-.*'$/i, "'nonce-[REDACTED]'"));
  }
  return directives;
}

export function hostFromSourceExpression(expr) {
  if (!expr || expr.startsWith("'") || expr.endsWith(':')) return null;
  const m = expr.match(/^(?:https?|wss?):\/\/([^/:]+)/i) || expr.match(/^(\*\.[a-z0-9.-]+\.[a-z]{2,})$/i)
    || expr.match(/^([a-z0-9](?:[a-z0-9.-]*)\.[a-z]{2,})$/i);
  return m ? m[1].toLowerCase() : null;
}

const URL_IN_JS_RE = /\b(?:https?|wss?):\/\/[A-Za-z0-9._~:/?#[\]@!$&'()*+,;=%-]{3,300}/g;
const API_ROUTE_RE = /["'`](\/(?:api|oauth|auth|login|logout|settings|connectors|integrations|mcp|billing|checkout|onboarding)(?:\/[A-Za-z0-9_./{}:-]{0,120})?)["'`]/g;
const DOMAIN_LITERAL_RE = /["'`](\*\.(?:[a-z0-9-]+\.)+[a-z]{2,}|(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\.)+[a-z]{2,})["'`]/gi;
const LAZY_CHUNK_RE = /["'`]((?:\.\/|\/)?[A-Za-z0-9_./-]*[A-Za-z0-9_-]+-[A-Za-z0-9_-]{6,16}\.js)["'`]/g;

export function extractFromBundle(source, maxUrls = 8000) {
  const origins = new Map();
  const routes = new Set();
  const domainLiterals = new Set();
  const lazyChunks = new Set();
  const providers = new Set();
  const providerPatterns = [
    ['google-oauth', /accounts\.google\.com\/o\/oauth2|accounts\.google\.com\/gsi|oauth2\/v2\/auth/i],
    ['apple-oauth', /appleid\.apple\.com/i],
    ['github-oauth', /github\.com\/login\/oauth\/authorize/i],
    ['google-drive', /googleapis\.com\/drive|drive\.googleapis\.com|docs\.google\.com|google\.com\/picker|www\.google\.com\/drive/i],
    ['gmail-calendar', /gmail\.googleapis\.com|calendar\.googleapis\.com/i],
    ['slack', /slack\.com\/(?:oauth|api|openid)/i],
    ['notion', /api\.notion\.com\/v1\/oauth/i],
    ['asana', /app\.asana\.com\/-\/oauth_authorize/i],
    ['linear', /linear\.app\/oauth\/authorize/i],
    ['jira-confluence', /auth\.atlassian\.com\/authorize/i],
    ['microsoft', /login\.microsoftonline\.com|graph\.microsoft\.com/i],
    ['box-dropbox', /account\.box\.com\/api\/oauth2|dropbox\.com\/oauth2\/authorize/i],
    ['figma-canva', /figma\.com\/oauth|canva\.com\/oauth/i],
    ['stripe', /(?:js|checkout|api|m|hooks|connect|b)\.stripe(?:cdn)?\.com|stripe\.network/i],
    ['sentry', /ingest(?:\.us|\.de)?\.sentry\.io|sentry\.io\/api/i],
    ['statsig', /featuregates\.org|statsigapi\.net|api\.statsig\.com|prodregistryv2/i],
    ['cloudflare-turnstile', /challenges\.cloudflare\.com|turnstile/i],
    ['hcaptcha', /hcaptcha\.com/i],
    ['recaptcha', /google\.com\/recaptcha|recaptcha\.net/i],
    ['claude-files', /claudeusercontent\.com|files\.claude\.ai|cdn\.claude\.ai|claudemcpcontent\.com/i],
    ['support-widget', /intercom|zendesk|helpscout|pylon|plain\.com|support\.(?:claude|anthropic)\.com/i],
    ['launchdarkly', /launchdarkly\.com/i],
    ['datadog', /datadoghq\.com|datadog-browser/i],
    ['segment', /segment\.io|segment\.com|analytics-next/i],
    ['facebook-pixel', /connect\.facebook\.net|_fbp|fbq\(/i],
  ];
  let count = 0;
  for (const match of source.matchAll(URL_IN_JS_RE)) {
    if (++count > maxUrls) break;
    const raw = match[0].replace(/[.,;)'"\]}]+$/, '');
    if (/[${]/.test(raw)) continue;
    const d = describeUrl(raw);
    if (!d.origin) continue;
    if (!origins.has(d.origin)) origins.set(d.origin, new Set());
    const paths = origins.get(d.origin);
    if (paths.size < 8) paths.add(d.path + (d.queryKeys.length ? `?keys=${d.queryKeys.join(',')}` : ''));
  }
  for (const match of source.matchAll(API_ROUTE_RE)) {
    if (routes.size < 800) routes.add(sanitizePath(match[1]));
  }
  for (const match of source.matchAll(DOMAIN_LITERAL_RE)) {
    const d = match[1].toLowerCase();
    if (d.endsWith('.js') || d.endsWith('.css') || d.endsWith('.map')) continue;
    if (domainLiterals.size < 500) domainLiterals.add(d);
  }
  for (const match of source.matchAll(LAZY_CHUNK_RE)) {
    if (lazyChunks.size < 300) lazyChunks.add(match[1]);
  }
  for (const [name, re] of providerPatterns) {
    if (re.test(source)) providers.add(name);
  }
  return {
    origins: [...origins.entries()].map(([origin, paths]) => ({ origin, samplePaths: [...paths] })),
    domainLiterals: [...domainLiterals].sort(),
    lazyChunks: [...lazyChunks].sort(),
    apiRoutes: [...routes].sort(),
    providerSignals: [...providers],
  };
}
