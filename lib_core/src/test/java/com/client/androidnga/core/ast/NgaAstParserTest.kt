package com.client.androidnga.core.ast

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NgaAstParserTest {

    @Test
    fun plainTextAndBreak() {
        val document = NgaAstParser.parse("hello<br/>world")
        assertEquals(3, document.nodes.size)
        assertEquals("hello", (document.nodes[0] as NgaNode.Text).text)
        assertTrue(document.nodes[1] is NgaNode.Break)
        assertEquals("world", (document.nodes[2] as NgaNode.Text).text)
    }

    @Test
    fun boldAndSticker() {
        val document = NgaAstParser.parse("[b]bold[/b] [s:a2:笑]")
        val bold = document.nodes.firstTag("b")
        assertEquals("bold", (bold.children.single() as NgaNode.Text).text)
        assertTrue(document.nodes.any { it is NgaNode.Sticker && it.name == "a2:笑" })
    }

    @Test
    fun stickerWithoutSPrefix() {
        val document = NgaAstParser.parse("[ac:笑哭]text")
        assertTrue(document.nodes.any { it is NgaNode.Sticker && it.name == "ac:笑哭" })
    }

    @Test
    fun quoteWithPidAndUser() {
        val document = NgaAstParser.parse(
            "[quote][pid=1,2,1]Reply[/pid] [b]Post by [uid=3]User[/uid] (2026-01-01):[/b]<br/>hello[/quote]"
        )
        val quote = document.nodes.firstTag("quote")
        val pid = quote.children.firstTag("pid")
        assertEquals("1,2,1", pid.attributes["pid"])
        val bold = quote.children.firstTag("b")
        val uid = bold.children.firstTag("uid")
        assertEquals("3", uid.attributes["uid"])
        assertTrue(quote.children.any { it is NgaNode.Break })
    }

    @Test
    fun tableTd1AndSpanAttributes() {
        val document = NgaAstParser.parse(
            "[table][tr][td1]A[/td][td rowspan=2 colspan=3]B[/td][/tr][/table]"
        )
        val table = document.nodes.firstTag("table")
        val row = table.children.firstTag("tr")
        val cells = row.children.filterIsInstance<NgaNode.Tagged>().filter { it.tag == "td" }
        assertEquals(2, cells.size)
        assertEquals(listOf("1"), cells[0].flags)
        assertEquals("2", cells[1].attributes["rowspan"])
        assertEquals("3", cells[1].attributes["colspan"])
    }

    @Test
    fun unclosedQuoteDoesNotLoseContent() {
        val document = NgaAstParser.parse("[quote]hello")
        val quote = document.nodes.firstTag("quote")
        assertEquals("hello", (quote.children.single() as NgaNode.Text).text)
    }

    @Test
    fun numericBracketIsPlainText() {
        val document = NgaAstParser.parse("[1003][url=https://example.com]link[/url]")
        assertEquals("[1003]", (document.nodes[0] as NgaNode.Text).text)
        val url = document.nodes.firstTag("url")
        assertEquals("https://example.com", url.attributes["href"])
    }

    @Test
    fun strayKnownCloseTagIsDropped() {
        val document = NgaAstParser.parse("hello[/quote]")
        assertEquals(1, document.nodes.size)
        assertEquals("hello", (document.nodes[0] as NgaNode.Text).text)
    }

    @Test
    fun imageAndMedia() {
        val document = NgaAstParser.parse("[img]./mon_202611/27/x.jpg[/img][flash=video]https://example.com/v.mp4[/flash]")
        val image = document.nodes[0] as NgaNode.Image
        assertEquals("./mon_202611/27/x.jpg", image.url)
        val media = document.nodes[1] as NgaNode.Media
        assertEquals(MediaKind.VIDEO, media.kind)
        assertEquals("https://example.com/v.mp4", media.url)
    }

    @Test
    fun localImageSchemesAreImages() {
        val file = NgaAstParser.parse("[img]file:///android_asset/x.png[/img]")
        assertEquals("file:///android_asset/x.png", (file.nodes[0] as NgaNode.Image).url)
        val content = NgaAstParser.parse("[img]content://media/1/2.jpg[/img]")
        assertEquals("content://media/1/2.jpg", (content.nodes[0] as NgaNode.Image).url)
    }

    @Test
    fun alignSizeCollapseAndDice() {
        val document = NgaAstParser.parse(
            "[align=center][size=150%][b]title[/b][/size][/align] [collapse=剧透]hidden[/collapse] [dice]D100[/dice]"
        )
        val align = document.nodes.firstTag("align")
        assertEquals("center", align.attributes["align"])
        val size = align.children.firstTag("size")
        assertEquals("150%", size.attributes["size"])
        val collapse = document.nodes.firstTag("collapse")
        assertEquals("剧透", collapse.attributes["title"])
        val dice = document.nodes.firstTag("dice")
        assertEquals("D100", (dice.children.single() as NgaNode.Text).text)
    }

    @Test
    fun entityUnescape() {
        val document = NgaAstParser.parse("&amp;#160; &#55357;&#56834;")
        val text = (document.nodes[0] as NgaNode.Text).text
        assertEquals("\u00A0 \uD83D\uDE02", text)
    }

    @Test
    fun mixedCaseAndMaxDepthDoNotCrash() {
        val document = NgaAstParser.parse("[B]x[/b] " + "[b]".repeat(40) + "y" + "[/b]".repeat(40))
        val bold = document.nodes.firstTag("b")
        assertEquals("x", (bold.children.single() as NgaNode.Text).text)

        var depth = 0
        var node: NgaNode? = document.nodes.lastOrNull()
        while (node is NgaNode.Tagged) {
            depth++
            node = node.children.lastOrNull()
        }
        assertTrue(depth <= 32)
    }

    @Test
    fun listItemsKeepTheirText() {
        val closed = NgaAstParser.parse("[list][*]第一项[/*][*]第二项[/*][/list]")
        val items = closed.nodes.firstTag("list").children
            .filterIsInstance<NgaNode.Tagged>()
            .filter { it.tag == "*" }
        assertEquals(2, items.size)
        assertTrue(items.all { it.children.isNotEmpty() })

        val open = NgaAstParser.parse("[list][*]第一项[*]第二项[/list]")
        val openItems = open.nodes.firstTag("list").children
            .filterIsInstance<NgaNode.Tagged>()
            .filter { it.tag == "*" }
        assertEquals(2, openItems.size)
        assertEquals("第一项", (openItems[0].children.single() as NgaNode.Text).text)
        assertEquals("第二项", (openItems[1].children.single() as NgaNode.Text).text)
    }

    @Test
    fun blankInputReturnsEmptyDocument() {
        assertNotNull(NgaAstParser.parse(null))
        assertTrue(NgaAstParser.parse("").nodes.isEmpty())
    }

    @Test
    fun unclosedImageKeepsFollowingText() {
        val document = NgaAstParser.parse("[img]./x.jpg\nnext")
        val image = document.nodes.firstTag("img")
        assertEquals("./x.jpg", (image.children[0] as NgaNode.Text).text)
        assertTrue(image.children.any { it is NgaNode.Break })
        assertEquals("next", (image.children.last() as NgaNode.Text).text)
    }

    @Test
    fun headingDividersParseAsHTagAndSkipCodeAndInline() {
        val doc = NgaAstParser.parse(
            "===2020-12-11 10:11===<br/>======<br/>===[color=red]红标题[/color]===<br/>" +
                "行内===不变===<br/>[code]===代码块内不变===[/code]"
        )
        val headings = doc.nodes.filterIsInstance<NgaNode.Tagged>().filter { it.tag == "h" }
        assertEquals(3, headings.size)
        assertEquals("2020-12-11 10:11", (headings[0].children.single() as NgaNode.Text).text)
        assertTrue(headings[1].children.isEmpty())
        val colorNode = headings[2].children.firstTag("color")
        assertEquals("red", colorNode.attributes["color"])
        assertEquals("红标题", (colorNode.children.single() as NgaNode.Text).text)

        assertTrue(doc.nodes.any { it is NgaNode.Text && it.text == "行内===不变===" })
        val code = doc.nodes.firstTag("code")
        assertEquals("===代码块内不变===", (code.children.single() as NgaNode.Text).text)
    }

    @Test
    fun headingDividersAllowLeadingSpacesToMatchWebView() {
        val doc = NgaAstParser.parse("  ===缩进标题===<br/>\t======<br/>  ===未闭合")
        val headings = doc.nodes.filterIsInstance<NgaNode.Tagged>().filter { it.tag == "h" }
        assertEquals(2, headings.size)
        assertEquals("缩进标题", (headings[0].children.single() as NgaNode.Text).text)
        assertTrue(headings[1].children.isEmpty())
        assertTrue(doc.nodes.any { it is NgaNode.Text && it.text == "  ===未闭合" })
    }

    @Test
    fun brTagParsesAsBreakNode() {
        val doc = NgaAstParser.parse("第一行[br]第二行")
        assertEquals(3, doc.nodes.size)
        assertEquals("第一行", (doc.nodes[0] as NgaNode.Text).text)
        assertTrue(doc.nodes[1] is NgaNode.Break)
        assertEquals("第二行", (doc.nodes[2] as NgaNode.Text).text)
    }

    @Test
    fun atTagParsesWithValueOrInnerText() {
        val doc = NgaAstParser.parse("[at]张三[/at] [at=李四]显示名[/at]")
        val atNodes = doc.nodes.filterIsInstance<NgaNode.Tagged>().filter { it.tag == "at" }
        assertEquals(2, atNodes.size)
        assertEquals("张三", (atNodes[0].children.single() as NgaNode.Text).text)
        assertEquals("李四", atNodes[1].attributes["value"])
        assertEquals("显示名", (atNodes[1].children.single() as NgaNode.Text).text)
    }

    @Test
    fun mediaTagsParseWithExpectedMediaKind() {
        val doc = NgaAstParser.parse(
            "[flash]https://www.bilibili.com/video/BV16a4y1j7Hu[/flash]" +
                "[flash=video]https://example.com/a.mp4[/flash]" +
                "[flash=audio]https://example.com/b.mp3[/flash]" +
                "[video]https://example.com/c.mp4[/video]" +
                "[audio]https://example.com/d.mp3[/audio]"
        )
        val media = doc.nodes.filterIsInstance<NgaNode.Media>()
        assertEquals(5, media.size)
        assertEquals(MediaKind.LINK, media[0].kind)
        assertEquals(MediaKind.VIDEO, media[1].kind)
        assertEquals(MediaKind.AUDIO, media[2].kind)
        assertEquals(MediaKind.VIDEO, media[3].kind)
        assertEquals(MediaKind.AUDIO, media[4].kind)
    }

    @Test
    fun legacyNumericStickerRemainsPlainTextWithoutBreakingFollowingSticker() {
        val doc = NgaAstParser.parse("旧数字[s:1] 空白[s:] 正常[s:ac:哭笑]")
        val stickers = doc.nodes.filterIsInstance<NgaNode.Sticker>()
        assertEquals(1, stickers.size)
        assertEquals("ac:哭笑", stickers.single().name)

        val plain = doc.nodes.filterIsInstance<NgaNode.Text>().joinToString("") { it.text }
        assertEquals("旧数字[s:1] 空白[s:] 正常", plain)
    }

    private fun List<NgaNode>.firstTag(tag: String): NgaNode.Tagged {
        val node = firstOrNull { it is NgaNode.Tagged && it.tag == tag }
        assertNotNull("missing tag: $tag", node)
        return node as NgaNode.Tagged
    }
}
