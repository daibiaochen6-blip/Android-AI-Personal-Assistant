package com.personal.aiassistant.websearch

import com.personal.aiassistant.core.websearch.WebUrlCanonicalizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WebUrlCanonicalizerTest {

    @Test
    fun stripsTrackingParamsFragmentAndTrailingSlash() {
        val canonical = WebUrlCanonicalizer.canonicalize(
            "https://WWW.Example.com:443/news/ai/?utm_source=x&b=2&gclid=abc&a=1#top"
        )
        assertEquals("https://example.com/news/ai?a=1&b=2", canonical)
    }

    @Test
    fun keepsNonTrackingParamsSortedAndStripsWww() {
        assertEquals(
            "http://example.org/search?page=2&q=hello%20world",
            WebUrlCanonicalizer.canonicalize("http://www.example.org/search?q=hello%20world&page=2&fbclid=zzz")
        )
    }

    @Test
    fun normalizesGithubRepositoryUrl() {
        assertEquals(
            "https://github.com/aas-ee/open-websearch",
            WebUrlCanonicalizer.canonicalize(
                "https://github.com/Aas-ee/open-webSearch/tree/main/docs?tab=readme#install"
            )
        )
    }

    @Test
    fun rejectsNonHttpSchemesAndGarbage() {
        assertNull(WebUrlCanonicalizer.canonicalize("javascript:alert(1)"))
        assertNull(WebUrlCanonicalizer.canonicalize("ftp://example.com/a"))
        assertNull(WebUrlCanonicalizer.canonicalize("not a url"))
        assertNull(WebUrlCanonicalizer.canonicalize(""))
    }

    @Test
    fun titleSimilarityDetectsNearDuplicates() {
        assertTrue(
            WebUrlCanonicalizer.similarity("Open-WebSearch 项目介绍", "Open-WebSearch 项目介绍！") >= 0.99
        )
        assertTrue(
            WebUrlCanonicalizer.similarity(
                "Open-WebSearch 项目介绍",
                "Open-WebSearch 项目介绍 - 官网"
            ) >= 0.82
        )
        assertFalse(
            WebUrlCanonicalizer.similarity("苹果发布新款手机", "今天北京天气预报") >= 0.5
        )
    }
}
