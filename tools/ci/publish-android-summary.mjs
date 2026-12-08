// Builds an API-readable Check Run summary for android-build from JUnit XML, Android Lint XML,
// APK badging/signature inspection, Node policy checks, and allowlist/map metadata.
// Fail-soft on GitHub API errors (handled by publish-check-run.mjs); never prints secrets.
import { existsSync, readFileSync, readdirSync, statSync, writeFileSync, mkdirSync } from 'node:fs';
import path from 'node:path';
import { spawnSync } from 'node:child_process';

const outDir = path.resolve('out');
mkdirSync(outDir, { recursive: true });

function walkXml(dir, name) {
  if (!existsSync(dir)) return [];
  const out = [];
  for (const e of readdirSync(dir, { withFileTypes: true })) {
    const full = path.join(dir, e.name);
    if (e.isDirectory()) out.push(...walkXml(full, name));
    else if (e.name.endsWith('.xml') && (!name || e.name.startsWith(name))) out.push(full);
  }
  return out.sort();
}

function unescapeXml(s) {
  return s
    .replace(/&lt;/g, '<').replace(/&gt;/g, '>').replace(/&quot;/g, '"')
    .replace(/&apos;/g, "'").replace(/&#10;/g, '\n').replace(/&amp;/g, '&');
}

// Defensive redaction for diagnostics (query values, bearer/JWTs, emails other than test domains).
function redact(s) {
  return String(s)
    .replace(/([?&](?:code|state|token|access_token|id_token|refresh_token|email|password|key|secret|sig|dsh|client_id)=)[^&#\s"']*/gi, '$1[REDACTED]')
    .replace(/([?&][A-Za-z0-9_.-]+=)[^&#\s`"']+/g, '$1[REDACTED]')
    .replace(/\bBearer\s+[A-Za-z0-9._~+/=-]{6,}/gi, 'Bearer [REDACTED]')
    .replace(/\beyJ[A-Za-z0-9_-]{6,}\.[A-Za-z0-9_-]{6,}\.[A-Za-z0-9_-]{4,}\b/g, '[REDACTED_JWT]');
}

// 1. JUnit XML aggregation (zero test cases fails closed, F-21).
const junitFiles = walkXml('app/build/test-results/testDebugUnitTest', 'TEST-');
let tests = 0, failures = 0, errors = 0, skipped = 0, suites = 0;
const failedCases = [];
for (const f of junitFiles) {
  const xml = readFileSync(f, 'utf8');
  const m = xml.match(/<testsuite\b[^>]*\btests="(\d+)"[^>]*\bfailures="(\d+)"[^>]*\berrors="(\d+)"[^>]*\bskipped="(\d+)"/) ||
    xml.match(/<testsuite\b[^>]*>/);
  if (!m) continue;
  const attr = (tag, k) => Number((tag.match(new RegExp(`\\b${k}="(\\d+)"`)) || [])[1] || 0);
  suites++;
  tests += m.length >= 5 ? +m[1] : attr(m[0], 'tests');
  failures += m.length >= 5 ? +m[2] : attr(m[0], 'failures');
  errors += m.length >= 5 ? +m[3] : attr(m[0], 'errors');
  skipped += m.length >= 5 ? +m[4] : attr(m[0], 'skipped');
  const caseRe = /<testcase\b[^>]*\bclassname="([^"]+)"[^>]*\bname="([^"]+)"[^>]*>([\s\S]*?)<\/testcase>/g;
  for (const cm of xml.matchAll(caseRe)) {
    const fm = cm[3].match(/<(failure|error)\b[^>]*\bmessage="([^"]*)"/) || cm[3].match(/<(failure|error)\b[^>]*>([\s\S]{0,500})/);
    if (fm && failedCases.length < 25) {
      const firstLine = unescapeXml(fm[2] || '').split('\n').find((l) => l.trim()) || fm[1];
      failedCases.push(`- \`${unescapeXml(cm[1])}.${unescapeXml(cm[2])}\`: ${redact(firstLine).slice(0, 360)}`);
    }
  }
}
const junitOk = junitFiles.length > 0 && tests > 0 && failures === 0 && errors === 0;

// 2. Android Lint XML.
const lintPath = 'app/build/reports/lint-results-debug.xml';
let lintErrors = 0, lintWarnings = 0;
const lintTop = [];
if (existsSync(lintPath)) {
  const xml = readFileSync(lintPath, 'utf8');
  for (const im of xml.matchAll(/<issue\b([\s\S]*?)\/>/g)) {
    const attrs = im[1];
    const sev = (attrs.match(/\bseverity="([^"]+)"/) || [])[1] || '';
    if (sev === 'Error' || sev === 'Fatal') lintErrors++;
    else lintWarnings++;
    if (lintTop.length < 20) {
      const id = (attrs.match(/\bid="([^"]+)"/) || [])[1] || 'issue';
      const msg = (attrs.match(/\bmessage="([^"]+)"/) || [])[1] || '';
      lintTop.push(`- \`${sev}\` \`${id}\`: ${redact(unescapeXml(msg)).slice(0, 240)}`);
    }
  }
}

// 3. APK inspection & allowlist / Node logs written by workflow.
const readOpt = (p) => (existsSync(p) ? readFileSync(p, 'utf8').trim() : '');
const apkInfo = readOpt('out/apk-inspection.txt');
const nodeLog = readOpt('out/node-checks.txt');
const map = existsSync('docs/claude-dependency-map.json')
  ? JSON.parse(readFileSync('docs/claude-dependency-map.json', 'utf8'))
  : null;

const gradleOutcome = process.env.GRADLE_OUTCOME || 'unknown';
const nodeOutcome = process.env.NODE_OUTCOME || 'unknown';
const apkOutcome = process.env.APK_OUTCOME || 'unknown';
const signingMode = process.env.SIGNING_CONFIGURED === 'true'
  ? 'Release signing secrets present (values never printed)'
  : 'Release signing secrets absent → release APK left unsigned & NOT published as signed release';

const conclusion = gradleOutcome === 'success' && nodeOutcome === 'success' && apkOutcome === 'success' && junitOk && lintErrors === 0
  ? 'success'
  : 'failure';

const md = [];
md.push(`# Android build & policy diagnostics — \`${conclusion.toUpperCase()}\``, '');
md.push(`- Commit: \`${process.env.GITHUB_SHA || 'local'}\` · Run: ${process.env.GITHUB_SERVER_URL || ''}/${process.env.GITHUB_REPOSITORY || ''}/actions/runs/${process.env.GITHUB_RUN_ID || ''}`);
md.push(`- Toolchain: Gradle 9.9.3 (wrapper JAR + distribution SHA-256 checked) · AGP 9.5.3 · Kotlin 2.4.21 · Temurin 17 · compile/targetSdk 36 · minSdk 26`);
md.push(`- Signing: ${signingMode}`, '');

md.push('## Gate summary', '', '| Gate | Outcome | Detail |', '|---|---|---|');
md.push(`| Node policy / sanitizer / map drift / leak verifier | \`${nodeOutcome}\` | sanitize.test.mjs + corpus.test.mjs + build-dependency-map.mjs --check + verify-artifact.mjs |`);
md.push(`| Gradle lintDebug + testDebugUnitTest + assembleDebug + assembleRelease | \`${gradleOutcome}\` | lint abortOnError=true, checkReleaseBuilds=true |`);
md.push(`| JVM unit tests | ${junitOk ? '✅ PASS' : '❌ FAIL'} | ${tests} tests across ${suites} suites · failures=${failures}, errors=${errors}, skipped=${skipped} |`);
md.push(`| Android Lint (debug) | ${lintErrors === 0 ? '✅ 0 errors' : `❌ ${lintErrors} errors`} | ${lintWarnings} warnings |`);
md.push(`| APK badging & apksigner verify | \`${apkOutcome}\` | debug \`.debug\` applicationIdSuffix + signature check |`);
md.push('');

if (map) {
  md.push('## Allowlist & dependency-map snapshot', '');
  md.push(`- Active rules: **${map.summary.allowlistRules}** (${map.summary.exactHostRules} exact-host + ${map.summary.singleLabelWildcardRules.length} bounded single-label wildcards)`);
  for (const [b, n] of Object.entries(map.summary.rulesByBucket)) md.push(`  - \`${b}\`: ${n}`);
  md.push(`- Reconciled hosts: ${map.summary.grantedHostMatrixEntries} granted / ${map.summary.deniedHostMatrixEntries} explicitly denied (${map.summary.hostMatrixEntries} total); ${map.summary.bareDomainLiterals} bundle domain literals classified.`);
  md.push(`- Primary evidence run: [${map.provenance.primaryRunId}](${map.provenance.primaryRunUrl})`, '');
}

if (failedCases.length) md.push('## Failing JVM tests (redacted)', '', ...failedCases, '');
if (lintTop.length) md.push('## Lint issues (first 20)', '', ...lintTop, '');
if (apkInfo) md.push('## APK inspection (`aapt2 dump badging` + `apksigner verify` + SHA-256)', '', '```text', redact(apkInfo).slice(0, 14_000), '```', '');
if (nodeLog) md.push('## Node checks', '', '```text', redact(nodeLog).slice(-6_000), '```', '');
md.push('Artifacts: `claude-wrapper-debug-apk` (installable debug APK + badging + SHA256SUMS), `claude-wrapper-verification` (JUnit XML/HTML, Lint HTML/XML/TXT, allowlist JSON + rule/corpus hashes, APK inspection)' +
  (process.env.SIGNING_CONFIGURED === 'true' ? ', `claude-wrapper-signed-release-apk`.' : '.'));

const summaryFile = path.join(outDir, 'android-diagnostics.md');
writeFileSync(summaryFile, md.join('\n'));
console.log(md.slice(0, 22).join('\n'));
console.log(`Wrote ${summaryFile} (${statSync(summaryFile).size} bytes), conclusion=${conclusion}`);

if (process.env.GITHUB_TOKEN && process.env.PUBLISH_CHECK === 'true') {
  const r = spawnSync(process.execPath, ['tools/ci/publish-check-run.mjs'], {
    stdio: 'inherit',
    env: {
      ...process.env,
      CHECK_NAME: 'android-build-diagnostics',
      CHECK_TITLE: `Android build: Gradle=${gradleOutcome}, JUnit ${tests} (${failures + errors} failed), Lint errors=${lintErrors}`,
      CHECK_CONCLUSION: conclusion,
      CHECK_SUMMARY_FILE: summaryFile,
    },
  });
  if (r.status !== 0) console.warn('Check Run publish returned non-zero (fail-soft); gate uses real check outcomes.');
}
