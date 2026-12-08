# Instrumented compile log

Generated 2026-12-08T22:38Z. `compileDebugAndroidTestJavaWithJavac` exit status: 0.

```
BUILD SUCCESSFUL in 1m 45s
```

## Tail

```
Daemon will be stopped at the end of the build 
> Task :app:preBuild UP-TO-DATE
> Task :app:preDebugBuild UP-TO-DATE
> Task :app:generateDebugBuildConfig
> Task :app:javaPreCompileDebug
> Task :app:generateDebugResValues
> Task :app:checkDebugAarMetadata
> Task :app:mapDebugSourceSetPaths
> Task :app:generateDebugResources
> Task :app:packageDebugResources
> Task :app:mergeDebugResources
> Task :app:createDebugCompatibleScreenManifests
> Task :app:extractDeepLinksDebug
> Task :app:parseDebugLocalResources
> Task :app:processDebugMainManifest
> Task :app:processDebugManifest
> Task :app:preDebugAndroidTestBuild SKIPPED
> Task :app:processDebugAndroidTestManifest
> Task :app:processDebugManifestForPackage
> Task :app:generateDebugAndroidTestBuildConfig
> Task :app:javaPreCompileDebugAndroidTest FROM-CACHE
> Task :app:checkDebugAndroidTestAarMetadata
> Task :app:generateDebugAndroidTestResValues FROM-CACHE
> Task :app:mapDebugAndroidTestSourceSetPaths
> Task :app:generateDebugAndroidTestResources
> Task :app:mergeDebugAndroidTestResources
> Task :app:processDebugResources
> Task :app:processDebugAndroidTestResources

> Task :app:compileDebugJavaWithJavac
Note: Some input files use or override a deprecated API.
Note: Recompile with -Xlint:deprecation for details.

> Task :app:bundleDebugClassesToCompileJar
> Task :app:compileDebugAndroidTestJavaWithJavac
gradle/actions: Writing build results to /home/runner/work/_temp/.gradle-actions/build-results/__reactivecircus_android-emulator-runner-1796769408211.json
[Incubating] Problems report is available at: file:///home/runner/work/Claude-site-wrapper/Claude-site-wrapper/build/reports/problems/problems-report.html

BUILD SUCCESSFUL in 1m 45s
27 actionable tasks: 25 executed, 2 from cache
```
