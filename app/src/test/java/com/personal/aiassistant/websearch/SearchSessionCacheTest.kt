package com.personal.aiassistant.websearch

import com.personal.aiassistant.core.websearch.SearchSessionCache
import com.personal.aiassistant.core.websearch.SessionSource
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchSessionCacheTest {

    @Test
    fun assignsStableKeysReusesCanonicalUrlsAndExpires() = runBlocking {
        var fakeNow = 1_000L
        val cache = SearchSessionCache(ttlMillis = 10_000L, now = { fakeNow })

        val first = cache.register(
            1L,
            listOf(
                SessionSource(url = "https://example.com/a", canonicalUrl = "https://example.com/a", title = "A"),
                SessionSource(url = "https://example.com/b", canonicalUrl = "https://example.com/b", title = "B")
            )
        )
        assertEquals(listOf("S1", "S2"), first.map { it.sourceKey })

        val updated = cache.register(
            1L,
            listOf(
                SessionSource(url = "https://example.com/a2", canonicalUrl = "https://example.com/a", title = "A2")
            )
        )
        assertEquals("S1", updated.single().sourceKey)
        assertEquals("A2", updated.single().title)

        val third = cache.register(
            1L,
            listOf(SessionSource(url = "https://example.com/c", canonicalUrl = "https://example.com/c", title = "C"))
        )
        assertEquals("S3", third.single().sourceKey)

        val fetched = cache.register(
            1L,
            listOf(
                SessionSource(
                    url = "https://example.com/a",
                    canonicalUrl = "https://example.com/a",
                    title = "A",
                    fetchedAt = 123L,
                    contentExcerpt = "body",
                    contentHash = "hash",
                    truncated = true
                )
            )
        )
        assertEquals("S1", fetched.single().sourceKey)
        assertEquals("body", fetched.single().contentExcerpt)
        assertEquals(123L, fetched.single().fetchedAt)
        assertTrue(fetched.single().truncated)
        assertEquals(listOf("S1", "S2", "S3"), cache.snapshot(1L).map { it.sourceKey })

        fakeNow += 20_000L
        assertTrue(cache.snapshot(1L).isEmpty())

        val reset = cache.register(
            1L,
            listOf(SessionSource(url = "https://example.com/z", canonicalUrl = "https://example.com/z", title = "Z"))
        )
        assertEquals("S1", reset.single().sourceKey)
    }

    @Test
    fun conversationsAreIsolated() = runBlocking {
        val cache = SearchSessionCache(now = { 5_000L })
        val a = cache.register(
            1L,
            listOf(SessionSource(url = "https://example.com/a", canonicalUrl = "https://example.com/a", title = "A"))
        )
        val b = cache.register(
            2L,
            listOf(SessionSource(url = "https://example.com/b", canonicalUrl = "https://example.com/b", title = "B"))
        )
        assertEquals("S1", a.single().sourceKey)
        assertEquals("S1", b.single().sourceKey)
        cache.clear(1L)
        assertTrue(cache.snapshot(1L).isEmpty())
        assertEquals(1, cache.snapshot(2L).size)
    }
}
