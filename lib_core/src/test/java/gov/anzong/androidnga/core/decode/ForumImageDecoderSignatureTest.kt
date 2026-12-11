package gov.anzong.androidnga.core.decode

import com.client.androidnga.core.data.html.HtmlData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * WebView 路径下签名档外链图白名单与降级链接测试。
 */
class ForumImageDecoderSignatureTest {

    @Test
    fun disallowedSignatureImageInsideUrlDegradesWithoutNestedAnchor() {
        val htmlData = HtmlData.create("", "https://bbs.nga.cn").apply {
            isSignatureContent = true
        }
        val raw = "[url=http://sig.ngacn.cc][img]http://sig.ngacn.cc/OPT/cn-Que-Danas/1295859788.jpg[/img][/url]"
        val imageUrls = mutableListOf<String>()

        val html = ForumDecoder.decode(raw, htmlData, imageUrls)

        assertFalse("非白名单签名图不应生成 <img>：$html", html.contains("<img"))
        assertEquals(
            "外层已有 [url] 时应仅保留单层 <a>，不能嵌套 <a>：$html",
            1,
            Regex("<a\\b", RegexOption.IGNORE_CASE).findAll(html).count(),
        )
        assertTrue("应保留外层跳转目标：$html", html.contains("href=\"http://sig.ngacn.cc\""))
        assertTrue(
            "应保留原图片地址作为链接文字：$html",
            html.contains(">http://sig.ngacn.cc/OPT/cn-Que-Danas/1295859788.jpg</a>"),
        )
        assertTrue("非白名单签名图不应写入 imageUrls：$imageUrls", imageUrls.isEmpty())
    }

    @Test
    fun bareDisallowedSignatureImageDegradesToClickableLink() {
        val htmlData = HtmlData.create("", "https://bbs.nga.cn").apply {
            isSignatureContent = true
        }
        val raw = "[img]https://card.exophase.com.genshin-card1.getloli.com/detail/rand/230001.png[/img]"
        val imageUrls = mutableListOf<String>()

        val html = ForumDecoder.decode(raw, htmlData, imageUrls)

        assertFalse("伪装域名不应生成 <img>：$html", html.contains("<img"))
        assertTrue(
            "裸外链图应降级为可点击 <a>：$html",
            html.contains(
                "<a href='https://card.exophase.com.genshin-card1.getloli.com/detail/rand/230001.png' style='color:#3181f4'>" +
                    "https://card.exophase.com.genshin-card1.getloli.com/detail/rand/230001.png</a>"
            ),
        )
        assertTrue(imageUrls.isEmpty())
    }

    @Test
    fun allowedSignatureImagesStillRenderAsImg() {
        val htmlData = HtmlData.create("", "https://bbs.nga.cn").apply {
            isSignatureContent = true
        }
        val raw = "[img]./mon_202105/10/a.jpg[/img][img]https://i0.hdslb.com/bfs/face/b.jpg[/img]"
        val imageUrls = mutableListOf<String>()

        val html = ForumDecoder.decode(raw, htmlData, imageUrls)

        assertTrue("站内相对附件图应正常出图：$html", html.contains("<img src='http://img.nga.cn/attachments/mon_202105/10/a.jpg'>"))
        assertTrue("白名单外链图应正常出图：$html", html.contains("<img src='https://i0.hdslb.com/bfs/face/b.jpg'>"))
        assertEquals(2, imageUrls.size)
    }

    @Test
    fun bodyExternalImageIsUnaffectedWhenNotSignature() {
        val htmlData = HtmlData.create("", "https://bbs.nga.cn").apply {
            isSignatureContent = false
        }
        val raw = "[img]https://example.com/body.jpg[/img]"

        val html = ForumDecoder.decode(raw, htmlData)

        assertTrue("正文外链图不受签名白名单限制：$html", html.contains("<img src='https://example.com/body.jpg'>"))
    }
}
