package app.claudewrapper.locked.policy

import java.io.File

/** Locates the repository checkout whether Gradle runs tests from `:app/` or the root directory. */
internal object RepoLocator {
    val root: File by lazy {
        val env = System.getenv("GITHUB_WORKSPACE")?.takeIf { it.isNotBlank() }?.let(::File)
        if (env != null && File(env, "app/src/main/AndroidManifest.xml").isFile) return@lazy env.canonicalFile
        var cur: File? = File(System.getProperty("user.dir") ?: ".").canonicalFile
        while (cur != null) {
            if (File(cur, "settings.gradle.kts").isFile && File(cur, "app/src/main/AndroidManifest.xml").isFile) {
                return@lazy cur
            }
            cur = cur.parentFile
        }
        error("Could not locate repository root from ${File(".").absolutePath}")
    }

    fun file(rel: String): File = File(root, rel)
}
