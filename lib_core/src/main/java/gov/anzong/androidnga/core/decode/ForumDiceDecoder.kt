package gov.anzong.androidnga.core.decode

import com.client.androidnga.core.data.html.HtmlData
import gov.anzong.androidnga.base.util.StringUtils
import kotlin.math.floor

/**
 * 计算 NGA `[dice]` 掷骰子结果。
 *
 * WebView 通道（[ForumDiceDecoder]）与原生 AST 通道共用 [DiceRoller]，
 * 保证同一楼层（相同的 authorId / tid / pid）在同一顺序的多个 `[dice]` 下算出完全一致的结果。
 * 同时支持加法与减法项（如 `2d6+3`、`d100-20`、`6d100+20-10+30`）及大小写 `d`/`D`。
 */
class ForumDiceDecoder : IForumDecoder {

    /** 单次掷骰的结构化结果，供 HTML 与 Compose 各自按样式排版 */
    data class DiceResult(
        val expression: String,
        val detail: String,
        val sum: Int,
        val outOfLimit: Boolean = false,
    ) {
        fun toPlainText(): String =
            if (outOfLimit) "ROLL:$expression=OUT OF LIMIT" else "ROLL:$expression=$detail=$sum"

        fun toHtml(): String {
            val safeExpr = StringUtils.escapeHtml(expression)
            return if (outOfLimit) {
                "<div class=\"dice\"><b>ROLL:$safeExpr</b>=OUT OF LIMIT</div>"
            } else {
                "<div class=\"dice\"><b>ROLL:$safeExpr</b>=$detail=<b>$sum</b></div>"
            }
        }
    }

    /**
     * 一楼共享一个随机状态机：同楼出现多个 `[dice]` 时按顺序推进 [rndSeed]，
     * 算法与 NGA 网页版 `js_bbcode.js` 的线性同余发生器保持一致。
     */
    class DiceRoller(
        private val authorId: Int,
        private val tid: Int,
        private val pid: Int,
        private val seedOffset: Int = 0,
        private val deterministicFallback: Boolean = false,
    ) {
        private var rndSeed: Double = 0.0

        private fun nextRandom(): Double {
            if (rndSeed == 0.0) {
                val base = authorId + tid + pid +
                    if (tid > 10246184 || pid > 200188932) seedOffset else 0
                rndSeed = base.toDouble()
                if (rndSeed == 0.0) {
                    rndSeed = if (deterministicFallback) DEFAULT_FALLBACK_SEED else floor(Math.random() * 10000)
                }
            }
            rndSeed = (rndSeed * 9301 + 49297) % 233280
            return rndSeed / 233280.0
        }

        fun roll(rawExpr: String): DiceResult {
            val expr = rawExpr.trim()
            if (expr.isEmpty()) {
                return DiceResult(expr, "0", 0)
            }
            val terms = splitSignedTerms(expr)
            if (terms.isEmpty()) {
                return DiceResult(expr, "0", 0)
            }
            val detail = StringBuilder()
            var sum = 0
            var outOfLimit = false

            for ((sign, termBody) in terms) {
                val signChar = if (sign >= 0) '+' else '-'
                val dIndex = termBody.indexOfFirst { it == 'd' || it == 'D' }
                if (dIndex >= 0) {
                    val left = termBody.substring(0, dIndex)
                    val right = termBody.substring(dIndex + 1)
                    val num = if (left.isEmpty()) 1 else (left.toIntOrNull() ?: 1)
                    val covers = right.toIntOrNull() ?: 0
                    if (num <= 0 || covers <= 0 || num > MAX_DICE_COUNT || covers > MAX_DICE_FACES) {
                        outOfLimit = true
                        detail.append(signChar).append("OUT OF LIMIT")
                    } else {
                        for (j in 0 until num) {
                            val rolled = floor(nextRandom() * covers).toInt() + 1
                            detail.append(signChar).append('d').append(covers).append('(').append(rolled).append(')')
                            if (!outOfLimit) {
                                sum += sign * rolled
                            }
                        }
                    }
                } else {
                    val constant = termBody.toIntOrNull() ?: 0
                    if (!outOfLimit) {
                        sum += sign * constant
                    }
                    detail.append(signChar).append(constant)
                }
            }

            val formattedDetail = if (detail.isNotEmpty() && detail[0] == '+') {
                detail.substring(1)
            } else {
                detail.toString()
            }
            return DiceResult(
                expression = expr,
                detail = formattedDetail,
                sum = if (outOfLimit) -1 else sum,
                outOfLimit = outOfLimit,
            )
        }
    }

    override fun decode(content: String?, htmlData: HtmlData?): String {
        if (content.isNullOrEmpty() || htmlData == null) {
            return content.orEmpty()
        }
        if (htmlData.uid == null || htmlData.pid == null || htmlData.tid == null) {
            return content
        }
        if (!DICE_TAG_REGEX.containsMatchIn(content)) {
            return content
        }
        val roller = DiceRoller(
            authorId = htmlData.uid?.toIntOrNull() ?: 0,
            tid = htmlData.tid?.toIntOrNull() ?: 0,
            pid = htmlData.pid?.toIntOrNull() ?: 0,
        )
        return DICE_TAG_REGEX.replace(content) { match ->
            roller.roll(match.groupValues[1]).toHtml()
        }
    }

    companion object {
        private const val MAX_DICE_COUNT = 10
        private const val MAX_DICE_FACES = 100000
        private const val DEFAULT_FALLBACK_SEED = 2110032.0
        private val DICE_TAG_REGEX = Regex("(?is)\\[dice](.+?)\\[/dice]")

        internal fun splitSignedTerms(expr: String): List<Pair<Int, String>> {
            val result = mutableListOf<Pair<Int, String>>()
            var sign = 1
            val current = StringBuilder()
            for (ch in expr) {
                when {
                    ch.isWhitespace() -> Unit
                    ch == '+' || ch == '-' -> {
                        if (current.isNotEmpty()) {
                            result.add(sign to current.toString())
                            current.clear()
                        }
                        sign = if (ch == '+') 1 else -1
                    }
                    else -> current.append(ch)
                }
            }
            if (current.isNotEmpty()) {
                result.add(sign to current.toString())
            }
            return result
        }
    }
}