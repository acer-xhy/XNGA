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

    @Test
    fun tableCellSupportsEqualsMultiAttributesAndTdWidth() {
        val raw = "[table][tr][td20]左[/td20][td40]中[/td][td]右[/td][/tr]" +
            "[tr][td colspan=2 rowspan=2]双合并[/td][td width=30 colspan=1]宽[/td][/tr][/table]"
        val html = decoder.decode(raw, HtmlData(null))

        assertFalse("不应泄漏原始 [td] 标签: $html", html.contains("[td"))
        assertFalse("不应泄漏原始 [/td] 标签: $html", html.contains("[/td"))
        assertTrue(html.contains("style='width:20%;padding:4px 6px;border-left:1px solid #aaa;border-bottom:1px solid #aaa'>左</td>"))
        assertTrue(html.contains("style='width:40%;padding:4px 6px;border-left:1px solid #aaa;border-bottom:1px solid #aaa'>中</td>"))
        assertTrue(html.contains("<td colspan='2' rowspan='2' style='padding:4px 6px;border-left:1px solid #aaa;border-bottom:1px solid #aaa'>双合并</td>"))
        assertTrue(html.contains("<td colspan='1' style='width:30%;padding:4px 6px;border-left:1px solid #aaa;border-bottom:1px solid #aaa'>宽</td>"))
    }

    @Test
    fun headingDividersAndHTagRenderProperlyAndSkipCode() {
        val raw = "前文<br/>===2020-12-11 10:11===<br/>======<br/>" +
            "[h]小标题[/h][h][/h][code]===代码块内保留===[/code]"
        val html = decoder.decode(raw, HtmlData(null))

        assertTrue(html.contains("<h4 style='font-size:1.15em;font-weight:bold;border-bottom:1px solid #AAA;clear:both;margin:14px 0 6px 0;padding-bottom:2px;'>2020-12-11 10:11</h4>"))
        assertTrue(html.contains("<h4 style='font-size:1.15em;font-weight:bold;border-bottom:1px solid #AAA;clear:both;margin:14px 0 6px 0;padding-bottom:2px;'>小标题</h4>"))
        assertTrue(html.contains("<hr style='border:none;border-top:1px solid #AAA;margin:8px 0;clear:both;'/>"))
        assertTrue(html.contains("===代码块内保留==="))
        assertFalse(html.contains("===2020-12-11 10:11==="))
        assertFalse(html.contains("[h]"))
    }

    @Test
    fun urlWithLabelUsesConsistentBrandLinkColor() {
        val html = decoder.decode("[url=https://bbs.nga.cn/read.php?tid=23437206]教程[/url]", HtmlData(null))
        assertTrue(html.contains("<a href=\"https://bbs.nga.cn/read.php?tid=23437206\" style='color:#3181f4'>教程</a>"))
    }

    @Test
    fun lessernukeRendersRedNoticeBox() {
        val html = decoder.decode("[lessernuke]扣除威望与声望[/lessernuke]", HtmlData(null))
        assertTrue(html.contains("border:1px solid #B63F32"))
        assertTrue(html.contains("用户因此贴被暂时禁言，此效果不会累加"))
        assertTrue(html.contains("扣除威望与声望</div>"))
    }

    @Test
    fun legacyNumericEmoticonRemainsPlainTextWithoutBrokenAssetImg() {
        val html = decoder.decode("旧表情[s:1]测试", HtmlData(null))
        assertFalse(html.contains("file:///android_asset/a1.gif"))
        assertTrue(html.contains("旧表情[s:1]测试"))
    }

    @Test
    fun floatLeftAndRightDecodeToFloatDivs() {
        val html = decoder.decode("[l]左栏[/l][r]右栏[/r]", HtmlData(null))
        assertTrue(html.contains("<div style='float:left' >左栏</div>"))
        assertTrue(html.contains("<div style='float:right' >右栏</div>"))
    }

    @Test
    fun itemAndHipTagsDecodeToBoldAndPlainText() {
        val html = decoder.decode("[item]雷霆之怒[/item] 与 [hip]历史高亮[/hip]", HtmlData(null))
        assertTrue(html.contains("<b>雷霆之怒</b>"))
        assertTrue(html.contains("历史高亮"))
        assertFalse(html.contains("[item]"))
        assertFalse(html.contains("[hip]"))
    }

    @Test
    fun flashBilibiliAndGenericExternalLinksDecodeProperly() {
        val bili = decoder.decode("[flash]https://www.bilibili.com/video/BV16a4y1j7Hu[/flash]", HtmlData(null))
        assertTrue(bili.contains("file:///android_asset/video_link.png"))
        assertTrue(bili.contains("外部视频"))

        val ext = decoder.decode("[flash]https://example.com/demo.swf[/flash]", HtmlData(null))
        assertTrue(ext.contains("file:///android_asset/flash.png"))
        assertTrue(ext.contains("href=\"https://example.com/demo.swf\""))
    }

    @Test
    fun brTagIsNotDecodedByWebViewBasicDecoder() {
        val html = decoder.decode("第一行[br]第二行", HtmlData(null))
        assertTrue(html.contains("[br]"))
    }
}
