package gov.anzong.androidnga.core.decode

import com.client.androidnga.core.data.html.HtmlData
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ForumAlbumDecoderTest {

    private val albumDecoder = ForumAlbumDecoder()

    @Test
    fun albumWithoutTitleAndWithBlankLinesDecodesCleanly() {
        val raw = "[album]<br/>./mon_202012/11/a.jpg<br/><br/>./mon_202012/11/b.jpg<br/>[/album]"
        val result = albumDecoder.decode(raw, HtmlData(null))

        assertTrue(result.contains("相册列表<br/>"))
        assertTrue(result.contains("[img]./mon_202012/11/a.jpg[/img]"))
        assertTrue(result.contains("[img]./mon_202012/11/b.jpg[/img]"))
        assertFalse("空行不应产生空 img 标签: $result", result.contains("[img][/img]"))
    }

    @Test
    fun albumDoesNotDoubleWrapImgOrUrlOrCaption() {
        val raw = "[album=相册标题]<br/>说明文字<br/>[img]./mon_202012/11/a.jpg[/img]<br/>" +
            "<a href=\"https://bbs.nga.cn\">链接</a><br/>./mon_202012/11/b.jpg[/album]"
        val result = albumDecoder.decode(raw, HtmlData(null))

        assertTrue(result.contains("相册列表:相册标题<br/>"))
        assertTrue(result.contains("说明文字"))
        assertFalse(result.contains("[img]说明文字[/img]"))
        assertFalse(result.contains("[img][img]"))
        assertFalse(result.contains("[img]<a "))
        assertTrue(result.contains("[img]./mon_202012/11/b.jpg[/img]"))
    }

    @Test
    fun fullPipelineWithUrlInsideAlbumDoesNotCorruptAnchor() {
        val raw = "[album=测试]<br/>[url=https://bbs.nga.cn]说明链接[/url]<br/>./mon_202012/11/c.jpg[/album]"
        val html = ForumDecoder.decode(raw, HtmlData(null))

        assertTrue(html.contains("<a href=\"https://bbs.nga.cn\" style='color:#3181f4'>说明链接</a>"))
        assertFalse(html.contains("[img]<a "))
        assertTrue(html.contains("mon_202012/11/c.jpg"))
    }

    @Test
    fun albumTitleEscapesHtmlSpecialCharacters() {
        val raw = "[album=图集<1>&\"测试\"]<br/>./mon_202012/11/a.jpg[/album]"
        val result = albumDecoder.decode(raw, HtmlData(null))

        assertFalse("相册标题不应输出未转义 HTML 标签: $result", result.contains("<1>"))
        assertTrue(result.contains("相册列表:图集&lt;1&gt;&amp;&quot;测试&quot;<br/>"))
    }
}
