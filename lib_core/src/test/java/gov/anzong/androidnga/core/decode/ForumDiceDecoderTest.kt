package gov.anzong.androidnga.core.decode

import com.client.androidnga.core.data.html.HtmlData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ForumDiceDecoderTest {

    private val decoder = ForumDiceDecoder()

    @Test
    fun singleDiceIsDeterministicAndMatchesRoller() {
        val htmlData = HtmlData(null).apply {
            uid = "61925574"
            tid = "23437206"
            pid = "492817254"
        }
        val html = decoder.decode("测试[dice]d3[/dice]完成", htmlData)
        val expected = ForumDiceDecoder.DiceRoller(61925574, 23437206, 492817254).roll("d3")

        assertTrue(expected.sum in 1..3)
        assertEquals("测试${expected.toHtml()}完成", html)
        assertTrue(html.contains("<div class=\"dice\"><b>ROLL:d3</b>"))
    }

    @Test
    fun subtractionAndMixedTermsCalculateAccurately() {
        val r1 = ForumDiceDecoder.DiceRoller(100, 200, 300).roll("d100-20")
        val rBase = ForumDiceDecoder.DiceRoller(100, 200, 300).roll("d100")

        assertEquals(rBase.sum - 20, r1.sum)
        assertEquals("d100(${rBase.sum})-20", r1.detail)

        val complex = ForumDiceDecoder.DiceRoller(100, 200, 300).roll("2d6+20-10+5")
        assertTrue(complex.detail.contains("+20-10+5"))
        assertTrue(complex.sum in 17..27)
    }

    @Test
    fun uppercaseDAndMultipleDiceAdvanceSeed() {
        val htmlData = HtmlData(null).apply {
            uid = "1001"
            tid = "2002"
            pid = "3003"
        }
        val html = decoder.decode("[dice]D100[/dice] [dice]D100[/dice]", htmlData)
        val roller = ForumDiceDecoder.DiceRoller(1001, 2002, 3003)
        val first = roller.roll("D100")
        val second = roller.roll("D100")

        assertEquals("${first.toHtml()} ${second.toHtml()}", html)
        assertTrue(first.sum in 1..100)
        assertTrue(second.sum in 1..100)
    }

    @Test
    fun outOfLimitDoesNotHangAndReportsLimit() {
        val res = ForumDiceDecoder.DiceRoller(1, 2, 3).roll("999999d100")
        assertTrue(res.outOfLimit)
        assertEquals("ROLL:999999d100=OUT OF LIMIT", res.toPlainText())
        assertFalse(res.toHtml().contains("d100("))
    }

    @Test
    fun htmlOutputEscapesSpecialCharactersInExpression() {
        val res = ForumDiceDecoder.DiceRoller(1, 2, 3).roll("1d<6>&'x'")
        val html = res.toHtml()
        assertFalse("toHtml 不应包含未转义的 <6>: $html", html.contains("<6>"))
        assertTrue(html.contains("&lt;6&gt;"))
        assertTrue(html.contains("&amp;"))
    }
}
