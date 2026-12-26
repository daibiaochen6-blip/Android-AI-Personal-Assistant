package com.personal.aiassistant.websearch

import com.personal.aiassistant.core.websearch.PublicUrlGuard
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PublicUrlGuardTest {

    @Test
    fun allowsPublicHttpAndHttpsUrls() {
        assertTrue(PublicUrlGuard.isAllowed("https://example.com/article"))
        assertTrue(PublicUrlGuard.isAllowed("http://news.baidu.com/s?wd=ai"))
        assertTrue(PublicUrlGuard.isAllowed("https://github.com/aas-ee/open-webSearch"))
        assertTrue(PublicUrlGuard.isAllowed("https://8.8.8.8/"))
    }

    @Test
    fun rejectsDangerousSchemes() {
        assertFalse(PublicUrlGuard.isAllowed("file:///etc/hosts"))
        assertFalse(PublicUrlGuard.isAllowed("javascript:alert(1)"))
        assertFalse(PublicUrlGuard.isAllowed("content://com.example/secret"))
        assertFalse(PublicUrlGuard.isAllowed("ftp://example.com/file"))
        assertFalse(PublicUrlGuard.isAllowed(""))
    }

    @Test
    fun rejectsLoopbackPrivateAndLinkLocalAddresses() {
        listOf(
            "http://127.0.0.1:3210/status",
            "http://127.1.2.3/",
            "http://10.0.0.5/",
            "http://172.16.1.1/",
            "http://172.31.255.255/",
            "http://192.168.1.1/",
            "http://169.254.169.254/latest/meta-data",
            "http://0.0.0.0/",
            "http://100.64.0.1/",
            "http://[::1]/",
            "http://[fc00::1]/",
            "http://[fe80::1]/",
            "http://[::ffff:127.0.0.1]/",
            "http://localhost:8080/",
            "http://api.localhost/",
            "http://printer.local/",
            "http://metadata.google.internal/",
            "http://224.0.0.1/"
        ).forEach { url ->
            assertFalse("should reject $url", PublicUrlGuard.isAllowed(url))
        }
    }

    @Test
    fun rejectsCredentialsInUrl() {
        assertFalse(PublicUrlGuard.isAllowed("https://user:pass@example.com/"))
    }
}
