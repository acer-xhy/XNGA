package com.client.androidnga.core.parse

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 「明确拒绝」判定的表驱动测试。
 *
 * 核心契约：只有拿得出结构证据才终止取数链路；数据页里出现什么词都不算。
 * 真实页面素材用 `lib_core/src/test/resources/fixtures/thread/48033369/read.html`。
 */
class ErrorClassifierTest {

    private fun readFixture(path: String): String =
        javaClass.getResourceAsStream(path)!!.readBytes().toString(Charsets.UTF_8)

    @Test
    fun emptyResponseIsNotExplicit() {
        assertNull(ErrorClassifier.classify(null, false))
        assertNull(ErrorClassifier.classify("", false))
        assertNull(ErrorClassifier.classify("", true))
    }

    /** 真实帖页：正文、签名里写了「未登录」「无此页」也不能判成错误 */
    @Test
    fun realPageWithKeywordsInContentStillFallsBack() {
        val page = readFixture("/fixtures/thread/48033369/read.html")
        assertTrue("素材必须带楼层标记，否则这条用例没有意义", page.contains("post1strow"))
        assertNull(ErrorClassifier.classify(page, true))

        val polluted = page.replace("postcontent", "未登录也能看图吗？无此页是什么 postcontent")
        assertNull(ErrorClassifier.classify(polluted, true))
    }

    /** JSON 截断体里含关键词：没有 __MESSAGE，只能算截断 */
    @Test
    fun truncatedJsonWithKeywordFallsBack() {
        val truncated = "{\"data\":{\"__T\":[{\"subject\":\"未登录也能看图吗\"},{\"content\":\"无此页\"}"
        assertNull(ErrorClassifier.classify(truncated, false))
    }

    @Test
    fun jsonMessageNeedsLogin() {
        val rejection = ErrorClassifier.classify(
            "{\"data\":{\"__MESSAGE\":{\"1\":\"请先登录后再搜索<br/>\"}}}", false
        )
        assertEquals(ErrorKind.NEED_LOGIN, rejection?.kind)
        assertEquals("请先登录后再搜索", rejection?.serverText)
    }

    @Test
    fun scriptStoreMessageNotFound() {
        val body = "window.script_muti_get_var_store={\"data\":{\"__MESSAGE\":{\"1\":\"帖子不存在或已被删除\"}}}"
        val rejection = ErrorClassifier.classify(body, true)
        assertEquals(ErrorKind.NOT_FOUND, rejection?.kind)
        assertEquals("帖子不存在或已被删除", rejection?.serverText)
    }

    @Test
    fun shortHtmlPermissionPage() {
        val rejection = ErrorClassifier.classify(
            "<html><body><div class='tip'>你没有权限访问该版面</div></body></html>", true
        )
        assertEquals(ErrorKind.NO_PERMISSION, rejection?.kind)
        assertEquals("你没有权限访问该版面", rejection?.serverText)
    }

    @Test
    fun shortHtmlLastPage() {
        val rejection = ErrorClassifier.classify("<html><body>无此页</body></html>", true)
        assertEquals(ErrorKind.LAST_PAGE, rejection?.kind)
    }

    @Test
    fun shortPlainTextLogin() {
        assertEquals(ErrorKind.NEED_LOGIN, ErrorClassifier.classify("未登录", true)?.kind)
    }

    /** 大页面又没有楼层标记：按模板变化处理，继续换通道，不拿它当错误页 */
    @Test
    fun largeBrokenPageFallsBack() {
        val big = "<html><body><div>" + "版面结构变了".repeat(800) + "未登录</div></body></html>"
        assertTrue(big.length > ErrorClassifier.SHORT_PAGE_LIMIT)
        assertNull(ErrorClassifier.classify(big, true))
    }

    /** __MESSAGE 有内容但认不出类别：仍属服务端明确说明，可以用原文提示 */
    @Test
    fun unknownMessageIsStillExplicit() {
        val rejection = ErrorClassifier.classify("{\"data\":{\"__MESSAGE\":{\"1\":\"该操作不被允许\"}}}", false)
        assertEquals(ErrorKind.SERVER_MESSAGE, rejection?.kind)
        assertEquals("该操作不被允许", rejection?.serverText)
    }

    @Test
    fun jsonWithoutMessageFallsBack() {
        assertNull(ErrorClassifier.classify("{}", false))
        assertNull(ErrorClassifier.classify("{\"data\":{}}", false))
    }

    /**
     * 模拟器实测抓到的真实响应（tid 不存在时服务端仍回 200）：
     * `{"error":{"0":"2048:找不到主题",...},"data":{"__MESSAGE":{"1":"找不到主题"}},"encode":"gbk"}`。
     */
    @Test
    fun realMissingTopicEnvelopeIsNotFound() {
        val body = "{\"error\":{\"0\":\"2048:找不到主题\",\"1\":\"\",\"2\":\"\"}," +
            "\"data\":{\"__MESSAGE\":{\"0\":2048,\"1\":\"找不到主题\",\"3\":200}},\"encode\":\"gbk\",\"time\":1796439224}"
        val rejection = ErrorClassifier.classify(body, false)
        assertEquals(ErrorKind.NOT_FOUND, rejection?.kind)
        assertEquals("找不到主题", rejection?.serverText)
    }
}
