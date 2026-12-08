# Building the APKs offline (no Gradle, no network)

The shipped files in `dist/` were produced by `scripts/build-apks.sh`, which chains five tools.
Nothing in the pipeline reaches the network; every tool is a file on disk with a fixed path.

## Toolchain layout

Everything lives outside the repository under `/home/user/toolchain` (override with `$TOOLCHAIN`):

| tool | path | role |
| --- | --- | --- |
| aapt2 | `tools/bin/x64/linux/aapt2` | compile `res/`, link `resources.arsc` + binary manifest, generate `R.java` |
| ECJ | `aspectj/lib/aspectj/lib/aspectjtools.jar` | Java compiler (shaded Eclipse batch compiler, entry point `org.aspectj.org.eclipse.jdt.internal.compiler.batch.Main`) |
| android.jar | `android-platforms/android-35/android.jar` | compile-time API surface (`-bootclasspath`) |
| d8 | `jce/compiler-d8/libs/d8.jar` | dexer (`com.android.tools.r8.D8`), class-file ceiling **52 (Java 8)** - it rejects v61 |
| JDK | `jdk/jdk4py/java-runtime` | JRE 17: runs everything, provides `keytool` |
| apksigner | `signer/package/lib/apksigner.jar` | v2/v3 signing and verification |

Java 8 language level is a hard constraint **for this offline path**: `-source 8 -target 8` keeps
the class files dexable by the old d8. The Gradle/CI path compiles at Java 17 (the androidTest
sources use text blocks) with AGP's own, newer d8 - the two paths do not share class files.

## Pipeline (per variant)

1. **Manifest** - copy `app/src/main/AndroidManifest.xml`, inject the `package` attribute (AGP
   normally supplies it from `namespace`) and, for the debug variant, `android:debuggable="true"`.
2. **Resources** - `aapt2 compile --dir res` then `aapt2 link ... --java gen` produces `base.apk`
   (manifest + `resources.arsc` + resources) and `R.java`.
3. **BuildConfig** - written into `gen/` (`DEBUG` differs per variant); AGP synthesises this in the
   Gradle path via the `buildConfig` feature.
4. **Compile** - two ECJ passes: generated sources first, then `app/src/main/java`, against
   `android.jar`, with a `java.lang.invoke.LambdaMetafactory`/`SerializedLambda` pair extracted
   from the bundled JDK8 `rt.jar` on the classpath (android.jar's public stubs omit them, but
   ECJ needs them to resolve lambda metafactory references). Output: ~79 classes.
5. **Dex** - `D8 --min-api 24 --lib android-21/android.jar`. Two quirks are encoded in the script:
   * this D8 build crashes reading `java/lang/Boolean.class` out of the API-35 stub jar
     (`--lib` NPE); API 21 works and produces an identical class set for this code base;
   * `dist/` APKs are therefore not byte-reproducible across d8 versions - verify with
     `apksigner verify`, not with hashes.
6. **Package** - `zip -j base.apk classes.dex`.
7. **Sign** - `apksigner sign --ks keystore/claude-webview-debug.keystore` (passwords: `android`,
   alias `androiddebugkey`) and `apksigner verify`. **Both variants use this one committed key**,
   so updates always install over previous builds.

## The ECJ patch

The stock `aspectjtools.jar` crashes with `ConcurrentModificationException` in
`CompilationResult.materializeProblems()`: it iterates the scheduled-problem list while a task
appends to it (any batch where problems schedule further problems - e.g. all of junit - hits it).
`docs`-level fix used by this repo: recompile `CompilationResult.java` from
[eclipse-aspectj/eclipse.jdt.core](https://github.com/eclipse-aspectj/eclipse.jdt.core) with the
iteration over a snapshot, and swap the three class files into a copy of the jar
(`/tmp/build/aspectjtools-patched.jar`). The script prefers that copy and falls back to the stock
jar. `java -Djdt.compiler.useSingleThread=true` is also set for determinism.

## Running the JVM test suite

```bash
# hamcrest comes from the junit4 source tarball (lib/hamcrest-core-1.3.jar);
# junit-4.13.2 itself was compiled from the junit-team/junit4 r4.13.2 sources with the same ECJ.
java -cp junit-classes:hamcrest-core-1.3.jar:app-classes:test-classes \
  org.junit.runner.JUnitCore $(cat test-classes.txt)
```

`src/androidTest` (emulator suites) is not part of this offline path - it runs under Gradle in CI
(`.github/workflows/android.yml`).

## Gradle path

Unchanged from the original wrapper: `./gradlew :app:assembleDebug :app:assembleRelease` with AGP
8.7.3, `compileSdk 35`, signing from `keystore/claude-webview-debug.keystore` for **both** build
types. CI adds the emulator suites and attaches the APKs to releases.
