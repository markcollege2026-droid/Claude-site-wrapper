# Retained debug signing key

`claude-webview-debug.keystore` is the **debug** key this repository signs **both** its APKs with -
the release APK and the debug APK - so that a later build installs as an update over an earlier one
instead of failing with `INSTALL_FAILED_UPDATE_INCOMPATIBLE`.

| property | value |
| --- | --- |
| file | `keystore/claude-webview-debug.keystore` |
| store type | JKS (keytool default) |
| store password | `android` |
| key alias | `androiddebugkey` |
| key password | `android` |
| distinguished name | `CN=Android Debug, O=Android, C=US` |
| algorithm | RSA 2048, valid for 10,000 days |

These are the standard Android debug credentials - the file is public **on purpose**, exactly like a
checked-in `debug.keystore`: the requirement for this project is that the key is retained in the
repository so every future update can be signed with the same identity. It proves integrity of the
build pipeline, not authorship of a published app. If you are going to distribute this app anywhere
real, generate your own key and swap it in:

```bash
keytool -genkeypair -v -keystore my-release.jks -keyalg RSA -keysize 2048 -validity 10950 \
  -alias mykey -dname "CN=My Wrapper Key, O=Me, C=US"
```

Then point `app/build.gradle` (`signingConfigs.claudeDebug.storeFile`) at your file, or override the
signing step of the offline pipeline (see `docs/BUILD.md`).
