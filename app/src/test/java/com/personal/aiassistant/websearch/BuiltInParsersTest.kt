package com.personal.aiassistant.websearch

import com.personal.aiassistant.core.websearch.BuiltInParsers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BuiltInParsersTest {

    @Test
    fun parseBingRssReturnsOrderedHitsAndCleansHtmlSnippet() {
        val xml = """
            <?xml version="1.0" encoding="utf-8" ?>
            <rss version="2.0"><channel><title>必应：AI</title>
              <item>
                <title>DeepSeek 发布 V4</title>
                <link>https://example.com/news?a=1</link>
                <description>DeepSeek 发布 &lt;b&gt;V4&lt;/b&gt; 模型</description>
              </item>
              <item>
                <title>Second &amp; More</title>
                <link>https://www.example.org/b</link>
                <description>Desc two</description>
              </item>
            </channel></rss>
        """.trimIndent()

        val limited = BuiltInParsers.parseBingRss(xml, 1)
        assertEquals(1, limited.size)
        assertEquals("DeepSeek 发布 V4", limited[0].title)
        assertEquals("https://example.com/news?a=1", limited[0].url)
        assertEquals("DeepSeek 发布 V4 模型", limited[0].snippet)
        assertEquals("example.com", limited[0].source)
        assertEquals("bing", limited[0].engine)
        assertEquals(1, limited[0].rank)

        val all = BuiltInParsers.parseBingRss(xml, 5)
        assertEquals(2, all.size)
        assertEquals("Second & More", all[1].title)
        assertEquals("example.org", all[1].source)
        assertEquals(2, all[1].rank)
    }

    @Test
    fun parseDuckDuckGoHtmlDecodesRedirectLinks() {
        val html = """
            <html><body>
              <div class="result results_links">
                <a class="result__a" href="//duckduckgo.com/l/?uddg=https%3A%2F%2Fexample.com%2Fpost%3Fx%3D1&rut=abc">Example Post</a>
                <a class="result__snippet">Snippet text</a>
              </div>
              <div class="result results_links">
                <a class="result__a" href="https://direct.example.org/page">Direct</a>
                <div class="result__snippet">Second snippet</div>
              </div>
            </body></html>
        """.trimIndent()

        val hits = BuiltInParsers.parseDuckDuckGoHtml(html, 5)
        assertEquals(2, hits.size)
        assertEquals("Example Post", hits[0].title)
        assertEquals("https://example.com/post?x=1", hits[0].url)
        assertEquals("Snippet text", hits[0].snippet)
        assertEquals("example.com", hits[0].source)
        assertEquals("duckduckgo", hits[0].engine)
        assertEquals(1, hits[0].rank)
        assertEquals("https://direct.example.org/page", hits[1].url)
        assertEquals(2, hits[1].rank)

        assertEquals(
            "https://example.com/post?x=1",
            BuiltInParsers.resolveDuckDuckGoLink("//duckduckgo.com/l/?uddg=https%3A%2F%2Fexample.com%2Fpost%3Fx%3D1&rut=abc")
        )
        assertEquals(
            "https://example.org/a",
            BuiltInParsers.resolveDuckDuckGoLink("/l/?uddg=https%3A%2F%2Fexample.org%2Fa")
        )
    }

    @Test
    fun extractHtmlPrefersArticleAndRemovesChromeAndScripts() {
        val html = """
            <html><head>
              <title>页面标题</title>
              <meta property="og:title" content="OG 标题">
              <meta property="og:site_name" content="示例站点">
              <script>console.log("script text")</script>
              <style>.x { color: red; }</style>
            </head><body>
              <nav>首页 导航栏 登录</nav>
              <header>页头内容</header>
              <article>
                <h1>文章主标题</h1>
                <p>第一段正文内容，这里故意写长一些，用来超过八十个字符的阈值，确保正文容器会被识别为最佳候选内容。</p>
                <p>第二段正文内容，继续补充一些文字，让文章整体看起来更加完整，包含足够多的可读信息。</p>
                <div style="display:none">隐藏内容不应该出现</div>
                <br>
                <p>第三段结束。</p>
              </article>
              <footer>页脚版权信息</footer>
              <aside>侧边栏推荐</aside>
            </body></html>
        """.trimIndent()
        val page = BuiltInParsers.extractHtml(html, "https://example.com/post")
        assertEquals("OG 标题", page.title)
        assertEquals("示例站点", page.siteName)
        assertTrue(page.content.contains("文章主标题"))
        assertTrue(page.content.contains("第一段正文内容"))
        assertTrue(page.content.contains("第二段正文内容"))
        assertTrue(page.content.contains("第三段结束。"))
        assertTrue(page.content.contains("\n"))
        assertFalse(page.content.contains("导航栏"))
        assertFalse(page.content.contains("页头内容"))
        assertFalse(page.content.contains("页脚版权信息"))
        assertFalse(page.content.contains("侧边栏推荐"))
        assertFalse(page.content.contains("console.log"))
        assertFalse(page.content.contains("隐藏内容"))
    }

    @Test
    fun extractHtmlFallsBackToBodyWhenNoSemanticContainerMatches() {
        val html = """
            <html><head><title>小页面</title></head>
            <body><div>一段很短但可见的正文，用来测试没有 article 标签时也能提取正文并清理标题。</div></body></html>
        """.trimIndent()
        val page = BuiltInParsers.extractHtml(html, "https://example.com/short")
        assertEquals("小页面", page.title)
        assertEquals("example.com", page.siteName)
        assertTrue(page.content.contains("一段很短但可见的正文"))
    }
}
