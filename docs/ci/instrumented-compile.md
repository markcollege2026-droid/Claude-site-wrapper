# Instrumented compile log

Generated 2026-12-08T23:15Z. `compileDebugAndroidTestJavaWithJavac` exit status: 1.

```
BUILD FAILED in 4m 48s
```

## Tail

```
Cause 2: org.gradle.internal.resolve.ModuleVersionResolveException: Could not resolve org.jdom:jdom2:2.0.6.
Caused by: org.gradle.api.resources.ResourceException: Could not get resource 'https://plugins.gradle.org/m2/org/jdom/jdom2/2.0.6/jdom2-2.0.6.pom'.
Caused by: org.gradle.internal.resource.transport.http.HttpErrorStatusCodeException: Could not GET 'https://repo.maven.apache.org/maven2/org/jdom/jdom2/2.0.6/jdom2-2.0.6.pom'. Received status code 429 from server: Too Many Requests
	... 249 more
Cause 51: org.gradle.internal.resolve.ModuleVersionResolveException: Could not resolve commons-codec:commons-codec:1.10.
Required by:
    root project : > com.android.application:com.android.application.gradle.plugin:8.7.3 > com.android.tools.build:gradle:8.7.3 > com.android.tools.build:builder:8.7.3
Cause 1: org.gradle.internal.resolve.ModuleVersionResolveException: Could not resolve commons-codec:commons-codec:1.10.
Caused by: org.gradle.api.resources.ResourceException: Could not get resource 'https://repo.maven.apache.org/maven2/commons-codec/commons-codec/1.10/commons-codec-1.10.pom'.
Caused by: org.gradle.internal.resource.transport.http.HttpErrorStatusCodeException: Could not GET 'https://repo.maven.apache.org/maven2/commons-codec/commons-codec/1.10/commons-codec-1.10.pom'. Received status code 429 from server: Too Many Requests
	... 249 more
Cause 2: org.gradle.internal.resolve.ModuleVersionResolveException: Could not resolve commons-codec:commons-codec:1.10.
Caused by: org.gradle.api.resources.ResourceException: Could not get resource 'https://plugins.gradle.org/m2/commons-codec/commons-codec/1.10/commons-codec-1.10.pom'.
Caused by: org.gradle.internal.resource.transport.http.HttpErrorStatusCodeException: Could not GET 'https://repo.maven.apache.org/maven2/commons-codec/commons-codec/1.10/commons-codec-1.10.pom'. Received status code 429 from server: Too Many Requests
	... 249 more
Cause 52: org.gradle.internal.resolve.ModuleVersionResolveException: Could not resolve com.squareup:javawriter:2.5.0.
Required by:
    root project : > com.android.application:com.android.application.gradle.plugin:8.7.3 > com.android.tools.build:gradle:8.7.3 > com.android.tools.build:builder:8.7.3
Cause 1: org.gradle.internal.resolve.ModuleVersionResolveException: Could not resolve com.squareup:javawriter:2.5.0.
Caused by: org.gradle.api.resources.ResourceException: Could not get resource 'https://repo.maven.apache.org/maven2/com/squareup/javawriter/2.5.0/javawriter-2.5.0.pom'.
Caused by: org.gradle.internal.resource.transport.http.HttpErrorStatusCodeException: Could not GET 'https://repo.maven.apache.org/maven2/com/squareup/javawriter/2.5.0/javawriter-2.5.0.pom'. Received status code 429 from server: Too Many Requests
	... 249 more
Cause 2: org.gradle.internal.resolve.ModuleVersionResolveException: Could not resolve com.squareup:javawriter:2.5.0.
Caused by: org.gradle.api.resources.ResourceException: Could not get resource 'https://plugins.gradle.org/m2/com/squareup/javawriter/2.5.0/javawriter-2.5.0.pom'.
Caused by: org.gradle.internal.resource.transport.http.HttpErrorStatusCodeException: Could not GET 'https://repo.maven.apache.org/maven2/com/squareup/javawriter/2.5.0/javawriter-2.5.0.pom'. Received status code 429 from server: Too Many Requests
	... 249 more
Cause 53: org.gradle.internal.resolve.ModuleVersionResolveException: Could not resolve com.google.code.findbugs:jsr305:3.0.2.
Required by:
    root project : > com.android.application:com.android.application.gradle.plugin:8.7.3 > com.android.tools.build:gradle:8.7.3 > com.android.tools.build:builder:8.7.3 > com.android.tools.build:apkzlib:8.7.3
Cause 1: org.gradle.internal.resolve.ModuleVersionResolveException: Could not resolve com.google.code.findbugs:jsr305:3.0.2.
Caused by: org.gradle.api.resources.ResourceException: Could not get resource 'https://repo.maven.apache.org/maven2/com/google/code/findbugs/jsr305/3.0.2/jsr305-3.0.2.pom'.
Caused by: org.gradle.internal.resource.transport.http.HttpErrorStatusCodeException: Could not GET 'https://repo.maven.apache.org/maven2/com/google/code/findbugs/jsr305/3.0.2/jsr305-3.0.2.pom'. Received status code 429 from server: Too Many Requests
	... 249 more
Cause 2: org.gradle.internal.resolve.ModuleVersionResolveException: Could not resolve com.google.code.findbugs:jsr305:3.0.2.
Caused by: org.gradle.api.resources.ResourceException: Could not get resource 'https://plugins.gradle.org/m2/com/google/code/findbugs/jsr305/3.0.2/jsr305-3.0.2.pom'.
Caused by: org.gradle.internal.resource.transport.http.HttpErrorStatusCodeException: Could not GET 'https://repo.maven.apache.org/maven2/com/google/code/findbugs/jsr305/3.0.2/jsr305-3.0.2.pom'. Received status code 429 from server: Too Many Requests
	... 249 more


BUILD FAILED in 4m 48s
```
