#!/usr/bin/env node
// Renders sanitized out/summary.json (or out/fatal.txt + out/partial-flows.json) into compact
// Markdown files published as Check Runs, so diagnostics remain readable through api.github.com
// even when raw Actions logs/artifacts are blocked by sandbox egress.
//
// `flows` -> out/check-report-flows.md (flows, API calls, cookies, static probes, bundles, redirects)
// `hosts` -> out/check-report-hosts.md (full host matrix + app/challenge CSP directives)
import { readFileSync, writeFileSync, existsSync } from 'node:fs';
import path from 'node:path';

const outDir = path.resolve(process.argv[2] || 'out');
const part = process.argv[3] || 'flows';
const target = path.join(outDir, part === 'hosts' ? 'check-report-hosts.md' : 'check-report-flows.md');
const lines = [];
const short = (v, n = 180) => (v == null || v === '' ? '—' : String(v).slice(0, n));
const sample = (arr, n = 3) => (arr || []).slice(0, n).map((x) => short(x, 90)).join(' ; ') || '—';

const summaryPath = path.join(outDir, 'summary.json');
if (!existsSync(summaryPath)) {
  lines.push('# Mapper did not produce summary.json');
  if (existsSync(path.join(outDir, 'fatal.txt'))) {
    lines.push('', '```', readFileSync(path.join(outDir, 'fatal.txt'), 'utf8').slice(0, 4000), '```');
  }
  const partialPath = path.join(outDir, 'partial-flows.json');
  if (part === 'flows' && existsSync(partialPath)) {
    const flows = JSON.parse(readFileSync(partialPath, 'utf8'));
    lines.push('', `## Partial flows completed before failure (${flows.length})`);
    for (const f of flows) {
      lines.push(`- **${f.name}**: final=\`${short(f.finalUrl, 150)}\` status=${f.initialHttpStatus} req=${f.network?.requestCount} failed=${f.network?.failedCount} popups=${f.network?.popupCount} challenges=${(f.network?.challenges || []).length} apiCalls=${(f.apiCalls || []).length}`);
    }
  }
  writeFileSync(target, lines.join('\n'));
  console.log(`Wrote failure report ${target}`);
  process.exit(0);
}

const s = JSON.parse(readFileSync(summaryPath, 'utf8'));
const bundles = s.bundles?.reports || [];

if (part === 'hosts') {
  lines.push(`Generated: ${s.generatedAt} · hosts=${s.hosts.length} · bundles=${s.bundles?.scanned}/${s.bundles?.discovered} · cspReports=${(s.cspReports || []).length}`);
  lines.push('', '## Hosts (all observed)', '| host | roles | types | statuses | flows | CSP | bundle / signals | samples |', '|---|---|---|---|---|---|---|---|');
  for (const h of s.hosts) {
    const bEv = [...(h.bundleShas || []).map((x) => x.slice(0, 8)), ...(h.providerSignals || [])];
    lines.push(`| \`${h.host}\` | ${(h.observedRoles || []).join(', ') || '—'} | ${(h.resourceTypes || []).join(', ') || '—'} | ${(h.statuses || []).join(', ') || '—'} | ${(h.flows || []).map((f) => f.split(':')[0]).filter((v, i, a) => a.indexOf(v) === i).join(', ')} | ${sample(h.cspMentions, 5)} | ${sample(bEv, 4)} | ${sample(h.samplePaths, 2)} |`);
  }
  lines.push('', '## CSP (app document & challenge, deduplicated)', '');
  const seen = new Set();
  for (const r of s.cspReports || []) {
    const u = r.url || '';
    const isApp = u.startsWith('https://claude.ai/') || u.startsWith('https://assets');
    if (!isApp && seen.size >= 8) continue;
    const key = `${r.source}|${JSON.stringify(r.directives)}`;
    if (seen.has(key) || seen.size >= 18) continue;
    seen.add(key);
    lines.push(`### ${r.flow} [${r.source}] \`${short(u, 140)}\` (HTTP ${r.status})`);
    for (const [k, v] of Object.entries(r.directives || {})) lines.push(`- **${k}**: ${short(v, 800)}`);
    lines.push('');
  }
} else {
  lines.push(`Generated: ${s.generatedAt} · hosts=${s.hosts.length} · bundles=${s.bundles?.scanned}/${s.bundles?.discovered} · cspReports=${(s.cspReports || []).length}`);
  lines.push('', '## Flows');
  for (const f of s.flows) {
    lines.push(`### ${f.name} (${f.userAgentKind}, ${f.viewport?.width || '?'}x${f.viewport?.height || '?'})`);
    if (f.error) lines.push(`- **ERROR**: ${short(f.error, 400)}`);
    if (f.gotoError) lines.push(`- **gotoError**: ${short(f.gotoError, 300)}`);
    lines.push(`- start: \`${short(f.startedUrl, 140)}\` → final: \`${short(f.finalUrl, 180)}\` initialStatus=${f.initialHttpStatus}`);
    if (f.actionResult) lines.push(`- action: \`${short(JSON.stringify(f.actionResult), 340)}\``);
    if (f.dom) {
      lines.push(`- title: ${short(f.dom.title, 100)} | headings: ${short(JSON.stringify(f.dom.headings || []), 180)}`);
      lines.push(`- viewport: ${short(JSON.stringify(f.dom.viewport), 260)}`);
      const links = (f.dom.links || []).filter((l) => {
        const href = typeof l === 'string' ? l : l.href;
        return href && !href.startsWith('https://claude.ai');
      }).slice(0, 10).map((l) => (typeof l === 'string' ? l : l.href));
      if (links.length) lines.push(`- external links: ${short(JSON.stringify(links), 500)}`);
    }
    for (const [k, v] of Object.entries(f)) {
      if (k.startsWith('popupDom') && v) lines.push(`- ${k}: url=\`${short(v.url, 140)}\` title=${short(v.title, 100)} headings=${short(JSON.stringify(v.headings || []), 120)}`);
    }
    const n = f.network || {};
    lines.push(`- net: req=${n.requestCount ?? 0} failed=${n.failedCount ?? 0} popups=${n.popupCount ?? 0} ws=${(n.webSockets || []).length} sw=${(n.serviceWorkers || []).length} har=${f.harEntries ?? 0}`);
    if ((n.popups || []).length) lines.push(`- popup URLs: ${short(JSON.stringify(n.popups), 500)}`);
    if ((n.webSockets || []).length) lines.push(`- websockets: ${short(JSON.stringify(n.webSockets), 400)}`);
    const uniqChal = [...new Set((n.challenges || []).map((c) => `${c.kind} @ ${(c.url || '').slice(0, 110)} (${c.status ?? ''})`))];
    if (uniqChal.length) lines.push(`- challenges (${(n.challenges || []).length}): ${short(uniqChal.slice(0, 4).join(' | '), 500)}`);
    const failed = (n.failedRequests || []).slice(0, 6).map((r) => `${r.url?.host || '?'}${r.url?.path || ''} [${r.resourceType}] ${r.failure || ''}`);
    if (failed.length) lines.push(`- failed: ${short(failed.join(' | '), 500)}`);
    if ((f.apiCalls || []).length) {
      lines.push('- API / auth calls:');
      const seenApi = new Set();
      for (const c of f.apiCalls) {
        const k = `${c.method} ${c.url}`;
        if (seenApi.has(k)) continue;
        seenApi.add(k);
        lines.push(`  - \`${c.method}\` \`${short(c.url, 150)}\` [${c.type}] → ${c.status ?? '?'}`);
        if (seenApi.size >= 18) break;
      }
    }
  }

  lines.push('', '## Cookies (names & flags only; values never collected)');
  for (const c of s.cookies || []) {
    lines.push(`- \`${c.domain}${c.path}\` **${c.name}** httpOnly=${c.httpOnly} secure=${c.secure} sameSite=${c.sameSite} sessionOnly=${c.sessionOnly} flows=${(c.flows || []).join(',')}`);
  }

  lines.push('', '## Static / public-metadata probes');
  for (const p of s.staticProbes || []) {
    lines.push(`- \`${p.host || 'claude.ai'}${p.path}\` → ${p.status ?? p.error} ${short(p.contentType, 40)} location=${short(p.location, 140)}`);
    if (p.jsonKeys?.length) lines.push(`  - json keys: ${p.jsonKeys.join(', ')}`);
    if (p.bodyPreview && !p.bodyPreview.startsWith('[omitted')) lines.push(`  - preview: \`${short(p.bodyPreview.replace(/\s+/g, ' '), 220)}\``);
  }

  lines.push('', '## JS bundle findings');
  lines.push(`Provider signals: ${(s.bundles?.providerSignals || []).join(', ') || 'none'}`);
  lines.push('', `API/auth/connector routes (${(s.bundles?.apiRoutes || []).length}): ${(s.bundles?.apiRoutes || []).slice(0, 200).map((r) => `\`${r}\``).join(', ') || 'none'}`);
  const domainMap = new Map();
  for (const b of bundles) for (const d of b.domainLiterals || []) if (!domainMap.has(d)) domainMap.set(d, (b.sha256_16 || '').slice(0, 6));
  lines.push('', `Domain literals (${domainMap.size}): ${[...domainMap.entries()].sort().slice(0, 220).map(([d, sha]) => `\`${d}\`(${sha})`).join(', ') || 'none'}`);
  lines.push('', 'Bundles scanned:');
  for (const b of bundles) {
    lines.push(`- \`${b.sha256_16 || 'skip'}\` ${short(b.url, 110)} (${b.status || b.error || b.skipped || '?'}, ${b.size || 0}B, lazy=${b.lazyChunkCount ?? 0}, origins=${(b.origins || []).length}, domains=${(b.domainLiterals || []).length}, routes=${(b.apiRoutes || []).length}${(b.providerSignals || []).length ? `, signals=${b.providerSignals.join('+')}` : ''})`);
  }

  lines.push('', '## Redirect chains (from flows, capped)');
  let printed = 0;
  for (const f of s.flows) {
    for (const r of f.network?.redirects || []) {
      if (++printed > 40) break;
      lines.push(`- [${f.name}/${r.resourceType}] ${(r.hops || []).map((h) => `${h.status ?? '?'} ${short(String(h.url || '').replace(/\?.*$/, '?…'), 80)}`).join(' -> ')}`);
    }
    if (printed > 40) break;
  }
}

const output = lines.join('\n');
writeFileSync(target, output);
console.log(`Wrote ${target} (${output.length} chars)`);
