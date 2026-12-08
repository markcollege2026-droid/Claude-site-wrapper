// Render out/summary.json (when present) into a compact, API-readable Markdown diagnostic report.

import { readFileSync, writeFileSync, existsSync } from 'node:fs';
import path from 'node:path';

const outDir = path.resolve('out');
const lines = [];
if (existsSync(path.join(outDir, 'fatal.txt'))) {
  lines.push('## Fatal error', '```', readFileSync(path.join(outDir, 'fatal.txt'), 'utf8').slice(0, 3000), '```');
}
if (!existsSync(path.join(outDir, 'summary.json'))) {
  lines.push('`summary.json` was not produced.');
} else {
  const s = JSON.parse(readFileSync(path.join(outDir, 'summary.json'), 'utf8'));
  lines.push(`Generated: ${s.generatedAt} · hosts=${s.hosts.length} · bundles=${s.bundles.scanned}/${s.bundles.discovered} · cspReports=${s.cspReports.length}`);
  lines.push('\n## Flows');
  for (const f of s.flows) {
    lines.push(`\n### ${f.name} (${f.userAgentKind}, ${f.viewport.width}x${f.viewport.height})`);
    lines.push(`- start: \`${f.startedUrl}\` → final: \`${f.finalUrl || 'n/a'}\` initialStatus=${f.initialHttpStatus}`);
    if (f.gotoError) lines.push(`- gotoError: ${f.gotoError}`);
    if (f.error) lines.push(`- error: ${f.error.split('\n').slice(0, 4).join(' | ')}`);
    if (f.actionResult) lines.push(`- action: \`${JSON.stringify(f.actionResult).slice(0, 700)}\``);
    if (f.dom) {
      lines.push(`- title: ${f.dom.title || ''} | headings: ${JSON.stringify(f.dom.headings || [])}`);
      if (f.dom.bodyExcerpt) lines.push(`- excerpt: ${JSON.stringify(f.dom.bodyExcerpt.slice(0, 260))}`);
      const ctrls = (f.dom.controls || []).filter((c) => c.text || c.href || c.type === 'email');
      if (ctrls.length) lines.push(`- controls: ${JSON.stringify(ctrls.slice(0, 18)).slice(0, 900)}`);
      if (f.dom.viewport) lines.push(`- viewport: ${JSON.stringify(f.dom.viewport)}`);
      if (f.dom.scrollables?.length) lines.push(`- scrollables: ${JSON.stringify(f.dom.scrollables.slice(0, 5))}`);
    }
    for (let i = 0; i < (f.network?.popupCount || 0); i++) {
      const pd = f[`popupDom${i}`];
      const pop = f.network.popups[i];
      if (pop) lines.push(`- popup${i} navs: ${JSON.stringify(pop.navigations.map((n) => n.url)).slice(0, 700)}`);
      if (pd) lines.push(`- popup${i} title=${pd.title} headings=${JSON.stringify(pd.headings)} excerpt=${JSON.stringify((pd.bodyExcerpt || '').slice(0, 300))}`);
    }
    const n = f.network || {};
    lines.push(`- net: req=${n.requestCount} failed=${n.failedCount} popups=${n.popupCount} ws=${(n.webSockets || []).length} sw=${(n.serviceWorkers || []).length} harEntries=${f.harEntries}`);
    if (n.webSockets?.length) lines.push(`- websockets: ${JSON.stringify(n.webSockets.map((w) => w.url.sanitizedUrl))}`);
    if (n.challenges?.length) lines.push(`- challenges: ${JSON.stringify(n.challenges)}`);
    if (n.redirects?.length) {
      for (const r of n.redirects.filter((x) => x.resourceType === 'document').slice(0, 5)) {
        lines.push(`- doc redirect: ${r.hops.map((h) => `${h.status ?? '?'} ${h.url}`).join(' -> ')}`);
      }
    }
  }
  lines.push('\n## Hosts');
  lines.push('| host | roles | types | statuses | flows | CSP | bundle evidence | samples |');
  lines.push('|---|---|---|---|---|---|---|---|');
  for (const h of s.hosts) {
    lines.push(`| \`${h.host}\` | ${h.observedRoles.join(', ')} | ${h.resourceTypes.join(', ')} | ${h.statuses.join(', ')} | ${h.flows.join(', ')} | ${h.cspMentions.join('; ') || '—'} | ${h.bundleShas.join(',') || '—'} ${h.providerSignals.join(',')} | ${h.samplePaths.slice(0, 3).join(' ; ')} |`);
  }
  lines.push('\n## CSP reports (unique per URL + kind)');
  const seen = new Set();
  for (const c of s.cspReports) {
    const k = `${c.kind}|${c.url}`;
    if (seen.has(k)) continue;
    seen.add(k);
    lines.push(`\n### ${c.flow} [${c.kind}] \`${c.url}\` (HTTP ${c.status})`);
    for (const [d, v] of Object.entries(c.directives)) lines.push(`- **${d}**: ${v.join(' ')}`);
  }
  lines.push('\n## Cookies (names & flags only; values never collected)');
  for (const c of s.cookies) {
    lines.push(`- \`${c.domain}${c.path}\` **${c.name}** httpOnly=${c.httpOnly} secure=${c.secure} sameSite=${c.sameSite || '?'} sessionOnly=${c.sessionOnly} flows=${c.flows.join(',')}`);
  }
  lines.push('\n## Static probes');
  for (const p of s.staticProbes) {
    lines.push(`- \`${p.path}\` → ${p.status ?? p.error} ${p.contentType || ''} location=${p.location || '—'}`);
    if (p.bodyPreview && !p.bodyPreview.startsWith('[omitted')) lines.push(`  - body: \`${p.bodyPreview.replace(/\s+/g, ' ').slice(0, 500)}\``);
  }
  lines.push('\n## JS bundle findings');
  lines.push(`Provider signals: ${s.bundles.providerSignals.join(', ') || 'none'}`);
  lines.push(`API/auth/connector routes (${s.bundles.apiRoutes.length}):`);
  for (const r of s.bundles.apiRoutes) lines.push(`- \`${r}\``);
  lines.push('\nBundle-origin evidence:');
  for (const b of s.bundles.reports) {
    if (b.origins?.length) {
      lines.push(`- \`${b.sha256_16}\` (${b.size}B, ${b.flow}) ${b.url}: ${b.origins.map((o) => o.origin).join(', ')}${b.providerSignals.length ? ` [signals: ${b.providerSignals.join(',')}]` : ''}`);
    }
  }
  lines.push('\n## Redirect chains (all resource types, capped)');
  let rc = 0;
  for (const f of s.flows) {
    for (const r of (f.network?.redirects || [])) {
      if (++rc > 40) break;
      lines.push(`- [${r.flow}/${r.resourceType}] ${r.hops.map((h) => `${h.status ?? '?'} ${h.url}`).join(' -> ')}`);
    }
  }
}
const md = lines.join('\n');
writeFileSync(path.join(outDir, 'check-report.md'), md);
console.log(md.slice(0, 12000));
if (md.length > 12000) console.log(`\n... (${md.length} chars total; full report in out/check-report.md)`);
