# Sanitized claude.ai logged-out evidence (core)

- Run: https://github.com/markcollege2026-droid/Claude-site-wrapper/actions/runs/48186640399 · SHA: `24742b8c9faf7b04c5faa6ee4084ef1acc87ac72` · generated: 2026-12-08T23:29:14.694Z
- Scope: logged-out only; no credentials; no CAPTCHA solving

## Flows
### landing (android-chrome, 412x915)
- https://claude.ai/ → `https://claude.ai/login` (initial HTTP 200) · title: Sign in or create an account | Claude.ai
- requests=246 failed=2 popups=0 harEntries=246 ws=0 sw=0
- challenges: captcha-frame @ https://newassets.hcaptcha.com/captcha/v1/7270ab0ce53d55c8c678c20223967b6fad608f26/static/hcaptcha.html (frame)
  - first-party API: `GET https://claude.ai/edge-api/bootstrap [fetch] -> 200`
  - first-party API: `GET https://claude.ai/edge-api/client-health/check [fetch] -> 200`
  - first-party API: `POST https://claude.ai/api/event_logging/v2/batch [fetch] -> 403`
  - first-party API: `POST https://claude.ai/api/v2/rum [fetch] -> 403`
  - first-party API: `POST https://claude.ai/cdn-cgi/challenge-platform/h/b/jsd/oneshot/bf2c3846b6c1/<opaque:73>/a66f89d74d225fe0 [xhr] -> 200`
### login (android-chrome, 412x915)
- https://claude.ai/login → `https://claude.ai/login` (initial HTTP 403) · title: Just a moment...
- requests=18 failed=2 popups=0 harEntries=18 ws=0 sw=0
- challenges: cf-mitigated:challenge @ https://claude.ai/login (403) | challenge-or-interstitial-text @ https://claude.ai/login (frame) | cloudflare-turnstile-frame @ https://challenges.cloudflare.com/cdn-cgi/challenge-platform/h/b/turnstile/f/av0/rch/g57ko/0x4AAAAAAADnPIDROrmt1Wwj/light/fbE/new/normal (frame)
  - first-party API: `POST https://claude.ai/cdn-cgi/challenge-platform/h/b/fo/<opaque:65>/a66f89f8dbb8deea/<opaque:130> [xhr] -> 200`
- failed third-party/asset reqs: brunhild.challenges.cloudflare.com/cdn-cgi/challenge-platform/h/b/i/a66f89fa9af775fd/<opaque:130> [fetch] net::ERR_NAME_NOT_RESOLVED
### google-signin-chrome-ua (android-chrome, 412x915)
- https://claude.ai/ → `https://claude.ai/login` (initial HTTP 200) · title: Sign in or create an account | Claude.ai
- action: `{"clicked":true,"attempt":0,"onUrl":"https://claude.ai/login","label":"Continue with Google"}`
- requests=277 failed=2 popups=1 harEntries=277 ws=0 sw=0
- popup: `https://accounts.google.com/v3/signin/identifier?opparams=[REDACTED]&dsh=[REDACTED]&access_type=offline&client_id=106296113991...(73%20chars)&code_challenge=[REDACTED]&code_challenge_method=[REDACTED]&o2v=[REDACTED]&prompt=consent&redirect_uri=https%3A%2F%2Fclaude.ai%2Flogin%2Fpopup-google-auth&response_type=code&scope=openid%20profile%20email&service=[REDACTED]&state=[REDACTED]&flowName=GeneralOAuthFlow&continue=htt`
- popupDom0: title=Sign in - Google Accounts
- challenges: captcha-frame @ https://newassets.hcaptcha.com/captcha/v1/e4e369b5a6d1230bba1f4309b71f51a2d1074c57/static/hcaptcha.html (frame)
  - first-party API: `GET https://claude.ai/edge-api/bootstrap [fetch] -> 200`
  - first-party API: `GET https://claude.ai/edge-api/client-health/check [fetch] -> 200`
  - first-party API: `POST https://claude.ai/api/event_logging/v2/batch [fetch] -> 403`
  - first-party API: `POST https://claude.ai/api/v2/rum [fetch] -> 403`
  - first-party API: `POST https://claude.ai/cdn-cgi/challenge-platform/h/b/jsd/oneshot/bf2c3846b6c1/<opaque:73>/a66f8a1988f468f2 [xhr] -> 200`
### google-signin-webview-ua (android-webview-wv, 412x915)
- https://claude.ai/ → `https://claude.ai/login` (initial HTTP 200) · title: Sign in or create an account | Claude.ai
- action: `{"clicked":true,"attempt":0,"onUrl":"https://claude.ai/login","label":"Continue with Google"}`
- requests=272 failed=2 popups=1 harEntries=272 ws=0 sw=0
- popup: `https://accounts.google.com/v3/signin/identifier?opparams=[REDACTED]&dsh=[REDACTED]&access_type=offline&client_id=106296113991...(73%20chars)&display=[REDACTED]&gsiwebsdk=[REDACTED]&include_granted_scopes=true&o2v=[REDACTED]&origin=[REDACTED]&prompt=consent&redirect_uri=gis_transform&response_type=code&scope=openid%20profile%20email&service=[REDACTED]&flowName=GeneralOAuthFlow&continue=https%3A%2F%2Faccounts.google.c`
- popupDom0: title=Sign in - Google Accounts
- challenges: captcha-frame @ https://newassets.hcaptcha.com/captcha/v1/e4e369b5a6d1230bba1f4309b71f51a2d1074c57/static/hcaptcha.html (frame)
  - first-party API: `GET https://claude.ai/edge-api/bootstrap [fetch] -> 200`
  - first-party API: `GET https://claude.ai/edge-api/client-health/check [fetch] -> 200`
  - first-party API: `POST https://claude.ai/api/event_logging/v2/batch [fetch] -> 403`
  - first-party API: `POST https://claude.ai/api/v2/rum [fetch] -> 403`
  - first-party API: `POST https://claude.ai/cdn-cgi/challenge-platform/h/b/jsd/oneshot/bf2c3846b6c1/<opaque:73>/a66f8ab0fab38157 [xhr] -> 200`
### apple-signin-start (android-chrome, 412x915)
- https://claude.ai/ → `https://claude.ai/login` (initial HTTP 200) · title: Sign in or create an account | Claude.ai
- action: `{"clicked":true,"attempt":0,"onUrl":"https://claude.ai/login","label":"Continue with Apple"}`
- requests=251 failed=2 popups=0 harEntries=251 ws=0 sw=0
- challenges: captcha-frame @ https://newassets.hcaptcha.com/captcha/v1/e4e369b5a6d1230bba1f4309b71f51a2d1074c57/static/hcaptcha.html (frame)
  - first-party API: `GET https://claude.ai/edge-api/bootstrap [fetch] -> 200`
  - first-party API: `GET https://claude.ai/edge-api/client-health/check [fetch] -> 200`
  - first-party API: `POST https://claude.ai/api/event_logging/v2/batch [fetch] -> 403`
  - first-party API: `POST https://claude.ai/api/v2/rum [fetch] -> 403`
  - first-party API: `POST https://claude.ai/cdn-cgi/challenge-platform/h/b/jsd/oneshot/bf2c3846b6c1/<opaque:73>/a66f8b483b766e05 [xhr] -> 200`
### email-magic-link-start (android-chrome, 412x915)
- https://claude.ai/ → `https://claude.ai/api/challenge_redirect?to=[REDACTED]` (initial HTTP 200) · title: Just a moment...
- action: `{"filled":true,"onUrl":"https://claude.ai/api/challenge_redirect?to=[REDACTED]","addressUsed":"wrapper-probe@example.invalid (RFC 2606 reserved)","validation":{"valid":true,"message":"","formAction":"https://claude.ai/login"}}`
- requests=267 failed=7 popups=0 harEntries=268 ws=0 sw=0
- challenges: cf-mitigated:challenge @ https://claude.ai/api/challenge_redirect (403) | challenge-or-interstitial-text @ https://claude.ai/api/challenge_redirect (frame) | cloudflare-turnstile-frame @ https://challenges.cloudflare.com/cdn-cgi/challenge-platform/h/b/turnstile/f/av0/rch/e8sba/0x4AAAAAAADnPIDROrmt1Wwj/light/fbE/new/normal (frame)
  - first-party API: `GET https://claude.ai/api/auth/login_methods [fetch] -> 403`
  - first-party API: `GET https://claude.ai/api/challenge_redirect [document] -> 307`
  - first-party API: `GET https://claude.ai/edge-api/bootstrap [fetch] -> 200`
  - first-party API: `POST https://claude.ai/api/event_logging/v2/batch [fetch] -> 403`
  - first-party API: `POST https://claude.ai/api/v2/rum [fetch] -> 403`
  - first-party API: `POST https://claude.ai/cdn-cgi/challenge-platform/h/b/fo/<opaque:65>/a66f8bd17feb5907/<opaque:130> [xhr] -> 200`
  - first-party API: `POST https://claude.ai/cdn-cgi/challenge-platform/h/b/jsd/oneshot/bf2c3846b6c1/<opaque:73>/a66f8bbf9c30a33b [xhr] -> 200`
- failed third-party/asset reqs: browser-intake-us5-datadoghq.com/api/v2/rum [ping] net::ERR_ABORTED | browser-intake-us5-datadoghq.com/api/v2/rum [ping] net::ERR_ABORTED | brunhild.challenges.cloudflare.com/cdn-cgi/challenge-platform/h/b/i/a66f8bd33c732bc1/<opaque:130> [fetch] net::ERR_NAME_NOT_RESOLVED
### logged-out-chat (android-chrome, 412x915)
- https://claude.ai/new → `https://claude.ai/login?from=[REDACTED]&reauth=[REDACTED]&returnTo=%2Fnew%3F` (initial HTTP 200) · title: Just a moment...
- action: `{"scrollProbe":{"docScrolled":false,"docScrollHeight":915,"clientHeight":915,"innerContainers":[]}}`
- requests=25 failed=8 popups=0 harEntries=25 ws=0 sw=0
- challenges: cf-mitigated:challenge @ https://claude.ai/login (403) | challenge-or-interstitial-text @ https://claude.ai/login (frame) | cloudflare-turnstile-frame @ https://challenges.cloudflare.com/cdn-cgi/challenge-platform/h/b/turnstile/f/av0/rch/dzyev/0x4AAAAAAADnPIDROrmt1Wwj/light/fbE/new/normal (frame)
  - first-party API: `POST https://claude.ai/cdn-cgi/challenge-platform/h/b/fo/<opaque:65>/a66f8c1d0edadef6/<opaque:130> [xhr] -> 200`
- failed third-party/asset reqs: assets-proxy.anthropic.com/claude-ai/v2/assets/v1/c03e914a7-Cbkh73en.woff2 [font] csp | assets-proxy.anthropic.com/claude-ai/v2/assets/v1/c66fc489e-Cxk4-Fkg.woff2 [font] csp | assets-proxy.anthropic.com/claude-ai/v2/assets/v1/index-5iQMYzOF.js [script] csp | assets-proxy.anthropic.com/claude-ai/v2/assets/v1/shared-frame-CThQGqIm.css [stylesheet] csp | assets-proxy.anthropic.com/claude-ai/v2/assets/v1/shared-styles-GhjQfv9u.css [stylesheet] csp | assets-proxy.anthropic.com/claude-ai/v2/assets/v1/
### small-screen-ime (android-chrome, 360x640)
- https://claude.ai/new → `https://claude.ai/login?from=[REDACTED]&reauth=[REDACTED]&returnTo=%2Fnew%3F` (initial HTTP 200) · title: Sign in or create an account | Claude.ai
- action: `{"normal":{"docScrolled":false,"docScrollHeight":7001,"clientHeight":640,"innerContainers":[{"tag":"div","overflowY":"hidden","clientHeight":223,"scrollHeight":259,"programmaticScrollMoved":true}]},"shrunkViewport":{"width":360,"height":360},"shrunk":{"docScrolled":false,"docScrollHeight":7001,"clientHeight":360,"innerContainers":[{"tag":"div","overflowY":"hidden","clientHeight":223,"scrollHeight":259,"programmaticSc`
- requests=252 failed=8 popups=0 harEntries=252 ws=0 sw=0
- challenges: captcha-frame @ https://newassets.hcaptcha.com/captcha/v1/e4e369b5a6d1230bba1f4309b71f51a2d1074c57/static/hcaptcha.html (frame)
  - first-party API: `GET https://claude.ai/edge-api/bootstrap [fetch] -> 200`
  - first-party API: `GET https://claude.ai/edge-api/client-health/check [fetch] -> 200`
  - first-party API: `POST https://claude.ai/api/event_logging/v2/batch [fetch] -> 403`
  - first-party API: `POST https://claude.ai/api/v2/rum [fetch] -> 403`
  - first-party API: `POST https://claude.ai/cdn-cgi/challenge-platform/h/b/jsd/oneshot/bf2c3846b6c1/<opaque:73>/a66f8c50c84ca33b [xhr] -> 200`
- failed third-party/asset reqs: assets-proxy.anthropic.com/claude-ai/v2/assets/v1/c03e914a7-Cbkh73en.woff2 [font] csp | assets-proxy.anthropic.com/claude-ai/v2/assets/v1/c66fc489e-Cxk4-Fkg.woff2 [font] csp | assets-proxy.anthropic.com/claude-ai/v2/assets/v1/index-5iQMYzOF.js [script] csp | assets-proxy.anthropic.com/claude-ai/v2/assets/v1/shared-frame-CThQGqIm.css [stylesheet] csp | assets-proxy.anthropic.com/claude-ai/v2/assets/v1/shared-styles-GhjQfv9u.css [stylesheet] csp | assets-proxy.anthropic.com/claude-ai/v2/assets/v1/
### not-found (android-chrome, 412x915)
- https://claude.ai/this-route-does-not-exist-4f8a2c19 → `https://claude.ai/api/challenge_redirect?to=[REDACTED]` (initial HTTP 200) · title: Just a moment...
- requests=216 failed=5 popups=0 harEntries=216 ws=0 sw=0
- challenges: cf-mitigated:challenge @ https://claude.ai/api/challenge_redirect (403) | challenge-or-interstitial-text @ https://claude.ai/api/challenge_redirect (frame) | cloudflare-turnstile-frame @ https://challenges.cloudflare.com/cdn-cgi/challenge-platform/h/b/turnstile/f/av0/rch/p9fag/0x4AAAAAAADnPIDROrmt1Wwj/light/fbE/new/normal (frame)
  - first-party API: `GET https://claude.ai/api/billing/promotion/this-route-does-not-exist-4f8a2c19 [fetch] -> 403`
  - first-party API: `GET https://claude.ai/api/challenge_redirect [document] -> 307`
  - first-party API: `GET https://claude.ai/edge-api/bootstrap [fetch] -> 200`
  - first-party API: `POST https://claude.ai/api/event_logging/v2/batch [fetch] -> ?`
  - first-party API: `POST https://claude.ai/cdn-cgi/challenge-platform/h/b/fo/<opaque:65>/a66f8c941a5d30b1/<opaque:130> [xhr] -> 200`
  - first-party API: `POST https://claude.ai/cdn-cgi/challenge-platform/h/b/jsd/oneshot/bf2c3846b6c1/<opaque:73>/a66f8c8c6f08def6 [xhr] -> 200`
- failed third-party/asset reqs: s-cdn.anthropic.com/s.js [script] net::ERR_ABORTED | assets-proxy.anthropic.com/claude-ai/v2/assets/v1/cb52509ef-Cg0syNBb.js [script] net::ERR_ABORTED | brunhild.challenges.cloudflare.com/cdn-cgi/challenge-platform/h/b/i/a66f8c960fc7f6d8/<opaque:130> [fetch] net::ERR_NAME_NOT_RESOLVED
### invalid-chat-logged-out (android-chrome, 412x915)
- https://claude.ai/chat/:uuid → `https://claude.ai/login?from=[REDACTED]&reauth=[REDACTED]&returnTo=%2Fchat%2F00000000-0000-4000-8000-000000000000%3F` (initial HTTP 200) · title: Just a moment...
- requests=25 failed=8 popups=0 harEntries=25 ws=0 sw=0
- challenges: cf-mitigated:challenge @ https://claude.ai/login (403) | challenge-or-interstitial-text @ https://claude.ai/login (frame) | cloudflare-turnstile-frame @ https://challenges.cloudflare.com/cdn-cgi/challenge-platform/h/b/turnstile/f/av0/rch/ire51/0x4AAAAAAADnPIDROrmt1Wwj/light/fbE/new/normal (frame)
  - first-party API: `POST https://claude.ai/cdn-cgi/challenge-platform/h/b/fo/<opaque:65>/a66f8cafafd2d467/<opaque:130> [xhr] -> 200`
- failed third-party/asset reqs: assets-proxy.anthropic.com/claude-ai/v2/assets/v1/c03e914a7-Cbkh73en.woff2 [font] csp | assets-proxy.anthropic.com/claude-ai/v2/assets/v1/c66fc489e-Cxk4-Fkg.woff2 [font] csp | assets-proxy.anthropic.com/claude-ai/v2/assets/v1/index-5iQMYzOF.js [script] csp | assets-proxy.anthropic.com/claude-ai/v2/assets/v1/shared-frame-CThQGqIm.css [stylesheet] csp | assets-proxy.anthropic.com/claude-ai/v2/assets/v1/shared-styles-GhjQfv9u.css [stylesheet] csp | assets-proxy.anthropic.com/claude-ai/v2/assets/v1/
### apple-idp-public-shell (android-chrome, 412x915)
- https://appleid.apple.com/auth/authorize → `https://appleid.apple.com/auth/authorize` (initial HTTP 200) · title: Sign in to Apple Account
- requests=12 failed=0 popups=0 harEntries=12 ws=0 sw=0

Network/CSP host matrix: see `evidence-hosts.md` / Check Run `claude-evidence-hosts` (108 entries).

## Google sign-in popup & third-party requests
| Flow | Host | Type | Status | Path | Query keys | Initiator |
|---|---|---|---|---|---|---|
| google-signin-chrome-ua | `google.com` | other | 200 | `/.well-known/web-identity` | — | https://claude.ai/login |
| google-signin-chrome-ua | `accounts.google.com` | document | 302 | `/o/oauth2/v2/auth` | access_type,client_id,code_challenge,code_challenge_method,prompt,redirect_uri,response_type,scope | — |
| google-signin-chrome-ua | `accounts.google.com` | document | 200 | `/v3/signin/identifier` | access_type,app_domain,client_id,code_challenge,code_challenge_method,continue,dsh,flowName | — |
| google-signin-chrome-ua | `www.gstatic.com` | script | 200 | `/_/mss/boq-identity/_/js/k=boq-identity.AccountsSignInUi.en_US.8_Rtob1MQ8A.es5.O/<opaque:66>/d=1/excm=_b,_tp,identifierview/ed=1/dg=0/wt=2/ujg=1/rs=AOaEmlGnyu_oG2i00Ll6Ru9TB8cPwodfHg/dti=1/m=_b,_tp` | — | https://accounts.google.com/v3/signin/identifier |
| google-signin-chrome-ua | `www.gstatic.com` | image | 200 | `/images/branding/googleg_gradient/svg/googleg_gradient_standard_24px.svg` | — | https://accounts.google.com/v3/signin/identifier |
| google-signin-chrome-ua | `lh3.googleusercontent.com` | image | 200 | `/<opaque:68>` | — | https://accounts.google.com/v3/signin/identifier |
| google-signin-chrome-ua | `fonts.gstatic.com` | font | 200 | `/s/googlesans/v62/4UaRrENHsxJlGDuGo1OIlJfC6l_24rlCK1Yo_Iq2vgCIhM907w.woff2` | — | https://accounts.google.com/v3/signin/identifier |
| google-signin-chrome-ua | `www.gstatic.com` | script | 200 | `/_/mss/boq-identity/_/js/k=boq-identity.AccountsSignInUi.en_US.8_Rtob1MQ8A.es5.O/ck=boq-identity.AccountsSignInUi.S8ZXrkedNnQ.L.B1.O/<opaque:66>/d=1/exm=_b,_tp/excm=_b,_tp,identifierview/ed=1/wt=2/ujg=1/rs=AOaEmlEB-n1MyBWcUQ1x5ZULwS94QMmgOw/<opaque:766>/dti=1/m=byfTOb,lsjVmc,LEikZe` | — | https://accounts.google.com/v3/signin/identifier |
| google-signin-chrome-ua | `www.gstatic.com` | script | 200 | `/_/mss/boq-identity/_/js/k=boq-identity.AccountsSignInUi.en_US.8_Rtob1MQ8A.es5.O/ck=boq-identity.AccountsSignInUi.S8ZXrkedNnQ.L.B1.O/<opaque:66>/d=1/exm=LEikZe,_b,_tp,byfTOb,lsjVmc/excm=_b,_tp,identifierview/ed=1/wt=2/ujg=1/rs=AOaEmlEB-n1MyBWcUQ1x5ZULwS94QMmgOw/<opaque:766>/dti=1/<opaque:407>` | — | https://accounts.google.com/v3/signin/identifier |
| google-signin-chrome-ua | `www.gstatic.com` | script | 200 | `/_/mss/boq-identity/_/js/k=boq-identity.AccountsSignInUi.en_US.8_Rtob1MQ8A.es5.O/ck=boq-identity.AccountsSignInUi.S8ZXrkedNnQ.L.B1.O/<opaque:66>/d=1/<opaque:437>/excm=_b,_tp,identifierview/ed=1/wt=2/ujg=1/rs=AOaEmlEB-n1MyBWcUQ1x5ZULwS94QMmgOw/<opaque:766>/dti=1/<opaque:108>` | — | https://accounts.google.com/v3/signin/identifier |
| google-signin-chrome-ua | `www.gstatic.com` | script | 200 | `/_/mss/boq-identity/_/js/k=boq-identity.AccountsSignInUi.en_US.8_Rtob1MQ8A.es5.O/ck=boq-identity.AccountsSignInUi.S8ZXrkedNnQ.L.B1.O/<opaque:66>/d=1/<opaque:544>/excm=_b,_tp,identifierview/ed=1/wt=2/ujg=1/rs=AOaEmlEB-n1MyBWcUQ1x5ZULwS94QMmgOw/<opaque:766>/dti=1/m=p3hmRc,LvGhrf,RqjULd` | — | https://accounts.google.com/v3/signin/identifier |
| google-signin-chrome-ua | `accounts.youtube.com` | document | 200 | `/accounts/CheckConnection` | pmpo,timestamp,v | — |
| google-signin-chrome-ua | `accounts.google.com` | document | 200 | `/_/bscframe` | — | — |
| google-signin-chrome-ua | `accounts.google.com` | image | 204 | `/generate_204` | u5TjhA | https://accounts.google.com/v3/signin/identifier |
| google-signin-chrome-ua | `play.google.com` | ping | 200 | `/log` | authuser,format,hasfast | https://accounts.google.com/v3/signin/identifier |
| google-signin-chrome-ua | `accounts.google.com` | fetch | 200 | `/v3/signin/_/AccountsSignInUi/browserinfo` | _reqid,bl,dsh,f.sid,hl,rt | https://accounts.google.com/v3/signin/identifier |
| google-signin-chrome-ua | `play.google.com` | fetch | 200 | `/log` | authuser,format,hasfast | https://accounts.google.com/v3/signin/identifier |
| google-signin-webview-ua | `accounts.google.com` | document | 302 | `/o/oauth2/v2/auth` | access_type,client_id,display,enable_granular_consent,gis_params,gislp,gsiwebsdk,include_granted_scopes | — |
| google-signin-webview-ua | `accounts.google.com` | document | 200 | `/v3/signin/identifier` | access_type,app_domain,client_id,continue,display,dsh,flowName,gsiwebsdk | — |
| google-signin-webview-ua | `www.gstatic.com` | script | 200 | `/_/mss/boq-identity/_/js/k=boq-identity.AccountsSignInUi.en_US.8_Rtob1MQ8A.es5.O/<opaque:66>/d=1/excm=_b,_tp,identifierview/ed=1/dg=0/wt=2/ujg=1/rs=AOaEmlHvXbuJMtODRyivDfryO0CMHpnB7Q/dti=1/m=_b,_tp` | — | https://accounts.google.com/v3/signin/identifier |
| google-signin-webview-ua | `www.gstatic.com` | image | 200 | `/images/branding/googleg_gradient/svg/googleg_gradient_standard_24px.svg` | — | https://accounts.google.com/v3/signin/identifier |
| google-signin-webview-ua | `lh3.googleusercontent.com` | image | 200 | `/<opaque:68>` | — | https://accounts.google.com/v3/signin/identifier |
| google-signin-webview-ua | `fonts.gstatic.com` | font | 200 | `/s/googlesans/v62/4UaRrENHsxJlGDuGo1OIlJfC6l_24rlCK1Yo_Iq2vgCIhM907w.woff2` | — | https://accounts.google.com/v3/signin/identifier |
| google-signin-webview-ua | `www.gstatic.com` | script | 200 | `/_/mss/boq-identity/_/js/k=boq-identity.AccountsSignInUi.en_US.8_Rtob1MQ8A.es5.O/ck=boq-identity.AccountsSignInUi.S8ZXrkedNnQ.L.B1.O/<opaque:66>/d=1/exm=_b,_tp/excm=_b,_tp,identifierview/ed=1/wt=2/ujg=1/rs=AOaEmlFQVRjdSqPK9lr4gCboI-vMXjOrpQ/<opaque:766>/dti=1/m=byfTOb,lsjVmc,LEikZe` | — | https://accounts.google.com/v3/signin/identifier |
| google-signin-webview-ua | `www.gstatic.com` | script | 200 | `/_/mss/boq-identity/_/js/k=boq-identity.AccountsSignInUi.en_US.8_Rtob1MQ8A.es5.O/ck=boq-identity.AccountsSignInUi.S8ZXrkedNnQ.L.B1.O/<opaque:66>/d=1/exm=LEikZe,_b,_tp,byfTOb,lsjVmc/excm=_b,_tp,identifierview/ed=1/wt=2/ujg=1/rs=AOaEmlFQVRjdSqPK9lr4gCboI-vMXjOrpQ/<opaque:766>/dti=1/<opaque:407>` | — | https://accounts.google.com/v3/signin/identifier |
| google-signin-webview-ua | `www.gstatic.com` | script | 200 | `/_/mss/boq-identity/_/js/k=boq-identity.AccountsSignInUi.en_US.8_Rtob1MQ8A.es5.O/ck=boq-identity.AccountsSignInUi.S8ZXrkedNnQ.L.B1.O/<opaque:66>/d=1/<opaque:437>/excm=_b,_tp,identifierview/ed=1/wt=2/ujg=1/rs=AOaEmlFQVRjdSqPK9lr4gCboI-vMXjOrpQ/<opaque:766>/dti=1/<opaque:108>` | — | https://accounts.google.com/v3/signin/identifier |
| google-signin-webview-ua | `www.gstatic.com` | script | 200 | `/_/mss/boq-identity/_/js/k=boq-identity.AccountsSignInUi.en_US.8_Rtob1MQ8A.es5.O/ck=boq-identity.AccountsSignInUi.S8ZXrkedNnQ.L.B1.O/<opaque:66>/d=1/<opaque:544>/excm=_b,_tp,identifierview/ed=1/wt=2/ujg=1/rs=AOaEmlFQVRjdSqPK9lr4gCboI-vMXjOrpQ/<opaque:766>/dti=1/m=p3hmRc,LvGhrf,RqjULd` | — | https://accounts.google.com/v3/signin/identifier |
| google-signin-webview-ua | `accounts.youtube.com` | document | 200 | `/accounts/CheckConnection` | pmpo,timestamp,v | — |
| google-signin-webview-ua | `accounts.google.com` | document | 200 | `/_/bscframe` | — | — |
| google-signin-webview-ua | `accounts.google.com` | image | 204 | `/generate_204` | dL3ASw | https://accounts.google.com/v3/signin/identifier |
| google-signin-webview-ua | `play.google.com` | ping | 200 | `/log` | authuser,format,hasfast | https://accounts.google.com/v3/signin/identifier |
| google-signin-webview-ua | `accounts.google.com` | fetch | 200 | `/v3/signin/_/AccountsSignInUi/browserinfo` | _reqid,bl,dsh,f.sid,hl,rt | https://accounts.google.com/v3/signin/identifier |
| google-signin-webview-ua | `play.google.com` | fetch | 200 | `/log` | authuser,format,hasfast | https://accounts.google.com/v3/signin/identifier |

## Full claude.ai app / challenge CSP (untruncated)
### landing · enforced · HTTP 200 · `https://claude.ai/login`
- **script-src**: 'nonce-[REDACTED]' 'strict-dynamic' 'sha256-GsWKDMK9/tS6ajq7k1CZT5ktL2+mw1gCgiAl/ND2Yig=' 'sha256-HtqVE+GHe51ohI4ILnF5QIqBek6XaL8vKa3w5qkCcb0=' 'wasm-unsafe-eval'
- **object-src**: 'none'
- **base-uri**: 'none'
- **block-all-mixed-content**: 
- **img-src**: 'self' data: blob: https:
- **frame-src**: 'self' a.claude.ai sealed-entry.claude.ai b.stripecdn.com js.stripe.com m.stripe.network hcaptcha.com *.hcaptcha.com pay.google.com r.stripe.com www.google.com accounts.google.com https://intercom-sheets.com https://www.intercom-reporting.com https://www.youtube.com https://www.claudeusercontent.com https://gdrive.claudeusercontent.com https://repl.claudeusercontent.com https://pages.claudeusercontent.com https://maps.claudeusercontent.com https://support.claudeusercontent.com https://captcha.claudeusercontent.com *.claudemcpcontent.com https://sandbox.claudemcpcontent.com https://claude.ai
- **font-src**: 'self' assets.claude.ai assets-proxy.anthropic.com https://fonts.gstatic.com https://js.intercomcdn.com https://fonts.intercomcdn.com
- **form-action**: 'self' https://intercom.help https://api-iam.intercom.io https://api-iam.eu.intercom.io https://api-iam.au.intercom.io https://messenger-apps.intercom.io https://messenger-apps.eu.intercom.io https://messenger-apps.au.intercom.io https://support.claude.com
- **media-src**: 'self' blob: https://assets.claude.ai https://assets-proxy.anthropic.com https://js.intercomcdn.com https://downloads.intercomcdn.com https://downloads.intercomcdn.eu https://downloads.au.intercomcdn.com
- **upgrade-insecure-requests**: 
- **worker-src**: 'self' blob: assets.claude.ai assets-proxy.anthropic.com
- **frame-ancestors**: 'self'

### login · enforced · HTTP 403 · `https://claude.ai/login`
- **default-src**: 'none'
- **script-src**: 'nonce-[REDACTED]' 'unsafe-eval' https://challenges.cloudflare.com
- **script-src-attr**: 'none'
- **style-src**: 'unsafe-inline'
- **img-src**: 'self' https://challenges.cloudflare.com
- **connect-src**: 'self' https://challenges.cloudflare.com
- **frame-src**: 'self' https://challenges.cloudflare.com blob:
- **child-src**: 'self' https://challenges.cloudflare.com blob:
- **worker-src**: blob:
- **form-action**: http: https:
- **base-uri**: 'self'

### logged-out-chat · enforced · HTTP 200 · `https://claude.ai/new`
- **default-src**: 'none'
- **script-src**: 'nonce-[REDACTED]'
- **base-uri**: 'none'
- **form-action**: 'none'
- **frame-ancestors**: 'none'

## Document security headers (CSP above)
| Flow | URL | Status | HSTS | XFO | COOP | COEP | CORP | cf-mitigated | Referrer |
|---|---|---|---|---|---|---|---|---|---|
| landing | `https://claude.ai/` | 302 | max-age=31536000; includeSubDomains | — | — | — | — | — | — |
| landing | `https://claude.ai/login` | 200 | max-age=31536000; includeSubDomains | — | same-origin-allow-popups | — | same-origin | — | strict-origin-when-cross-origin |
  - **Permissions-Policy** (`claude.ai`, HTTP 200): `accelerometer=self, attribution-reporting=*, autoplay=self, bluetooth=self, browsing-topics=*, camera=(self "https://*.claudemcpcontent.com"), clipboard-read=self, clipboard-write=(self "https://*.claudemcpcontent.com"), compute-pressure=self, display-capture=self, encrypted-media=(self "https://*.claudemcpcontent.com"), fullscreen=self, gamepad=self, geolocation=(self "https://*.claudemcpcontent.com"), gyroscope=self, hid=self, identity-credentials-get=self, idle-detection=self, local-fonts=self, magnetometer=self, microphone=(self "https://*.claudemcpcontent.com"), midi=self, otp-credentials=self, picture-in-picture=self, publickey-credentials-create=self, publickey-credentials-get=self, screen-wake-lock=self, serial=self, storage-access=*, unload=(), usb=self, web-share=self, window-management=self, xr-spatial-tracking=self`
| landing | `https://newassets.hcaptcha.com/captcha/v1/7270ab0ce53d55c8c678c20223967b6fad608f26/static/hcaptcha.html` | 200 | max-age=31536000; includeSubDomains; preload | — | — | require-corp | cross-origin | — | — |
| landing | `https://newassets.hcaptcha.com/captcha/v1/7270ab0ce53d55c8c678c20223967b6fad608f26/static/hcaptcha.html` | 200 | — | — | — | require-corp | cross-origin | — | — |
| login | `https://claude.ai/login` | 403 | max-age=31536000; includeSubDomains | SAMEORIGIN | same-origin | require-corp | same-origin | challenge | same-origin |
  - **Permissions-Policy** (`claude.ai`, HTTP 403): `accelerometer=(),camera=(),clipboard-read=(),clipboard-write=(),geolocation=(),gyroscope=(),hid=(),magnetometer=(),microphone=(),payment=(),publickey-credentials-get=(),screen-wake-lock=(),serial=(),sync-xhr=(),usb=(),xr-spatial-tracking=*`
| login | `https://challenges.cloudflare.com/cdn-cgi/challenge-platform/h/b/turnstile/f/av0/rch/g57ko/0x4AAAAAAADnPIDROrmt1Wwj/light/fbE/new/normal` | 200 | — | — | same-origin | require-corp | cross-origin | — | same-origin |
  - **Permissions-Policy** (`challenges.cloudflare.com`, HTTP 200): `accelerometer=(),camera=(),clipboard-read=(),clipboard-write=(),geolocation=(),gyroscope=(),hid=(),magnetometer=(),microphone=(),payment=(),publickey-credentials-get=(),screen-wake-lock=(),serial=(),sync-xhr=(),usb=(),xr-spatial-tracking=*`
| google-signin-chrome-ua | `https://accounts.google.com/o/oauth2/v2/auth` | 302 | max-age=31536000; includeSubDomains | DENY | — | — | — | — | — |
| google-signin-chrome-ua | `https://accounts.google.com/v3/signin/identifier` | 200 | max-age=31536000; includeSubDomains | DENY | — | — | same-site | — | — |
  - **Permissions-Policy** (`accounts.google.com`, HTTP 200): `ch-ua-arch=*, ch-ua-bitness=*, ch-ua-full-version=*, ch-ua-full-version-list=*, ch-ua-model=*, ch-ua-wow64=*, ch-ua-form-factors=*, ch-ua-platform=*, ch-ua-platform-version=*`
| google-signin-chrome-ua | `https://accounts.google.com/_/bscframe` | 200 | max-age=31536000; includeSubDomains | SAMEORIGIN | — | — | same-site | — | — |
| google-signin-chrome-ua | `https://accounts.youtube.com/accounts/CheckConnection` | 200 | — | ALLOW-FROM https://accounts.google.com | same-origin | — | cross-origin | — | — |
  - **Permissions-Policy** (`accounts.youtube.com`, HTTP 200): `ch-ua-arch=*, ch-ua-bitness=*, ch-ua-full-version=*, ch-ua-full-version-list=*, ch-ua-model=*, ch-ua-wow64=*, ch-ua-form-factors=*, ch-ua-platform=*, ch-ua-platform-version=*`
| logged-out-chat | `https://claude.ai/new` | 200 | max-age=31536000; includeSubDomains | DENY | same-origin-allow-popups | — | same-origin | — | strict-origin-when-cross-origin |
| small-screen-ime | `https://claude.ai/login` | 200 | max-age=31536000; includeSubDomains | — | same-origin-allow-popups | — | same-origin | — | strict-origin |
| apple-idp-public-shell | `https://appleid.apple.com/auth/authorize` | 200 | max-age=31536000; includeSubDomains; preload | DENY | — | — | — | — | origin |

## Cookies (names & flags only; values never collected)
| Domain | Path | Name | HttpOnly | Secure | SameSite | Session |
|---|---|---|---|---|---|---|
| `.claude.ai` | `/` | `_fbp` | false | true | None | false |
| `claude.ai` | `/` | `ion-vk` | true | true | Lax | true |
| `claude.ai` | `/` | `__cf_bm` | true | true | None | false |
| `claude.ai` | `/` | `_cfuvid` | true | true | None | true |
| `hcaptcha.com` | `/` | `__cf_bm` | true | true | None | false |
| `claude.ai` | `/` | `cf_clearance` | true | true | None | false |
| `w.hcaptcha.com` | `/` | `__cf_bm` | true | true | None | false |
| `.claude.ai` | `/` | `_cfuvid` | true | true | None | true |
| `claude.ai` | `/` | `anthropic-device-id` | false | true | Lax | false |
| `claude.ai` | `/` | `activitySessionId` | false | true | Lax | false |
| `.hcaptcha.com` | `/` | `__cf_bm` | true | true | None | false |
| `.claude.ai` | `/` | `CH-prefers-color-scheme` | false | true | Lax | false |
| `.claude.ai` | `/` | `cf_clearance` | true | true | None | false |
| `.claude.ai` | `/` | `__cf_bm` | true | true | None | false |
| `.claude.ai` | `/` | `ajs_anonymous_id` | false | true | Lax | false |
| `claude.ai` | `/` | `g_state` | false | true | None | false |
| `.claude.ai` | `/` | `__ssid` | false | false | Lax | false |
| `claude.ai` | `/` | `_dd_s_v2` | false | true | Strict | false |
| `accounts.google.com` | `/` | `__Host-GAPS` | true | true | — | false |
| `.google.com` | `/` | `NID` | true | true | none | false |
| `api.hcaptcha.com` | `/` | `hmt_id` | false | true | None | false |
| `api.hcaptcha.com` | `/` | `__cflb` | true | true | None | false |
| `claude.ai` | `/` | `__Host-google-start` | false | true | Lax | false |
| `accounts.google.com` | `/` | `OTZ` | false | true | Lax | false |
| `claude.ai` | `/` | `__Host-signed-out-forward` | true | true | Lax | false |
| `apple.com` | `/` | `dslang` | true | true | — | true |
| `apple.com` | `/` | `site` | true | true | — | true |
| `idmsa.apple.com` | `/` | `aasp` | true | true | — | true |
| `.apple.com` | `/` | `geo` | false | false | — | true |
| `.apple.com` | `/` | `dslang` | true | true | Lax | true |
| `.apple.com` | `/` | `site` | true | true | Lax | true |

## Static / public-metadata probes
| Target | Status | Content-Type | Location (sanitized) | JSON keys |
|---|---|---|---|---|
| `https://claude.ai/robots.txt` | 200 | text/plain | — | — |
| `https://claude.ai/manifest.json` | 200 | application/json | — | id, name, short_name, start_url, scope, display, background_color, theme_color, icons, prefer_related_applications, related_applications |
| `https://claude.ai/.well-known/apple-app-site-association` | 200 | — | — | — |
| `https://claude.ai/.well-known/assetlinks.json` | 200 | application/json | — | — |
| `https://claude.ai/.well-known/security.txt` | 302 | text/html; charset=UTF-8 | https://www.anthropic.com/.well-known/security.txt | — |
| `https://claude.ai/api/organizations` | 403 | application/json; charset=utf-8 | — | error, request_id, type |
| `https://claude.ai/api/auth/current_account` | 404 | application/json | — | type, error, request_id |
| `https://claude.ai/settings/connectors` | 200 | text/html | — | — |
| `https://claude.ai/settings/billing` | 200 | text/html | — | — |
| `https://claude.ai/oauth/authorize` | 200 | text/html | — | — |
| `https://claude.ai/oauth/callback` | 404 | application/json | — | type, error, request_id |
| `https://claude.ai/api/auth/oauth/authorize` | 404 | application/json | — | type, error, request_id |
| `https://assets.claude.ai/` | 403 | application/xml; charset=UTF-8 | — | — |
| `https://assets-proxy.anthropic.com/` | 403 | application/xml; charset=UTF-8 | — | — |
| `https://appleid.apple.com/.well-known/openid-configuration` | 200 | application/json;charset=UTF-8 | — | issuer, authorization_endpoint, token_endpoint, revocation_endpoint, jwks_uri, response_types_supported, response_modes_supported, subject_types_supported, id_token_signing_alg_values_supported, scopes_supported, token_endpoint_auth_methods_supported, claims_supported |
| `https://accounts.google.com/.well-known/openid-configuration` | 200 | application/json | — | issuer, authorization_endpoint, device_authorization_endpoint, token_endpoint, userinfo_endpoint, revocation_endpoint, jwks_uri, response_types_supported, response_modes_supported, subject_types_supported, id_token_signing_alg_values_supported, scopes_supported, token_endpoint_auth_methods_supported, claims_supported, code_challenge_methods_supported, grant_types_supported, authorization_response_iss_parameter_supported |
