package com.client.androidnga.core.parse

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 网页（HTML）回退通道的赞数解析。
 *
 * 背景：`__output=8` 的 JSON 直出会稳定截断，客户端退回 read.php 网页解析。
 * 网页里既没有 `赞` 字也没有 `score` 字段，赞数藏在楼层按钮的脚本参数里：
 * `commonui.postArg.proc(1, ..., '0,104,0', '22', ...)`。js_read.js 的参数表里这一位叫
 * `recommend`，注释是「推荐值,支持,反对」，界面上那对👍/👎按钮的数字取第 2 段。
 *
 * 早先这里没读，兜底出来的楼层赞数一律为 0，还会被原样写进缓存，刷新也不恢复。
 * 实测该值与 app_api 的 `vote_good` 逐楼一致（19 / 104 / 78 / 31 …）。
 *
 * 这里只测纯解析：完整链路要经过 [ThreadInfoParse]，那条要 Android Context 读渲染模板。
 */
class ThreadInfoHtmlParseScoreTest {

    /** 一层楼在网页里的片段：正文 + 楼层按钮脚本 */
    private fun segment(voteTriple: String, content: String = "如果是真的那就是故意的"): String = """
        <tr id='post1strow1' class='postrow row1'>
        <td class='c2' id='postcontainer1'><a id='pid889800781Anchor'></a><a name='l1'></a>
        <div class='postBtnPos' id='postBtnPos1'></div>
        <div class='postInfo' id='postInfo1'><span id='postdate1'>2026-12-03 21:35</span></div>
        <span id='postcontentandsubject1'><h3 id='postsubject1'></h3><br/>
        <span id='postcontent1' class='postcontent ubbcode'>$content</span><br/></span>
        <div id='postsign1'></div></td>
        </tr>
        <script>
        commonui.postArg.proc( 1,
        ${'$'}('postcontainer1'),${'$'}('postsubject1'),${'$'}('postcontent1'),${'$'}('postsign1'),${'$'}('posterinfo1'),${'$'}('postInfo1'),${'$'}('postBtnPos1'),
        null,null,889800781,0,
        null,'60643916',1796304910,'$voteTriple','22',
        '','','8 Android','',null,0 )
        </script>
    """.trimIndent()

    @Test
    fun scoreComesFromSecondPartOfVoteTriple() {
        assertEquals("1 楼 104 赞", 104, ThreadInfoHtmlParse.parseScore(segment("0,104,0")))
        assertEquals("0 楼 19 赞", 19, ThreadInfoHtmlParse.parseScore(segment("0,19,0")))
        assertEquals("2 楼 78 赞", 78, ThreadInfoHtmlParse.parseScore(segment("0,78,0")))
    }

    @Test
    fun realZeroStayZero() {
        assertEquals(0, ThreadInfoHtmlParse.parseScore(segment("0,0,0")))
    }

    @Test
    fun missingTripleStaysZero() {
        val noTriple = segment("").replace(",'',", ",")
        assertEquals("取不到推荐值时保持 0，不能把别的数字当赞数",
            0, ThreadInfoHtmlParse.parseScore(noTriple))
    }

    /**
     * 正文里出现形如 `0,123,0` 的文字时，不能被当成赞数：只认 proc 调用之后的引号三元组。
     */
    @Test
    fun numbersInContentAreNotScore() {
        val tricky = segment("", "我上次说 0,999,0 这个组合，他回 5,123,0")
        // 把脚本整段去掉，只留正文
        val contentOnly = tricky.substringBefore("<script>")
        assertEquals(0, ThreadInfoHtmlParse.parseScore(contentOnly))
    }
}
