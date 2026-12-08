# Release builds currently keep minification off for auditability (see app/build.gradle.kts).
# If R8 is enabled later, keep any WebView-side entry points explicitly; no @JavascriptInterface
# exists in this project by design.
