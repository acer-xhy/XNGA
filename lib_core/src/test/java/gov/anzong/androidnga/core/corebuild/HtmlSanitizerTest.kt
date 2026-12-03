package gov.anzong.androidnga.core.corebuild

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HtmlSanitizerTest {

    @Test
    fun removesScriptBlock() {
        val out = HtmlSanitizer.sanitize("<div>a</div><script>alert(1)</script><b>ok</b>")
        assertFalse(out.contains("<script"))
        assertTrue(out.contains("<b>ok</b>"))
    }

    @Test
    fun removesEventHandlerAttributes() {
        val out = HtmlSanitizer.sanitize("<img src='x' onerror=\"alert(1)\">")
        assertFalse(out.contains("onerror"))
        assertTrue(out.contains("src='x'"))
    }

    @Test
    fun neutralizesJavascriptUrl() {
        val out = HtmlSanitizer.sanitize("<a href='javascript:alert(1)'>x</a>")
        assertFalse(out.contains("javascript:"))
        assertTrue(out.contains("href='#'"))
    }

    @Test
    fun keepsNormalPostMarkup() {
        val out = HtmlSanitizer.sanitize("<br/><img src='https://img.nga.cn/a.png'><div style='color:red'>x</div>")
        assertTrue(out.contains("<br/>"))
        assertTrue(out.contains("<img src='https://img.nga.cn/a.png'>"))
        assertTrue(out.contains("<div style='color:red'>x</div>"))
    }

    @Test
    fun removesIframeAndMetaRefresh() {
        val out = HtmlSanitizer.sanitize("<iframe src='https://x'></iframe><meta http-equiv=refresh content='0;url=https://x'>")
        assertFalse(out.contains("<iframe"))
        assertFalse(out.contains("<meta"))
    }
}
