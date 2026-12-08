// Independent post-generation check over mapper output. Exits non-zero if any file looks like it
// contains cookie values, API keys, JWTs, OAuth codes, or unsanitized HAR bodies/cookies.

import { readdir, readFile } from 'node:fs/promises';
import path from 'node:path';

const dir = path.resolve(process.argv[2] || 'out');
const problems = [];

async function walk(p) {
  const out = [];
  for (const e of await readdir(p, { withFileTypes: true })) {
    const full = path.join(p, e.name);
    if (e.isDirectory()) out.push(...await walk(full));
    else if (/\.(json|har|txt|md)$/i.test(e.name)) out.push(full);
  }
  return out;
}

const files = await walk(dir);
for (const file of files) {
  const rel = path.relative(dir, file);
  const text = await readFile(file, 'utf8');
  if (/sk-ant-[A-Za-z0-9_-]{8,}/.test(text)) problems.push(`${rel}: Anthropic key/token pattern`);
  if (/\beyJ[A-Za-z0-9_-]{8,}\.[A-Za-z0-9_-]{8,}\.[A-Za-z0-9_-]{4,}\b/.test(text)) problems.push(`${rel}: JWT pattern`);
  if (/\bBearer\s+(?!\[REDACTED\])[A-Za-z0-9._~+/=-]{8,}/i.test(text)) problems.push(`${rel}: Bearer token`);
  if (/[?&](?:code|access_token|id_token|refresh_token|o2code|cf_chl_tk)=(?!\[REDACTED\])[^&#\s"\\]{4,}/i.test(text)) problems.push(`${rel}: unredacted OAuth/challenge query value`);
  if (/4\/[0-9A-Za-z_-]{24,}/.test(text)) problems.push(`${rel}: Google OAuth authorization code shape`);
  const emails = text.match(/[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}/g) || [];
  for (const em of emails) {
    // Public documentation addresses / reserved probe address are fine; anything else is flagged for review.
    if (!/@(example\.invalid|example\.com|anthropic\.com|claude\.ai|sentry\.io|w3\.org|google\.com|apple\.com)$/i.test(em)) {
      problems.push(`${rel}: review email-like string ${em.slice(0, 3)}***@${em.split('@')[1]}`);
    }
  }
  if (rel.endsWith('.har')) {
    const har = JSON.parse(text);
    for (const entry of har.log?.entries || []) {
      for (const c of entry.request?.cookies || []) {
        if (c.value && c.value !== '[REDACTED]') problems.push(`${rel}: request cookie value present (${c.name})`);
      }
      for (const c of entry.response?.cookies || []) {
        if (c.value && c.value !== '[REDACTED]') problems.push(`${rel}: response cookie value present (${c.name})`);
      }
      if (entry.request?.postData?.text && entry.request.postData.text !== '[REDACTED_BODY]') {
        problems.push(`${rel}: request post body present`);
      }
      if (entry.response?.content?.text) problems.push(`${rel}: response body present`);
      for (const h of entry.request?.headers || []) {
        if (/^(cookie|authorization)$/i.test(h.name) && h.value !== '[REDACTED]') problems.push(`${rel}: unredacted ${h.name} header`);
      }
    }
  }
}

if (problems.length) {
  console.error(`Artifact verification FAILED (${problems.length} findings):`);
  for (const p of problems.slice(0, 40)) console.error(`  - ${p}`);
  process.exit(1);
}
console.log(`Artifact verification OK: ${files.length} text/JSON/HAR files checked in ${dir}`);
