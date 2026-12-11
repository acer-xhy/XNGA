package gov.anzong.androidnga.ui.ast

import androidx.compose.ui.graphics.toArgb
import com.client.androidnga.core.data.html.AttachmentData
import com.client.androidnga.core.data.model.ThreadPostInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NgaAstRenderPolicyTest {

    @Test
    fun simplePostIsSupported() {
        val row = post("[b]bold[/b] [quote]quote[/quote]")
        assertNotNull(NgaAstRenderPolicy.parseIfSupported(row))
    }

    @Test
    fun unsupportedSignatureFallsBack() {
        val row = post("[b]bold[/b]").apply { signature = "[cnarmory 风暴之鳞 含头三十公分]签名[/cnarmory]" }
        assertNull(NgaAstRenderPolicy.parseIfSupported(row))
    }

    @Test
    fun supportedSignatureIsAttached() {
        val row = post("[b]bold[/b]").apply {
            signature = "签名第一行<br/>[collapse=展开][img]sign.png[/img][/collapse]"
        }
        val astPost = NgaAstRenderPolicy.parsePostIfSupported(row)
        assertNotNull(astPost)
        assertNotNull(astPost?.signature)
    }

    @Test
    fun unsupportedStyleFallsBack() {
        val row = post("[style margin 2]text[/style]")
        assertNull(NgaAstRenderPolicy.parseIfSupported(row))
    }

    @Test
    fun unknownTagWithCloseFallsBack() {
        val row = post("[cnarmory 风暴之鳞 含头三十公分]text[/cnarmory]")
        assertNull(NgaAstRenderPolicy.parseIfSupported(row))
    }

    @Test
    fun plainRawWithoutHtmlFallsBack() {
        assertNull(NgaAstRenderPolicy.parseIfSupported(ThreadPostInfo().apply { rawContent = "plain" }))
    }

    @Test
    fun allSupportedTagsAreAccepted() {
        val cases = listOf(
            "[b]x[/b]", "[i]x[/i]", "[u]x[/u]", "[del]x[/del]",
            "[color=red]x[/color]", "[size=6]x[/size]", "[align=center]x[/align]",
            "[quote]x[/quote]", "[collapse=标题]x[/collapse]",
            "[url]https://example.com[/url]", "[link=https://example.com]x[/link]",
            "[uid=1]x[/uid]", "[tid=2]x[/tid]", "[pid=3,2,1]x[/pid]", "[@name]", "[at]name[/at]",
            "[dice]1d100[/dice]",
            "[table][tr][td]x[/td][th]y[/th][/tr][/table]",
            "[list][*]x[/*][/list]", "[code]x[/code]",
            "[img]https://example.com/a.png[/img]",
            "[flash=video]https://example.com/a.mp4[/flash]",
            "[video]https://example.com/b.mp4[/video]",
            "[audio]https://example.com/c.mp3[/audio]",
            "[hr]", "a[br]b",
            // [h] / [item] 在 WebView 里都转成 <b>，[comment] 只展示内部内容
            "[h]x[/h]", "[item]x[/item]", "[comment]x[/comment]", "[hip]x[/hip]",
        )
        cases.forEach { raw ->
            assertNotNull("应支持: $raw", NgaAstRenderPolicy.parseIfSupported(post(raw)))
        }
    }

    @Test
    fun layoutCapabilityUnsupportedTagsFallBack() {
        val tags = listOf(
            // CSS 引擎 / 字体族 / 浮动绕排 / 未实现的容器
            "style", "font", "l", "r", "fixsize", "randomblock", "album",
            "bili", "bilibili", "crypt", "customachieve", "_mnga", "_divider",
            "vote", "attach", "cnarmory", "lessernuke"
        )
        tags.forEach { tag ->
            val raw = "[$tag]x[/$tag]"
            assertNull("应回退: $raw", NgaAstRenderPolicy.parsePostIfSupported(post(raw)))
        }
    }

    @Test
    fun subjectAndAlterInfoDoNotForceFallback() {
        // subject 对应 WebView 模板里的 div.title，作为标题块一起渲染，不再整楼回退
        val withSubject = NgaAstRenderPolicy.parsePostIfSupported(
            post("[b]x[/b]").apply { subject = "标题" }
        )
        assertNotNull(withSubject)
        assertEquals("标题", withSubject!!.subject)

        // alterInfo 是楼层操作状态码，客户端本来就不渲染，不该影响承接
        assertNotNull(
            NgaAstRenderPolicy.parseIfSupported(
                post("[b]x[/b]").apply { alterInfo = "[A0 0 0 23422131 打捞成功]" }
            )
        )
    }

    @Test
    fun commentsAreParsedInsteadOfFallback() {
        val row = post("[b]x[/b]").apply {
            comments = mutableListOf(
                ThreadPostInfo().apply {
                    author = "评论者"
                    postDate = "2026-11-29 10:00"
                    rawContent = "[b]评论者[/b]2026-11-29 10:00\n评论正文"
                }
            )
        }
        val astPost = NgaAstRenderPolicy.parsePostIfSupported(row)
        assertNotNull(astPost)
        assertEquals(1, astPost!!.comments.size)
        assertEquals("评论者", astPost.comments[0].author)
        assertNotNull(astPost.comments[0].content)
    }

    @Test
    fun attachmentsAreParsedInsteadOfFallback() {
        val row = post("[b]x[/b]").apply {
            attachInfo = listOf(
                AttachmentData().apply {
                    attachUrl = "2026/11/29/a.jpg"
                    attachmentHost = "img.nga.178.com"
                    thumb = "1"
                }
            )
        }
        val astPost = NgaAstRenderPolicy.parsePostIfSupported(row)
        assertNotNull(astPost)
        assertEquals(1, astPost!!.attachments.size)
        assertTrue(astPost.attachments[0].url.endsWith("2026/11/29/a.jpg"))
        assertTrue(astPost.attachments[0].thumbUrl!!.endsWith(".thumb.jpg"))
    }

    @Test
    fun voteIsParsedIntoSelectableOptions() {
        // 与帖子 48064186 的真实串同形：没有 type，选项号顺序就是网页版顺序
        val row = post("[b]x[/b]").apply {
            vote = "215176~买米家智能锁改防盗门~215177~直接用防盗门原装智能锁~" +
                "max_select~1~_215176~11,0,18~_215177~7,0,0"
        }
        val astPost = NgaAstRenderPolicy.parsePostIfSupported(row)
        assertNotNull(astPost)
        val vote = astPost!!.vote!!
        assertTrue(vote.isPoll)
        assertEquals(listOf("215176", "215177"), vote.options.map { it.id })
        assertEquals(listOf("买米家智能锁改防盗门", "直接用防盗门原装智能锁"), vote.options.map { it.label })
        assertEquals(listOf(11, 7), vote.options.map { it.count })
        assertEquals(18, vote.totalVotes)
        // 第三列只有第一项给真值，另一项是 0，取最大值
        assertEquals(18, vote.totalUsers)
        assertEquals(1, vote.maxSelect)
        assertEquals(11f * 100f / 18f, vote.percentOf(vote.options[0]), 0.001f)
    }

    @Test
    fun betSettlementDoneAndEndAreKept() {
        // done 是投注结算的胜出项（网页版 vote.js 拿它画「胜出」），不是「我投过」；
        // 这里只验证串里的 done / end 原样保留
        val row = post("[b]x[/b]").apply {
            vote = "1~甲~2~乙~max_select~2~end~1700000000~done~1~_1~3,0,4~_2~1,0,0"
        }
        val vote = NgaAstRenderPolicy.parsePostIfSupported(row)!!.vote!!
        assertEquals(2, vote.maxSelect)
        assertEquals(1700000000L, vote.endTime)
        assertEquals(setOf("1"), vote.doneIds)
        // 复用同一个状态位当「已投」，只影响按钮文案，刷新后不保留（服务端不下发该状态）
        assertTrue(vote.voted)
    }

    @Test
    fun betVoteKeepsTextLines() {
        // 带投注上下限时不改成单选，仍提示去菜单里的弹窗
        val row = post("[b]x[/b]").apply {
            vote = "1~甲~2~乙~max_select~2~min~10~max~100~_1~3,50~_2~1,20"
        }
        val vote = NgaAstRenderPolicy.parsePostIfSupported(row)!!.vote!!
        assertFalse(vote.isPoll)
        assertTrue(vote.lines.any { it.contains("甲") && it.contains("3人") })
        assertTrue(vote.lines.any { it.contains("乙") && it.contains("1人") })
    }

    @Test
    fun scoreVoteStillUsesTextLines() {
        val row = post("[b]x[/b]").apply {
            vote = "type~2~1~8.5~max~10~_1~12,102,0"
        }
        val vote = NgaAstRenderPolicy.parsePostIfSupported(row)!!.vote!!
        assertFalse(vote.isPoll)
        assertTrue(vote.lines.any { it.startsWith("总分") })
        assertTrue(vote.lines.any { it.contains("人评分") })
    }

    @Test
    fun nativePollIsHandledInline() {
        val row = post("[b]x[/b]").apply {
            vote = "215176~甲~215177~乙~max_select~1~_215176~11,0,18~_215177~7,0,0"
        }
        assertTrue(NgaAstRenderPolicy.isVoteHandledInline(row))
    }

    @Test
    fun betVoteStillNeedsMenuDialog() {
        val row = post("[b]x[/b]").apply {
            vote = "1~甲~2~乙~min~10~max~100~_1~3,50~_2~1,20"
        }
        assertFalse(NgaAstRenderPolicy.isVoteHandledInline(row))
    }

    @Test
    fun webViewCommentVoteStillNeedsMenuDialog() {
        // 楼中楼独立楼层走 WebView，没有原生投票块，菜单入口不能藏
        val row = post("[b]x[/b]").apply {
            isComment = true
            vote = "1~甲~2~乙~_1~3,0~_2~1,0"
        }
        assertFalse(NgaAstRenderPolicy.isVoteHandledInline(row))
    }

    @Test
    fun astOverloadHandlesInlinePoll() {
        // 列表侧已有 AST 时走这个重载，不再重新解析整楼
        val row = post("[b]x[/b]").apply { vote = "1~甲~2~乙~_1~3,0~_2~1,0" }
        val ast = NgaAstRenderPolicy.parsePostIfSupported(row)
        assertTrue(NgaAstRenderPolicy.isVoteHandledInline(ast))
        assertFalse(NgaAstRenderPolicy.isVoteHandledInline(null as NgaAstPost?))
    }

    @Test
    fun commentRowStillFallsBack() {
        // 楼中楼展开后的独立楼层走 WebView，避免和楼中楼块重复渲染
        assertNull(NgaAstRenderPolicy.parseIfSupported(post("[b]x[/b]").apply { isComment = true }))
    }

    @Test
    fun rowspanTableFallsBack() {
        val raw = "[table][tr][td rowspan=2]跨行[/td][td]右[/td][/tr][tr][td]下[/td][/tr][/table]"
        assertNull(NgaAstRenderPolicy.parseIfSupported(post(raw)))
    }

    @Test
    fun colspanTableIsAccepted() {
        val raw = "[table][tr][td colspan=2 width=100]跨列[/td][/tr][/table]"
        assertNotNull(NgaAstRenderPolicy.parseIfSupported(post(raw)))
    }

    @Test
    fun nestedTableFallsBack() {
        val raw = "[table][tr][td][table][tr][td]内层[/td][/tr][/table][/td][/tr][/table]"
        assertNull(NgaAstRenderPolicy.parseIfSupported(post(raw)))
    }

    @Test
    fun cssNamedColorsAreComplete() {
        // 浏览器认识的命名色都要认识，否则同一楼层两种渲染颜色不一致；CSS4 共 148 个
        assertEquals(148, NgaAstCssColors.namedColors.size)
        assertNotNull(NgaAstCssColors.parse("red"))
        assertNotNull(NgaAstCssColors.parse("RebeccaPurple"))
        assertNull(NgaAstCssColors.parse("不是颜色"))
    }

    @Test
    fun hexColorIsParsedInCssOrder() {
        // CSS 是 RGB 在前、alpha 在后；Android 的 #aarrggbb 正好相反，不能直接用框架解析
        assertEquals(0xFF3181F4.toInt(), NgaAstCssColors.parse("#3181f4")!!.toArgb())
        assertEquals(0xFFFF0000.toInt(), NgaAstCssColors.parse("#f00")!!.toArgb())
        assertEquals(0x80FF0000.toInt(), NgaAstCssColors.parse("#ff000080")!!.toArgb())
        assertNull(NgaAstCssColors.parse("#12345"))
    }

    @Test
    fun rgbFunctionIsParsed() {
        assertEquals(0xFFFF0000.toInt(), NgaAstCssColors.parse("rgb(255,0,0)")!!.toArgb())
        assertEquals(0x8000FF00.toInt(), NgaAstCssColors.parse("rgba(0,255,0,0.5)")!!.toArgb())
        assertNull(NgaAstCssColors.parse("rgb(a,b,c)"))
    }

    @Test
    fun tableCellAttributesAreNormalized() {
        // [td30] 只有宽度，[td colspan2 width30] 是空格分隔写法，两种都要归一成 attributes
        val document = com.client.androidnga.core.ast.NgaAstParser
            .parse("[table][tr][td30]a[/td][td colspan2 width30]b[/td][/tr][/table]")
        val table = document.nodes.filterIsInstance<com.client.androidnga.core.ast.NgaNode.Tagged>()
            .first { it.tag == "table" }
        val row = (table.children.first() as com.client.androidnga.core.ast.NgaNode.Tagged)
        val cells = row.children.filterIsInstance<com.client.androidnga.core.ast.NgaNode.Tagged>()
        assertEquals("30", cells[0].attributes["width"])
        assertEquals("2", cells[1].attributes["colspan"])
        assertEquals("30", cells[1].attributes["width"])
    }

    @Test
    fun commentsAndHotRepliesCarryDiceSeedIds() {
        val row = post("[dice]1d100[/dice]").apply {
            authorId = 10001
            tid = 23437206
            pid = 492817254
            comments = mutableListOf(
                ThreadPostInfo().apply {
                    author = "自有种子评论"
                    authorId = 20002
                    tid = 23437206
                    pid = 500000001
                    rawContent = "[b]自有种子评论[/b]2026-12-11\n[dice]1d100[/dice]"
                },
                ThreadPostInfo().apply {
                    author = "缺省种子评论"
                    rawContent = "[b]缺省种子评论[/b]2026-12-11\n[dice]1d100[/dice]"
                }
            )
            hotReplies = mutableListOf(
                ThreadPostInfo().apply {
                    author = "热评作者"
                    authorId = 30003
                    tid = 23437206
                    pid = 500000002
                    lou = 8
                    rawContent = "[dice]1d100[/dice]"
                }
            )
        }

        val astPost = NgaAstRenderPolicy.parsePostIfSupported(row)!!
        assertEquals(20002, astPost.comments[0].authorId)
        assertEquals(23437206, astPost.comments[0].tid)
        assertEquals(500000001, astPost.comments[0].pid)

        // 评论对象缺 ID 时回退宿主楼层种子，不退回 0/0/0
        assertEquals(10001, astPost.comments[1].authorId)
        assertEquals(23437206, astPost.comments[1].tid)
        assertEquals(492817254, astPost.comments[1].pid)

        assertEquals(30003, astPost.hotReplies[0].authorId)
        assertEquals(23437206, astPost.hotReplies[0].tid)
        assertEquals(500000002, astPost.hotReplies[0].pid)
    }

    @Test
    fun floatTagsFallBack() {
        assertNull(NgaAstRenderPolicy.parseIfSupported(post("[l][img]https://a.com/a.png[/img][/l]文字")))
        assertNull(NgaAstRenderPolicy.parseIfSupported(post("[r]文字[/r]")))
    }

    @Test
    fun fontTagFallsBack() {
        assertNull(NgaAstRenderPolicy.parseIfSupported(post("[font=楷体]文字[/font]")))
    }

    @Test
    fun sizeUsesPercentSemantics() {
        // [size=150] 在 WebView 里是 font-size:150%，也就是 24px 的 1.5 倍，不是 150sp
        val document = com.client.androidnga.core.ast.NgaAstParser.parse("[size=150]大字号[/size]")
        val node = document.nodes.filterIsInstance<com.client.androidnga.core.ast.NgaNode.Tagged>()
            .first { it.tag == "size" }
        assertEquals("150", node.attributes["size"])
        assertFalse(document.nodes.isEmpty())
    }

    private fun post(raw: String): ThreadPostInfo {
        return ThreadPostInfo().apply {
            formatHtml = "<html>rendered</html>"
            rawContent = raw
        }
    }
}
