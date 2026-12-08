# Android build report

Generated 2026-12-08T23:30Z by `.github/workflows/android-build.yml`
(run [48186812048](https://github.com/markcollege2026-droid/Claude-site-wrapper/actions/runs/48186812048)).

## APK badging (debug)
```
package: name='app.claudewebview.locked' versionCode='1' versionName='1.0.0' platformBuildVersionName='15' platformBuildVersionCode='35' compileSdkVersion='35' compileSdkVersionCodename='15'
targetSdkVersion:'35'
uses-permission: name='android.permission.INTERNET'
uses-permission: name='android.permission.ACCESS_NETWORK_STATE'
launchable-activity: name='app.claudewebview.locked.MainActivity'  label='' icon=''
```
## SHA-256
```
95696f8cbe941fd8aac1d9877d98b24920e3f0a72e5c605290c6a618af5b2d5a  app/build/outputs/apk/debug/app-debug.apk
```
## Lint findings
```
/home/runner/work/Claude-site-wrapper/Claude-site-wrapper/app/build.gradle:39: Warning: Not targeting the latest versions of Android; compatibility modes apply. Consider testing and updating this version. Consult the android.os.Build.VERSION_CODES javadoc for details. [OldTargetApi]
        targetSdk 35
        ~~~~~~~~~~~~

   Explanation for issues of type "OldTargetApi":
   When your application runs on a version of Android that is more recent than
   your targetSdkVersion specifies that it has been tested with, various
   compatibility modes kick in. This ensures that your application continues
   to work, but it may look out of place. For example, if the targetSdkVersion
   is less than 14, your app may get an option button in the UI.

   To fix this issue, set the targetSdkVersion to the highest available value.
   Then test your app to make sure everything works correctly. You may want to
   consult the compatibility notes to see what changes apply to each version
   you are adding support for:
   https://developer.android.com/reference/android/os/Build.VERSION_CODES.html
   as well as follow this guide:
   https://developer.android.com/distribute/best-practices/develop/target-sdk.
   html

   https://developer.android.com/distribute/best-practices/develop/target-sdk.html

/home/runner/work/Claude-site-wrapper/Claude-site-wrapper/app/src/main/java/app/claudewebview/locked/web/EgressGuard.java:172: Warning: getInstance should only be called if the feature PROXY_OVERRIDE is present; to check call androidx.webkit.WebViewFeature#isFeatureSupported [RequiresFeature]
            ProxyController.getInstance().setProxyOverride(config, onMain, new Runnable() {
            ~~~~~~~~~~~~~~~~~~~~~~~~~~~~~

   Explanation for issues of type "RequiresFeature":
   Some APIs require optional features to be present. This check makes sure
   that calls to these APIs are surrounded by a check which enforces this.

/home/runner/work/Claude-site-wrapper/Claude-site-wrapper/app/src/main/AndroidManifest.xml:28: Warning: Attribute enableOnBackInvokedCallback is only used in API level 33 and higher (current min is 26) [UnusedAttribute]
        android:enableOnBackInvokedCallback="true"
        ~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~

   Explanation for issues of type "UnusedAttribute":
   This check finds attributes set in XML files that were introduced in a
   version newer than the oldest version targeted by your application (with
   the minSdkVersion attribute).

   This is not an error; the application will simply ignore the attribute.
   However, if the attribute is important to the appearance or functionality
   of your application, you should consider finding an alternative way to
   achieve the same result with only available attributes, and then you can
   optionally create a copy of the layout in a layout-vNN folder which will be
   used on API NN or higher where you can take advantage of the newer
   attribute.

   Note: This check does not only apply to attributes. For example, some tags
   can be unused too, such as the new <tag> element in layouts introduced in
   API 21.

/home/runner/work/Claude-site-wrapper/Claude-site-wrapper/gradle/libs.versions.toml:2: Warning: A newer version of com.android.application than 8.7.3 is available: 9.5.3 [AndroidGradlePluginVersion]
agp = "8.7.3"
      ~~~~~~~
/home/runner/work/Claude-site-wrapper/Claude-site-wrapper/gradle/libs.versions.toml:2: Warning: A newer version of com.android.application than 8.7.3 is available: 9.5.3 [AndroidGradlePluginVersion]
agp = "8.7.3"
      ~~~~~~~
/home/runner/work/Claude-site-wrapper/Claude-site-wrapper/gradle/libs.versions.toml:2: Warning: A newer version of com.android.application than 8.7.3 is available: 9.5.3 [AndroidGradlePluginVersion]
agp = "8.7.3"
      ~~~~~~~

   Explanation for issues of type "AndroidGradlePluginVersion":
   This detector looks for usage of the Android Gradle Plugin where the
   version you are using is not the current stable release. Using older
   versions is fine, and there are cases where you deliberately want to stick
   with an older version. However, you may simply not be aware that a more
   recent version is available, and that is what this lint check helps find.

/home/runner/work/Claude-site-wrapper/Claude-site-wrapper/gradle/libs.versions.toml:4: Warning: A newer version of androidx.webkit:webkit than 1.12.1 is available: 1.18.0 [GradleDependency]
webkit = "1.12.1"
         ~~~~~~~~
/home/runner/work/Claude-site-wrapper/Claude-site-wrapper/gradle/libs.versions.toml:4: Warning: A newer version of androidx.webkit:webkit than 1.12.1 is available: 1.18.0 [GradleDependency]
webkit = "1.12.1"
         ~~~~~~~~
/home/runner/work/Claude-site-wrapper/Claude-site-wrapper/gradle/libs.versions.toml:4: Warning: A newer version of androidx.webkit:webkit than 1.12.1 is available: 1.18.0 [GradleDependency]
webkit = "1.12.1"
         ~~~~~~~~
/home/runner/work/Claude-site-wrapper/Claude-site-wrapper/gradle/libs.versions.toml:5: Warning: A newer version of androidx.swiperefreshlayout:swiperefreshlayout than 1.1.0 is available: 1.2.0 [GradleDependency]
swiperefreshlayout = "1.1.0"
                     ~~~~~~~
```
## Gradle outcome
```
> Task :app:mergeDebugJniLibFolders
> Task :app:processDebugManifestForPackage
> Task :app:checkDebugDuplicateClasses
> Task :app:mergeDebugJavaResource
> Task :app:processDebugResources
> Task :app:mergeExtDexDebug

> Task :app:compileDebugJavaWithJavac
Note: Some input files use or override a deprecated API.
Note: Recompile with -Xlint:deprecation for details.

> Task :app:bundleDebugClassesToCompileJar
> Task :app:generateDebugLintReportModel
> Task :app:generateDebugAndroidTestLintModel
> Task :app:generateDebugUnitTestLintModel
> Task :app:dexBuilderDebug
> Task :app:mergeDebugGlobalSynthetics
> Task :app:mergeLibDexDebug
> Task :app:mergeProjectDexDebug
> Task :app:mergeDebugNativeLibs NO-SOURCE
> Task :app:stripDebugDebugSymbols NO-SOURCE
> Task :app:validateSigningDebug
> Task :app:writeDebugAppMetadata
> Task :app:writeDebugSigningConfigVersions
> Task :app:packageDebug
> Task :app:createDebugApkListingFileRedirect
> Task :app:assembleDebug
> Task :app:lintAnalyzeDebugAndroidTest
> Task :app:lintAnalyzeDebugUnitTest
> Task :app:lintAnalyzeDebug

> Task :app:lintReportDebug
Wrote HTML report to file:///home/runner/work/Claude-site-wrapper/Claude-site-wrapper/app/build/reports/lint-results-debug.html

> Task :app:lintDebug
gradle/actions: Writing build results to /home/runner/work/_temp/.gradle-actions/build-results/__run_2-1796772536649.json
[Incubating] Problems report is available at: file:///home/runner/work/Claude-site-wrapper/Claude-site-wrapper/build/reports/problems/problems-report.html

BUILD SUCCESSFUL in 1m 37s
44 actionable tasks: 43 executed, 1 from cache
```
