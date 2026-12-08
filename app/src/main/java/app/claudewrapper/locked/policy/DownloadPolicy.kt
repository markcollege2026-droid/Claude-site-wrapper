package app.claudewrapper.locked.policy

/**
 * Download admission & size-cap policy (F-10). Pure decisions; I/O runs off the main thread and
 * writes through MediaStore.Downloads / SAF, re-validating every HTTPS redirect hop with UrlPolicy.
 */
class DownloadPolicy(
    private val policy: UrlPolicy,
    val maxHttpsBytes: Long = 64L * 1024 * 1024,
    val maxDataUrlChars: Int = 2_800_000, // ~2 MiB base64 payload ceiling
    val maxBlobBytes: Long = 32L * 1024 * 1024,
    val blobChunkBytes: Int = 64 * 1024,
) {
    sealed interface Decision {
        val reason: String

        data class HttpsAllowed(val url: String, val maxBytes: Long) : Decision {
            override val reason: String get() = "ALLOW:https-download"
        }

        data class DataAllowed(val mediaType: String, val maxChars: Int) : Decision {
            override val reason: String get() = "ALLOW:small-data-download"
        }

        data class BlobAllowed(val maxBytes: Long, val chunkBytes: Int) : Decision {
            override val reason: String get() = "ALLOW:first-party-blob-chunked"
        }

        data class Denied(override val reason: String, val safeUrl: String) : Decision
    }

    fun evaluateStart(rawUrl: String?, sourcePageUrl: String?, contentLength: Long?, mimeType: String?): Decision {
        val source = ParsedUrl.parse(sourcePageUrl)
        val sourceVerified = source is ParsedUrl.Https && policy.evaluatePrimaryDocument(sourcePageUrl).allowed
        if (!sourceVerified) return Decision.Denied("DENY:download-source-not-verified-primary", UrlSanitizer.forDisplay(rawUrl))

        return when (val target = ParsedUrl.parse(rawUrl)) {
            is ParsedUrl.Https -> {
                val d = policy.evaluate(rawUrl, Surface.SUBRESOURCE)
                if (d.denied) return Decision.Denied("DENY:download-${d.reason}", d.safeUrl)
                if (contentLength != null && contentLength > maxHttpsBytes) {
                    return Decision.Denied("DENY:download-over-size-cap", d.safeUrl)
                }
                Decision.HttpsAllowed(ExternalRouteDecider.canonicalHttps(target), maxHttpsBytes)
            }
            is ParsedUrl.Data -> {
                val media = target.mediaType
                if (media !in SAFE_DATA_DOWNLOAD_MIMES || !target.isBase64) {
                    return Decision.Denied("DENY:data-download-media-or-encoding", UrlSanitizer.forDisplay(rawUrl))
                }
                if (target.declaredLength <= 0 || target.declaredLength > maxDataUrlChars) {
                    return Decision.Denied("DENY:data-download-over-size-cap", UrlSanitizer.forDisplay(rawUrl))
                }
                Decision.DataAllowed(media, maxDataUrlChars)
            }
            is ParsedUrl.Blob -> {
                val sourceHost = (source as ParsedUrl.Https).host
                if (!target.validUuidShape || target.innerHost != sourceHost || !policy.isFirstPartyAppHost(sourceHost)) {
                    return Decision.Denied("DENY:blob-download-origin-mismatch", UrlSanitizer.forDisplay(rawUrl))
                }
                Decision.BlobAllowed(maxBlobBytes, blobChunkBytes)
            }
            else -> Decision.Denied("DENY:download-scheme-forbidden", UrlSanitizer.forDisplay(rawUrl))
        }
    }

    /** Every 3xx Location hop must still be an allowlisted HTTPS SUBRESOURCE URL. */
    fun evaluateRedirectHop(location: String?, currentUrl: String): Decision {
        if (location.isNullOrBlank()) return Decision.Denied("DENY:empty-redirect-location", UrlSanitizer.forDisplay(currentUrl))
        val resolved = resolveRelative(currentUrl, location)
            ?: return Decision.Denied("DENY:unresolvable-redirect", UrlSanitizer.forDisplay(location))
        val d = policy.evaluate(resolved, Surface.SUBRESOURCE)
        if (d.denied) return Decision.Denied("DENY:redirect-${d.reason}", d.safeUrl)
        return Decision.HttpsAllowed(ExternalRouteDecider.canonicalHttps(ParsedUrl.parse(resolved) as ParsedUrl.Https), maxHttpsBytes)
    }

    /** True only for non-empty MIME types that are not active document/script/XML content. */
    fun isAllowedDownloadMime(mimeType: String?): Boolean {
        val m = mimeType?.substringBefore(';')?.trim().orEmpty()
        return m.isNotEmpty() && m.lowercase() !in ACTIVE_DOWNLOAD_MIMES
    }

    companion object {
        private val SAFE_DATA_DOWNLOAD_MIMES = setOf(
            "text/plain", "text/markdown", "text/csv", "application/json",
            "image/png", "image/jpeg", "image/webp",
        )
        private val ACTIVE_DOWNLOAD_MIMES = setOf(
            "text/html", "application/xhtml+xml", "image/svg+xml",
            "application/javascript", "text/javascript", "application/xml", "text/xml",
        )

        internal fun resolveRelative(base: String, location: String): String? {
            val b = ParsedUrl.parse(base) as? ParsedUrl.Https ?: return null
            if (location.startsWith("//")) return "https:$location"
            if (Regex("^[a-zA-Z][a-zA-Z0-9+.-]*:").containsMatchIn(location)) return location
            if (location.startsWith('/')) return "https://${b.host}$location"
            val dir = b.path.substringBeforeLast('/', "")
            return "https://${b.host}$dir/$location"
        }
    }
}
