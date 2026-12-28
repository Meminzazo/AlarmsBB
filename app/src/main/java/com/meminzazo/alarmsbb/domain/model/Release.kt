package com.meminzazo.alarmsbb.domain.model

import java.net.URI

internal data class Release(val tag: String, val notes: String, val url: String, val size: Long, val digest: String?) {
    companion object {
        const val REPO = "Meminzazo/AlarmsBB"
        const val MAX_BYTES = 180L * 1024 * 1024
        private val pattern = Regex("""[vV]?(\d{1,8})\.(\d{1,8})(?:\.(\d{1,8}))?""")

        fun version(value: String): List<Int> {
            val match = requireNotNull(pattern.matchEntire(value)) { "Versión no admitida" }
            return match.groupValues.drop(1).map { it.toIntOrNull() ?: 0 }
        }

        fun newer(tag: String, current: String): Boolean = version(tag).zip(version(current))
            .firstOrNull { (a,b) -> a != b }?.let { (a,b) -> a > b } ?: false

        fun trustedDownload(url: String): Boolean {
            val uri = runCatching { URI(url) }.getOrNull() ?: return false
            return uri.scheme == "https" && uri.rawAuthority in setOf(
                "github.com", "release-assets.githubusercontent.com",
                "objects.githubusercontent.com", "github-releases.githubusercontent.com"
            ) && uri.fragment == null
        }

        fun validApk(url: String, tag: String, size: Long, digest: String?): Boolean {
            val prefix = "https://github.com/$REPO/releases/download/$tag/"
            return size in 1..MAX_BYTES && pattern.matches(tag) && trustedDownload(url) &&
                url.startsWith(prefix) && Regex("""[A-Za-z0-9_.+-]+\.apk""", RegexOption.IGNORE_CASE)
                    .matches(url.removePrefix(prefix)) &&
                (digest == null || Regex("sha256:[a-fA-F0-9]{64}").matches(digest))
        }
    }
}
