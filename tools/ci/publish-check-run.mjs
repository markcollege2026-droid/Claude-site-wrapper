// Publish a concise, sanitized CI diagnostic report as a GitHub Check Run via api.github.com.
//
// Why: some sandboxes can reach api.github.com but not the Azure/Results hosts that serve raw
// Actions logs and artifact ZIPs. Check Run `output.summary` / `output.text` are readable through
// the REST API, and artifacts remain uploaded for browser download.
//
// Security: uses GITHUB_TOKEN only in the Authorization header; never logs it; requires job-level
// `checks: write`. Fails soft (exit 0) on read-only tokens (e.g. fork PRs) so it never masks the
// real job result.

import { readFile } from 'node:fs/promises';

const MAX_FIELD = 60000; // GitHub limit is 65535 chars per output field.

function clip(s, limit = MAX_FIELD) {
  const text = String(s ?? '');
  if (text.length <= limit) return text;
  const head = Math.floor(limit * 0.6);
  const tail = limit - head - 120;
  return `${text.slice(0, head)}\n\n... [truncated ${text.length - head - tail} chars] ...\n\n${text.slice(-tail)}`;
}

async function readIfExists(p) {
  if (!p) return '';
  try { return await readFile(p, 'utf8'); } catch { return ''; }
}

const name = process.env.CHECK_NAME || 'ci-diagnostics';
const title = process.env.CHECK_TITLE || name;
const conclusion = process.env.CHECK_CONCLUSION || 'neutral';
const summaryFile = process.env.CHECK_SUMMARY_FILE;
const textFile = process.env.CHECK_TEXT_FILE;
const summary = clip((process.env.CHECK_SUMMARY || '') + (summaryFile ? `\n${await readIfExists(summaryFile)}` : ''), 60000).trim() || title;
const text = clip(await readIfExists(textFile), 60000);

const repo = process.env.GITHUB_REPOSITORY;
const sha = process.env.GITHUB_SHA;
const token = process.env.GITHUB_TOKEN;
if (!repo || !sha || !token) {
  console.log('Check-run publisher: missing repo/sha/token; skipping (non-fatal).');
  process.exit(0);
}

const body = {
  name,
  head_sha: sha,
  status: 'completed',
  conclusion: ['success', 'failure', 'neutral', 'cancelled', 'skipped', 'timed_out', 'action_required'].includes(conclusion) ? conclusion : 'neutral',
  completed_at: new Date().toISOString(),
  output: {
    title: title.slice(0, 255),
    summary: summary || title,
    ...(text ? { text } : {}),
  },
};

try {
  const resp = await fetch(`https://api.github.com/repos/${repo}/check-runs`, {
    method: 'POST',
    headers: {
      Authorization: `Bearer ${token}`,
      Accept: 'application/vnd.github+json',
      'X-GitHub-Api-Version': '2022-11-28',
      'User-Agent': 'claude-wrapper-ci-diagnostics',
      'Content-Type': 'application/json',
    },
    body: JSON.stringify(body),
  });
  if (!resp.ok) {
    const detail = (await resp.text()).slice(0, 300);
    console.log(`Check-run publisher: HTTP ${resp.status} (non-fatal; check job permissions checks: write): ${detail}`);
    process.exit(0);
  }
  const created = await resp.json();
  console.log(`Check-run publisher: created check run ${created.id} (${name}, ${body.conclusion})`);
} catch (e) {
  console.log(`Check-run publisher: ${String(e.message || e)} (non-fatal)`);
}
