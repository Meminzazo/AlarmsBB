package com.meminzazo.alarmsbb

import com.meminzazo.alarmsbb.domain.model.Release
import org.junit.Assert.*
import org.junit.Test

class ReleaseTest {
    private val url = "https://github.com/Meminzazo/AlarmsBB/releases/download/v1.1/AlarmsBB-v1.1.apk"

    @Test fun versionOrderUsesNumericComponents() {
        assertTrue(Release.newer("v1.10", "1.9.8"))
        assertTrue(Release.newer("1.1.1", "1.1"))
        assertFalse(Release.newer("v1.0.0", "1.0"))
        assertFalse(Release.newer("v1.9", "2.0"))
    }

    @Test fun onlyStableTags() {
        listOf("latest", "v1.0-beta", "1.2.3.4", "v1.2/other").forEach {
            assertThrows(IllegalArgumentException::class.java) { Release.version(it) }
        }
    }

    @Test fun assetMustMatchRepositoryAndTag() {
        assertTrue(Release.validApk(url, "v1.1", 100, null))
        assertFalse(Release.validApk(url, "v1.2", 100, null))
        assertFalse(Release.validApk(url.replace("Meminzazo", "Other"), "v1.1", 100, null))
        assertFalse(Release.validApk(url.replace(".apk", ".zip"), "v1.1", 100, null))
    }

    @Test fun validatesDigestAndSizeBounds() {
        assertTrue(Release.validApk(url, "v1.1", Release.MAX_BYTES, "sha256:" + "ab".repeat(32)))
        assertFalse(Release.validApk(url, "v1.1", 1, "sha256:ab"))
        assertFalse(Release.validApk(url, "v1.1", 0, null))
        assertFalse(Release.validApk(url, "v1.1", Release.MAX_BYTES + 1, null))
    }

    @Test fun onlyHttpsAndKnownReleaseHosts() {
        assertTrue(Release.trustedDownload("https://release-assets.githubusercontent.com/path?x=1"))
        assertFalse(Release.trustedDownload("http://github.com/path"))
        assertFalse(Release.trustedDownload("https://github.com.example.org/path"))
        assertFalse(Release.trustedDownload("https://example.org@github.com/path"))
    }
}
