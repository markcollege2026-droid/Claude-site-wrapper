# Sanitized claude.ai first-party JS bundle evidence

- Run: https://github.com/markcollege2026-droid/Claude-site-wrapper/actions/runs/48186640399 · SHA: `24742b8c9faf7b04c5faa6ee4084ef1acc87ac72` · app bundles scanned: 88 (all discovered=289, scanned=90)
- Note: Wave-2 scan is capped by BUNDLE_LIMIT; unscanned lazy chunks may exist (logged-in surfaces unverified).

## Provider signals
apple-oauth, claude-files, datadog, facebook-pixel, google-drive, google-oauth, hcaptcha, microsoft, support-widget

## Explicit URL origins in app bundles
| Origin | Bundles | Sample paths |
|---|---|---|
| `http://a` | 2e2b2219, 937be39f | /b |
| `http://base.invalid` | 148a9467, 66406864, 937be39f | / |
| `http://cds-relative-href.invalid` | 87672f40 | / |
| `http://example.com` | 0937a0e4, 35e4be2d, 58414142, 66406864 | / |
| `http://json-schema.org` | 5c221718 | /draft-07/schema ; /draft-04/schema |
| `http://localhost` | 2e2b2219, 5dd04444, 937be39f | / |
| `http://placeholder` | 35e4be2d, 58414142, b30eea25, d331b111 | / |
| `http://r.invalid` | 915c69e4 | / |
| `http://www.w3.org` | 0938db4e, 3db1ddfa, 428c31d7, 7773803d, 7df6f83e, 87672f40, 93f71f03, ae825696, bf389b22, d36e6eae, dfdc0547, ecb1b65e | /2000/svg ; /1998/Math/MathML ; /1999/xlink ; /XML/1998/namespace |
| `https://_____` | 5dd04444 | / |
| `https://(` | dfdc0547 | /?keys=:[ |
| `https://*.tunnel.anthropic.com` | dfdc0547 | / |
| `https://a.invalid` | 93f71f03 | / |
| `https://accounts.google.com` | 35e4be2d, b30eea25, c3417bb7 | /o/oauth2/v2/auth ; /gsi/fedcm.json ; /gsi/client ; / |
| `https://admin.claude.com` | 58414142 | / |
| `https://anthropic.com` | 2bdbded1, 7188ef17, dfdc0547 | / ; /careers |
| `https://api-staging.anthropic.com` | 58414142, fecbd378 | / |
| `https://api.addins.store.office.com` | 93f71f03 | /addinstemplate/en-US/:uuid/WA200010725/none/Claude-by-Anthropic-for-Excel.xlsx?keys=omexsrctype ; /addinstemplate/en-US/:uuid/WA200010725/none/Claude-by-Anthropic-for-PowerPoint.pptx?keys=omexsrctype ; /addinstemplate/en-US/:uuid/WA200010725/none/Claude-by-Anthropic-for-Word.docx?keys=omexsrctype |
| `https://api.anthropic.com` | 525f7713, 58414142, b30eea25, dfdc0547, fecbd378 | /api/event_logging/v2/batch ; / ; /mcp/gdrive/sse ; /mcp/gdrive/mcp |
| `https://api.box.com` | b30eea25 | / |
| `https://api.healthex.io` | dfdc0547 | /mcp |
| `https://api.platform.athenahealth.com` | dfdc0547 | /mcp/patients |
| `https://appleid.apple.com` | 35e4be2d | / |
| `https://assets-proxy.anthropic.com` | 2bdbded1, 39d40389, 5dd04444, 7188ef17, 7773803d, 8af49628, 915c69e4, 9302621c, 937be39f, 99b0539e, ae825696, b30eea25, c4622a16, c46b01ad, d331b111, dfdc0547 | /claude-ai/v2/assets/v1/rumencoder-BCAHE47N.js ; /claude-ai/v2/assets/v1/shared-frame-CThQGqIm.css ; /claude-ai/v2/assets/v1/cf4728005-C0phcBAH.wasm ; /claude-ai/v2/assets/rumEncoder.worker-B_DzLU-g.js |
| `https://assets.claude.ai` | ae825696, c46b01ad | / ; /videos/claude-design-hero.mp4 ; /videos/claude-design-hero-trimmed.mp4 ; /videos/login-hero-kt3-932d39be.mp4 |
| `https://b.invalid` | 93f71f03 | / |
| `https://base-ui.com` | 654bcd48 | /production-error |
| `https://base.invalid` | c4622a16 | / |
| `https://bigquery.googleapis.com` | b30eea25 | /mcp |
| `https://browser-intake-us5-datadoghq.com` | 148a9467, 66406864, 937be39f | / |
| `https://calendarmcp.googleapis.com` | dfdc0547 | /mcp/v1 ; /mcp ; / |
| `https://cdn.growthbook.io` | 5dd04444 | / |
| `https://cds-relative-href.invalid` | 87672f40 | / |
| `https://claude.ai` | 35e4be2d, 39d40389, 4f1c9b8c, 58414142, 66406864, 87672f40, ae825696, b30eea25, c1bf0715, c3417bb7, c7e259e3, dfdc0547 | / ; /restricted ; /api/mcp/auth_callback |
| `https://claude.com` | 7df6f83e, 8af49628, c46b01ad | / ; /contact-sales ; /product?keys=utm_campaign,utm_medium,utm_source ; /product/cowork |
| `https://claude.findahelpline.com` | 5678bfd2 | /i/claude |
| `https://claude.invalid` | 7188ef17 | / |
| `https://claude.site` | 58414142 | / |
| `https://code.claude.com` | c46b01ad | /docs |
| `https://console.aws.amazon.com` | 35e4be2d | /claude-platform/access |
| `https://d20xtzwzcl0ceb.cloudfront.net` | 2e2b2219, 937be39f | / |
| `https://d3uc069fcn7uxw.cloudfront.net` | 2e2b2219, 937be39f | / |
| `https://docs.datadoghq.com` | 2e2b2219, 937be39f | /getting_started/site/ ; /getting_started/tagging/ ; /real_user_monitoring/browser/troubleshooting/ ; / |
| `https://drivemcp.googleapis.com` | d331b111, dfdc0547 | /mcp/v1 ; /mcp ; / |
| `https://fonts.googleapis.com` | 148a9467, 66406864, 937be39f | / |
| `https://fonts.gstatic.com` | 148a9467, 66406864, 937be39f | / |
| `https://formatjs.github.io` | da3b3de7 | /docs/getting-started/message-distribution ; /docs/react-intl/api ; /docs/tooling/babel-plugin ; /docs/tooling/ts-transformer |
| `https://gcal.mcp.claude.com` | dfdc0547 | /mcp ; / |
| `https://gdrive.claudeusercontent.com` | 58414142 | / |
| `https://gdrive.mcp.claude.com` | dfdc0547 | /mcp ; / |
| `https://github.com` | 29b0b012 | / |
| `https://gmail.mcp.claude.com` | b30eea25, dfdc0547 | /mcp ; / |
| `https://gmailmcp.googleapis.com` | b30eea25, dfdc0547 | /mcp/v1 ; /mcp ; / |
| `https://in-app.invalid` | ba428bdb, c4622a16 | / |
| `https://js.hcaptcha.com` | 35e4be2d | / |
| `https://json-schema.org` | 5c221718 | /draft/2020-12/schema |
| `https://lh3.googleusercontent.com` | 148a9467, 66406864, 937be39f | / |
| `https://lh4.googleusercontent.com` | 148a9467, 66406864, 937be39f | / |
| `https://lh5.googleusercontent.com` | 148a9467, 66406864, 937be39f | / |
| `https://lh6.googleusercontent.com` | 148a9467, 66406864, 937be39f | / |
| `https://maps.claudeusercontent.com` | 148a9467, 66406864, 937be39f | / |
| `https://maps.googleapis.com` | 148a9467, 66406864, 937be39f | / |
| `https://maps.gstatic.com` | 148a9467, 66406864, 937be39f | / |
| `https://maps.staging.claudeusercontent.com` | 148a9467, 66406864, 937be39f | / |
| `https://mapsresources-pa.googleapis.com` | 148a9467, 66406864, 937be39f | / |
| `https://marketplace.microsoft.com` | 93f71f03 | /en-us/product/office/WA200010725?keys=tab ; /en-us/product/office/WA200010724?keys=tab |
| `https://mcp-server-gcal-586545259222.us-central1.run.app` | dfdc0547 | /sse ; /mcp ; / |
| `https://mcp-server-gdrive-532483229523.us-central1.run.app` | dfdc0547 | /sse |
| `https://mcp-server-gmail-110131437935.us-central1.run.app` | dfdc0547 | /sse ; /mcp ; / |
| `https://mcp.alma.food` | dfdc0547 | / |
| `https://mcp.asana.com` | b30eea25 | /sse ; /v2/mcp |
| `https://mcp.atlassian.com` | b30eea25 | /v1/mcp ; /v1/sse ; /v1/mcp/authv2 ; /v2/mcp |
| `https://mcp.box.com` | b30eea25 | / |
| `https://mcp.intercom.com` | b30eea25 | /mcp |
| `https://mcp.linear.app` | b30eea25 | /mcp |
| `https://mcp.notion.com` | b30eea25 | /mcp |
| `https://mcp.sentry.dev` | b30eea25 | /mcp |
| `https://mcp.slack.com` | b30eea25 | / ; /mcp |
| `https://mcp.strava.com` | dfdc0547 | /mcp |
| `https://microsoft365.mcp.claude.com` | 29b0b012, b30eea25, dfdc0547 | /mcp ; /personal/mcp |
| `https://newassets.hcaptcha.com` | 35e4be2d | / |
| `https://pages.claudeusercontent.com` | 148a9467, 58414142, 66406864, 937be39f | / |
| `https://pages.staging.claudeusercontent.com` | 148a9467, 66406864, 937be39f | / |
| `https://places.googleapis.com` | 148a9467, 66406864, 937be39f | / |
| `https://platform.claude.com` | 58414142, 7df6f83e | / |
| `https://play.google.com` | 915c69e4 | /store/apps/details?keys=id |
| `https://portal.anthropic.com` | 58414142, 66406864 | / |
| `https://r.invalid` | 915c69e4 | / |
| `https://react.dev` | 3db1ddfa | /errors/ |
| `https://repl.claudeusercontent.com` | 58414142 | / |
| `https://return-to.invalid` | 915c69e4 | / |
| `https://rolldown.rs` | bb046ec9 | /in-depth/bundling-cjs |
| `https://sandbox.claudemcpcontent.com` | 58414142 | /mcp_apps |
| `https://services.functionhealth.com` | dfdc0547 | /ai-chat/mcp |
| `https://status.anthropic.com` | 2bdbded1, 7188ef17 | / |
| `https://status.claude.com` | 35e4be2d, 7773803d | / |
| `https://storage.googleapis.com` | 87672f40 | / |
| `https://support.anthropic.com` | 7188ef17, dfdc0547 | / |
| `https://support.claude.com` | 0938db4e, 29b0b012, 2bdbded1, 5678bfd2, 8af49628, c4622a16, dfdc0547 | /en/articles/<opaque:70> ; /articles/9015913-how-to-get-support ; /en/articles/18518702 ; /en/articles/18709048 |
| `https://url-redacted.invalid` | dfdc0547 | / |
| `https://widget.intercom.io` | 5dd04444, ae825696 | /widget/ ; / |
| `https://www.anthropic.com` | 2bdbded1, 58414142, 8af49628, dfdc0547 | / ; /legal/cookies ; /privacy |
| `https://www.claude.com` | 8af49628 | /chrome |
| `https://www.claudeusercontent.com` | 58414142 | / |
| `https://www.datad0g-browser-agent.com` | 2e2b2219, 937be39f | / |
| `https://www.datadoghq-browser-agent.com` | 2e2b2219, 937be39f | / |
| `https://www.google.com` | 58414142 | /s2/favicons |
| `https://www.microsoft.com` | 29b0b012 | /microsoft-365 |
| `https://www.salesforce.com` | dfdc0547 | /news/wp-content/uploads/sites/3/2021/05/Salesforce-logo.jpg |

## Plausible bare domain literals (string evidence only, NOT observed requests)
| Domain | Bundles |
|---|---|
| `*.anthropic.com` | d331b111 |
| `*.claude.com` | d331b111 |
| `*.example.com` | d331b111 |
| `1062961139910-ch6t4bjic58c92losvd23797v5jpqo41.apps.googleusercontent.com` | 58414142 |
| `1062961139910-l2m55cb9h51u5cuc9c56eb3fevouidh9.apps.googleusercontent.com` | 58414142 |
| `a-api.anthropic.com` | 148a9467, 58414142, 66406864, 937be39f |
| `a-cdn.anthropic.com` | 148a9467, 66406864, 937be39f |
| `a.anthropic.com` | 58414142 |
| `a.claude.ai` | 148a9467, 58414142, 66406864, 937be39f |
| `a.claude.com` | 58414142 |
| `accounts.google.com` | 525f7713, c4622a16 |
| `admin.claude.com` | 915c69e4 |
| `ant.dev` | 148a9467, 66406864, 937be39f, dfdc0547 |
| `anthropic.com` | 148a9467, 66406864, 87672f40, 915c69e4, 937be39f, d331b111, dfdc0547 |
| `antspace.dev` | dfdc0547 |
| `api.anthropic.com` | 148a9467, 66406864, 937be39f, dfdc0547 |
| `api.claude.ai` | 148a9467, 66406864, 937be39f |
| `api.salesforce.com` | b30eea25 |
| `appleid.apple.com` | 525f7713, c4622a16 |
| `appspot.com` | dfdc0547 |
| `archive.ubuntu.com` | d331b111 |
| `assets-proxy.anthropic.com` | 148a9467, 66406864, 937be39f |
| `assets.claude.ai` | 148a9467, 66406864, 937be39f |
| `auth.claude.com` | 915c69e4 |
| `azurewebsites.net` | dfdc0547 |
| `calendarmcp.googleapis.com` | dfdc0547 |
| `cdn.playwright.dev` | d331b111 |
| `claude.ai` | 0938db4e, 148a9467, 29da3750, 2c5cdeb0, 35e4be2d, 4f1c9b8c, 58414142, 66406864, 87672f40, 915c69e4, 937be39f, 93f71f03, ace1ad0f, c46b01ad, da3b3de7, dfdc0547 |
| `claude.app` | 915c69e4, dfdc0547 |
| `claude.com` | 148a9467, 29da3750, 2c5cdeb0, 35e4be2d, 58414142, 66406864, 87672f40, 915c69e4, 937be39f, 93f71f03, ace1ad0f, d331b111, da3b3de7, dfdc0547 |
| `claude.dev` | dfdc0547 |
| `claude.fedstart.com` | dfdc0547 |
| `claude.site` | dfdc0547 |
| `claudemcpclient.com` | bf389b22, dfdc0547 |
| `claudemcpcontent.com` | bf389b22, dfdc0547 |
| `claudestudio.com` | 915c69e4, dfdc0547 |
| `claudeusercontent.com` | 148a9467, 66406864, 7773803d, 937be39f, bf389b22, dfdc0547 |
| `cloudflareaccess.com` | 525f7713, c4622a16 |
| `cloudfront.net` | dfdc0547 |
| `console-staging.anthropic.com` | 58414142, 915c69e4 |
| `console.anthropic.com` | 58414142, 915c69e4 |
| `console.claude.ai` | 915c69e4 |
| `console.claude.com` | 915c69e4 |
| `crates.io` | d331b111 |
| `datad0g.com` | 2e2b2219, 937be39f |
| `datadoghq.com` | 2e2b2219, 937be39f |
| `ddog-gov.com` | 2e2b2219, 937be39f |
| `docsmcp.googleapis.com` | b30eea25 |
| `drivemcp.googleapis.com` | dfdc0547 |
| `example.com` | d331b111 |
| `fedstart.com` | dfdc0547 |
| `files.pythonhosted.org` | d331b111 |
| `firebaseapp.com` | dfdc0547 |
| `fly.dev` | dfdc0547 |
| `gcal.mcp.claude.com` | dfdc0547 |
| `gdrive.mcp.claude.com` | dfdc0547 |
| `github.com` | 29b0b012, 93f71f03, d331b111 |
| `github.io` | dfdc0547 |
| `gmail.com` | 58414142 |
| `gmail.mcp.claude.com` | dfdc0547 |
| `gmailmcp.googleapis.com` | dfdc0547 |
| `googlemail.com` | 58414142 |
| `herokuapp.com` | dfdc0547 |
| `index.crates.io` | d331b111 |
| `login.microsoftonline.com` | 525f7713, c4622a16 |
| `microsoft365.mcp.claude.com` | dfdc0547 |
| `myshopify.com` | dfdc0547 |
| `netlify.app` | dfdc0547 |
| `npmjs.com` | d331b111 |
| `npmjs.org` | d331b111 |
| `objects.githubusercontent.com` | d331b111 |
| `okta.com` | 525f7713, c4622a16 |
| `onrender.com` | dfdc0547 |
| `pages.dev` | dfdc0547 |
| `palantirfedstart.com` | dfdc0547 |
| `platform.anthropic.com` | 58414142 |
| `platform.claude.ai` | 915c69e4 |
| `platform.claude.com` | 915c69e4 |
| `playwright.download.prss.microsoft.com` | d331b111 |
| `portal.anthropic.com` | 915c69e4 |
| `preview.claude.ai` | 148a9467, 29da3750, 7188ef17, 915c69e4, 93f71f03, ace1ad0f, da3b3de7 |
| `preview.claude.com` | 148a9467, 29da3750, 2bdbded1, 915c69e4, 93f71f03, ace1ad0f, da3b3de7 |
| `proj-scandium-production-5zhm.firebaseapp.com` | 2bdbded1 |
| `pypi.org` | d331b111 |
| `pythonhosted.org` | d331b111 |
| `registry.npmjs.org` | d331b111 |
| `registry.yarnpkg.com` | d331b111 |
| `s-cdn.anthropic.com` | 148a9467, 58414142, 66406864, 937be39f |
| `security.ubuntu.com` | d331b111 |
| `sheetsmcp.googleapis.com` | b30eea25 |
| `slidesmcp.googleapis.com` | b30eea25 |
| `ssh.github.com` | 29b0b012 |
| `staging.claude.ai` | 915c69e4 |
| `staging.claude.com` | 915c69e4 |
| `static.crates.io` | d331b111 |
| `status.anthropic.com` | 7188ef17 |
| `t0.gstatic.com` | 29b0b012, dfdc0547 |
| `teams.microsoft.com` | 87672f40 |
| `us2.ddog-gov.com` | 2e2b2219, 937be39f |
| `us5.datadoghq.com` | 7773803d, d629ea1d, ff724927 |
| `vercel.app` | dfdc0547 |
| `website.claude.com` | 915c69e4 |
| `websitemain.claude.com` | 915c69e4 |
| `workers.dev` | dfdc0547 |
| `workos.com` | 525f7713, c4622a16 |
| `www.claude.ai` | 148a9467, 66406864, 915c69e4, 937be39f |
| `www.claude.app` | 915c69e4 |
| `www.claude.com` | 148a9467, 58414142, 66406864, 915c69e4, 937be39f |
| `www.claudestudio.com` | 915c69e4 |
| `www.github.com` | 29b0b012 |
| `www.google.com` | 29b0b012, dfdc0547 |
| `www.gstatic.com` | 29b0b012 |
| `www.npmjs.com` | d331b111 |
| `www.npmjs.org` | d331b111 |
| `www.portal.anthropic.com` | 915c69e4 |
| `yarnpkg.com` | d331b111 |

## API / auth / OAuth / MCP route literals (114)
- `/api`
- `/api/`
- `/api/__org-scope-misconfigured__`
- `/api/account`
- `/api/account/accept_legal_docs`
- `/api/account/current_appeal`
- `/api/account/deletion-allowed`
- `/api/account/settings`
- `/api/account/standing`
- `/api/account_profile`
- `/api/accounts/:id/invites`
- `/api/artifacts/mcp`
- `/api/auth/`
- `/api/auth/apple/start`
- `/api/auth/login_methods`
- `/api/auth/mfa`
- `/api/auth/mfa/challenge/send`
- `/api/auth/mfa/challenge/verify`
- `/api/auth/mfa/challenge/verify_key`
- `/api/auth/send_magic_link`
- `/api/auth/session_reattest/webauthn`
- `/api/auth/session_reattest/webauthn/challenge`
- `/api/auth/step_up/webauthn/credentials`
- `/api/auth/step_up/webauthn/credentials/challenge`
- `/api/auth/trusted_devices`
- `/api/auth/verify_google`
- `/api/auth/verify_google_mobile`
- `/api/auth/verify_magic_link`
- `/api/challenge_redirect`
- `/api/desktop/darwin/arm64/dmg/latest/redirect`
- `/api/desktop/darwin/universal/dmg/latest/redirect`
- `/api/desktop/linux/arm64/deb/latest/redirect`
- `/api/desktop/linux/x64/deb/latest/redirect`
- `/api/desktop/win32/arm64/setup/latest/redirect`
- `/api/desktop/win32/x64/setup/latest/redirect`
- `/api/event_logging/batch`
- `/api/event_logging/v2/batch`
- `/api/frame/`
- `/api/frame/frames`
- `/api/lti`
- `/api/mcp/auth_callback`
- `/api/organizations`
- `/api/organizations/`
- `/api/organizations/:id`
- `/api/organizations/:orgUuid/chat_conversations/:conversationUuid/read_state`
- `/api/organizations/:orgUuid/feature_settings`
- `/api/organizations/:orgUuid/projects/:projectUuid`
- `/api/organizations/discoverable`
- `/api/organizations/{org}/projects/{project}/`
- `/api/organizations/{org}/skills/`
- `/api/v2/rum`
- `/connectors`
- `/login`
- `/login/`
- `/login/app-google-auth`
- `/login/app-google-auth/`
- `/login/apple-callback`
- `/login/apple-callback/`
- `/login/continue`
- `/login/popup-google-auth`
- `/login/popup-google-auth/`
- `/login/return`
- `/login/sso-providers`
- `/login/verify-device`
- `/logout`
- `/logout/`
- `/mcp`
- `/mcp/gdrive`
- `/mcp/gdrive/mcp`
- `/mcp/gdrive/sse`
- `/mcp/v1`
- `/mcp/v2/bootstrap`
- `/oauth`
- `/oauth/`
- `/oauth/authorize`
- `/oauth/code`
- `/oauth/code/callback`
- `/oauth/device`
- `/oauth/vault/callback`
- `/onboarding`
- `/onboarding/`
- `/settings`
- `/settings/`
- `/settings/account`
- `/settings/admin`
- `/settings/appearance`
- `/settings/billing`
- `/settings/capabilities`
- `/settings/cardinal`
- `/settings/claude-approvals/github/finish`
- `/settings/claude-approvals/github/finish/`
- `/settings/claude-code`
- `/settings/connectors`
- `/settings/data-management`
- `/settings/data-privacy-controls`
- `/settings/desktop/keyboard-shortcuts`
- `/settings/devices`
- `/settings/features`
- `/settings/general`
- `/settings/identity`
- `/settings/integrations`
- `/settings/mcp/auth_`
- `/settings/mcp/auth_error`
- `/settings/mcp/auth_mismatch`
- `/settings/members`
- `/settings/memory`
- `/settings/notifications`
- `/settings/organization`
- `/settings/preferences`
- `/settings/privacy`
- `/settings/profile`
- `/settings/reflect`
- `/settings/team`
- `/settings/usage`

## App bundle inventory
| SHA-16 | File | Status | Bytes | Lazy refs | Origins | Domains | Routes | Signals |
|---|---|---|---|---|---|---|---|---|
| `35e4be2d27f0f417` | `signin-DU2EyakY.js` | 200 | 251274 | 34 | 9 | 34 | 14 | google-oauth, apple-oauth, hcaptcha, support-widget, facebook-pixel |
| `c3417bb7cf035b36` | `google-C6Ac4zCF.js` | 200 | 29489 | 3 | 2 | 6 | 6 | google-oauth |
| `0937a0e4259add73` | `chunk-DB-pMiyQ.js` | 200 | 4562 | 0 | 1 | 0 | 5 | — |
| `d326f5f0200980ad` | `chunk-CcQ57nyf.js` | 200 | 642 | 0 | 0 | 0 | 0 | — |
| `7879f9295f5a1c4e` | `attestation-CvHYWOce.js` | 200 | 28016 | 1 | 0 | 0 | 0 | — |
| `8dfa96b6a2d96ef8` | `chunk-DlMSKYL0.js` | 200 | 6369 | 0 | 0 | 0 | 0 | — |
| `c7e259e3c8fb425c` | `experiments-Cq1ni94A.js` | 200 | 2400 | 0 | 1 | 0 | 0 | — |
| `c1bf0715919a850f` | `later-t9A0RYD-.js` | 200 | 37084 | 3 | 1 | 5 | 8 | — |
| `20c48d6a0e1eb504` | `index-5iQMYzOF.js` | 200 | 539 | 11 | 0 | 0 | 0 | — |
| `4ff9d2b60b168077` | `sift-uCyseKcc.js` | 200 | 222 | 3 | 0 | 0 | 0 | — |
| `525f77134f1e00d1` | `telemetryParts-0ZngnM6J.js` | 200 | 54433 | 6 | 1 | 10 | 3 | apple-oauth, microsoft |
| `d36e6eae9a584686` | `vitals-CK3uU7kv.js` | 200 | 52366 | 6 | 1 | 2 | 0 | — |
| `d629ea1d25c896f2` | `telemetry-j6-1kbIW.js` | 200 | 21433 | 3 | 0 | 6 | 1 | datadog |
| `10084402e8c96e65` | `retiredStorageKeys-DeJx3CHU.js` | 200 | 8900 | 0 | 0 | 9 | 0 | — |
| `4b8c06ba19228050` | `expiredStorageItems-CvVrK14Z.js` | 200 | 1622 | 0 | 0 | 0 | 0 | — |
| `af91f29bc246e36b` | `staticComposerDraftMirrorLimits-CEL_xGuS.js` | 200 | 977 | 0 | 0 | 0 | 0 | — |
| `06935ae679b8ebac` | `docxDraftsDatabase-C-Md0Jet.js` | 200 | 1231 | 0 | 0 | 0 | 0 | — |
| `1f0c4bc19a77bf5d` | `retiredHomeTypedWords-D2sH3PI1.js` | 200 | 262 | 0 | 0 | 0 | 0 | — |
| `7df6f83e13ad8143` | `sections-Dqx0KUF4.js` | 200 | 34372 | 8 | 3 | 2 | 6 | — |
| `bb046ec95c5184b0` | `rolldown-runtime-CvPJjL0g.js` | 200 | 1191 | 0 | 1 | 0 | 0 | — |
| `9a41d081eaa3e558` | `preload-helper-BJA1fXQB.js` | 200 | 4722 | 0 | 0 | 2 | 0 | — |
| `6ce974e5a81269f4` | `chunk-CYOWeSxO.js` | 200 | 6814 | 1 | 0 | 0 | 5 | — |
| `2e2b22197139b79d` | `vendor-datadog-qBL4NrzS.js` | 200 | 128351 | 2 | 7 | 21 | 0 | datadog |
| `ace1ad0fc7543534` | `chunk--qOTGYh0.js` | 200 | 1753 | 0 | 0 | 4 | 0 | — |
| `3489561c549fb07b` | `chunk-DmZSUjhY.js` | 200 | 1706 | 0 | 0 | 0 | 0 | — |
| `2afebd0c7b24e30f` | `chunk-Ch1p8COl.js` | 200 | 260 | 0 | 0 | 0 | 0 | — |
| `937be39f8c8af640` | `chunk-BuL2-epP.js` | 200 | 372956 | 5 | 24 | 91 | 0 | claude-files, datadog |
| `3db1ddfaf7af47e8` | `vendor-frame-start-ojdCUYmN.js` | 200 | 231134 | 1 | 2 | 13 | 0 | — |
| `e9a2fa2179c30fb9` | `pressFirst-BFke3AM3.js` | 200 | 7393 | 2 | 0 | 0 | 0 | — |
| `396a734ebf55afd1` | `googleBrowserPress-DjRdO36U.js` | 200 | 1806 | 1 | 0 | 2 | 1 | — |
| `003f18df0588664c` | `shared-frame-start-9Vh-TP__.js` | 200 | 16290 | 1 | 0 | 0 | 0 | — |
| `2c5cdeb0a8a97854` | `shared-l-p-m-w-971-D6tiZTWe.js` | 200 | 79213 | 4 | 0 | 4 | 0 | — |
| `ff72492758663281` | `rumIntake-CoPywdlL.js` | 200 | 4277 | 1 | 0 | 1 | 1 | datadog |
| `99b0539ef380af90` | `shared-l-p-m-w-972-LyMHUm0P.js` | 200 | 93995 | 7 | 1 | 0 | 5 | — |
| `5c2217181b8d1b1f` | `vendor-zod-CPoZvN3e.js` | 200 | 100760 | 0 | 2 | 2 | 0 | — |
| `4729fd9110fb08c9` | `shared-l-p-m-w-978-Raw0AoIz.js` | 200 | 26457 | 4 | 0 | 2 | 0 | — |
| `654bcd48259ad8ef` | `vendor-frame-5aGk9Gqv.js` | 200 | 259404 | 2 | 1 | 2 | 0 | — |
| `da3b3de7f2f1dbbc` | `shared-l-p-m-w-974-CVIY_4GM.js` | 200 | 59810 | 4 | 1 | 4 | 0 | — |
| `a51d6a6238e232c7` | `vendor-query-CdMQI02_.js` | 200 | 50912 | 1 | 0 | 0 | 0 | — |
| `664068644285c0b3` | `shared-l-p-m-w-0-g3QMPU_i.js` | 200 | 308065 | 8 | 19 | 77 | 17 | claude-files, datadog, facebook-pixel |
| `5dd04444b643262a` | `vendor-all-l-p-m-w-0-RrFMFSOy.js` | 200 | 152745 | 5 | 5 | 0 | 0 | support-widget |
| `915c69e4de42b96f` | `shared-l-p-m-w-1-DxE_PmjY.js` | 200 | 241567 | 10 | 5 | 35 | 13 | — |
| `c410f06d3d6d7d8c` | `shared-frame-boot-DnPmyP_3.js` | 200 | 8335 | 0 | 0 | 0 | 0 | — |
| `4f88326753342d42` | `c48bec5c8-BMf_sW3n.js` | 200 | 1618 | 0 | 0 | 0 | 0 | — |
| `c00c634a9303d985` | `ca7c968c6-D-BPMZdg.js` | 200 | 104017 | 0 | 0 | 0 | 0 | — |
| `87672f40a8cba7de` | `shared-frame-Sdzd22Pu.js` | 200 | 604111 | 11 | 5 | 12 | 0 | claude-files |
| `58414142e2ed1e86` | `shared-l-p-m-w-8-DZW4r-hr.js` | 200 | 419063 | 15 | 16 | 35 | 5 | claude-files, support-widget, facebook-pixel |
| `ecb1b65ed069fa44` | `shared-l-p-m-w-3-BUDYFfhx.js` | 200 | 302242 | 14 | 1 | 0 | 2 | — |
| `ae82569625209a9c` | `shared-l-p-m-w-4-BYvjpkEI.js` | 200 | 444096 | 17 | 5 | 6 | 8 | support-widget |
| `148a946749752728` | `rumencoder-BCAHE47N.js` | 200 | 136051 | 0 | 16 | 82 | 0 | claude-files, datadog |
| `7188ef1709da74bd` | `shared-l-p-m-w-5-CrYQv5fh.js` | 200 | 281178 | 23 | 5 | 6 | 12 | support-widget |
| `7773803d2bd3b8eb` | `shared-l-p-m-w-14-C695quyK.js` | 200 | 387543 | 42 | 3 | 70 | 16 | claude-files, datadog |
| `c276d9331923a046` | `shared-m-971-D0v7u36s.js` | 200 | 10906 | 3 | 0 | 0 | 0 | — |
| `f321651643018cbd` | `shared-m-978-DldXARzR.js` | 200 | 12510 | 6 | 0 | 0 | 0 | — |
| `a63763e6a00e3e08` | `shared-m-972-CneFWZ6q.js` | 200 | 82637 | 6 | 0 | 2 | 0 | — |
| `2f7a1bd2defad7af` | `shared-p-m-971-uE10xna7.js` | 200 | 14470 | 3 | 0 | 0 | 0 | — |
| `18bb6c6def400356` | `shared-m-w-971-C8aUT7jb.js` | 200 | 2809 | 1 | 0 | 0 | 0 | — |
| `8bd54b6754046d22` | `shared-971-DbcJvBnG.js` | 200 | 26031 | 7 | 0 | 0 | 0 | — |
| `bfcee5cebbc5f840` | `shared-978-B3ht4Dm0.js` | 200 | 24080 | 11 | 0 | 0 | 2 | — |
| `7e03cc7ef554e2d0` | `shared-p-m-w-973-CsANjBTy.js` | 200 | 8568 | 4 | 0 | 0 | 0 | — |
| `8578322144673bf6` | `shared-p-m-w-0-Dabi72ei.js` | 200 | 25720 | 16 | 0 | 0 | 0 | — |
| `2bdbded18313e1bc` | `shared-l-m-0-C2vcQ2K-.js` | 200 | 323078 | 41 | 5 | 25 | 9 | support-widget |
| `4d1f43d22f83194a` | `shared-m-974-BatKoxcE.js` | 200 | 6179 | 3 | 0 | 1 | 0 | — |
| `fecbd37834851c03` | `shared-p-m-1-GgBS8XzW.js` | 200 | 19763 | 11 | 2 | 0 | 0 | — |
| `9302621c3363b0ca` | `shared-m-w-0-Cwtbdzsx.js` | 200 | 44886 | 17 | 1 | 5 | 0 | — |
| `1a1f63cfe7ab19cd` | `vendor-all-m-0-Bh0J8vQ-.js` | 200 | 84526 | 2 | 0 | 0 | 0 | — |
| `c4622a1613e8d5a7` | `shared-m-1-CiY3bJdq.js` | 200 | 729489 | 85 | 4 | 23 | 10 | apple-oauth, google-drive, microsoft, support-widget |
| `29da3750102096ac` | `shared-w-0-CgDQKubU.js` | 200 | 28036 | 19 | 0 | 4 | 0 | — |
| `39d403894165271c` | `shared-l-0-Czz2Klyq.js` | 200 | 74393 | 24 | 2 | 0 | 3 | — |
| `abcf1af13eb3ae4b` | `shared-979-BIJgUiV5.js` | 200 | 8429 | 7 | 0 | 0 | 0 | — |
| `1ac99076f892a34d` | `shared-styles-BMN6uqp6.js` | 200 | 201 | 0 | 0 | 0 | 0 | — |
| `f884f3803ac51bc8` | `vendor-all-0-DpoiEigW.js` | 200 | 24863 | 3 | 0 | 0 | 0 | — |
| `8af49628ae33f514` | `shared-1-DKnvSdmA.js` | 200 | 495734 | 155 | 5 | 17 | 30 | support-widget |
| `c46b01ad5f0b781f` | `shared-8-qNCg3lVK.js` | 200 | 118531 | 37 | 4 | 7 | 10 | — |
| `4f1c9b8c1ce9d548` | `shared-35-CLzVM69-.js` | 200 | 79434 | 26 | 1 | 1 | 0 | — |
| `dfdc054751b7e430` | `shared-p-m-0-x6e55_tu.js` | 200 | 214121 | 22 | 27 | 107 | 5 | claude-files, support-widget |
| `d331b11158e4e0f1` | `shared-m-5-Cgz06DJy.js` | 200 | 346944 | 32 | 3 | 33 | 2 | — |
| `428c31d7b07b486a` | `shared-970-45wKMhPY.js` | 200 | 147886 | 7 | 1 | 1 | 0 | — |
| `bf389b22f450e44b` | `shared-26-Cu0OYCwQ.js` | 200 | 151767 | 34 | 1 | 4 | 2 | claude-files |
| `6e811898d2c1c4ee` | `shared-frame-pager-C5DOCPZM.js` | 200 | 42871 | 6 | 0 | 3 | 0 | — |
| `5678bfd27f26d579` | `shared-974-CSlcHc1w.js` | 200 | 93067 | 14 | 2 | 0 | 0 | support-widget |
| `29b0b012d670f2cc` | `shared-3-0Kr_XOq3.js` | 200 | 593393 | 50 | 4 | 9 | 2 | support-widget |
| `b30eea2597a17d88` | `shared-m-0-1aEpXycP.js` | 200 | 367273 | 45 | 18 | 18 | 10 | google-drive, support-widget |
| `ba428bdb04cf224e` | `shared-42-BOpulDX2.js` | 200 | 55169 | 21 | 1 | 1 | 0 | — |
| `5bcdb96b36a35980` | `shared-972-Dw3VDFqg.js` | 200 | 333851 | 12 | 0 | 2 | 0 | — |
| `48a0d35002985c94` | `shared-973-iSTMuAmx.js` | 200 | 11167 | 6 | 0 | 0 | 0 | — |
| `93f71f03e33312b4` | `shared-140-B9029lSr.js` | 200 | 508351 | 61 | 5 | 36 | 1 | — |
| `0938db4e123f3939` | `shared-37-HKh87L_g.js` | 200 | 397747 | 71 | 2 | 11 | 1 | support-widget |
