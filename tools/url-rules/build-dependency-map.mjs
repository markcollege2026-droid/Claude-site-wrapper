// Deterministic claude.ai dependency map generator + CI drift gate.
//
//   node tools/url-rules/build-dependency-map.mjs          # writes docs/claude-dependency-map.{json,md}
//   node tools/url-rules/build-dependency-map.mjs --check  # fails if committed map is stale or incomplete
//
// Inputs (all committed & verified):
//   app/src/main/java/app/claudewrapper/locked/policy/ClaudeAllowlist.kt
//   docs/evidence/evidence-core.md, evidence-hosts.md, evidence-bundles.md
//
// Fails closed when:
//   - any host in evidence-hosts.md is neither covered by an active ClaudeAllowlist rule nor
//     explicitly classified in OBSERVED_DENIALS below;
//   - any host with live traffic (subresource/document/iframe/navigation/popup/outbound-link) is denied
//     without an impact note;
//   - any plausible bare domain literal in evidence-bundles.md lacks a disposition;
//   - --check finds drift between ClaudeAllowlist.kt / evidence and docs/claude-dependency-map.*.
import { readFileSync, writeFileSync } from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '../..');
const checkOnly = process.argv.includes('--check');

function read(rel) {
  return readFileSync(path.join(root, rel), 'utf8');
}

// ---------------------------------------------------------------------------
// 1. Parse ClaudeAllowlist.kt (exact rules + wildcard rules + host-list .map blocks)
// ---------------------------------------------------------------------------
function parseAllowlist(kotlin) {
  const rules = [];
  const lines = kotlin.split('\n');
  let pendingPairs = null;

  const grab = (block, key) => {
    const m = block.match(new RegExp(`\\b${key}\\s*=\\s*"([^"]+)"`));
    return m ? m[1] : null;
  };
  const hasTrue = (block, key) => new RegExp(`\\b${key}\\s*=\\s*true\\b`).test(block);
  const pathsOf = (block) => {
    const m = block.match(/paths\s*=\s*listOf\(([\s\S]*?)\)/);
    if (!m) return null;
    return [...m[1].matchAll(/"([^"]+)"/g)].map((x) => x[1]);
  };
  const categoryOf = (block) => {
    if (block.includes('host = host,')) return null; // filled from pair list
    return grab(block, 'category');
  };

  let i = 0;
  while (i < lines.length) {
    const line = lines[i];
    // Accumulate `"host" to "purpose",` pairs immediately before `.map { (host, purpose) ->`.
    if (/^\s*"[^"]+"\s+to\s+"/.test(line)) {
      pendingPairs ||= [];
      const m = line.match(/^\s*"([^"]+)"\s+to\s+"([^"]+)"/);
      if (m) pendingPairs.push([m[1], m[2]]);
      i++;
      continue;
    }
    const callMatch = line.match(/^\s*(webExact|web|handoff)\(\s*$/);
    if (!callMatch) {
      if (!/^\s*(\)|\[|\]|\+|listOf|\/\/|$)/.test(line) && !line.includes('.map')) {
        if (pendingPairs && !line.includes('intercom-') && !line.includes('google-api-')) pendingPairs = null;
      }
      i++;
      continue;
    }
    const kind = callMatch[1];
    let depth = 1;
    let block = line.slice(line.indexOf('(') + 1) + '\n';
    i++;
    while (i < lines.length && depth > 0) {
      const l = lines[i];
      // ignore parens inside strings only roughly: count outside quotes
      let inStr = false;
      for (let k = 0; k < l.length; k++) {
        const ch = l[k];
        if (ch === '"' && l[k - 1] !== '\\') inStr = !inStr;
        if (!inStr && ch === '(') depth++;
        if (!inStr && ch === ')') depth--;
      }
      block += l + '\n';
      i++;
    }

    const isMapped = block.includes('host = host,');
    const status = (block.match(/status\s*=\s*EvidenceStatus\.([A-Z_]+)/) || [])[1];
    const bucket = (block.match(/bucket\s*=\s*Bucket\.([A-Z_]+)/) || [])[1] ||
      (kind === 'handoff' ? 'EXTERNAL_HANDOFF' : null);
    if (!bucket || !status) throw new Error(`Rule missing bucket/status near line ${i}`);
    const paths = pathsOf(block);
    const primary = hasTrue(block, 'primaryDocument');
    const auth = hasTrue(block, 'authWindow') || hasTrue(block, 'authWindowDocument');
    const frame = hasTrue(block, 'frame') || hasTrue(block, 'subdocument');
    const subresource = hasTrue(block, 'subresource');
    const handoffOnly = kind === 'handoff';
    const cookies3p = hasTrue(block, 'allowThirdPartyCookiesInAuthWindow');

    if (kind === 'web' && block.includes('HostPattern.SingleLabelWildcard')) {
      const suffix = (block.match(/suffix\s*=\s*"([^"]+)"/) || [])[1];
      const labelRegex = (block.match(/labelRegex\s*=\s*Regex\("([^"]+)"\)/) || [])[1];
      rules.push({
        id: grab(block, 'id'), bucket, hostKind: 'SINGLE_LABEL_WILDCARD', host: `*.${suffix}`, suffix, labelRegex,
        category: grab(block, 'category'), evidenceStatus: status,
        surfaces: {
          PRIMARY_DOCUMENT: primary,
          AUTH_WINDOW_DOCUMENT: auth,
          SUBDOCUMENT: frame,
          SUBRESOURCE: subresource,
          TUNNEL: primary || auth || frame || subresource,
          EXTERNAL_HANDOFF: false,
        },
        pathPrefixes: paths,
        allowThirdPartyCookiesInAuthWindow: cookies3p,
      });
      continue;
    }

    if (isMapped && pendingPairs?.length) {
      const prefix = (block.match(/id\s*=\s*"([^"]+)"/) || [])[1];
      const reason = grab(block, 'reason');
      for (const [host, purpose] of pendingPairs) {
        const id = prefix + host.replaceAll('.', '-');
        rules.push({
          id, bucket, hostKind: 'EXACT', host,
          category: grab(block, 'category'), evidenceStatus: status, purpose, reason,
          surfaces: {
            PRIMARY_DOCUMENT: false, AUTH_WINDOW_DOCUMENT: false, SUBDOCUMENT: false,
            SUBRESOURCE: true, TUNNEL: true, EXTERNAL_HANDOFF: false,
          },
          pathPrefixes: null,
          allowThirdPartyCookiesInAuthWindow: false,
        });
      }
      pendingPairs = null;
      continue;
    }

    const host = grab(block, 'host');
    if (!host) throw new Error(`Unparsed rule near line ${i}: ${block.slice(0, 160)}`);
    rules.push({
      id: grab(block, 'id'), bucket, hostKind: 'EXACT', host,
      category: categoryOf(block), evidenceStatus: status,
      surfaces: {
        PRIMARY_DOCUMENT: primary,
        AUTH_WINDOW_DOCUMENT: auth,
        SUBDOCUMENT: frame,
        SUBRESOURCE: subresource,
        TUNNEL: primary || auth || frame || subresource,
        EXTERNAL_HANDOFF: handoffOnly,
      },
      pathPrefixes: paths,
      allowThirdPartyCookiesInAuthWindow: cookies3p,
    });
  }
  return rules;
}

function matchRule(rules, host) {
  return rules.filter((r) => {
    if (r.hostKind === 'EXACT') return r.host === host;
    if (host === r.host) return true; // grouped matrix row `*.<suffix>`
    if (!host.endsWith(`.${r.suffix}`)) return false;
    const label = host.slice(0, -(r.suffix.length + 1));
    if (label.includes('.') || !label) return false;
    return new RegExp(r.labelRegex.replaceAll('\\\\', '\\')).test(label);
  });
}

// ---------------------------------------------------------------------------
// 2. Explicit dispositions for observed/CSP hosts NOT granted in ClaudeAllowlist
// ---------------------------------------------------------------------------
// Every entry states WHY it is denied and WHAT breaks (if anything) when it is blocked.
const OBSERVED_DENIALS = {
  // Google sign-in popup's own CSP declarations (not requested in any run).
  'ajax.googleapis.com': {
    disposition: 'DENIED_IDP_CSP_ONLY', impact: 'Google sign-in fallback JS host declared in Google popup script-src; zero requests in all runs.',
  },
  'apis.google.com': {
    disposition: 'DENIED_IDP_CSP_ONLY', impact: 'Google popup script-src/worker-src declaration; zero requests observed.',
  },
  'www.google-analytics.com': {
    disposition: 'DENIED_TELEMETRY_NON_CORE', impact: 'Google popup GA script-src/worker-src declaration; zero requests observed; sign-in unaffected.',
  },
  'www.googletagmanager.com': {
    disposition: 'DENIED_TELEMETRY_NON_CORE', impact: 'Google popup GTM script-src/worker-src declaration; zero requests observed; sign-in unaffected.',
  },
  'translate.google.com': {
    disposition: 'DENIED_IDP_CSP_ONLY', impact: 'Google popup in-page translation script-src; zero requests observed.',
  },
  'csp.withgoogle.com': {
    disposition: 'DENIED_REPORT_URI', impact: 'CSP report-uri collector only; Chromium WebView does not require it to enforce CSP.',
  },
  'sentry.hcaptcha.com': {
    disposition: 'DENIED_REPORT_URI', impact: 'hCaptcha CSP report-uri collector only; widget verification unaffected.',
  },

  // Apple shell CSP declarations (wildcard or feature-specific hosts with zero requests).
  'account.apple.com': { disposition: 'DENIED_IDP_CSP_ONLY', impact: 'Apple shell frame-src declaration; zero requests in public-shell probe.' },
  'signin.apple.com': { disposition: 'DENIED_IDP_CSP_ONLY', impact: 'Apple shell font/script/style-src; zero requests (assets served by appleid.cdn-apple.com + www.apple.com/wss).' },
  'idmsa.apple.com': { disposition: 'DENIED_IDP_CSP_ONLY', impact: 'Apple shell font/script/style-src; zero requests observed.' },
  'idmsa.apple.com.cn': { disposition: 'DENIED_REGIONAL_CSP_ONLY', impact: 'China-region Apple ID asset host; zero requests observed.' },
  'gsa.apple.com': { disposition: 'DENIED_IDP_CSP_ONLY', impact: 'Apple shell frame/font/script/style-src; zero requests observed.' },
  'apple.com': { disposition: 'DENIED_BROAD_WILDCARD_CSP', impact: 'Apple default-src/img/script/style `*.apple.com` wildcard not enabled; only observed exact hosts are granted.' },
  'cdn-apple.com': { disposition: 'DENIED_BROAD_WILDCARD_CSP', impact: 'Apple `*.cdn-apple.com` wildcard not enabled; only `appleid.cdn-apple.com` (/appleauth) is granted.' },
  'akamaized.net': { disposition: 'DENIED_BROAD_WILDCARD_CSP', impact: 'Shared Akamai `*.akamaized.net` default-src wildcard refused (multi-tenant CDN); zero requests observed.' },
  'apple-mapkit.com': { disposition: 'DENIED_BROAD_WILDCARD_CSP', impact: 'Apple MapKit wildcard in Apple shell CSP; zero requests in sign-in shell.' },
  'mzstatic.com': { disposition: 'DENIED_BROAD_WILDCARD_CSP', impact: 'Apple `*.mzstatic.com` img-src wildcard; zero requests in sign-in shell.' },
  'organicfruitapps.com': { disposition: 'DENIED_BROAD_WILDCARD_CSP', impact: 'Apple `*.organicfruitapps.com` default-src wildcard; zero requests in sign-in shell.' },
  'icloud.com': { disposition: 'DENIED_IDP_CSP_ONLY', impact: 'Apple `*.icloud.com` avatar img-src; zero requests in logged-out shell (avatar after Apple login unverified).' },
  'icloud.com.cn': { disposition: 'DENIED_REGIONAL_CSP_ONLY', impact: 'China-region iCloud img-src; zero requests observed.' },
  'icloud-content.com': { disposition: 'DENIED_IDP_CSP_ONLY', impact: 'Apple iCloud content img-src; zero requests observed.' },
  'icloud-content.com.cn': { disposition: 'DENIED_REGIONAL_CSP_ONLY', impact: 'China-region iCloud content img-src; zero requests observed.' },
  'websocket.push.apple.com': { disposition: 'DENIED_IDP_CSP_ONLY', impact: 'Apple web push notification connect-src; zero requests in sign-in shell.' },
  'webcourier.sandbox.push.apple.com': { disposition: 'DENIED_SANDBOX_OR_QA', impact: 'Apple sandbox push endpoint; never enabled in production wrapper.' },
  'xp-qa.apple.com': { disposition: 'DENIED_SANDBOX_OR_QA', impact: 'Apple QA endpoint in CSP; never enabled.' },
  'embed.music.apple.com': { disposition: 'DENIED_UNRELATED_EMBED', impact: 'Shared Apple template child-src for Music embeds; irrelevant to sign-in.' },
  'embed.podcasts.apple.com': { disposition: 'DENIED_UNRELATED_EMBED', impact: 'Shared Apple template child-src for Podcasts embeds; irrelevant to sign-in.' },
  'nova.apple.com': { disposition: 'DENIED_UNRELATED_EMBED', impact: 'Shared Apple template child-src; zero requests in sign-in shell.' },
  'recyclingprogram.apple.com': { disposition: 'DENIED_UNRELATED_EMBED', impact: 'Shared Apple template child-src; zero requests in sign-in shell.' },
  'smb.apple.com': { disposition: 'DENIED_UNRELATED_EMBED', impact: 'Shared Apple template child-src; zero requests in sign-in shell.' },
  'swdlp.apple.com': { disposition: 'DENIED_UNRELATED_EMBED', impact: 'Shared Apple template child-src; zero requests in sign-in shell.' },
  'platform.twitter.com': { disposition: 'DENIED_UNRELATED_EMBED', impact: 'Shared Apple template social embed; zero requests in sign-in shell.' },
  'www.instagram.com': { disposition: 'DENIED_UNRELATED_EMBED', impact: 'Shared Apple template social embed; zero requests in sign-in shell.' },
  'www.youtube-nocookie.com': { disposition: 'DENIED_UNRELATED_EMBED', impact: 'Shared Apple template video embed; zero requests in sign-in shell.' },

  'claudemcpcontent.com': {
    disposition: 'DENIED_APEX_NOT_OBSERVED',
    impact: 'Only sandbox.claudemcpcontent.com (exact) and single-label *.claudemcpcontent.com frames are declared in claude.ai frame-src; apex is CSP base syntax only, zero requests.',
  },

  // Cloudflare challenge telemetry / DNS post-quantum probe endpoints.
  'hagen.challenges.cloudflare.com': {
    disposition: 'DENIED_NON_CORE_CHALLENGE_TELEMETRY',
    impact: 'Named in challenge connect-src alongside brunhild; zero requests across all runs (only brunhild /cdn-cgi/challenge-platform fetch observed). Promote only if CI observes a required fetch.',
  },
  'ca1.cloudflarecaptcha.com': { disposition: 'DENIED_NON_CORE_CHALLENGE_TELEMETRY', impact: 'Cloudflare challenge connect-src collector; challenge flow completed/loaded without requests to it.' },
  'ca2.cloudflarecaptcha.com': { disposition: 'DENIED_NON_CORE_CHALLENGE_TELEMETRY', impact: 'Cloudflare challenge connect-src collector; zero requests observed.' },
  'dnstest.dev': { disposition: 'DENIED_DNS_PROBE', impact: 'Cloudflare PQ/DNS capability probe in challenge connect-src; zero requests observed.' },
  'alg13.dnstest.challenges.cloudflare.com': { disposition: 'DENIED_DNS_PROBE', impact: 'Cloudflare ML-DSA/ALG13 DNS probe wildcard; zero requests observed.' },
  'mldsa44.dnstest.challenges.cloudflare.com': { disposition: 'DENIED_DNS_PROBE', impact: 'Cloudflare ML-DSA-44 DNS probe wildcard; zero requests observed.' },
};

function classifyLiteralOnly(domain) {
  if (domain.startsWith('*.')) return ['DENIED_BROAD_WILDCARD_LITERAL', 'Wildcard suffix in config/URL-matching code; exact hosts only.'];
  if (/^[0-9]+-[a-z0-9]+\.apps\.googleusercontent\.com$/.test(domain)) {
    return ['NOT_A_NETWORK_HOST_OAUTH_CLIENT_ID', 'Public Google OAuth client_id string in JS, not fetched as a host.'];
  }
  if (['example.com'].includes(domain) || domain.endsWith('.invalid')) {
    return ['DENIED_TEST_OR_PLACEHOLDER', 'Test/documentation placeholder literal.'];
  }
  if (/^(okta\.com|workos\.com|login\.microsoftonline\.com|cloudflareaccess\.com)$/.test(domain)) {
    return ['DENIED_UNVERIFIED_ENTERPRISE_SSO', 'Enterprise SSO IdP suffix/host literal; tenant URLs are per-org and unverified. Custom domains cannot be wildcarded (docs/blockers.md).'];
  }
  if (/^(mcp\.|.*\.mcp\.claude\.com$|.*mcp\.googleapis\.com$|mcp-server-.*\.run\.app$|api\.(box\.com|healthex\.io|salesforce\.com|platform\.athenahealth\.com|addins\.store\.office\.com)$|bigquery\.googleapis\.com$)/.test(domain)) {
    return ['DENIED_UNVERIFIED_CONNECTOR_MCP', 'Third-party / remote MCP connector literal; no logged-out request and no verified connector session (docs/blockers.md).'];
  }
  if (/(^|-)staging\.|-staging\.|^preview\.|^(ant\.dev|antspace\.dev|api-staging\.anthropic\.com|claude\.site|claude\.app|www\.claude\.app|claudestudio\.com|www\.claudestudio\.com|claude\.fedstart\.com|fedstart\.com|palantirfedstart\.com|console\.claude\.ai|platform\.claude\.ai|www\.claude\.ai|api\.claude\.ai|console\.claude\.com|websitemain\.claude\.com|website\.claude\.com)$/.test(domain)) {
    return ['DENIED_STAGING_LEGACY_OR_INTERNAL_HOST', 'Staging/preview/internal/legacy hostname literal; production claude.ai serves from exact claude.ai.'];
  }
  if (/^(admin\.claude\.com|auth\.claude\.com|a\.claude\.com|console\.anthropic\.com|portal\.anthropic\.com|www\.portal\.anthropic\.com|platform\.anthropic\.com|a\.anthropic\.com|a-api\.anthropic\.com|a-cdn\.anthropic\.com)$/.test(domain)) {
    return ['DENIED_UNVERIFIED_FIRST_PARTY_SURFACE', 'Separate Anthropic/Claude surface (console/admin/auth/portal) present as a string only; not part of verified claude.ai web app traffic.'];
  }
  if (/^(claudemcpclient\.com|claudemcpcontent\.com|claudeusercontent\.com|t0\.gstatic\.com|lh[456]\.googleusercontent\.com)$/.test(domain)) {
    return ['DENIED_APEX_OR_SIBLING_NOT_OBSERVED', 'Apex or sibling CDN/custom-scheme-suffix literal; only observed/CSP-pinned exact hosts are granted.'];
  }
  if (/^(datad0g\.com|datadoghq\.com|us5\.datadoghq\.com|ddog-gov\.com|us2\.ddog-gov\.com|www\.datad0g-browser-agent\.com|www\.datadoghq-browser-agent\.com|docs\.datadoghq\.com|cdn\.growthbook\.io)$/.test(domain)) {
    return ['DENIED_TELEMETRY_SDK_DEFAULT_OR_DOC', 'Datadog/GrowthBook SDK default site, doc URL, or broad regional host; only observed US5 intake is granted.'];
  }
  if (/^(mapsresources-pa\.googleapis\.com|maps\.gstatic\.com|fonts\.googleapis\.com)$/.test(domain)) {
    return ['DENIED_SIBLING_CDN_LITERAL', 'Maps/font helper literal inside third-party SDK bundle; not requested in observed flows or claude.ai connect-src.'];
  }
  if (/^(d20xtzwzcl0ceb\.cloudfront\.net|d3uc069fcn7uxw\.cloudfront\.net|proj-scandium-production-5zhm\.firebaseapp\.com)$/.test(domain)) {
    return ['DENIED_THIRD_PARTY_SDK_DEFAULT', 'Embedded third-party SDK default CDN/Firebase project literal; not declared by claude.ai CSP.'];
  }
  if (/^(pypi\.org|pythonhosted\.org|files\.pythonhosted\.org|crates\.io|index\.crates\.io|static\.crates\.io|npmjs\.com|npmjs\.org|www\.npmjs\.com|www\.npmjs\.org|registry\.npmjs\.org|registry\.yarnpkg\.com|yarnpkg\.com|archive\.ubuntu\.com|security\.ubuntu\.com|playwright\.download\.prss\.microsoft\.com|cdn\.playwright\.dev|objects\.githubusercontent\.com|ssh\.github\.com|github\.com|www\.github\.com|github\.io)$/.test(domain)) {
    return ['DENIED_TOOLING_DOC_OR_IN_APP_SANDBOX_LITERAL', 'Package registry / Claude Code tooling / in-app sandbox documentation literal, not claude.ai web app network traffic.'];
  }
  if (/^(appspot\.com|azurewebsites\.net|cloudfront\.net|firebaseapp\.com|fly\.dev|herokuapp\.com|myshopify\.com|netlify\.app|onrender\.com|pages\.dev|vercel\.app|workers\.dev|gmail\.com|googlemail\.com|teams\.microsoft\.com|marketplace\.microsoft\.com|www\.microsoft\.com|www\.salesforce\.com|console\.aws\.amazon\.com|base-ui\.com|formatjs\.github\.io|react\.dev)$/.test(domain)) {
    return ['DENIED_MULTI_TENANT_SUFFIX_OR_DOC', 'Multi-tenant PaaS suffix, connector marketing/doc link, or library error-doc URL; never wildcarded.'];
  }
  return null;
}

// ---------------------------------------------------------------------------
// 3. Parse evidence markdown tables
// ---------------------------------------------------------------------------
function cells(line) {
  return line.replace(/^\||\|$/g, '').split('|').map((s) => s.trim());
}
const uncode = (s) => s.replace(/^`|`$/g, '');

function parseHostMatrix(md) {
  const rows = [];
  for (const line of md.split('\n')) {
    if (!line.startsWith('| `') || line.startsWith('| `---')) continue;
    const c = cells(line);
    if (c.length < 7 || c[0] === '`Host`') continue;
    const countMatch = c[0].match(/\((\d+) observed\)/);
    const rawHost = uncode(c[0].split('`')[1] || c[0].replace(/`/g, ''));
    const isGrouped = rawHost.startsWith('*.w.hcaptcha.com');
    rows.push({
      host: isGrouped ? '*.w.hcaptcha.com' : rawHost,
      grouped: isGrouped,
      observedCount: countMatch ? Number(countMatch[1]) : null,
      roles: c[1] === '—' ? [] : c[1].split(', '),
      resourceTypes: c[2] === '—' ? [] : c[2].split(', '),
      statuses: c[3] === '—' ? [] : c[3].split(', '),
      flows: c[4] === '—' ? [] : c[4].split(', '),
      cspMentions: c[5] === '—' ? [] : c[5].split('; '),
      samplePaths: c[6] === '—' ? [] : c[6].split(' ; '),
    });
  }
  return rows;
}

function parseTableSection(md, header) {
  const start = md.indexOf(header);
  if (start < 0) return [];
  const rest = md.slice(start + header.length);
  const nextH2 = rest.indexOf('\n## ');
  const section = nextH2 >= 0 ? rest.slice(0, nextH2) : rest;
  const out = [];
  for (const line of section.split('\n')) {
    if (!line.startsWith('| `')) continue;
    const c = cells(line);
    if (c[0] === '`---' || c[0].includes('`Origin`') || c[0].includes('`Domain`')) continue;
    out.push(c);
  }
  return out;
}

function parseFlows(core) {
  const flows = [];
  let cur = null;
  for (const line of core.split('\n')) {
    const h = line.match(/^### ([a-z0-9-]+) \(([^,]+), (\d+x\d+)\)/);
    if (h) {
      cur = { id: h[1], profile: h[2], viewport: h[3] };
      flows.push(cur);
      continue;
    }
    if (!cur) continue;
    if (line.startsWith('- https://')) {
      const m = line.match(/^- (https:\/\/\S+) → `([^`]+)` \(initial HTTP (\d+)\) · title: (.*)$/);
      if (m) Object.assign(cur, { startUrl: m[1], finalUrl: m[2], initialStatus: Number(m[3]), title: m[4] });
    } else if (line.startsWith('- requests=')) {
      const m = line.match(/requests=(\d+) failed=(\d+) popups=(\d+) harEntries=(\d+) ws=(\d+) sw=(\d+)/);
      if (m) Object.assign(cur, {
        requests: +m[1], failed: +m[2], popups: +m[3], harEntries: +m[4], webSockets: +m[5], serviceWorkers: +m[6],
      });
    } else if (line.startsWith('- action:')) {
      cur.action = line.slice('- action: '.length);
    } else if (line.startsWith('- popup:')) {
      cur.popup = line.slice('- popup: '.length);
    }
  }
  return flows;
}

function parseFirstPartyApis(core) {
  const seen = new Map();
  let flow = null;
  for (const line of core.split('\n')) {
    const h = line.match(/^### ([a-z0-9-]+) \(/);
    if (h) { flow = h[1]; continue; }
    const m = line.match(/^\s+- first-party API: `([A-Z]+) https:\/\/claude\.ai(\S+) \[([a-z]+)\] -> (\d+)`/);
    if (!m) continue;
    const cleanPath = m[2].split(' ')[0];
    const key = `${m[1]} ${cleanPath}`;
    if (!seen.has(key)) seen.set(key, { method: m[1], path: cleanPath, resourceType: m[3], statuses: new Set(), flows: new Set() });
    const e = seen.get(key);
    e.statuses.add(+m[4]);
    e.flows.add(flow);
  }
  return [...seen.values()].map((e) => ({
    method: e.method, path: e.path, resourceType: e.resourceType,
    statuses: [...e.statuses].sort(), flows: [...e.flows].sort(),
  }));
}

// ---------------------------------------------------------------------------
// 4. Build model
// ---------------------------------------------------------------------------
const allowlistSrc = read('app/src/main/java/app/claudewrapper/locked/policy/ClaudeAllowlist.kt');
const coreMd = read('docs/evidence/evidence-core.md');
const hostsMd = read('docs/evidence/evidence-hosts.md');
const bundlesMd = read('docs/evidence/evidence-bundles.md');

const rules = parseAllowlist(allowlistSrc);
if (rules.length < 45) throw new Error(`Only parsed ${rules.length} rules from ClaudeAllowlist.kt`);
const dup = rules.map((r) => r.id).filter((id, idx, all) => all.indexOf(id) !== idx);
if (dup.length) throw new Error(`Duplicate rule IDs: ${dup.join(', ')}`);

const prov = (hostsMd.match(/^- Run: (\S+) · SHA: `([^`]+)` · generated: (\S+)$/m) || []).slice(1);
if (prov.length !== 3) throw new Error('Missing provenance line in evidence-hosts.md');

const LIVE_ROLES = new Set([
  'subresource', 'document', 'iframe', 'navigation', 'popup', 'popup-frame',
  'popup-navigation', 'redirect-hop', 'initiator-document', 'outbound-link',
]);

const hostMatrix = parseHostMatrix(hostsMd).map((row) => {
  const matched = matchRule(rules, row.host);
  const liveRoles = row.roles.filter((r) => LIVE_ROLES.has(r));
  if (matched.length) {
    const surfaces = {};
    for (const r of matched) for (const [s, v] of Object.entries(r.surfaces)) if (v) surfaces[s] = true;
    return {
      ...row,
      liveRoles,
      disposition: 'GRANTED',
      ruleIds: matched.map((r) => r.id),
      grantedSurfaces: Object.keys(surfaces).sort(),
      pathPrefixes: matched.flatMap((r) => r.pathPrefixes || []),
    };
  }
  const denial = OBSERVED_DENIALS[row.host];
  if (!denial) throw new Error(`Host matrix entry '${row.host}' has no allowlist rule and no OBSERVED_DENIALS entry`);
  if (liveRoles.some((r) => r !== 'outbound-link') && !denial.impact) {
    throw new Error(`Denied live host '${row.host}' needs an impact statement`);
  }
  return {
    ...row,
    liveRoles,
    disposition: denial.disposition,
    ruleIds: [],
    grantedSurfaces: [],
    impactIfBlocked: denial.impact,
  };
});

const originRows = parseTableSection(bundlesMd, '## Explicit URL origins in app bundles').map((c) => ({
  origin: uncode(c[0]), bundles: c[1].split(', '), samplePaths: c[2],
}));
const domainRows = parseTableSection(bundlesMd, '## Plausible bare domain literals').map((c) => ({
  domain: uncode(c[0]), bundles: c[1].split(', '),
}));

const literalDispositions = domainRows.map(({ domain, bundles }) => {
  const matched = matchRule(rules, domain);
  if (matched.length) {
    return {
      domain, bundles, disposition: 'GRANTED_BY_RULE', ruleIds: matched.map((r) => r.id),
      surfaces: [...new Set(matched.flatMap((r) => Object.keys(r.surfaces).filter((s) => r.surfaces[s])))].sort(),
    };
  }
  const cls = classifyLiteralOnly(domain);
  if (!cls) throw new Error(`Unclassified bare domain literal: ${domain}`);
  return { domain, bundles, disposition: cls[0], rationale: cls[1], ruleIds: [], surfaces: [] };
});

const routesSection = bundlesMd.split('## API / auth / OAuth / MCP route literals')[1]?.split('\n## ')[0] || '';
const routeLiterals = [...routesSection.matchAll(/^- `([^`]+)`$/gm)].map((m) => m[1]);
const providers = (bundlesMd.split('## Provider signals\n')[1] || '').split('\n')[0].split(', ').filter(Boolean);

const flows = parseFlows(coreMd);
const firstPartyApis = parseFirstPartyApis(coreMd);

const map = {
  schemaVersion: 1,
  title: 'claude.ai dependency map for the locked Android wrapper',
  provenance: {
    primaryRunUrl: prov[0],
    primaryRunId: Number(prov[0].split('/').pop()),
    evidenceCommitSha: prov[1],
    evidenceGeneratedAt: prov[2],
    corroboratingRunIds: [48181840510, 48183202357, 48184540016, 48185760204],
    scope: 'Logged-out public flows only; isolated CI Chromium contexts; zero credentials; no CAPTCHA solving.',
    sources: [
      'docs/evidence/evidence-core.md (Check Run 147905063492)',
      'docs/evidence/evidence-hosts.md (Check Run 147905068026)',
      'docs/evidence/evidence-bundles.md (Check Run 147905072961)',
      'docs/evidence/toolchain-versions.md (Check Run 147903385099)',
    ],
  },
  confidenceTiers: {
    OBSERVED_REQUEST: 'Actual HTTP(S) request/navigation/frame/outbound link captured in CI HAR/DOM (highest confidence; still logged-out).',
    PUBLIC_PROBE: 'Direct unauthenticated GET of a public document or OIDC discovery document (e.g. Apple authorize shell, /.well-known).',
    CSP_DECLARED: 'Host/path present in claude.ai (or IdP popup) response CSP / Permissions-Policy, not requested in logged-out flows.',
    BUNDLE_LITERAL: 'URL/route string extracted from first-party claude.ai JS bundles; string presence is NOT proof of a network call.',
    UNVERIFIED_LOGGED_IN: 'Requires an authenticated session, MFA, payment, or connector grant; NEVER granted solely on speculation.',
  },
  summary: {
    allowlistRules: rules.length,
    rulesByBucket: rules.reduce((acc, r) => ({ ...acc, [r.bucket]: (acc[r.bucket] || 0) + 1 }), {}),
    exactHostRules: rules.filter((r) => r.hostKind === 'EXACT').length,
    singleLabelWildcardRules: rules.filter((r) => r.hostKind === 'SINGLE_LABEL_WILDCARD').map((r) => r.id),
    hostMatrixEntries: hostMatrix.length,
    grantedHostMatrixEntries: hostMatrix.filter((h) => h.disposition === 'GRANTED').length,
    deniedHostMatrixEntries: hostMatrix.filter((h) => h.disposition !== 'GRANTED').length,
    explicitBundleOrigins: originRows.length,
    bareDomainLiterals: domainRows.length,
    literalDeniedCount: literalDispositions.filter((d) => d.disposition !== 'GRANTED_BY_RULE').length,
    routeLiterals: routeLiterals.length,
    flows: flows.length,
  },
  flows,
  firstPartyApiObservations: firstPartyApis,
  authGraph: [
    {
      method: 'Google OAuth (popup)',
      evidence: 'OBSERVED_REQUEST (identifier page only; no credentials entered)',
      steps: [
        'User taps "Continue with Google" on https://claude.ai/login (requires user gesture).',
        'claude.ai opens popup https://accounts.google.com/o/oauth2/v2/auth (client_id, PKCE code_challenge, redirect_uri=https://claude.ai/login/popup-google-auth).',
        'accounts.google.com 302 -> /v3/signin/identifier (HTTP 200; Chrome UA & honest ; wv) UA both reach identifier).',
        'Popup subresources: www.gstatic.com /_/mss/boq-identity/* + /images/branding/googleg_gradient/*, fonts.gstatic.com /s/googlesans/*, lh3.googleusercontent.com avatar, play.google.com /log; frames: accounts.youtube.com /accounts/CheckConnection, accounts.google.com /_/bscframe.',
        'Main page GSI/FedCM: accounts.google.com /gsi/{client,style,status,fedcm/*}, google.com /.well-known/web-identity.',
        'UNVERIFIED after identifier: credential/2SV completion, redirect back to claude.ai/login/popup-google-auth, and postMessage/opener handoff to claude.ai (manual QA; see docs/manual-qa.md).',
      ],
    },
    {
      method: 'Sign in with Apple',
      evidence: 'BUNDLE_LITERAL + PUBLIC_PROBE (claude.ai click hCaptcha-gated; Apple shell probed without client_id)',
      steps: [
        'User taps "Continue with Apple" on https://claude.ai/login; claude.ai requires hCaptcha first (0 popups in CI datacenter run; imgs3.hcaptcha.com visual tip observed in run 48181840510).',
        'App bundles (signin-DU2EyakY.js / 35e4be2d27f0f417): first-party /api/auth/apple/start -> appleid.apple.com/auth/authorize -> callback /login/apple-callback (also /login/continue).',
        'Public probe: appleid.apple.com/.well-known/openid-configuration 200; appleid.apple.com/auth/authorize 200 (12 requests, 0 failed) loading appleid.cdn-apple.com/appleauth/* and www.apple.com/wss/*.',
        'UNVERIFIED: real client_id authorize -> /appleauth/auth/signin -> Apple credentials/2FA -> /login/apple-callback (manual QA).',
      ],
    },
    {
      method: 'Email magic link / verification code',
      evidence: 'OBSERVED_REQUEST up to Cloudflare challenge; BUNDLE_LITERAL for send/verify endpoints',
      steps: [
        'Submitting reserved wrapper-probe@example.invalid calls POST /api/auth/login_methods -> 403 cf-mitigated: challenge from CI IP.',
        'Browser navigates /api/challenge_redirect?to=[REDACTED] (307) -> Cloudflare Turnstile interstitial (challenges.cloudflare.com + brunhild.challenges.cloudflare.com).',
        'Bundle literals: /api/auth/send_magic_link, /api/auth/verify_magic_link, /login/verify-device.',
        'UNVERIFIED: real inbox delivery, code/link redemption, session cookie issuance (manual QA).',
      ],
    },
    {
      method: 'Enterprise SSO / MFA / WebAuthn / MCP OAuth',
      evidence: 'BUNDLE_LITERAL only (UNVERIFIED_LOGGED_IN)',
      steps: [
        'Route literals: /login/sso-providers, /api/auth/mfa*, /api/auth/step_up/webauthn/*, /api/auth/session_reattest/webauthn*, /oauth/authorize, /oauth/device, /oauth/code/callback, /api/mcp/auth_callback, /settings/mcp/*.',
        'IdP suffix literals (okta.com, workos.com, login.microsoftonline.com, cloudflareaccess.com) are NOT wildcarded; arbitrary customer IdP/MCP domains are default-denied and require an exact-host review (docs/blockers.md).',
      ],
    },
  ],
  allowlistRules: rules,
  hostMatrix,
  bundleEvidence: {
    scannedBundles: 88,
    discoveredBundles: 289,
    wave2Cap: 90,
    providerSignals: providers,
    explicitOrigins: originRows,
    domainLiteralDispositions: literalDispositions,
    routeLiterals,
  },
  excludedAndDegradedFeatures: [
    { feature: 'CSP violation report upload', hosts: ['csp.withgoogle.com', 'sentry.hcaptcha.com'], impact: 'None on enforcement; Chromium WebView CSP still blocks locally.' },
    { feature: 'Cloudflare PQ/DNS & captcha telemetry probes', hosts: ['dnstest.dev', '*.alg13.dnstest.challenges.cloudflare.com', '*.mldsa44.dnstest.challenges.cloudflare.com', 'ca1.cloudflarecaptcha.com', 'ca2.cloudflarecaptcha.com'], impact: 'Optional challenge fingerprint/telemetry only; Turnstile core hosts remain allowed.' },
    { feature: 'Google popup GA/GTM & Translate', hosts: ['www.google-analytics.com', 'www.googletagmanager.com', 'translate.google.com'], impact: 'Zero observed requests; Google identifier UI loads without them.' },
    { feature: 'Apple shared-template social/media embeds & CN/QA hosts', hosts: ['platform.twitter.com', 'www.instagram.com', 'embed.music.apple.com', 'embed.podcasts.apple.com', '*.apple-mapkit.com', 'xp-qa.apple.com', 'webcourier.sandbox.push.apple.com', '*.cn Apple hosts'], impact: 'None on Sign in with Apple shell (12/12 requests succeeded using exact granted hosts).' },
    { feature: 'Embedded YouTube iframes', hosts: ['www.youtube.com'], impact: 'CSP-declared frame host kept out of SUBDOCUMENT; /watch, /shorts, /embed open in Custom Tab on user tap. Logged-out pages showed no YouTube iframe.' },
    { feature: 'Wildcard Intercom messenger/chat & Datadog sites', hosts: ['*.intercom-messenger.com', '*.intercom-chat.com', '*.us5.datadoghq.com', '*.datadoghq.com'], impact: 'Exact CSP regional/nexus hosts granted; unenumerated wildcard subdomains stay denied (support widget may lose unenumerated regional edge hosts; support.claude.com handoff works).' },
    { feature: 'Custom enterprise SSO IdPs & third-party remote MCP servers', hosts: ['*.okta.com', '*.workos.com', 'mcp.{asana,atlassian,box,intercom,linear,notion,sentry,slack}.com', '{gdrive,gcal,gmail,microsoft365}.mcp.claude.com', '*.tunnel.anthropic.com'], impact: 'Blocked by default until exact host + evidence review; core email/Google/Apple sign-in and chat unaffected.' },
    { feature: 'Sandbox nonprofit verification', hosts: ['sandbox-api.goodstack.io'], impact: 'Production api.goodstack.io granted; sandbox host intentionally denied.' },
  ],
  maintenanceProcedure: [
    'Run .github/workflows/claude-site-map.yml on CI (Playwright Chromium), never against personal accounts.',
    'Inspect claude-map-flows, claude-map-hosts, claude-evidence-core, claude-evidence-hosts, claude-evidence-bundles via tools/ci/read-checks.sh <sha>.',
    'Copy untruncated Check Run summaries to docs/evidence/ and pass tools/site-map/verify-artifact.mjs.',
    'Promote a host only with evidence: observed request (+ segment path pin), public probe, or explicit claude.ai CSP need. Prefer exact hosts; require a bounded single-label regex + justification for any wildcard.',
    'Run `node tools/url-rules/build-dependency-map.mjs` and `node --test tools/url-rules/corpus.test.mjs`; add TSV cases for every new allow/deny edge.',
    'Run `./gradlew lintDebug testDebugUnitTest assembleDebug` in CI and record manual logged-in QA separately.',
  ],
};

// ---------------------------------------------------------------------------
// 5. Render Markdown deterministically
// ---------------------------------------------------------------------------
const md = [];
md.push('# claude.ai dependency map', '');
md.push('> Generated deterministically by `tools/url-rules/build-dependency-map.mjs` from', '> `ClaudeAllowlist.kt` and the verified CI evidence in `docs/evidence/`. Do not hand-edit;', '> update inputs and re-run with `--check` in CI.', '');
md.push('## 1. Provenance & confidence', '');
md.push(`- **Primary CI run:** [${map.provenance.primaryRunId}](${map.provenance.primaryRunUrl}) · evidence SHA \`${prov[1]}\` · generated \`${prov[2]}\``);
md.push(`- **Corroborating runs:** ${map.provenance.corroboratingRunIds.join(', ')} (see [docs/evidence/README.md](evidence/README.md))`);
md.push(`- **Scope:** ${map.provenance.scope}`);
md.push('- **Evidence sources:**', ...map.provenance.sources.map((s) => `  - \`${s}\``), '');
md.push('| Tier | Meaning |', '|---|---|');
for (const [k, v] of Object.entries(map.confidenceTiers)) md.push(`| \`${k}\` | ${v} |`);
md.push('', '### Counts', '');
md.push(`- **Allowlist rules:** ${rules.length} (${map.summary.exactHostRules} exact-host + ${map.summary.singleLabelWildcardRules.length} bounded single-label wildcards: ${map.summary.singleLabelWildcardRules.map((x) => `\`${x}\``).join(', ')})`);
for (const [b, n] of Object.entries(map.summary.rulesByBucket)) md.push(`  - \`${b}\`: ${n}`);
md.push(`- **Host matrix:** ${hostMatrix.length} entries → ${map.summary.grantedHostMatrixEntries} granted, ${map.summary.deniedHostMatrixEntries} explicitly denied with rationale.`);
md.push(`- **Bundle strings:** ${originRows.length} explicit URL origins, ${domainRows.length} plausible bare domain literals (${map.summary.literalDeniedCount} NOT granted), ${routeLiterals.length} route literals across ${map.bundleEvidence.scannedBundles} scanned app bundles (of ${map.bundleEvidence.discoveredBundles} discovered; wave-2 cap ${map.bundleEvidence.wave2Cap}).`, '');

md.push('## 2. Observed logged-out flows', '');
md.push('| Flow | Profile / viewport | Start → Final | HTTP | Requests / failed / popups | Title |', '|---|---|---|---|---|---|');
for (const f of flows) {
  md.push(`| \`${f.id}\` | ${f.profile} · ${f.viewport} | \`${f.startUrl || '—'}\` → \`${(f.finalUrl || '—').replaceAll('|', '\\|')}\` | ${f.initialStatus ?? '—'} | ${f.requests ?? '—'} / ${f.failed ?? '—'} / ${f.popups ?? '—'} | ${(f.title || '—').replaceAll('|', '\\|')} |`);
}
md.push('', '### First-party `claude.ai` API / challenge calls observed', '');
md.push('| Method | Path | Type | HTTP statuses | Flows |', '|---|---|---|---|---|');
for (const a of firstPartyApis) {
  md.push(`| \`${a.method}\` | \`${a.path.replaceAll('|', '\\|')}\` | ${a.resourceType} | ${a.statuses.join(', ')} | ${a.flows.join(', ')} |`);
}
md.push('', '### Layout / IME evidence', '');
md.push('- `small-screen-ime` (360×640, shrunk to 360×360): `docScrolled=false`, `docScrollHeight==clientHeight` on the shell; scrolling happens inside nested `div` containers (`programmaticScrollMoved=true`). Consequence: **no pull-to-refresh wrapper** over chat, single `WindowInsetsCompat` owner with `adjustResize` + IME inset padding on the WebView container, never per-frame O(N) JS height polling (F-18..F-20).', '');

md.push('## 3. Authentication & callback graphs', '');
for (const g of map.authGraph) {
  md.push(`### ${g.method}`, '', `**Evidence:** ${g.evidence}`, '');
  g.steps.forEach((s, idx) => md.push(`${idx + 1}. ${s}`));
  md.push('');
}

md.push('## 4. Active allowlist by bucket (machine source: `ClaudeAllowlist.kt`)', '');
for (const bucket of ['IN_APP_NAVIGATION', 'AUTH_AND_POPUP', 'SUBRESOURCES_AND_FRAMES', 'EXTERNAL_HANDOFF']) {
  md.push(`### ${bucket}`, '', '| Rule ID | Host pattern | Surfaces | Path pins | Evidence | Purpose |', '|---|---|---|---|---|---|---|');
  for (const r of rules.filter((x) => x.bucket === bucket)) {
    const surf = Object.entries(r.surfaces).filter(([, v]) => v).map(([k]) => k).join(', ') || '—';
    const paths = r.pathPrefixes?.length ? r.pathPrefixes.map((p) => `\`${p}\``).join(', ') : (r.surfaces.EXTERNAL_HANDOFF ? '—' : '`/` (host-wide for this surface)');
    md.push(`| \`${r.id}\` | \`${r.host}\`${r.labelRegex ? ` (\`${r.labelRegex.replaceAll('|', '\\|')}\`)` : ''} | ${surf} | ${paths} | \`${r.evidenceStatus}\` | ${(r.purpose || r.category || '').replaceAll('|', '\\|')} |`);
  }
  md.push('');
}

md.push('## 5. Host-matrix reconciliation (every CI host accounted for)', '');
md.push('### 5a. Granted hosts', '', '| Host | Live roles | Statuses | Surfaces | Rule IDs |', '|---|---|---|---|---|');
for (const h of hostMatrix.filter((x) => x.disposition === 'GRANTED')) {
  md.push(`| \`${h.host}\`${h.observedCount ? ` (${h.observedCount} rotating)` : ''} | ${h.liveRoles.join(', ') || 'CSP/literal only'} | ${h.statuses.join(', ') || '—'} | ${h.grantedSurfaces.join(', ')} | ${h.ruleIds.map((x) => `\`${x}\``).join(', ')} |`);
}
md.push('', '### 5b. Explicitly denied hosts & impact', '', '| Host | Disposition | Live roles | Impact / rationale |', '|---|---|---|---|');
for (const h of hostMatrix.filter((x) => x.disposition !== 'GRANTED')) {
  md.push(`| \`${h.host}\` | \`${h.disposition}\` | ${h.liveRoles.join(', ') || 'CSP only'} | ${h.impactIfBlocked.replaceAll('|', '\\|')} |`);
}
md.push('');

md.push('## 6. Bundle string catalog vs network reality', '');
md.push(`Provider signals in scanned chunks: ${providers.map((p) => `\`${p}\``).join(', ')}.`, '', 'String literals include SDK defaults, error-doc URLs, package registries inside sandbox/tooling code, staging/preview builds, OAuth client IDs, and unverified connector/SSO endpoints. **No rule is created from a bare string alone.**', '');
const grouped = new Map();
for (const d of literalDispositions) {
  const key = d.disposition === 'GRANTED_BY_RULE'
    ? `GRANTED_BY_RULE (${d.surfaces.join('+')})`
    : d.disposition;
  if (!grouped.has(key)) grouped.set(key, []);
  grouped.get(key).push(d);
}
md.push('| Disposition | Count | Domains (bundle prefixes in JSON) |', '|---|---|---|');
for (const [k, list] of [...grouped.entries()].sort((a, b) => a[0].localeCompare(b[0]))) {
  const sample = list.map((d) => `\`${d.domain}\``).join(', ');
  md.push(`| \`${k}\` | ${list.length} | ${sample.replaceAll('|', '\\|')} |`);
}
md.push('', '### First-party route literals (string evidence)', '', 'Full list of ' + routeLiterals.length + ' route literals is preserved in `docs/claude-dependency-map.json` (`bundleEvidence.routeLiterals`) and [`evidence-bundles.md`](evidence/evidence-bundles.md). Key auth/callback/MCP families:', '');
md.push('- Sign-in & MFA: `/api/auth/login_methods`, `/api/auth/send_magic_link`, `/api/auth/verify_magic_link`, `/api/auth/verify_google`, `/api/auth/verify_google_mobile`, `/api/auth/apple/start`, `/api/auth/mfa*`, `/api/auth/step_up/webauthn/*`, `/api/auth/session_reattest/webauthn*`, `/api/auth/trusted_devices`.');
md.push('- Callbacks & OAuth: `/login/popup-google-auth`, `/login/app-google-auth`, `/login/apple-callback`, `/login/continue`, `/login/return`, `/login/verify-device`, `/login/sso-providers`, `/oauth/{authorize,code,code/callback,device,vault/callback}`, `/api/mcp/auth_callback`, `/settings/mcp/{auth_,auth_error,auth_mismatch}`, `/settings/claude-approvals/github/finish`.');
md.push('- Challenges & frames: `/api/challenge_redirect`, `/api/frame/frames`, `/mcp/v2/bootstrap`, `/api/artifacts/mcp`.');
md.push('- All of these are **same-origin `https://claude.ai` paths**, so `claude-ai-primary` covers them subject to open-redirect target checks (`returnTo` / `next` / `url` / `redirect` / `redirect_uri` / `continue` / `to`).', '');

md.push('## 7. Excluded / degraded features & blockers', '', '| Feature | Hosts / patterns | User impact |', '|---|---|---|');
for (const x of map.excludedAndDegradedFeatures) {
  md.push(`| ${x.feature} | ${x.hosts.map((h) => `\`${h}\``).join(', ')} | ${x.impact.replaceAll('|', '\\|')} |`);
}
md.push('', 'See [`docs/blockers.md`](blockers.md) for Cloudflare datacenter 403/Turnstile behavior, unverified logged-in flows, custom IdP/MCP policy, and Android WebView platform limits.', '');

md.push('## 8. How to update safely', '');
map.maintenanceProcedure.forEach((s, i) => md.push(`${i + 1}. ${s}`));
md.push('');

const jsonOut = JSON.stringify(map, null, 2) + '\n';
const mdOut = md.join('\n');
const jsonRel = 'docs/claude-dependency-map.json';
const mdRel = 'docs/claude-dependency-map.md';

if (checkOnly) {
  const curJson = read(jsonRel);
  const curMd = read(mdRel);
  if (curJson !== jsonOut || curMd !== mdOut) {
    console.error('claude-dependency-map.{json,md} is stale vs ClaudeAllowlist.kt / docs/evidence.');
    console.error('Run: node tools/url-rules/build-dependency-map.mjs');
    process.exit(1);
  }
  console.log(`dependency map up to date: ${rules.length} rules, ${hostMatrix.length} host rows, ${domainRows.length} domain literals`);
} else {
  writeFileSync(path.join(root, jsonRel), jsonOut);
  writeFileSync(path.join(root, mdRel), mdOut);
  console.log(`wrote ${jsonRel} (${jsonOut.length} B) & ${mdRel} (${mdOut.length} B): ${rules.length} rules, ${hostMatrix.length} host rows (${map.summary.grantedHostMatrixEntries} granted / ${map.summary.deniedHostMatrixEntries} denied), ${domainRows.length} domain literals`);
}
