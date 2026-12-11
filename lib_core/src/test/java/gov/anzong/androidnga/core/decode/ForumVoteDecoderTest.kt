package gov.anzong.androidnga.core.decode

import com.client.androidnga.core.data.html.HtmlData
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ForumVoteDecoderTest {

    private val decoder = ForumVoteDecoder()

    @Test
    fun gameScoreCardReplacesTemplateTagsAndInjectsVoteMetrics() {
        val raw = "[randomblock]<br/>[fixsize height 52 width 50 90]" +
            "[stripbr][symbol link]" +
            "[comment game_title_cn]演示游戏[/comment game_title_cn]" +
            "[style float left margin 1 0 1 1 width 9 height 7 background #b22222 align center border-radius 0.3 font 0 #fff]" +
            "[style font 4 line-height 1.3 innerHTML &#36;votedata_voteavgvalue][/style]" +
            "[style innerHTML &#36;votedata_usernum][/style]" +
            "[/style][/randomblock]"
        val htmlData = HtmlData(raw).apply {
            vote = "type~2~max~10~1~综合评分~_1~100,850"
        }

        val out = decoder.decode(raw, htmlData)

        assertTrue("应生成评分卡外框: $out", out.contains("class=\"fixblk\""))
        assertTrue("应注入平均分 8.5: $out", out.contains("8.5"))
        assertTrue("应注入评分人数 100: $out", out.contains(">100</div>"))
        assertTrue("应保留游戏标题: $out", out.contains("演示游戏"))
        assertFalse("不应残留 [stripbr]: $out", out.contains("[stripbr]"))
        assertFalse("不应残留 [symbol link]: $out", out.contains("[symbol link]"))
        assertFalse("不应残留占位符: $out", out.contains("votedata_voteavgvalue"))
    }

    @Test
    fun genericRandomblockWithoutGameMarkerRemainsUntouched() {
        val raw = "[randomblock]普通随机段[/randomblock]"
        val out = decoder.decode(raw, HtmlData(raw))
        assertTrue(out.contains("[randomblock]普通随机段[/randomblock]"))
    }
}
