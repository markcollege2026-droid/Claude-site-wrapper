import test from 'node:test';
import assert from 'node:assert/strict';
import { mkdtempSync, mkdirSync, writeFileSync, readFileSync, rmSync } from 'node:fs';
import { tmpdir } from 'node:os';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { spawnSync } from 'node:child_process';

const SCRIPT = fileURLToPath(new URL('./publish-android-summary.mjs', import.meta.url));

function runFixture({ junit, lint, gradle = 'failure' }) {
  const dir = mkdtempSync(path.join(tmpdir(), 'android-summary-'));
  try {
    if (junit != null) {
      const p = path.join(dir, 'app/build/test-results/testDebugUnitTest');
      mkdirSync(p, { recursive: true });
      writeFileSync(path.join(p, 'TEST-suite.xml'), junit);
    }
    if (lint != null) {
      const p = path.join(dir, 'app/build/reports');
      mkdirSync(p, { recursive: true });
      writeFileSync(path.join(p, 'lint-results-debug.xml'), lint);
    }
    const env = { ...process.env, GRADLE_OUTCOME: gradle, NODE_OUTCOME: 'success', APK_OUTCOME: 'failure', PUBLISH_CHECK: 'false' };
    delete env.GITHUB_TOKEN;
    const r = spawnSync(process.execPath, [SCRIPT], { cwd: dir, env, encoding: 'utf8' });
    assert.equal(r.status, 0, r.stderr);
    return readFileSync(path.join(dir, 'out/android-diagnostics.md'), 'utf8');
  } finally {
    rmSync(dir, { recursive: true, force: true });
  }
}

test('self-closing testcase never steals next testcase failure; secrets redacted', () => {
  const md = runFixture({
    junit: `<?xml version="1.0"?><testsuite errors="0" failures="1" skipped="0" tests="3" name="S">
      <testcase time="0.1" name="passes" classname="p.OkTest"/>
      <testcase classname="p.BadTest" name="failsOnUrl"><failure type="AssertionError" message="deny https://claude.ai/login?code=topsecret&amp;state=abc">t</failure></testcase>
      <testcase classname="p.OkTest" name="alsoPasses"/>
    </testsuite>`,
  });
  assert.match(md, /3 tests across 1 suites · failures=1, errors=0, skipped=0/);
  assert.match(md, /`p\.BadTest\.failsOnUrl`: deny https:\/\/claude\.ai\/login\?code=\[REDACTED\]&state=\[REDACTED\]/);
  assert.doesNotMatch(md, /topsecret|`p\.OkTest\.passes`:/);
  assert.doesNotMatch(md, /Run: \/\/actions/);
});

test('nested lint <location/> tags classify Error vs Warning and fail closed', () => {
  const md = runFixture({
    junit: '<testsuite tests="1" failures="0" errors="0" skipped="0"><testcase classname="A" name="b"/></testsuite>',
    lint: `<?xml version="1.0"?><issues>
      <issue id="CleartextTrafficPermitted" severity="Error" message="Cleartext at https://x/?token=abc"><location file="AndroidManifest.xml" line="3"/></issue>
      <issue id="OldTargetApi" severity="Warning" message="warn"/>
      <issue id="Note" severity="Informational" message="info"/>
    </issues>`,
    gradle: 'success',
  });
  assert.match(md, /`FAILURE`/);
  assert.match(md, /Android Lint \(debug\) \| ❌ 1 errors \| 1 warnings/);
  assert.match(md, /`Error` `CleartextTrafficPermitted` \(AndroidManifest\.xml:3\)/);
  assert.doesNotMatch(md, /token=abc|`Informational`/);
});

test('numeric CR/LF entities keep request + actual status; ?keys= names stay visible', () => {
  const md = runFixture({
    junit: `<testsuite tests="2" failures="2" errors="0" skipped="0">
      <testcase classname="p.ProxyTest" name="refuses"><failure message="CONNECT evil.example:443 HTTP/1.1&#13;&#10; -> HTTP/1.1 400 Bad Request">t</failure></testcase>
      <testcase classname="p.SanTest" name="keys"><failure message="expected:&lt;x?keys=[foo,returnto]&gt; but was:&lt;x?keys=[returnto,foo]&amp;token=secret&gt;">t</failure></testcase>
    </testsuite>`,
  });
  assert.match(md, /`p\.ProxyTest\.refuses`: CONNECT evil\.example:443 HTTP\/1\.1 \| -> HTTP\/1\.1 400 Bad Request/);
  assert.match(md, /\?keys=\[foo,returnto\]> but was:<x\?keys=\[returnto,foo\]&token=\[REDACTED\]/);
  assert.doesNotMatch(md, /token=secret|&#13;/);
});

test('zero JUnit tests fails closed even if Gradle exited 0', () => {
  const md = runFixture({ junit: null, gradle: 'success' });
  assert.match(md, /`FAILURE`/);
  assert.match(md, /JVM unit tests \| ❌ FAIL \| 0 tests/);
});
