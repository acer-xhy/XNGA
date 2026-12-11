package gov.anzong.androidnga.ui.ast

import com.client.androidnga.core.ast.NgaAstParser
import com.client.androidnga.core.ast.NgaNode
import gov.anzong.androidnga.core.decode.ForumDiceDecoder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NgaAstRendererHelperTest {

    private val host = "https://bbs.nga.cn/"

    @Test
    fun resolveLinkUrlHandlesAbsoluteProtocolRelativeAndSiteRelative() {
        assertEquals("https://example.com/a", resolveLinkUrl("https://example.com/a", host))
        assertEquals("http://example.com/b", resolveLinkUrl("http://example.com/b", host))
        assertEquals("https://bbs.nga.cn/read.php?tid=9268613", resolveLinkUrl("//bbs.nga.cn/read.php?tid=9268613", host))
        assertEquals("https://bbs.nga.cn/read.php?tid=9268613", resolveLinkUrl("/read.php?tid=9268613", host))
        assertNull(resolveLinkUrl("javascript:alert(1)", host))
        assertNull(resolveLinkUrl("not-a-url", host))
    }

    @Test
    fun resolveMediaUrlResolvesRelativeAttachmentsAndExternalLinks() {
        assertEquals(
            "http://img.nga.cn/attachments/mon_202112/18/demo.mp4",
            resolveMediaUrl("./mon_202112/18/demo.mp4", host, "img.nga.cn")
        )
        assertEquals(
            "http://img.nga.cn/attachments/mon_202112/17/demo.mp3",
            resolveMediaUrl("mon_202112/17/demo.mp3", host, "img.nga.cn")
        )
        assertEquals(
            "http://img.nga.cn/attachments/mon_202112/18/demo.mp4",
            resolveMediaUrl("/attachments/mon_202112/18/demo.mp4", host, "img.nga.cn")
        )
        assertEquals(
            "https://www.bilibili.com/video/BV16a4y1j7Hu",
            resolveMediaUrl("https://www.bilibili.com/video/BV16a4y1j7Hu", host, "img.nga.cn")
        )
        assertEquals(
            "https://example.com/a.mp4",
            resolveMediaUrl("//example.com/a.mp4", host, "img.nga.cn")
        )
        assertNull(resolveMediaUrl("javascript:alert(1)", host, "img.nga.cn"))
        assertNull(resolveMediaUrl("   ", host, "img.nga.cn"))
    }

    @Test
    fun urlWrappingImageIsTreatedAsBlockNode() {
        val doc = NgaAstParser.parse("[url=https://bbs.nga.cn][img]./mon_202611/28/a.jpg[/img][/url]")
        val urlNode = doc.nodes.single() as NgaNode.Tagged
        assertTrue(isBlockNode(urlNode))

        val inlineDoc = NgaAstParser.parse("[url=https://bbs.nga.cn]纯文字[/url]")
        assertFalse(isBlockNode(inlineDoc.nodes.single()))
    }

    @Test
    fun resolveNgaTagUrlBuildsValidInAppRoutes() {
        assertEquals(
            "https://bbs.nga.cn/read.php?tid=23437206",
            resolveNgaTagUrl("tid", mapOf("tid" to "23437206"), "教程", host)
        )
        assertEquals(
            "https://bbs.nga.cn/read.php?searchpost=1&pid=492817254&tid=23437206",
            resolveNgaTagUrl("pid", mapOf("pid" to "492817254,23437206,1"), "Reply", host)
        )
        assertEquals(
            "https://bbs.nga.cn/read.php?pid=492817254",
            resolveNgaTagUrl("pid", mapOf("pid" to "492817254"), "Reply", host)
        )
        assertEquals(
            "https://bbs.nga.cn/nuke.php?func=ucp&uid=61925574",
            resolveNgaTagUrl("uid", mapOf("uid" to "61925574"), "用户", host)
        )
        assertNull(
            resolveNgaTagUrl("uid", mapOf("uid" to "-1"), "匿名", host)
        )
        assertEquals(
            "https://bbs.nga.cn/nuke.php?func=ucp&username=TestUser",
            resolveMentionUrl("TestUser", host)
        )
        assertEquals(
            "https://bbs.nga.cn/nuke.php?func=ucp&username=TestUser",
            resolveNgaTagUrl("at", emptyMap(), "TestUser", host)
        )
        assertEquals(
            "https://bbs.nga.cn/nuke.php?func=ucp&username=AttrUser",
            resolveNgaTagUrl("at", mapOf("value" to "AttrUser"), "显示名", host)
        )
    }

    @Test
    fun evaluateDiceNodesMatchesForumDiceDecoderExactly() {
        val doc = NgaAstParser.parse("第一骰[dice]d3[/dice] 第二骰[dice]d100-20[/dice]")
        val map = evaluateDiceNodes(doc.nodes, authorId = 61925574, tid = 23437206, pid = 492817254)
        val diceNodes = doc.nodes.filterIsInstance<NgaNode.Tagged>().filter { it.tag == "dice" }
        assertEquals(2, diceNodes.size)

        val roller = ForumDiceDecoder.DiceRoller(61925574, 23437206, 492817254)
        assertEquals(roller.roll("d3"), map[diceNodes[0]])
        assertEquals(roller.roll("d100-20"), map[diceNodes[1]])
        assertTrue(isBlockNode(diceNodes[0]))
    }
}
