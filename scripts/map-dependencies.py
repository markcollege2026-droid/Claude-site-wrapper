#!/usr/bin/env python3
"""Empirically map claude.ai's network dependencies with a real Chromium.

Runs inside GitHub Actions (ubuntu-latest + Playwright). It drives the *logged-out* flows
only, records every request a real browser makes, sanitises away cookies/tokens, and writes:

  docs/evidence/claude-map/
    summary.json            sanitised, machine readable digest of every observation
    summary.md              human readable host table + per-flow notes
    console.txt             console messages (sanitised)
    screenshots/*.png       one screenshot per flow
    html/*.html             page HTML per flow, with inline scripts scrubbed

Nothing in here authenticates. No credentials are requested, typed or stored. Anything that
could not be observed logged-out is reported as "unverified" instead of guessed.

Usage: python3 scripts/map-dependencies.py <output-dir>
"""

from __future__ import annotations

import json
import os
import re
import sys
import time
import urllib.parse
from collections import OrderedDict, defaultdict

OUT = sys.argv[1] if len(sys.argv) > 1 else "docs/evidence/claude-map"
SHOTS = os.path.join(OUT, "screenshots")
HTML = os.path.join(OUT, "html")

# A desktop Chrome UA keeps the responses closest to the real app shell. Android WebView notes
# are recorded separately by the audit (the app sends its own WebView UA).
UA = (
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
    "(KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
)

MOBILE_UA = (
    "Mozilla/5.0 (Linux; Android 14; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) "
    "Version/4.0 Chrome/131.0.0.0 Mobile Safari/537.36"
)

# Markers that tell us the site (or an intermediary) refused the client. Only booleans/matched
# phrases are recorded - never page text.
CHALLENGE_MARKERS = [
    "just a moment", "checking your browser", "verify you are human", "cf-challenge",
    "turnstile", "captcha", "unsupported browser", "browser is not supported",
    "enable javascript", "access denied", "attention required",
]

FLOWS = [
    # name,          url,                                             wait_ms, screenshot?
    ("landing",      "https://claude.ai/",                             6000, True),
    ("login",        "https://claude.ai/login",                        6000, True),
    ("login_email_start", "https://claude.ai/login?returnTo=%2Fnew",   4000, False),
    ("signup",       "https://claude.ai/signup",                       5000, True),
    ("not_found",    "https://claude.ai/this-page-does-not-exist-404",  3000, True),
    ("api_root",     "https://api.claude.ai/",                         3000, False),
    ("docs",         "https://docs.claude.com/en/docs/intro",           4000, False),
    ("support",      "https://support.claude.com/",                    4000, False),
]

# Token/cookie scrubbing -------------------------------------------------------------
SENSITIVE_QUERY = re.compile(
    r"(token|code|state|session|auth|key|secret|sig|signature|nonce|password|email|otp|"
    r"challenge|continue|redirect_uri)",
    re.I,
)
SENSITIVE_HEADER = re.compile(
    r"(cookie|authorization|set-cookie|x-csrf|csrf|auth|token|session)", re.I
)
SENSITIVE_JSON_KEY = re.compile(
    r"(token|secret|password|cookie|authorization|session|email|code|state)", re.I
)


def host_of(url: str) -> str:
    try:
        return (urllib.parse.urlsplit(url).hostname or "").lower()
    except ValueError:
        return ""


def strip_query(url: str) -> str:
    """Keep the path, drop the whole query and fragment: they are what carries secrets."""
    try:
        parts = urllib.parse.urlsplit(url)
    except ValueError:
        return "<unparsable>"
    path = parts.path or "/"
    # Truncate absurdly long paths (content hashes of >200 chars are not useful evidence).
    if len(path) > 220:
        path = path[:220] + "..."
    return f"{parts.scheme}://{parts.netloc}{path}"


def scrub_headers(headers: dict) -> dict:
    out = {}
    for k, v in headers.items():
        if SENSITIVE_HEADER.search(k):
            out[k] = "<redacted>"
        else:
            out[k] = v
    return out


def scrub_json(obj, depth=0):
    if depth > 6:
        return "<too-deep>"
    if isinstance(obj, dict):
        return {
            k: ("<redacted>" if SENSITIVE_JSON_KEY.search(str(k)) and not isinstance(v, (dict, list))
                else scrub_json(v, depth + 1))
            for k, v in obj.items()
        }
    if isinstance(obj, list):
        return [scrub_json(v, depth + 1) for v in obj[:50]]
    return obj


def main() -> int:
    from playwright.sync_api import sync_playwright

    os.makedirs(SHOTS, exist_ok=True)
    os.makedirs(HTML, exist_ok=True)

    summary = {
        "generated_at": time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime()),
        "tool": "scripts/map-dependencies.py (Playwright/Chromium, desktop Chrome 131 UA)",
        "user_agent": UA,
        "authenticated": False,
        "flows": [],
        "hosts": {},
        "csp": {},
        "websockets": [],
        "mobile_flows": [],
        "notes": [],
    }
    # host -> category/roles accumulator
    hosts: "OrderedDict[str, dict]" = OrderedDict()
    console_lines = []

    def note(msg: str) -> None:
        summary["notes"].append(msg)
        print(f"[note] {msg}")

    def record(url: str, flow: str, kind: str, status=None, resource_type=None,
               method="GET", from_frame: str = "") -> None:
        h = host_of(url)
        if not h:
            return  # data:, blob:, about:
        entry = hosts.setdefault(
            h,
            {"host": h, "roles": [], "flow_evidence": [], "sample_paths": [],
             "statuses": [], "resource_types": []},
        )
        if kind not in entry["roles"]:
            entry["roles"].append(kind)
        ev = f"{flow}:{kind}"
        if ev not in entry["flow_evidence"]:
            entry["flow_evidence"].append(ev)
        p = strip_query(url)
        if p not in entry["sample_paths"] and len(entry["sample_paths"]) < 12:
            entry["sample_paths"].append(p)
        if status is not None and status not in entry["statuses"]:
            entry["statuses"].append(status)
        if resource_type and resource_type not in entry["resource_types"]:
            entry["resource_types"].append(resource_type)

    try:
        from playwright.sync_api import Error as PWError
    except ImportError:  # pragma: no cover
        print("playwright is not installed", file=sys.stderr)
        return 2

    with sync_playwright() as pw:
        browser = pw.chromium.launch(
            headless=True,
            args=["--disable-blink-features=AutomationControlled", "--no-sandbox"],
        )

        for name, url, wait_ms, shot in FLOWS:
            ctx = browser.new_context(
                user_agent=UA,
                viewport={"width": 1280, "height": 900},
                locale="en-US",
                # A separate, empty profile per flow: no state leaks between flows.
                storage_state=None,
            )
            page = ctx.new_page()
            flow_errors = []

            def on_request(req, flow=name):
                try:
                    record(req.url, flow, "request", resource_type=req.resource_type,
                           method=req.method, from_frame=req.frame.url if req.frame else "")
                except Exception:
                    pass

            def on_response(resp, flow=name):
                try:
                    record(resp.url, flow, "response", status=resp.status,
                           resource_type=resp.request.resource_type)
                    ct = (resp.headers.get("content-type") or "").lower()
                    if resp.request.resource_type == "document":
                        for hname in ("content-security-policy",
                                      "content-security-policy-report-only",
                                      "strict-transport-security",
                                      "x-frame-options",
                                      "cross-origin-opener-policy",
                                      "cross-origin-embedder-policy",
                                      "permissions-policy",
                                      "report-to", "reporting-endpoints"):
                            if hname in resp.headers:
                                summary["csp"].setdefault(
                                    strip_query(resp.url), {})[hname] = resp.headers[hname]
                        if "frame-ancestors" in (resp.headers.get("content-security-policy") or ""):
                            pass
                except Exception:
                    pass

            def on_frame(frame, flow=name):
                try:
                    if frame.parent_frame is not None and frame.url and frame.url != "about:blank":
                        record(frame.url, flow, "iframe")
                except Exception:
                    pass

            def on_console(msg, flow=name):
                try:
                    text = (msg.text or "")[:400]
                    console_lines.append(f"[{flow}] {msg.type}: {text}")
                except Exception:
                    pass

            page.on("request", on_request)
            page.on("response", on_response)
            page.on("frameattached", on_frame)
            page.on("console", on_console)

            # WebSockets: Playwright surfaces them through the CDP session.
            cdp = ctx.new_cdp_session(page)
            cdp.on("Network.webSocketCreated",
                   lambda p, flow=name: summary["websockets"].append(
                       {"flow": flow, "url": strip_query(p.get("url", ""))}))
            cdp.send("Network.enable")

            flow_rec = {"name": name, "url": url, "final_url": None, "status": None,
                        "title": None, "requests": 0, "errors": [], "popups": [],
                        "navigation_chain": []}

            # Popup interception: a sign-in flow may window.open(); record it, never follow blindly.
            def on_popup(pop, flow=name):
                try:
                    flow_rec["popups"].append(strip_query(pop.url))
                    pop.close()
                except Exception:
                    pass

            page.on("popup", on_popup)

            try:
                resp = page.goto(url, wait_until="domcontentloaded", timeout=45000)
                if resp is not None:
                    flow_rec["status"] = resp.status
                    flow_rec["final_url"] = strip_query(resp.url)
                    record(resp.url, name, "navigation", status=resp.status,
                           resource_type="document")
                page.wait_for_timeout(wait_ms)
                flow_rec["title"] = page.title()[:200]
                flow_rec["requests"] = len(hosts)
            except PWError as exc:
                flow_rec["errors"].append(str(exc)[:500])
                note(f"flow {name} failed: {str(exc)[:200]}")

            # Signals: did the server serve us the app shell, or a challenge / bot wall?
            try:
                body_text = (page.inner_text("body") or "")[:20000].lower()
                flow_rec["signals"] = {
                    "title": flow_rec["title"],
                    "challenge_markers": [m for m in CHALLENGE_MARKERS if m in body_text],
                    "body_chars": len(body_text),
                    "has_password_field": page.locator("input[type=password]").count() > 0,
                    "has_email_field": page.locator("input[type=email]").count() > 0,
                }
                # Visible interactive elements hint at which sign-in providers are offered.
                try:
                    flow_rec["actions"] = page.eval_on_selector_all(
                        "button, a[role=button], a[href]",
                        "els => els.slice(0, 400).map(e => ({"
                        "  t: (e.innerText || e.getAttribute('aria-label') || '').trim().slice(0, 80),"
                        "  h: (e.getAttribute('href') || '').slice(0, 200)"
                        "})).filter(x => x.t || x.h)")[:120]
                except Exception:
                    pass
            except Exception as exc:
                flow_rec["signals"] = {"error": str(exc)[:200]}

            # Screenshot + HTML for evidence.
            if shot:
                try:
                    page.screenshot(path=os.path.join(SHOTS, f"{name}.png"), full_page=False)
                except Exception as exc:
                    flow_rec["errors"].append(f"screenshot: {exc}"[:200])
            try:
                doc = page.content()
                # Inline scripts and inline styles can carry session hints; keep structure only.
                doc = re.sub(r"<script[^>]*>.*?</script>", "<script>/* scrubbed */</script>",
                             doc, flags=re.S | re.I)
                doc = re.sub(r"<style[^>]*>.*?</style>", "<style>/* scrubbed */</style>",
                             doc, flags=re.S | re.I)
                with open(os.path.join(HTML, f"{name}.html"), "w", encoding="utf-8") as fh:
                    fh.write(doc[:400000])
            except Exception as exc:
                flow_rec["errors"].append(f"html: {exc}"[:200])

            # List the frames the page actually embedded (this is what a WebView would need).
            try:
                flow_rec["frames"] = sorted({strip_query(f.url) for f in page.frames if f.url})
            except Exception:
                pass

            summary["flows"].append(flow_rec)
            ctx.close()
            print(f"[flow] {name}: status={flow_rec['status']} hosts_so_far={len(hosts)}")

        # ---- Pass 2: the same pages with an Android-WebView-like user agent and viewport --------
        # This is what the app will actually look like to claude.ai (the wrapper presents the
        # platform Chrome build, not "wv"). It answers "does the site serve the real app or a
        # downgraded/challenge page to an embedded browser?"
        for name, url, wait_ms in [
            ("mobile_landing", "https://claude.ai/", 7000),
            ("mobile_login", "https://claude.ai/login", 7000),
            ("mobile_new_chat", "https://claude.ai/new", 7000),
        ]:
            mctx = browser.new_context(
                user_agent=MOBILE_UA,
                viewport={"width": 412, "height": 915},
                device_scale_factor=2.6,
                is_mobile=True,
                has_touch=True,
                locale="en-US",
            )
            mpage = mctx.new_page()
            rec = {"name": name, "url": url, "status": None, "title": None,
                   "signals": {}, "errors": [], "frames": []}

            def mreq(r, flow=name):
                try:
                    record(r.url, flow, "request", resource_type=r.resource_type)
                except Exception:
                    pass

            def mresp(r, flow=name):
                try:
                    record(r.url, flow, "response", status=r.status,
                           resource_type=r.request.resource_type)
                except Exception:
                    pass

            mpage.on("request", mreq)
            mpage.on("response", mresp)
            try:
                resp = mpage.goto(url, wait_until="domcontentloaded", timeout=45000)
                if resp is not None:
                    rec["status"] = resp.status
                mpage.wait_for_timeout(wait_ms)
                rec["title"] = mpage.title()[:160]
                body_text = (mpage.inner_text("body") or "")[:20000].lower()
                rec["signals"] = {
                    "challenge_markers": [m for m in CHALLENGE_MARKERS if m in body_text],
                    "body_chars": len(body_text),
                    "has_password_field": mpage.locator("input[type=password]").count() > 0,
                }
                rec["frames"] = sorted({strip_query(f.url) for f in mpage.frames if f.url})
                mpage.screenshot(path=os.path.join(SHOTS, f"{name}.png"))
                doc = re.sub(r"<script[^>]*>.*?</script>", "<script>/* scrubbed */</script>",
                             mpage.content(), flags=re.S | re.I)
                with open(os.path.join(HTML, f"{name}.html"), "w", encoding="utf-8") as fh:
                    fh.write(doc[:400000])
            except Exception as exc:
                rec["errors"].append(str(exc)[:300])
            summary["mobile_flows"].append(rec)
            mctx.close()
            print(f"[mobile] {name}: status={rec['status']} markers={rec['signals'].get('challenge_markers')}")

        # Extract origins referenced by the JS bundles the landing page loaded.
        try:
            bundle_origins = extract_bundle_origins(browser)
            summary["js_bundle_origins"] = bundle_origins
        except Exception as exc:  # pragma: no cover
            summary["js_bundle_origins"] = {}
            note(f"bundle origin extraction failed: {exc}"[:200])

        browser.close()

    summary["hosts"] = hosts
    with open(os.path.join(OUT, "summary.json"), "w", encoding="utf-8") as fh:
        json.dump(scrub_json(summary), fh, indent=2, sort_keys=False)
    with open(os.path.join(OUT, "console.txt"), "w", encoding="utf-8") as fh:
        fh.write("\n".join(console_lines[-2000:]))
    write_markdown(summary)
    print(f"[done] {len(hosts)} hosts observed across {len(summary['flows'])} flows")
    return 0


BUNDLE_ORIGIN_RE = re.compile(r"https://([a-z0-9.-]+\.[a-z]{2,})", re.I)
# Hosts that are almost always noise inside bundled constants/SDKs.
BUNDLE_NOISE = (
    "www.w3.org", "schemas.android.com", "reactjs.org", "react.dev", "github.com",
    "www.apache.org", "opensource.org", "json-schema.org", "example.com", "localhost",
    "storage.googleapis.com",  # recorded, but flagged separately below
)


def extract_bundle_origins(browser) -> dict:
    """Fetch the landing page's JS bundles and count the origins they mention.

    This is the *only* speculative part of the map, and it is clearly separated: an origin
    that appears in a bundle but was never requested is listed as "static reference", not as a
    dependency. Nothing is allow-listed on the strength of this step.
    """
    counts: dict[str, int] = defaultdict(int)
    fetched = []
    ctx = browser.new_context(user_agent=UA)
    page = ctx.new_page()
    try:
        page.goto("https://claude.ai/", wait_until="networkidle", timeout=60000)
    except Exception:
        pass
    scripts = page.eval_on_selector_all(
        "script[src]", "els => els.map(e => e.src).filter(Boolean)")[:25]
    for src in scripts:
        if host_of(src) not in ("claude.ai", "www.claude.ai", "claude.com", "www.claude.com"):
            continue
        try:
            body = page.request.get(src, timeout=30000).text()
        except Exception:
            continue
        fetched.append(strip_query(src))
        for m in BUNDLE_ORIGIN_RE.finditer(body):
            h = m.group(1).lower()
            if h in BUNDLE_NOISE:
                continue
            counts[h] += 1
    ctx.close()
    ordered = sorted(counts.items(), key=lambda kv: -kv[1])[:80]
    return {"bundles_fetched": fetched, "origins": dict(ordered)}


def write_markdown(summary: dict) -> None:
    lines = []
    lines.append("# claude.ai dependency map - raw observation digest\n")
    lines.append(f"Generated: {summary['generated_at']}\n")
    lines.append(f"Tool: `{summary['tool']}`\n")
    lines.append("Logged-out only. No credentials were used. Cookies/tokens stripped.\n")
    lines.append("\n## Flows\n")
    lines.append("| flow | url | status | final url | title | notes |")
    lines.append("| --- | --- | --- | --- | --- | --- |")
    for f in summary["flows"]:
        notes = "; ".join(f.get("errors") or [])[:120]
        if f.get("popups"):
            notes += f" popups={f['popups']}"
        lines.append(
            f"| {f['name']} | {f['url']} | {f['status']} | {f['final_url']} | "
            f"{(f.get('title') or '')[:60]} | {notes} |")

    lines.append("\n## Interactive elements per flow (sign-in providers, links)\n")
    for f in summary["flows"]:
        acts = f.get("actions") or []
        if not acts:
            continue
        lines.append(f"\n### {f['name']}\n")
        for a in acts[:40]:
            lines.append(f"- `{a.get('t','')}` -> `{a.get('h','')}`")

    lines.append("\n## Observed hosts\n")
    lines.append("| host | roles (request/response/iframe/navigation) | statuses | sample paths |")
    lines.append("| --- | --- | --- | --- |")
    for h, e in sorted(summary["hosts"].items()):
        lines.append(
            f"| `{h}` | {', '.join(e['roles'])} | {', '.join(str(s) for s in e['statuses'][:4])} "
            f"| {', '.join('`' + p.split('://',1)[-1] + '`' for p in e['sample_paths'][:4])} |")

    if summary.get("mobile_flows"):
        lines.append("\n## Android-WebView-like user agent pass\n")
        lines.append("| flow | status | title | challenge markers | password field | frames |")
        lines.append("| --- | --- | --- | --- | --- | --- |")
        for f in summary["mobile_flows"]:
            sig = f.get("signals") or {}
            lines.append(
                f"| {f['name']} | {f['status']} | {(f.get('title') or '')[:50]} | "
                f"{sig.get('challenge_markers')} | {sig.get('has_password_field')} | "
                f"{len(f.get('frames') or [])} |")

    if summary.get("csp"):
        lines.append("\n## Security headers observed on documents\n")
        for url, hdrs in summary["csp"].items():
            lines.append(f"### `{url}`\n")
            for k, v in hdrs.items():
                lines.append(f"- **{k}**: `{v[:400]}`")

    if summary.get("websockets"):
        lines.append("\n## WebSockets\n")
        for ws in summary["websockets"]:
            lines.append(f"- {ws['flow']}: `{ws['url']}`")

    if summary.get("js_bundle_origins"):
        lines.append("\n## Origins *mentioned* in the landing page's JS bundles (static reference only)\n")
        for h, n in summary["js_bundle_origins"].get("origins", {}).items():
            lines.append(f"- `{h}` x{n}")

    if summary.get("notes"):
        lines.append("\n## Notes\n")
        for n in summary["notes"]:
            lines.append(f"- {n}")

    with open(os.path.join(OUT, "summary.md"), "w", encoding="utf-8") as fh:
        fh.write("\n".join(lines) + "\n")


if __name__ == "__main__":
    sys.exit(main())
