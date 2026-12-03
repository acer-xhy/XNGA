package gov.anzong.androidnga.core.decode

import com.client.androidnga.core.data.html.HtmlData
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * collapse 曾用 `<button onclick='toggleCollapse(...)'>` 实现，标题直接进 JS 字符串、内容页必须开 JS。
 * 改成原生 `<details>` 后，这里锁定两件事：不再产出可执行脚本，标题按文本转义。
 */
class ForumBasicDecoderTest {

    private val decoder = ForumBasicDecoder()

    @Test
    fun collapseTitleIsEscapedAndRenderedAsDetails() {
        val html = decoder.decode("[collapse=配置<b>说明]内容[/collapse]", HtmlData(null))

        assertTrue(html.contains("<details><summary>点击显示内容 : 配置&lt;b&gt;说明</summary>"))
        assertTrue(html.contains("<div name='collapse' class='collapse'>内容</div></details>"))
        assertFalse(html.contains("<button"))
        assertFalse(html.contains("onclick"))
    }

    @Test
    fun collapseWithoutTitleStillRenders() {
        val html = decoder.decode("前[collapse]内容[/collapse]后", HtmlData(null))

        assertTrue(html.contains("<details><summary>点击显示内容</summary>"))
        assertFalse(html.contains("<button"))
    }
}
