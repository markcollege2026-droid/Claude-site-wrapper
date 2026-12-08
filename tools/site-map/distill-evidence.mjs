#!/usr/bin/env node
// Deterministically distills sanitized out/summary.json into compact, untruncated evidence files:
//   out/evidence-core.md / .json    (flows, real network hosts, Google popup requests, full app CSP,
//                                    challenge CSP/headers, cookie names/flags, static probes)
//   out/evidence-bundles.md / .json (first-party app bundle inventory, URL origins, filtered domain
//                                    literals, API/auth/OAuth/MCP route literals, provider signals)
// All inputs are already sanitized; output is re-redacted and scanned by verify-artifact.mjs in CI.
import { readFileSync, writeFileSync, existsSync } from 'node:fs';
import path from 'node:path';
import { deepRedactStrings, sanitizeUrl } from './sanitize.mjs';
import { fileURLToPath } from 'node:url';

const HCAPTCHA_ROTATING = /^[0-9a-f]{10,16}\.w\.hcaptcha\.com$/;
const NON_HOST_PREFIXES = /^(?:claudeai|chat|code|send|zod|cds|cc-project|setting|shell|claude-ai|session|sphere|calendar|drive|docs|sheets|slides|react|lss-|persisted|pinned-artifacts|hub-transcripts|transcripts|landing|listingtab|account|action|resource|request|view|user|page|projects|project|query|notice|offline|voice|tiles|toast|menu|thumbs|main|wiggle|ts|web)\./i;
// Service domains observed across claude.ai / Anthropic / OAuth / MCP / CDN ecosystems use these
// registrable suffixes; dotted analytics events & UI keys end in verbs like `.started`, `.id`, `.error`.
const SERVICE_TLDS = new Set(['com', 'net', 'org', 'io', 'ai', 'app', 'dev', 'cloud', 'store', 'rs', 'edu', 'gov', 'co', 'sh', 'so', 'ms', 'site']);
const COUNTRY_SECOND_LEVEL = /^(?:co|com|org|net|ac|gov|edu|id|ltd|me|ne|or|plc)\.[a-z]{2}$/;
const EVENT_TLDS = new Set([
  'changed', 'created', 'started', 'finished', 'error', 'verifying', 'viewed', 'shown', 'evicted',
  'forgotten', 'listed', 'approved', 'denied', 'success', 'failure', 'id', 'name', 'target',
  'method', 'url', 'headers', 'variables', 'deleted', 'dismiss', 'pages', 'log', 'db', 'inp', 'lcp',
  'width', 'size', 'modal', 'toast', 'sidebar', 'topstrip', 'asks', 'corner', 'fragment', 'lazy',
  'memo', 'portal', 'profiler', 'suspense', 'consumer', 'context', 'element', 'activity', 'popup',
]);

export function isPlausibleDomainLiteral(raw) {
  if (typeof raw !== 'string' || raw.length > 120) return false;
  const d = raw.replace(/^\*\./, '').toLowerCase();
  if (NON_HOST_PREFIXES.test(d) || COUNTRY_SECOND_LEVEL.test(d)) return false;
  const labels = d.split('.');
  if (labels.length < 2) return false;
  if (labels.some((l) => l.length === 0 || l.length > 63)) return false;
  const tld = labels[labels.length - 1];
  if (EVENT_TLDS.has(tld)) return false;
  if (!SERVICE_TLDS.has(tld) && !/^xn--[a-z0-9-]{2,20}$/.test(tld)) return false;
  if (labels.some((l) => !/^[a-z0-9](?:[a-z0-9-]*[a-z0-9])?$/.test(l))) return false;
  return true;
}

function main() {
  const outDir = path.resolve(process.argv[2] || 'out');
  const summaryPath = path.join(outDir, 'summary.json');
  if (!existsSync(summaryPath)) {
    console.error('summary.json missing; nothing to distill');
    process.exit(1);
  }
  const s = JSON.parse(readFileSync(summaryPath, 'utf8'));
  const runUrl = process.env.GITHUB_SERVER_URL && process.env.GITHUB_REPOSITORY && process.env.GITHUB_RUN_ID
    ? `${process.env.GITHUB_SERVER_URL}/${process.env.GITHUB_REPOSITORY}/actions/runs/${process.env.GITHUB_RUN_ID}`
    : null;
  const headSha = process.env.GITHUB_SHA || null;
  function uniq(arr) { return [...new Set((arr || []).filter(Boolean))].sort(); }

  // 1. Real network / navigation / CSP / redirect / outbound-link hosts (no bare domain-literal noise).
  const networkHosts = s.hosts.filter((h) =>
    (h.resourceTypes || []).length > 0
    || (h.observedRoles || []).some((r) => r !== 'bundle-literal' && r !== 'bundle-provider-signal'),
  );

  const rotating = networkHosts.filter((h) => HCAPTCHA_ROTATING.test(h.host));
  const steadyHosts = networkHosts.filter((h) => !HCAPTCHA_ROTATING.test(h.host));
  if (rotating.length) {
    steadyHosts.push({
      host: '*.w.hcaptcha.com (single 10..16 hex label)',
      rotatingCount: rotating.length,
      exampleHosts: rotating.slice(0, 4).map((h) => h.host),
      schemes: ['https'],
      resourceTypes: uniq(rotating.flatMap((h) => h.resourceTypes)),
      statuses: uniq(rotating.flatMap((h) => h.statuses)),
      flows: uniq(rotating.flatMap((h) => h.flows)),
      observedRoles: uniq(rotating.flatMap((h) => h.observedRoles)),
      samplePaths: uniq(rotating.flatMap((h) => h.samplePaths)).slice(0, 3),
      cspMentions: ['frame-src:*.hcaptcha.com', 'connect-src:*.hcaptcha.com (claude.ai CSP)'],
      failures: uniq(rotating.flatMap((h) => h.failures)).slice(0, 4),
    });
  }

  // 2. Third-party requests observed during Google sign-in (excludes first-party app/CDN chunks
  // already listed in the host table; bounded per host so every popup dependency host is visible).
  const ALREADY_IN_HOST_TABLE = (h) =>
    h === 'claude.ai' || h.endsWith('.claude.ai') || h === 'hcaptcha.com' || h.endsWith('.hcaptcha.com')
    || h === 'assets-proxy.anthropic.com' || h === 'assets.claude.ai' || h === 's-cdn.anthropic.com';
  const googlePopupRequests = [];
  for (const f of s.flows.filter((x) => x.name.startsWith('google-signin'))) {
    const statusByKey = new Map();
    for (const r of f.network?.responses || []) {
      statusByKey.set(`${r.url?.sanitizedUrl}|${r.resourceType}`, r.status);
    }
    const seen = new Set();
    const perHost = new Map();
    for (const r of f.network?.requests || []) {
      const h = r.url?.host || '';
      if (!h || ALREADY_IN_HOST_TABLE(h)) continue;
      if (h === 'accounts.google.com' && r.url.path?.startsWith('/gsi/') && r.initiatorFrame?.startsWith('https://claude.ai')) continue;
      const key = `${h}|${r.resourceType}|${r.url?.path}|${(r.url?.queryKeys || []).join(',')}`;
      const hostCount = perHost.get(h) || 0;
      if (seen.has(key) || hostCount >= 6 || seen.size >= 45) continue;
      seen.add(key);
      perHost.set(h, hostCount + 1);
      googlePopupRequests.push({
        flow: f.name,
        host: h,
        type: r.resourceType,
        path: r.url?.path,
        queryKeys: r.url?.queryKeys || [],
        status: statusByKey.get(`${r.url?.sanitizedUrl}|${r.resourceType}`) ?? null,
        initiatorFrame: r.initiatorFrame ? sanitizeUrl(r.initiatorFrame).split('?')[0] : null,
      });
    }
  }

  // 3. Full app-document CSP (enforced + report-only) and Turnstile interstitial CSP, untruncated.
  const appCsp = [];
  const seenCsp = new Set();
  for (const r of s.cspReports || []) {
    const u = r.url || '';
    const isClaudeDoc = u.startsWith('https://claude.ai/')
      && !u.includes('/assets/') && !u.includes('/cdn-cgi/') && !u.includes('/edge-api/') && !u.includes('/api/v2/rum') && !u.includes('/api/event_logging');
    if (!isClaudeDoc || appCsp.length >= 10) continue;
    const key = `${r.kind}|${r.status}|${JSON.stringify(r.directives)}`;
    if (seenCsp.has(key)) continue;
    seenCsp.add(key);
    appCsp.push({ flow: r.flow, kind: r.kind, url: sanitizeUrl(u), status: r.status, directives: r.directives });
  }

  // Security headers from main documents / challenges.
  const docSecurityHeaders = [];
  const seenSec = new Set();
  for (const f of s.flows) {
    for (const r of f.network?.responses || []) {
      if (r.resourceType !== 'document' || !r.securityHeaders) continue;
      const hdr = { ...r.securityHeaders };
      delete hdr['content-security-policy'];
      delete hdr['content-security-policy-report-only'];
      delete hdr['cf-ray'];
      const key = `${r.url?.host}|${r.status}|${JSON.stringify(hdr)}`;
      if (seenSec.has(key) || !Object.keys(hdr).length) continue;
      seenSec.add(key);
      docSecurityHeaders.push({ flow: f.name, host: r.url?.host, path: r.url?.path, status: r.status, headers: hdr });
    }
  }

  const core = deepRedactStrings({
    schema: 'claude-evidence-core/v1',
    provenance: { runUrl, headSha, generatedAt: s.generatedAt, startedAt: s.startedAt, scope: s.scope },
    flows: s.flows.map((f) => ({
      name: f.name,
      userAgentKind: f.userAgentKind,
      viewport: f.viewport,
      startedUrl: f.startedUrl,
      finalUrl: f.finalUrl,
      initialHttpStatus: f.initialHttpStatus,
      title: f.dom?.title || null,
      headings: f.dom?.headings || [],
      actionResult: f.actionResult || null,
      error: f.error || null,
      gotoError: f.gotoError || null,
      harEntries: f.harEntries,
      requestCount: f.network?.requestCount,
      failedCount: f.network?.failedCount,
      popupCount: f.network?.popupCount,
      popupUrls: (f.network?.popups || []).map((p) => ({ initialUrl: p.initialUrl, currentUrl: p.currentUrl || null })),
      popupTitles: Object.entries(f).filter(([k]) => k.startsWith('popupDom')).map(([k, v]) => ({ slot: k, title: v?.title, url: v?.url || f.finalUrl })),
      frames: uniq((f.network?.frames || []).filter((fr) => !fr.mainFrame).map((fr) => fr.url?.split('?')[0])).slice(0, 10),
      webSockets: f.network?.webSockets || [],
      serviceWorkers: f.network?.serviceWorkers || [],
      workers: f.network?.workers || [],
      challenges: uniq((f.network?.challenges || []).map((c) => `${c.kind} @ ${(c.url || '').split('?')[0]} (${c.status ?? 'frame'})`)),
      firstPartyApiCalls: uniq((f.apiCalls || [])
        .filter((c) => c.url?.startsWith('https://claude.ai/'))
        .map((c) => `${c.method} ${c.url?.replace(/\?.*$/, '')} [${c.type}] -> ${c.status ?? '?'}`)),
      failedNonFirstPartyAssets: (f.network?.failedRequests || [])
        .filter((r) => r.url?.host && r.url.host !== 'claude.ai' && !HCAPTCHA_ROTATING.test(r.url.host))
        .slice(0, 8)
        .map((r) => `${r.url.host}${r.url.path} [${r.resourceType}] ${r.failure}`),
    })),
    networkHosts: steadyHosts.sort((a, b) => a.host.localeCompare(b.host)),
    googlePopupRequests,
    appCsp,
    docSecurityHeaders,
    cookies: s.cookies,
    staticProbes: s.staticProbes,
  });

  const bundles = (s.bundles?.reports || []).filter((b) => b.url?.includes('assets-proxy.anthropic.com') || b.url?.includes('assets.claude.ai'));
  const domainEvidence = new Map();
  for (const b of bundles) {
    for (const d of b.domainLiterals || []) {
      if (!isPlausibleDomainLiteral(d)) continue;
      if (!domainEvidence.has(d)) domainEvidence.has(d);
      if (!domainEvidence.has(d)) domainEvidence.set(d, new Set());
      domainEvidence.get(d).add(b.sha256_16);
    }
  }
  const originEvidence = new Map();
  for (const b of bundles) {
    for (const o of b.origins || []) {
      if (!originEvidence.has(o.origin)) originEvidence.set(o.origin, { samplePaths: new Set(), shas: new Set() });
      const e = originEvidence.get(o.origin);
      e.shas.add(b.sha256_16);
      for (const p of o.samplePaths || []) if (e.samplePaths.size < 4) e.samplePaths.add(p);
    }
  }

  const bundleEvidence = deepRedactStrings({
    schema: 'claude-evidence-bundles/v1',
    provenance: { runUrl, headSha, generatedAt: s.generatedAt, scope: s.scope },
    totals: {
      discoveredAll: s.bundles?.discovered,
      scannedAll: s.bundles?.scanned,
      appBundlesScanned: bundles.filter((b) => b.sha256_16).length,
      note: 'Wave-2 scan is capped by BUNDLE_LIMIT; unscanned lazy chunks may exist (logged-in surfaces unverified).',
    },
    providerSignals: s.bundles?.providerSignals || [],
    urlOrigins: [...originEvidence.entries()].sort(([a], [b]) => a.localeCompare(b)).map(([origin, e]) => ({
      origin, samplePaths: [...e.samplePaths], shas: [...e.shas].sort(),
    })),
    plausibleDomainLiterals: [...domainEvidence.entries()].sort(([a], [b]) => a.localeCompare(b)).map(([domain, shas]) => ({
      domain, shas: [...shas].sort(),
      caveat: 'String literal in shipped JS only; NOT an observed network request.',
    })),
    apiRoutes: s.bundles?.apiRoutes || [],
    appBundles: bundles.map((b) => ({
      sha256_16: b.sha256_16 || null,
      file: (b.url || '').split('/').pop()?.split('?')[0],
      status: b.status, size: b.size, lazyChunkCount: b.lazyChunkCount,
      originCount: (b.origins || []).length, domainCount: (b.domainLiterals || []).length,
      routeCount: (b.apiRoutes || []).length, signals: b.providerSignals || [], error: b.error || b.skipped || null,
    })),
  });

  writeFileSync(path.join(outDir, 'evidence-core.json'), JSON.stringify(core, null, 2));
  writeFileSync(path.join(outDir, 'evidence-bundles.json'), JSON.stringify(bundleEvidence, null, 2));

  // Markdown: core
  const c = [];
  c.push(`# Sanitized claude.ai logged-out evidence (core)`, '');
  c.push(`- Run: ${runUrl || 'local'} · SHA: \`${headSha || 'local'}\` · generated: ${core.provenance.generatedAt}`);
  c.push(`- Scope: ${core.provenance.scope}`);
  c.push('', '## Flows');
  for (const f of core.flows) {
    c.push(`### ${f.name} (${f.userAgentKind}, ${f.viewport?.width}x${f.viewport?.height})`);
    c.push(`- ${f.startedUrl} → \`${f.finalUrl}\` (initial HTTP ${f.initialHttpStatus}) · title: ${f.title || '—'}`);
    if (f.actionResult) c.push(`- action: \`${JSON.stringify(f.actionResult).slice(0, 420)}\``);
    c.push(`- requests=${f.requestCount} failed=${f.failedCount} popups=${f.popupCount} harEntries=${f.harEntries} ws=${f.webSockets.length} sw=${f.serviceWorkers.length}`);
    for (const p of f.popupUrls) c.push(`- popup: \`${String(p.initialUrl).slice(0, 420)}\``);
    for (const p of f.popupTitles) c.push(`- ${p.slot}: title=${p.title}`);
    if (f.challenges.length) c.push(`- challenges: ${f.challenges.slice(0, 4).join(' | ')}`);
    if (f.firstPartyApiCalls.length) for (const a of f.firstPartyApiCalls) c.push(`  - first-party API: \`${a.slice(0, 220)}\``);
    if (f.failedNonFirstPartyAssets.length) c.push(`- failed third-party/asset reqs: ${f.failedNonFirstPartyAssets.join(' | ').slice(0, 500)}`);
  }
  c.push('', `Network/CSP host matrix: see \`evidence-hosts.md\` / Check Run \`claude-evidence-hosts\` (${core.networkHosts.length} entries).`);
  c.push('', '## Google sign-in popup & third-party requests', '| Flow | Host | Type | Status | Path | Query keys | Initiator |', '|---|---|---|---|---|---|---|');
  for (const r of core.googlePopupRequests) {
    c.push(`| ${r.flow} | \`${r.host}\` | ${r.type} | ${r.status ?? '?'} | \`${r.path}\` | ${r.queryKeys.slice(0, 8).join(',') || '—'} | ${r.initiatorFrame || '—'} |`);
  }
  c.push('', '## Full claude.ai app / challenge CSP (untruncated)');
  for (const r of core.appCsp) {
    c.push(`### ${r.flow} · ${r.kind} · HTTP ${r.status} · \`${r.url}\``);
    for (const [k, v] of Object.entries(r.directives || {})) c.push(`- **${k}**: ${Array.isArray(v) ? v.join(' ') : v}`);
    c.push('');
  }
  c.push('## Document security headers (CSP above)', '| Flow | URL | Status | HSTS | XFO | COOP | COEP | CORP | cf-mitigated | Referrer |', '|---|---|---|---|---|---|---|---|---|---|');
  const seenPerm = new Set();
  for (const d of core.docSecurityHeaders) {
    const h = d.headers || {};
    c.push(`| ${d.flow} | \`https://${d.host}${d.path}\` | ${d.status} | ${h['strict-transport-security'] || '—'} | ${h['x-frame-options'] || '—'} | ${h['cross-origin-opener-policy'] || '—'} | ${h['cross-origin-embedder-policy'] || '—'} | ${h['cross-origin-resource-policy'] || '—'} | ${h['cf-mitigated'] || '—'} | ${h['referrer-policy'] || '—'} |`);
    if (h['permissions-policy'] && !seenPerm.has(`${d.host}|${h['permissions-policy']}`) && seenPerm.size < 6) {
      seenPerm.add(`${d.host}|${h['permissions-policy']}`);
      c.push(`  - **Permissions-Policy** (\`${d.host}\`, HTTP ${d.status}): \`${h['permissions-policy']}\``);
    }
  }
  c.push('', '## Cookies (names & flags only; values never collected)', '| Domain | Path | Name | HttpOnly | Secure | SameSite | Session |', '|---|---|---|---|---|---|---|');
  for (const k of core.cookies || []) c.push(`| \`${k.domain}\` | \`${k.path}\` | \`${k.name}\` | ${k.httpOnly} | ${k.secure} | ${k.sameSite || '—'} | ${k.sessionOnly} |`);
  c.push('', '## Static / public-metadata probes', '| Target | Status | Content-Type | Location (sanitized) | JSON keys |', '|---|---|---|---|---|');
  for (const p of core.staticProbes || []) {
    c.push(`| \`https://${p.host || 'claude.ai'}${p.path}\` | ${p.status ?? p.error} | ${p.contentType || '—'} | ${p.location || '—'} | ${(p.jsonKeys || []).join(', ') || '—'} |`);
  }
  writeFileSync(path.join(outDir, 'evidence-core.md'), c.join('\n'));

  const hm = [];
  hm.push('# Sanitized claude.ai network / CSP / outbound host matrix', '');
  hm.push(`- Run: ${runUrl || 'local'} · SHA: \`${headSha || 'local'}\` · generated: ${core.provenance.generatedAt}`);
  hm.push('- Rotating `<10..16 hex>.w.hcaptcha.com` hosts are grouped into one row; values are never collected.');
  hm.push('', '| Host | Roles | Types | Status | Flows | CSP | Sample paths |', '|---|---|---|---|---|---|---|');
  for (const h of core.networkHosts) {
    hm.push(`| \`${h.host}\`${h.rotatingCount ? ` (${h.rotatingCount} observed)` : ''} | ${(h.observedRoles || []).join(', ') || '—'} | ${(h.resourceTypes || []).join(', ') || '—'} | ${(h.statuses || []).join(', ') || '—'} | ${(h.flows || []).map((x) => x.split(':')[0]).filter((v, i, a) => a.indexOf(v) === i).join(', ')} | ${(h.cspMentions || []).slice(0, 4).join('; ') || '—'} | ${(h.samplePaths || []).slice(0, 2).join(' ; ') || '—'} |`);
  }
  writeFileSync(path.join(outDir, 'evidence-hosts.md'), hm.join('\n'));

  // Markdown: bundles
  const b = [];
  b.push('# Sanitized claude.ai first-party JS bundle evidence', '');
  b.push(`- Run: ${runUrl || 'local'} · SHA: \`${headSha || 'local'}\` · app bundles scanned: ${bundleEvidence.totals.appBundlesScanned} (all discovered=${bundleEvidence.totals.discoveredAll}, scanned=${bundleEvidence.totals.scannedAll})`);
  b.push(`- Note: ${bundleEvidence.totals.note}`);
  b.push('', `## Provider signals`, bundleEvidence.providerSignals.join(', ') || 'none');
  b.push('', '## Explicit URL origins in app bundles', '| Origin | Bundles | Sample paths |', '|---|---|---|');
  for (const o of bundleEvidence.urlOrigins) b.push(`| \`${o.origin}\` | ${o.shas.map((x) => x.slice(0, 8)).join(', ')} | ${o.samplePaths.join(' ; ') || '/'} |`);
  b.push('', '## Plausible bare domain literals (string evidence only, NOT observed requests)', '| Domain | Bundles |', '|---|---|');
  for (const d of bundleEvidence.plausibleDomainLiterals) b.push(`| \`${d.domain}\` | ${d.shas.map((x) => x.slice(0, 8)).join(', ')} |`);
  b.push('', `## API / auth / OAuth / MCP route literals (${bundleEvidence.apiRoutes.length})`);
  for (const r of bundleEvidence.apiRoutes) b.push(`- \`${r}\``);
  b.push('', '## App bundle inventory', '| SHA-16 | File | Status | Bytes | Lazy refs | Origins | Domains | Routes | Signals |', '|---|---|---|---|---|---|---|---|---|');
  for (const x of bundleEvidence.appBundles) {
    b.push(`| \`${x.sha256_16 || x.error || 'skip'}\` | \`${x.file}\` | ${x.status ?? '—'} | ${x.size ?? 0} | ${x.lazyChunkCount ?? 0} | ${x.originCount} | ${x.domainCount} | ${x.routeCount} | ${x.signals.join(', ') || '—'} |`);
  }
  writeFileSync(path.join(outDir, 'evidence-bundles.md'), b.join('\n'));

  console.log(`distilled: core.md=${c.join('\n').length} chars, hosts.md=${hm.join('\n').length} chars, bundles.md=${b.join('\n').length} chars, networkHosts=${core.networkHosts.length}, domains=${bundleEvidence.plausibleDomainLiterals.length}, routes=${bundleEvidence.apiRoutes.length}`);
}

if (process.argv[1] && path.resolve(process.argv[1]) === fileURLToPath(import.meta.url)) {
  main();
}
