package app.claudewrapper.locked.policy

/**
 * Strict, deterministic URL canonicalizer shared by every enforcement point.
 *
 * Deliberately does NOT use `android.net.Uri` (lenient; unavailable in plain JVM tests) or
 * `java.net.URI` (rejects valid `%`/`{}` forms yet accepts malformed authorities). Every host must
 * be canonical lowercase ASCII DNS without userinfo, backslashes, percent-escapes, IPv4/IPv6
 * literals, or non-default ports. Non-ASCII / IDN hosts are refused outright because every
 * allowlist entry is ASCII; homographs therefore fail closed rather than being folded by IDNA.
 */
sealed interface ParsedUrl {
    val rawLength: Int

    data class Https internal constructor(
        val scheme: String, // "https" or "wss"
        val host: String,   // canonical lowercase ASCII, single trailing dot removed
        val port: Int,      // always 443
        val path: String,   // starts with '/', never empty; raw percent-triplets validated
        val rawQuery: String?, // null when absent; values are NOT logged by UrlSanitizer
        val hasFragment: Boolean,
        override val rawLength: Int,
        val hasEncodedPathDotOrSeparator: Boolean,
        val hasLiteralDotSegment: Boolean,
    ) : ParsedUrl {
        val origin: String get() = "$scheme://$host"
        val isSecureWeb: Boolean get() = scheme == "https"

        /** Path + query key names only (never values), suitable for diagnostics. */
        fun queryKeyNames(limit: Int = 12): List<String> {
            val q = rawQuery ?: return emptyList()
            if (q.isEmpty()) return emptyList()
            return q.split('&', ';')
                .asSequence()
                .filter { it.isNotEmpty() }
                .map { it.substringBefore('=') }
                .map { percentDecodeLenient(it).lowercase() }
                .filter { it.isNotEmpty() }
                .distinct()
                .sorted() // deterministic diagnostic display independent of query parameter order
                .take(limit)
                .toList()
        }
    }

    data class AboutBlank internal constructor(override val rawLength: Int) : ParsedUrl

    data class Blob internal constructor(
        val innerOrigin: String?, // e.g. "https://claude.ai" when valid https inner URL
        val innerHost: String?,
        val identifier: String,
        val validUuidShape: Boolean,
        override val rawLength: Int,
    ) : ParsedUrl

    data class Data internal constructor(
        val mediaType: String,
        val isBase64: Boolean,
        val declaredLength: Int,
        override val rawLength: Int,
    ) : ParsedUrl

    data class Opaque internal constructor(
        val scheme: String, // javascript, intent, mailto, tel, file, content, http, ws, custom...
        val reason: String,
        override val rawLength: Int,
    ) : ParsedUrl

    data class Invalid internal constructor(
        val reason: String,
        override val rawLength: Int,
    ) : ParsedUrl

    companion object {
        const val MAX_URL_LENGTH = 16_384
        private val SCHEME_RE = Regex("^[a-zA-Z][a-zA-Z0-9+.-]*:")
        private val HOST_LABEL_RE = Regex("^[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?$")
        private val HEX_PAIR_RE = Regex("[0-9a-fA-F]{2}")
        private val UUID_RE = Regex(
            "^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[1-5][0-9a-fA-F]{3}-[89abAB][0-9a-fA-F]{3}-[0-9a-fA-F]{12}$",
        )
        private val HEX32_RE = Regex("^[0-9a-fA-F]{32}$")

        fun parse(input: String?): ParsedUrl {
            if (input == null) return Invalid("null-url", 0)
            val rawLength = input.length
            if (rawLength == 0) return Invalid("empty-url", 0)
            if (rawLength > MAX_URL_LENGTH) return Invalid("url-too-long", rawLength)

            // Exact about:blank is the only inert document bootstrap (F-05).
            if (input.equals("about:blank", ignoreCase = true)) return AboutBlank(rawLength)

            for (c in input) {
                if (c.code <= 0x1F || c.code == 0x7F || c == ' ' || c == '\u00A0') {
                    // Leading/trailing ASCII tab/newline stripped by browsers; anywhere else is suspect.
                    return Invalid("control-or-space-in-url", rawLength)
                }
            }

            val schemeMatch = SCHEME_RE.find(input) ?: return Invalid("missing-scheme", rawLength)
            val scheme = schemeMatch.value.dropLast(1).lowercase()
            val rest = input.substring(schemeMatch.range.last + 1)

            return when (scheme) {
                "https", "wss" -> parseHierarchicalWeb(scheme, rest, rawLength)
                "http", "ws" -> Opaque(scheme, "cleartext-scheme", rawLength)
                "blob" -> parseBlob(rest, rawLength)
                "data" -> parseData(rest, rawLength)
                "about" -> Opaque("about", "non-blank-about", rawLength)
                "javascript", "file", "content", "intent", "filesystem" ->
                    Opaque(scheme, "forbidden-scheme:$scheme", rawLength)
                else -> Opaque(scheme, "non-web-scheme:$scheme", rawLength)
            }
        }

        private fun parseHierarchicalWeb(scheme: String, rest: String, rawLength: Int): ParsedUrl {
            if (!rest.startsWith("//")) return Invalid("authority-required", rawLength)
            val afterSlashes = rest.substring(2)
            val authorityEnd = afterSlashes.indexOfFirst { it == '/' || it == '?' || it == '#' }
            val authority = if (authorityEnd < 0) afterSlashes else afterSlashes.substring(0, authorityEnd)
            val tail = if (authorityEnd < 0) "" else afterSlashes.substring(authorityEnd)

            if (authority.isEmpty()) return Invalid("empty-host", rawLength)
            if ('\\' in authority || '\\' in tail) return Invalid("backslash-forbidden", rawLength)
            if ('@' in authority) return Invalid("userinfo-forbidden", rawLength)
            if ('[' in authority || ']' in authority) return Invalid("ip-literal-forbidden", rawLength)
            if ('%' in authority) return Invalid("percent-in-host-forbidden", rawLength)

            val colonIdx = authority.lastIndexOf(':')
            val hostPart: String
            if (colonIdx >= 0) {
                hostPart = authority.substring(0, colonIdx)
                val portPart = authority.substring(colonIdx + 1)
                if (portPart.isEmpty() || portPart.any { it !in '0'..'9' }) {
                    return Invalid("malformed-port", rawLength)
                }
                val port = portPart.toIntOrNull() ?: return Invalid("malformed-port", rawLength)
                if (port != 443) return Invalid("non-default-port", rawLength)
            } else {
                hostPart = authority
            }

            val host = canonicalAsciiHost(hostPart) ?: return Invalid("non-canonical-host", rawLength)

            val fragmentIdx = tail.indexOf('#')
            val withoutFragment = if (fragmentIdx >= 0) tail.substring(0, fragmentIdx) else tail
            val queryIdx = withoutFragment.indexOf('?')
            val rawPath = if (queryIdx >= 0) withoutFragment.substring(0, queryIdx) else withoutFragment
            val rawQuery = if (queryIdx >= 0) withoutFragment.substring(queryIdx + 1) else null
            val path = rawPath.ifEmpty { "/" }
            if (!path.startsWith('/')) return Invalid("malformed-path", rawLength)

            var hasEncodedDotOrSep = false
            var i = 0
            while (i < path.length) {
                val c = path[i]
                if (c.code > 0x7E) return Invalid("non-ascii-path", rawLength)
                if (c == '%') {
                    if (i + 2 >= path.length) return Invalid("bad-percent-escape", rawLength)
                    val hex = path.substring(i + 1, i + 3)
                    if (!HEX_PAIR_RE.matches(hex)) return Invalid("bad-percent-escape", rawLength)
                    val byte = hex.toInt(16)
                    if (byte == 0x2E || byte == 0x2F || byte == 0x5C || byte < 0x20 || byte == 0x7F) {
                        hasEncodedDotOrSep = true
                    }
                    i += 3
                    continue
                }
                i++
            }
            val hasLiteralDot = path.split('/').any { it == "." || it == ".." }

            return Https(
                scheme = scheme,
                host = host,
                port = 443,
                path = path,
                rawQuery = rawQuery,
                hasFragment = fragmentIdx >= 0,
                rawLength = rawLength,
                hasEncodedPathDotOrSeparator = hasEncodedDotOrSep,
                hasLiteralDotSegment = hasLiteralDot,
            )
        }

        /**
         * Lowercases ASCII, strips at most one DNS root dot, rejects IPv4-like / numeric TLDs,
         * empty labels, leading/trailing hyphens, non-ASCII (IDN homographs), and trailing `..`.
         */
        fun canonicalAsciiHost(rawHost: String): String? {
            if (rawHost.isEmpty() || rawHost.length > 253) return null
            if (rawHost.any { it.code > 0x7E }) return null
            var h = rawHost.lowercase()
            if (h.endsWith(".")) h = h.dropLast(1)
            if (h.isEmpty() || h.length > 253 || h.endsWith(".")) return null
            val labels = h.split('.')
            if (labels.size < 2) return null
            if (labels.any { !HOST_LABEL_RE.matches(it) }) return null
            val tld = labels.last()
            if (tld.none { it in 'a'..'z' }) return null // blocks 127.0.0.1, 0x7f.1, decimal IPs
            if (tld.all { it in '0'..'9' || it in 'a'..'f' } && labels.all { it.all { c -> c.isDigit() } || it.startsWith("0x") }) {
                return null
            }
            return h
        }

        private fun parseBlob(rest: String, rawLength: Int): ParsedUrl {
            if (rest.length > 512 || rest.contains('?') || rest.contains('#')) {
                return Blob(null, null, "", false, rawLength)
            }
            val slash = rest.lastIndexOf('/')
            if (slash <= 0) return Blob(null, null, "", false, rawLength)
            val originPart = rest.substring(0, slash)
            val id = rest.substring(slash + 1)
            val inner = parse(originPart) as? Https
            val valid = inner != null && inner.scheme == "https" && inner.path == "/" && inner.rawQuery == null &&
                !inner.hasFragment && (UUID_RE.matches(id) || HEX32_RE.matches(id))
            return Blob(
                innerOrigin = inner?.origin,
                innerHost = inner?.host,
                identifier = id,
                validUuidShape = valid,
                rawLength = rawLength,
            )
        }

        private fun parseData(rest: String, rawLength: Int): ParsedUrl {
            val comma = rest.indexOf(',')
            if (comma < 0) return Data("", false, rawLength, rawLength)
            val header = rest.substring(0, comma).lowercase()
            val parts = header.split(';')
            val media = parts.firstOrNull()?.takeIf { it.contains('/') } ?: "text/plain"
            val b64 = parts.drop(1).any { it == "base64" }
            return Data(media, b64, rest.length - comma - 1, rawLength)
        }

        internal fun percentDecodeLenient(value: String, maxDepth: Int = 2): String {
            var cur = value
            repeat(maxDepth) {
                val out = StringBuilder(cur.length)
                var i = 0
                var changed = false
                while (i < cur.length) {
                    val c = cur[i]
                    if ((c == '%' && i + 2 < cur.length) && HEX_PAIR_RE.matches(cur.substring(i + 1, i + 3))) {
                        val b = cur.substring(i + 1, i + 3).toInt(16)
                        out.append(b.toChar())
                        changed = true
                        i += 3
                    } else if (c == '+') {
                        out.append(' ')
                        i++
                    } else {
                        out.append(c)
                        i++
                    }
                }
                if (!changed) return out.toString()
                cur = out.toString()
            }
            return cur
        }
    }
}
