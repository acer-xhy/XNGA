package gov.anzong.androidnga.core.decode

import com.client.androidnga.core.data.html.HtmlData
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 表情内联宽度的分类口径。
 *
 * 正文 WebView 关掉 JavaScript 之后，原来由 script.js 按 `class='emoticon'` 改宽度的那套没了，
 * 改成构建期写内联样式。这段规则必须和原生渲染（NgaAstRenderer.buildInlineText）一致：
 * 只有 ac / a2 拉到「表情尺寸」，ng / pst / dt / pg 保持 PNG 原尺寸。
 */
class ForumEmoticonDecoderTest {

    private val decoder = ForumEmoticonDecoder()

    private fun decode(content: String, size: Int): String =
        decoder.decode(content, HtmlData("").apply { emotionSize = size })

    @Test
    fun acniangGetsConfiguredWidth() {
        val out = decode("[s:ac:ac0]", 150)

        assertTrue(out, out.contains("class='emoticon invertFilter'"))
        assertTrue(out, out.contains("style='width:150px;height:auto'"))
    }

    @Test
    fun standardEmoticonKeepsNaturalSize() {
        // dt 的 PNG 是 60×60，写死 150px 会被放大 2.5 倍
        val out = decode("[s:dt:dt01]", 150)

        assertTrue(out, out.contains("<img src='file:///android_asset/dt/"))
        assertFalse(out, out.contains("width:"))
        assertFalse(out, out.contains("class='emoticon"))
    }

    @Test
    fun ngAndPstAlsoKeepNaturalSize() {
        listOf("[s:ng:ng_1]", "[s:pst:pt00]", "[s:pg:pg01]").forEach { tag ->
            val out = decode(tag, 150)
            assertFalse("$tag 不应写宽度：$out", out.contains("width:"))
        }
    }

    @Test
    fun zeroSizeWritesNoStyle() {
        val out = decode("[s:ac:ac0]", 0)

        assertFalse(out, out.contains("width:"))
    }

    @Test
    fun plainTextIsUntouched() {
        assertTrue(decoder.decode("没有表情", HtmlData("")) == "没有表情")
    }
}
