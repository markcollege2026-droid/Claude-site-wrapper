// Logged-out empirical dependency mapper for claude.ai.
//
// Safety properties:
// - Never uses real credentials or a deliverable email address (only RFC 2606 `example.invalid`).
// - Never attempts to bypass or solve a bot challenge; challenges are detected, recorded and reported.
// - HARs are recorded to a temp directory outside the repo, then sanitized in memory before writing.
// - Request/response bodies, cookie values, and query values (except an allowlist of structural keys)
//   are never written to `out/`.

import { chromium } from 'playwright';
import { createHash } from 'node:crypto';
import { mkdir, writeFile, rm, readFile } from 'node:fs/promises';
import path from 'node:path';
import os from 'node:os';
import {
  sanitizeHar, describeUrl, sanitizeUrl, sanitizeHeader, parseSetCookie, parseCsp,
  hostFromSourceExpression, extractFromBundle, redactTextSecrets, deepRedactStrings,
} from './sanitize.mjs';

const OUT_DIR = path.resolve(process.env.OUT_DIR || 'out');
const TMP_DIR = await mkdirTemp();
const BUNDLE_LIMIT = Number(process.env.BUNDLE_LIMIT || 90);
const SETTLE_MS = Number(process.env.SETTLE_MS || 5000);

function isFirstPartyBundleUrl(rawUrl) {
  const d = describeUrl(rawUrl);
  return Boolean(d.host && (
    d.host === 'claude.ai' || d.host.endsWith('.claude.ai')
    || d.host === 'assets-proxy.anthropic.com' || d.host === 'assets.claude.ai'
  ));
}

const CHROME_ANDROID_UA =
  'Mozilla/5.0 (Linux; Android 15; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36';
const WEBVIEW_ANDROID_UA =
  'Mozilla/5.0 (Linux; Android 15; Pixel 8 Build/AP3A.241005.015; wv) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/131.0.0.0 Mobile Safari/537.36';

const observations = [];
const hostBook = new Map();
const bundleUrls = new Map();
const bundleReports = [];
const cspReports = [];
const cookieBook = new Map();
const startedAt = new Date().toISOString();

async function mkdirTemp() {
  const dir = path.join(os.tmpdir(), `claude-map-${process.pid}`);
  await mkdir(dir, { recursive: true });
  return dir;
}

function noteHost(rawUrl, flow, evidence) {
  const d = describeUrl(rawUrl);
  if (!d.host) return;
  if (!hostBook.has(d.host)) {
    hostBook.set(d.host, {
      host: d.host,
      schemes: new Set(),
      flows: new Set(),
      resourceTypes: new Set(),
      methods: new Set(),
      statuses: new Set(),
      roles: new Set(),
      samplePaths: new Set(),
      queryKeys: new Set(),
      cspDirectives: new Set(),
      bundleShas: new Set(),
      providerSignals: new Set(),
      redirectChains: [],
      failures: [],
    });
  }
  const h = hostBook.get(d.host);
  if (d.scheme) h.schemes.add(d.scheme);
  if (flow) h.flows.add(flow);
  if (evidence.resourceType) h.resourceTypes.add(evidence.resourceType);
  if (evidence.method) h.methods.add(evidence.method);
  if (evidence.status !== undefined && evidence.status !== null) h.statuses.add(String(evidence.status));
  if (evidence.role) for (const r of [].concat(evidence.role)) h.roles.add(r);
  if (d.path && h.samplePaths.size < 6) {
    h.samplePaths.add(`${d.path}${d.queryKeys.length ? ` ?keys=${d.queryKeys.join(',')}` : ''}`);
  }
  for (const k of d.queryKeys) h.queryKeys.add(k);
  if (evidence.cspDirective) h.cspDirectives.add(evidence.cspDirective);
  if (evidence.bundleSha) h.bundleShas.add(evidence.bundleSha);
  if (evidence.providerSignal) h.providerSignals.add(evidence.providerSignal);
  if (evidence.redirectChain) {
    const key = evidence.redirectChain.map((x) => `${x.status}:${x.url}`).join(' -> ');
    if (!h.redirectChains.some((c) => c.key === key) && h.redirectChains.length < 10) {
      h.redirectChains.push({ key, flow, hops: evidence.redirectChain });
    }
  }
  if (evidence.failure && h.failures.length < 5) h.failures.push(`${flow}:${evidence.failure}`);
}

function recordCookies(cookies, flow) {
  for (const c of cookies || []) {
    const key = `${c.domain}|${c.path}|${c.name}`;
    if (!cookieBook.has(key)) {
      cookieBook.set(key, {
        name: redactTextSecrets(c.name),
        domain: c.domain,
        path: c.path,
        httpOnly: Boolean(c.httpOnly),
        secure: Boolean(c.secure),
        sameSite: c.sameSite,
        sessionOnly: !c.expires || c.expires < 0,
        flows: new Set(),
      });
    }
    cookieBook.get(key).flows.add(flow);
  }
}

function safeFrameUrl(req) {
  try { return req.frame()?.url() || null; } catch { return null; }
}

function attachObservers(context, flowName, bag) {
  context.on('request', (req) => {
    try {
      observeRequest(req);
    } catch (e) {
      bag.failedRequests.push({ url: describeUrl(req.url()), resourceType: 'request-observer', failure: String(e.message || e).slice(0, 160) });
    }
  });

  function observeRequest(req) {
    const headers = req.headers();
    const isEventStream = (headers.accept || '').includes('text/event-stream');
    const resourceType = isEventStream ? 'eventsource' : req.resourceType();
    const frameUrl = safeFrameUrl(req);
    const redirectFrom = req.redirectedFrom();
    if (redirectFrom) {
      const chain = [];
      let cur = req;
      let guard = 0;
      while (cur && guard++ < 12) {
        const resp = bag.responseByRequest.get(cur);
        chain.unshift({
          url: sanitizeUrl(cur.url()),
          method: cur.method(),
          status: resp ? resp.status() : null,
          location: resp ? (resp.headers()['location'] ? sanitizeUrl(resp.headers()['location']) : null) : null,
        });
        cur = cur.redirectedFrom();
      }
      bag.redirects.push({ flow: flowName, resourceType, hops: chain });
    }
    bag.requests.push({
      url: describeUrl(req.url()),
      method: req.method(),
      resourceType,
      isNavigationRequest: req.isNavigationRequest(),
      initiatorFrame: frameUrl ? sanitizeUrl(frameUrl) : null,
      secFetchDest: headers['sec-fetch-dest'] || null,
      secFetchSite: headers['sec-fetch-site'] || null,
      accept: headers.accept || null,
    });
    noteHost(req.url(), flowName, {
      resourceType,
      method: req.method(),
      role: [
        req.isNavigationRequest() ? 'navigation' : 'subresource',
        resourceType === 'eventsource' ? 'eventsource' : null,
      ].filter(Boolean),
    });
    if (frameUrl) noteHost(frameUrl, flowName, { role: 'initiator-document' });
    if (/\.m?js(?:\?|$)/i.test(req.url()) || resourceType === 'script') {
      if (isFirstPartyBundleUrl(req.url())) bundleUrls.set(req.url().split('#')[0], flowName);
    }
  }

  context.on('response', (resp) => {
    // EventEmitter does not await async listeners: guard everything so a rejected promise can never
    // become an unhandledRejection that aborts the whole mapping run.
    handleResponse(resp).catch((e) => {
      bag.failedRequests.push({ url: describeUrl(resp.url()), resourceType: 'response-observer', failure: String(e.message || e).slice(0, 160) });
    });
  });

  async function handleResponse(resp) {
    const req = resp.request();
    bag.responseByRequest.set(req, resp);
    const headers = resp.headers();
    const d = describeUrl(resp.url());
    const csp = headers['content-security-policy'];
    const cspRo = headers['content-security-policy-report-only'];
    const securityHeaders = {};
    for (const name of [
      'content-security-policy', 'content-security-policy-report-only', 'strict-transport-security',
      'x-frame-options', 'x-content-type-options', 'referrer-policy', 'permissions-policy',
      'cross-origin-opener-policy', 'cross-origin-embedder-policy', 'cross-origin-resource-policy',
      'server', 'cf-mitigated', 'cf-ray', 'x-vercel-mitigated',
    ]) {
      if (headers[name] !== undefined) securityHeaders[name] = sanitizeHeader(name, headers[name], 'response');
    }
    const headersArray = await resp.headersArray().catch(() => []);
    const setCookieRaw = headersArray.filter((h) => h.name.toLowerCase() === 'set-cookie').map((h) => parseSetCookie(h.value));
    if (setCookieRaw.length) {
      recordCookies(setCookieRaw.map((c) => ({
        name: c.name, domain: c.attributes.domain || d.host, path: c.attributes.path || '/',
        httpOnly: c.attributes.httpOnly, secure: c.attributes.secure, sameSite: c.attributes.sameSite || '',
        expires: c.attributes.maxAge || c.attributes.expires ? 1 : -1,
      })), flowName);
    }
    if (csp || cspRo) {
      for (const [kind, value] of [['enforced', csp], ['report-only', cspRo]]) {
        if (!value) continue;
        const parsed = parseCsp(value);
        cspReports.push({ flow: flowName, kind, url: sanitizeUrl(resp.url()), status: resp.status(), directives: parsed });
        for (const [directive, sources] of Object.entries(parsed)) {
          for (const s of sources) {
            const rawHost = hostFromSourceExpression(s);
            const host = rawHost ? rawHost.replace(/^\*\./, '') : null;
            if (host) noteHost(`https://${host}/`, flowName, { role: 'csp-source', cspDirective: `${directive}:${rawHost}` });
          }
        }
      }
    }
    bag.responses.push({
      url: d,
      status: resp.status(),
      resourceType: req.resourceType(),
      fromServiceWorker: resp.fromServiceWorker(),
      securityHeaders: Object.keys(securityHeaders).length ? securityHeaders : undefined,
      setCookies: setCookieRaw.length ? setCookieRaw : undefined,
    });
    noteHost(resp.url(), flowName, { status: resp.status(), resourceType: req.resourceType() });
    if ((headers['cf-mitigated'] || headers['x-vercel-mitigated'] || resp.status() === 403) && req.isNavigationRequest()) {
      bag.challenges.push({
        kind: headers['cf-mitigated'] ? `cf-mitigated:${headers['cf-mitigated']}` : headers['x-vercel-mitigated'] ? `vercel:${headers['x-vercel-mitigated']}` : `http-${resp.status()}`,
        url: sanitizeUrl(resp.url()),
        status: resp.status(),
      });
    }
  }

  context.on('requestfailed', (req) => {
    const failure = req.failure()?.errorText || 'unknown';
    bag.failedRequests.push({ url: describeUrl(req.url()), resourceType: req.resourceType(), failure });
    noteHost(req.url(), flowName, { resourceType: req.resourceType(), failure });
  });

  context.on('requestfinished', async (req) => {
    // Playwright HAR writes asynchronously; response listener above already captured headers.
  });

  context.on('websocket', (ws) => {
    bag.webSockets.push({ url: describeUrl(ws.url()), framesSent: 0, framesReceived: 0 });
    noteHost(ws.url(), flowName, { resourceType: 'websocket', role: 'websocket' });
    ws.on('close', () => {});
  });

  context.on('serviceworker', (sw) => {
    bag.serviceWorkers.push(sanitizeUrl(sw.url()));
    noteHost(sw.url(), flowName, { resourceType: 'serviceworker', role: 'serviceworker' });
  });

  context.on('page', (page) => {
    if (bag.mainPage && page === bag.mainPage) return;
    if (!bag.mainPage) {
      // The first page created by runFlow is the main page, not a popup.
      bag.mainPage = page;
      return;
    }
    bag.popups.push({ openedAt: new Date().toISOString(), initialUrl: sanitizeUrl(page.url()), navigations: [] });
    noteHost(page.url(), flowName, { role: 'popup' });
    page.on('framenavigated', (frame) => {
      const entry = { url: sanitizeUrl(frame.url()), mainFrame: frame === page.mainFrame(), at: new Date().toISOString() };
      bag.popups[bag.popups.length - 1].navigations.push(entry);
      noteHost(frame.url(), flowName, { role: frame === page.mainFrame() ? 'popup-navigation' : 'popup-frame' });
    });
    page.on('worker', (w) => {
      bag.workers.push(sanitizeUrl(w.url()));
      noteHost(w.url(), flowName, { resourceType: 'worker', role: 'worker' });
    });
    bag.extraPages.push(page);
  });
}

async function inspectPage(page, flowName, bag, { screenshotName } = {}) {
  await page.waitForLoadState('domcontentloaded').catch(() => {});
  await page.waitForTimeout(SETTLE_MS);
  for (const frame of page.frames()) {
    const u = frame.url();
    if (u && u !== 'about:blank') {
      const isMain = frame === page.mainFrame();
      bag.frames.push({ url: sanitizeUrl(u), mainFrame: isMain, parent: frame.parentFrame() ? sanitizeUrl(frame.parentFrame().url()) : null });
      noteHost(u, flowName, { role: isMain ? 'document' : 'iframe' });
    }
    if (/challenges\.cloudflare\.com|recaptcha|hcaptcha/i.test(u)) {
      bag.challenges.push({ kind: /cloudflare/i.test(u) ? 'cloudflare-turnstile-frame' : 'captcha-frame', url: sanitizeUrl(u), status: null });
    }
  }
  const dom = await page.evaluate(() => {
    const clean = (s) => (s || '').replace(/\s+/g, ' ').trim().slice(0, 140);
    const visible = (el) => {
      const r = el.getBoundingClientRect();
      const st = getComputedStyle(el);
      return r.width > 0 && r.height > 0 && st.display !== 'none' && st.visibility !== 'hidden';
    };
    const controls = [...document.querySelectorAll('button, a[href], input, [role="button"], [contenteditable="true"], textarea')]
      .filter(visible).slice(0, 80).map((el) => ({
        tag: el.tagName.toLowerCase(),
        type: el.getAttribute('type') || null,
        role: el.getAttribute('role') || null,
        name: el.getAttribute('name') || null,
        inputMode: el.getAttribute('inputmode') || null,
        accept: el.getAttribute('accept') || null,
        contentEditable: el.getAttribute('contenteditable') || null,
        disabled: Boolean(el.disabled) || el.getAttribute('aria-disabled') === 'true',
        text: clean(el.innerText || el.getAttribute('aria-label') || el.getAttribute('placeholder')),
        href: el.getAttribute('href') || null,
      }));
    const scrollables = [];
    for (const el of document.querySelectorAll('body *')) {
      if (scrollables.length >= 15) break;
      const st = getComputedStyle(el);
      if ((st.overflowY === 'auto' || st.overflowY === 'scroll') && el.scrollHeight > el.clientHeight + 20) {
        const r = el.getBoundingClientRect();
        scrollables.push({ tag: el.tagName.toLowerCase(), role: el.getAttribute('role'), testId: el.getAttribute('data-testid'), clientHeight: el.clientHeight, scrollHeight: el.scrollHeight, rect: [Math.round(r.top), Math.round(r.height)] });
      }
    }
    const vhUsing = [];
    for (const el of document.querySelectorAll('main, form, [contenteditable="true"], textarea, header, footer')) {
      const r = el.getBoundingClientRect();
      if (r.height > 0) vhUsing.push({ tag: el.tagName.toLowerCase(), top: Math.round(r.top), bottom: Math.round(r.bottom), height: Math.round(r.height) });
    }
    return {
      title: clean(document.title),
      url: location.href,
      headings: [...document.querySelectorAll('h1, h2, [role="heading"]')].filter(visible).slice(0, 10).map((h) => clean(h.innerText)),
      bodyExcerpt: clean(document.body?.innerText).slice(0, 500),
      controls,
      viewport: {
        innerWidth: window.innerWidth,
        innerHeight: window.innerHeight,
        docClientHeight: document.documentElement.clientHeight,
        docScrollHeight: document.documentElement.scrollHeight,
        bodyScrollHeight: document.body?.scrollHeight || 0,
        htmlOverflowY: getComputedStyle(document.documentElement).overflowY,
        bodyOverflowY: document.body ? getComputedStyle(document.body).overflowY : null,
        visualViewport: window.visualViewport ? { width: Math.round(window.visualViewport.width), height: Math.round(window.visualViewport.height), scale: window.visualViewport.scale } : null,
      },
      scrollables,
      landmarks: vhUsing,
      scripts: [...document.scripts].map((s) => s.src).filter(Boolean).slice(0, 120),
      challengeText: /just a moment|verify you are human|checking your browser|attention required|cloudflare/i.test(document.body?.innerText || '') || /just a moment/i.test(document.title),
    };
  }).catch((e) => ({ evaluateError: String(e.message || e) }));

  if (dom.href || dom.controls) {
    for (const c of dom.controls || []) {
      if (c.href) {
        const abs = new URL(c.href, page.url()).toString();
        c.href = sanitizeUrl(abs);
        noteHost(abs, flowName, { role: 'outbound-link' });
      }
      delete c.textRaw;
    }
    for (const s of dom.scripts || []) {
      const abs = new URL(s, page.url()).toString();
      if (isFirstPartyBundleUrl(abs)) bundleUrls.set(abs.split('#')[0], flowName);
    }
    dom.scripts = (dom.scripts || []).map((s) => sanitizeUrl(new URL(s, page.url()).toString()));
    dom.url = sanitizeUrl(dom.url);
    if (dom.challengeText && page) bag.challenges.push({ kind: 'challenge-or-interstitial-text', url: sanitizeUrl(page.url()), title: dom.title });
  }
  const cookies = await contextCookies(page.context());
  recordCookies(cookies, flowName);
  if (screenshotName) {
    await page.screenshot({ path: path.join(OUT_DIR, 'screenshots', `${screenshotName}.png`), fullPage: false }).catch(() => {});
  }
  return dom;
}

async function contextCookies(context) {
  try { return await context.cookies(); } catch { return []; }
}

function makeBag() {
  return {
    requests: [], responses: [], failedRequests: [], redirects: [], frames: [], popups: [],
    webSockets: [], serviceWorkers: [], workers: [], challenges: [], extraPages: [],
    responseByRequest: new WeakMap(),
  };
}

async function runFlow(browser, { name, url = 'https://claude.ai/', ua = CHROME_ANDROID_UA, viewport = { width: 412, height: 915 }, action }) {
  const bag = makeBag();
  const harPath = path.join(TMP_DIR, `${name}.har`);
  const context = await browser.newContext({
    userAgent: ua,
    viewport,
    deviceScaleFactor: 2.625,
    isMobile: true,
    hasTouch: true,
    locale: 'en-US',
    recordHar: { path: harPath, content: 'omit', mode: 'full' },
    serviceWorkers: 'allow',
  });
  attachObservers(context, name, bag);
  const record = { name, startedUrl: sanitizeUrl(url), userAgentKind: ua === WEBVIEW_ANDROID_UA ? 'android-webview-wv' : 'android-chrome', viewport };
  let page = null;
  try {
    page = await context.newPage();
    bag.mainPage = page;
    page.setDefaultTimeout(15000);
    page.on('worker', (w) => {
      bag.workers.push(sanitizeUrl(w.url()));
      noteHost(w.url(), name, { resourceType: 'worker', role: 'worker' });
    });
    page.on('framenavigated', (frame) => {
      if (frame === page.mainFrame()) noteHost(frame.url(), name, { role: 'navigation' });
    });
    if (url) {
      const resp = await page.goto(url, { waitUntil: 'domcontentloaded', timeout: 35000 }).catch((e) => {
        record.gotoError = String(e.message || e).slice(0, 200);
        return null;
      });
      record.initialHttpStatus = resp ? resp.status() : null;
    }
    if (action) {
      record.actionResult = await action({ page, context, bag });
    }
    record.dom = await inspectPage(page, name, bag, { screenshotName: `${name}-main` });
    for (let i = 0; i < bag.extraPages.length; i++) {
      const popup = bag.extraPages[i];
      if (!popup.isClosed()) {
        record[`popupDom${i}`] = await inspectPage(popup, name, bag, { screenshotName: `${name}-popup${i}` });
      }
    }
    record.finalUrl = page ? sanitizeUrl(page.url()) : null;
  } catch (e) {
    record.error = redactTextSecrets(String(e.stack || e)).slice(0, 1000);
    console.error(`[flow:${name}] ERROR: ${record.error.split('\n')[0]}`);
  } finally {
    await context.close().catch(() => {});
    try {
      const rawHar = JSON.parse(await readFile(harPath, 'utf8'));
      const cleanHar = sanitizeHar(rawHar);
      await mkdir(path.join(OUT_DIR, 'har'), { recursive: true });
      await writeFile(path.join(OUT_DIR, 'har', `${name}.har`), JSON.stringify(cleanHar, null, 1));
      record.harEntries = cleanHar.log.entries.length;
    } catch (e) {
      record.harError = String(e.message || e);
    }
    delete bag.responseByRequest;
    delete bag.mainPage;
    const extraPages = bag.extraPages.length;
    bag.extraPages = undefined;
    const statusByUrl = new Map();
    for (const r of bag.responses) {
      if (!statusByUrl.has(r.url.sanitizedUrl)) statusByUrl.set(r.url.sanitizedUrl, r.status);
    }
    record.apiCalls = bag.requests
      .filter((r) => {
        const h = r.url.host || '';
        const firstPartyApi = h === 'claude.ai' && (r.url.path?.startsWith('/api/') || ['xhr', 'fetch', 'eventsource'].includes(r.resourceType));
        const authParty = /^(accounts\.google\.com|appleid\.apple\.com|.*\.gstatic\.com|.*\.googleapis\.com|.*\.hcaptcha\.com|challenges\.cloudflare\.com)$/.test(h)
          && !['image', 'font', 'media'].includes(r.resourceType);
        return firstPartyApi || authParty;
      })
      .slice(0, 60)
      .map((r) => ({
        method: r.method,
        type: r.resourceType,
        url: r.url.sanitizedUrl,
        status: statusByUrl.get(r.url.sanitizedUrl) ?? null,
        dest: r.secFetchDest,
        site: r.secFetchSite,
      }));
    record.network = {
      requestCount: bag.requests.length,
      failedCount: bag.failedRequests.length,
      popupCount: extraPages,
      ...bag,
    };
    for (const r of bag.redirects) {
      for (const hop of r.hops) noteHost(hop.url, name, { role: 'redirect-hop', redirectChain: r.hops });
    }
    observations.push(deepRedactStrings(record));
    await writeFile(path.join(OUT_DIR, 'partial-flows.json'), JSON.stringify(deepRedactStrings(observations), null, 1)).catch(() => {});
    console.log(`[flow:${name}] requests=${bag.requests.length} failed=${bag.failedRequests.length} popups=${extraPages} frames=${bag.frames.length} ws=${bag.webSockets.length} challenges=${bag.challenges.length} apiCalls=${record.apiCalls.length} final=${record.finalUrl || record.gotoError || 'n/a'}`);
  }
}

async function clickAuthButton(page, re) {
  for (let attempt = 0; attempt < 3; attempt++) {
    const candidates = page.locator('button, a[href], [role="button"]').filter({ hasText: re });
    const count = await candidates.count();
    for (let i = 0; i < count; i++) {
      const el = candidates.nth(i);
      if (await el.isVisible().catch(() => false)) {
        const label = (await el.innerText().catch(() => '')) || (await el.getAttribute('aria-label')) || '';
        await el.click({ timeout: 8000 });
        return { clicked: true, attempt, onUrl: sanitizeUrl(page.url()), label: label.replace(/\s+/g, ' ').trim().slice(0, 100) };
      }
    }
    const byAria = page.locator(`[aria-label*="${re.source}" i]`);
    if (await byAria.count() > 0 && await byAria.first().isVisible().catch(() => false)) {
      const label = await byAria.first().getAttribute('aria-label');
      await byAria.first().click({ timeout: 8000 });
      return { clicked: true, attempt, onUrl: sanitizeUrl(page.url()), label };
    }
    if (attempt === 0) {
      await page.waitForTimeout(4000);
    } else if (attempt === 1 && !page.url().endsWith('/login')) {
      // Retry once on the canonical /login route in case `/` hit an interstitial.
      await page.goto('https://claude.ai/login', { waitUntil: 'domcontentloaded', timeout: 25000 }).catch(() => {});
      await page.waitForTimeout(4000);
    }
  }
  return { clicked: false, reason: 'no matching visible control', finalAttemptUrl: sanitizeUrl(page.url()) };
}

async function fillEmailStart(page) {
  for (let attempt = 0; attempt < 2; attempt++) {
    const email = page.locator('input[type="email"], input[name*="email" i], input[autocomplete*="email" i], input[autocomplete="username"]').first();
    if (await email.isVisible().catch(() => false)) {
      // RFC 2606 reserved invalid TLD: cannot resolve or deliver mail to anyone.
      await email.fill('wrapper-probe@example.invalid');
      const form = email.locator('xpath=ancestor::form[1]');
      const validation = await email.evaluate((el) => ({ valid: el.checkValidity(), message: el.validationMessage, formAction: el.form?.action || null })).catch(() => null);
      const submit = (await form.count()) ? form.locator('button[type="submit"], button').first() : page.locator('button').filter({ hasText: /continue|email|sign in|next/i }).first();
      if (await submit.isVisible().catch(() => false)) {
        await submit.click({ timeout: 5000 }).catch(() => {});
      }
      await page.waitForTimeout(7000);
      return { filled: true, onUrl: sanitizeUrl(page.url()), addressUsed: 'wrapper-probe@example.invalid (RFC 2606 reserved)', validation };
    }
    await page.goto('https://claude.ai/login', { waitUntil: 'domcontentloaded', timeout: 25000 }).catch(() => {});
    await page.waitForTimeout(4000);
  }
  return { filled: false, reason: 'no visible email input', finalAttemptUrl: sanitizeUrl(page.url()) };
}

async function measureScrollProbe(page) {
  return page.evaluate(() => {
    const doc = document.documentElement;
    const before = window.scrollY;
    window.scrollTo(0, 400);
    const docScrolled = window.scrollY !== before;
    window.scrollTo(0, before);
    const candidates = [...document.querySelectorAll('main, [role="main"], div')].filter((el) => {
      const st = getComputedStyle(el);
      return (st.overflowY === 'auto' || st.overflowY === 'scroll' || st.overflowY === 'hidden') && el.scrollHeight > el.clientHeight + 30 && el.clientHeight > 80;
    }).slice(0, 10).map((el) => {
      const st = getComputedStyle(el);
      const old = el.scrollTop;
      el.scrollTop = old + 150;
      const moved = el.scrollTop !== old;
      el.scrollTop = old;
      return { tag: el.tagName.toLowerCase(), overflowY: st.overflowY, clientHeight: el.clientHeight, scrollHeight: el.scrollHeight, programmaticScrollMoved: moved };
    });
    return { docScrolled, docScrollHeight: doc.scrollHeight, clientHeight: doc.clientHeight, innerContainers: candidates };
  });
}

async function scanBundles(context) {
  const queue = [...bundleUrls.entries()];
  const seen = new Set();
  let cursor = 0;
  console.log(`[bundles] wave-1 discovered ${queue.length} first-party JS bundles; limit=${BUNDLE_LIMIT}`);
  while (cursor < queue.length && seen.size < BUNDLE_LIMIT) {
    const [url, flow] = queue[cursor++];
    if (seen.has(url) || !isFirstPartyBundleUrl(url)) continue;
    seen.add(url);
    try {
      const resp = await context.request.get(url, { timeout: 20000, maxRedirects: 3 });
      const status = resp.status();
      const type = resp.headers()['content-type'] || '';
      if (status < 200 || status >= 300 || !/javascript|ecmascript|text\/plain|application\/octet-stream/i.test(type)) {
        bundleReports.push({ url: sanitizeUrl(url), flow, status, contentType: type, skipped: true });
        continue;
      }
      const body = await resp.body();
      if (body.length > 6 * 1024 * 1024) {
        bundleReports.push({ url: sanitizeUrl(url), flow, status, contentType: type, skipped: 'over-6MiB', size: body.length });
        continue;
      }
      const sha = createHash('sha256').update(body).digest('hex').slice(0, 16);
      const text = body.toString('utf8');
      const extracted = extractFromBundle(text);
      bundleReports.push({
        url: sanitizeUrl(url), flow, status, contentType: type, size: body.length, sha256_16: sha,
        origins: extracted.origins, domainLiterals: extracted.domainLiterals,
        lazyChunkCount: extracted.lazyChunks.length, apiRoutes: extracted.apiRoutes,
        providerSignals: extracted.providerSignals,
      });
      for (const o of extracted.origins) {
        noteHost(o.origin, flow, { role: 'bundle-literal', bundleSha: sha });
        const h = hostBook.get(describeUrl(o.origin).host);
        if (h) for (const p of o.samplePaths.slice(0, 2)) h.samplePaths.add(`[bundle ${sha}] ${p}`);
      }
      // Bare domain literals stay inside summary.bundles (filtered by distill-evidence.mjs);
      // only real URLs (origins), network requests, and CSP sources enter the live host book.
      for (const sig of extracted.providerSignals) {
        noteHost('https://claude.ai/', flow, { role: 'bundle-provider-signal', bundleSha: sha, providerSignal: sig });
      }
      // Wave 2: follow same-origin lazy chunk filenames referenced by Vite/webpack chunk maps.
      if (!url.includes('/cdn-cgi/')) {
        for (const chunk of extracted.lazyChunks) {
          try {
            const resolved = new URL(chunk, url).toString();
            if (isFirstPartyBundleUrl(resolved) && !seen.has(resolved) && queue.length < BUNDLE_LIMIT + 120) {
              queue.push([resolved, `${flow}:lazy-of-${sha}`]);
            }
          } catch { /* ignore malformed chunk candidates */ }
        }
      }
    } catch (e) {
      bundleReports.push({ url: sanitizeUrl(url), flow, error: String(e.message || e).slice(0, 160) });
    }
  }
  console.log(`[bundles] scanned ${bundleReports.filter((b) => b.sha256_16).length} bundles (queued=${queue.length})`);
}

function serializeHostBook() {
  return [...hostBook.values()].map((h) => ({
    host: h.host,
    schemes: [...h.schemes].sort(),
    flows: [...h.flows].sort(),
    resourceTypes: [...h.resourceTypes].sort(),
    methods: [...h.methods].sort(),
    statuses: [...h.statuses].sort(),
    observedRoles: [...h.roles].sort(),
    samplePaths: [...h.samplePaths].slice(0, 10),
    queryKeys: [...h.queryKeys].sort(),
    cspMentions: [...h.cspDirectives].sort(),
    bundleShas: [...h.bundleShas].sort(),
    providerSignals: [...h.providerSignals].sort(),
    redirectChains: h.redirectChains.map(({ hops, flow }) => ({ flow, hops })),
    failures: h.failures,
  })).sort((a, b) => a.host.localeCompare(b.host));
}

async function main() {
  await mkdir(path.join(OUT_DIR, 'screenshots'), { recursive: true });
  await mkdir(path.join(OUT_DIR, 'har'), { recursive: true });
  const browser = await chromium.launch({ headless: true, args: ['--disable-blink-features=AutomationControlled'] });
  try {
    await runFlow(browser, { name: 'landing', url: 'https://claude.ai/' });

    await runFlow(browser, { name: 'login', url: 'https://claude.ai/login' });

    // Start auth clicks from `/`: run 48181840510 showed `/` renders the real login page (200)
    // far more reliably from fresh datacenter IPs than direct `/login` (often CF 403).
    await runFlow(browser, {
      name: 'google-signin-chrome-ua', url: 'https://claude.ai/', ua: CHROME_ANDROID_UA,
      action: async ({ page }) => {
        await page.waitForTimeout(2500);
        const click = await clickAuthButton(page, /google/i);
        await page.waitForTimeout(11000);
        return click;
      },
    });

    await runFlow(browser, {
      name: 'google-signin-webview-ua', url: 'https://claude.ai/', ua: WEBVIEW_ANDROID_UA,
      action: async ({ page }) => {
        await page.waitForTimeout(2500);
        const click = await clickAuthButton(page, /google/i);
        await page.waitForTimeout(11000);
        return click;
      },
    });

    await runFlow(browser, {
      name: 'apple-signin-start', url: 'https://claude.ai/',
      action: async ({ page }) => {
        await page.waitForTimeout(2500);
        const click = await clickAuthButton(page, /apple/i);
        await page.waitForTimeout(11000);
        return click;
      },
    });

    await runFlow(browser, {
      name: 'email-magic-link-start', url: 'https://claude.ai/',
      action: async ({ page }) => {
        await page.waitForTimeout(2500);
        return fillEmailStart(page);
      },
    });

    await runFlow(browser, {
      name: 'logged-out-chat', url: 'https://claude.ai/new',
      action: async ({ page }) => {
        await page.waitForTimeout(3000);
        return { scrollProbe: await measureScrollProbe(page) };
      },
    });

    await runFlow(browser, {
      name: 'small-screen-ime', url: 'https://claude.ai/new', viewport: { width: 360, height: 640 },
      action: async ({ page }) => {
        await page.waitForTimeout(3000);
        const normal = await measureScrollProbe(page);
        // Approximate IME opening on a small handset by shrinking the visual/layout viewport.
        await page.setViewportSize({ width: 360, height: 360 });
        await page.waitForTimeout(1200);
        await page.screenshot({ path: path.join(OUT_DIR, 'screenshots', 'small-screen-ime-shrunk.png') }).catch(() => {});
        const shrunk = await measureScrollProbe(page);
        return { normal, shrunkViewport: { width: 360, height: 360 }, shrunk };
      },
    });

    await runFlow(browser, { name: 'not-found', url: 'https://claude.ai/this-route-does-not-exist-4f8a2c19' });

    await runFlow(browser, { name: 'invalid-chat-logged-out', url: 'https://claude.ai/chat/00000000-0000-4000-8000-000000000000' });

    // Public Apple OAuth entry shell (no client_id, no credentials, no form submission): reveals
    // Apple's real static-asset hosts when claude.ai's own Apple click is gated behind hCaptcha.
    await runFlow(browser, { name: 'apple-idp-public-shell', url: 'https://appleid.apple.com/auth/authorize' });

    // Same-host static discovery + unauthenticated API shape (no tokens, no cookies).
    const staticContext = await browser.newContext({ userAgent: CHROME_ANDROID_UA });
    const staticBag = makeBag();
    attachObservers(staticContext, 'static-discovery', staticBag);
    const staticProbes = [];
    const probeTargets = [
      ['claude.ai', '/robots.txt'], ['claude.ai', '/manifest.json'],
      ['claude.ai', '/.well-known/apple-app-site-association'], ['claude.ai', '/.well-known/assetlinks.json'],
      ['claude.ai', '/.well-known/security.txt'],
      ['claude.ai', '/api/organizations'], ['claude.ai', '/api/auth/current_account'],
      ['claude.ai', '/settings/connectors'], ['claude.ai', '/settings/billing'],
      ['claude.ai', '/oauth/authorize'], ['claude.ai', '/oauth/callback'],
      ['claude.ai', '/api/auth/oauth/authorize'],
      ['assets.claude.ai', '/'], ['assets-proxy.anthropic.com', '/'],
      ['appleid.apple.com', '/.well-known/openid-configuration'],
      ['accounts.google.com', '/.well-known/openid-configuration'],
    ];
    for (const [probeHost, p] of probeTargets) {
      try {
        const resp = await staticContext.request.get(`https://${probeHost}${p}`, { timeout: 15000, maxRedirects: 0 });
        const text = await resp.text();
        let jsonKeys = null;
        if (/json/i.test(resp.headers()['content-type'] || '')) {
          try {
            const parsed = JSON.parse(text);
            if (parsed && typeof parsed === 'object' && !Array.isArray(parsed)) jsonKeys = Object.keys(parsed).slice(0, 40);
          } catch { /* non-JSON despite content-type */ }
        }
        staticProbes.push({
          host: probeHost, path: p, status: resp.status(),
          contentType: resp.headers()['content-type'] || null,
          location: resp.headers()['location'] ? sanitizeUrl(resp.headers()['location']) : null,
          csp: resp.headers()['content-security-policy'] ? parseCsp(resp.headers()['content-security-policy']) : null,
          jsonKeys,
          bodyPreview: p === '/robots.txt' || p === '/manifest.json' || /text\/plain/.test(resp.headers()['content-type'] || '')
            ? redactTextSecrets(text).slice(0, 1200) : `[omitted ${text.length} chars]`,
        });
        noteHost(`https://${probeHost}${p}`, 'static-discovery', { status: resp.status(), role: 'static-probe' });
      } catch (e) {
        staticProbes.push({ host: probeHost, path: p, error: String(e.message || e).slice(0, 160) });
      }
    }
    await scanBundles(staticContext);
    await staticContext.close();

    const summary = deepRedactStrings({
      generatedAt: new Date().toISOString(),
      startedAt,
      playwrightVersion: '1.65.2',
      scope: 'logged-out only; no credentials; no CAPTCHA solving',
      hosts: serializeHostBook(),
      cookies: [...cookieBook.values()].map((c) => ({ ...c, flows: [...c.flows].sort() })),
      cspReports,
      bundles: {
        discovered: bundleUrls.size,
        scanned: bundleReports.filter((b) => b.sha256_16).length,
        apiRoutes: [...new Set(bundleReports.flatMap((b) => b.apiRoutes || []))].sort(),
        domainLiterals: [...new Set(bundleReports.flatMap((b) => b.domainLiterals || []))].sort(),
        providerSignals: [...new Set(bundleReports.flatMap((b) => b.providerSignals || []))].sort(),
        reports: bundleReports,
      },
      staticProbes,
      flows: observations,
    });
    await writeFile(path.join(OUT_DIR, 'summary.json'), JSON.stringify(summary, null, 2));
    console.log(`[done] hosts=${summary.hosts.length} cookies(names only)=${summary.cookies.length} cspReports=${summary.cspReports.length} bundlesScanned=${summary.bundles.scanned}/${summary.bundles.discovered}`);
  } finally {
    await browser.close();
    await rm(TMP_DIR, { recursive: true, force: true });
  }
}

try {
  await main();
} catch (e) {
  await mkdir(OUT_DIR, { recursive: true }).catch(() => {});
  await writeFile(path.join(OUT_DIR, 'fatal.txt'), redactTextSecrets(String(e.stack || e)).slice(0, 4000)).catch(() => {});
  console.error('[fatal]', redactTextSecrets(String(e.stack || e)).slice(0, 2000));
  process.exitCode = 1;
}
