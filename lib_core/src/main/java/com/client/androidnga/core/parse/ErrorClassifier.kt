package com.client.androidnga.core.parse

import com.alibaba.fastjson2.JSON
import com.alibaba.fastjson2.JSONObject

/**
 * 判断一条响应是不是「服务端明确拒绝」。
 *
 * 判定原则只有一条：**先看结构证据，再看文字**，文字只在「没有楼层标记的短响应」里作数。
 *
 * - 空响应：不是明确错误（网络抖动、网关回空体也会这样），继续换通道；
 * - HTML 含 `post1strow`：拿到的是数据页，解析失败只能是模板或半页问题，继续换通道；
 * - 大页面（> [SHORT_PAGE_LIMIT]）没有楼层标记：同上，继续；
 * - JSON / `window.script_muti_get_var_store` 里的 `__MESSAGE`：服务端明确说明，终止；
 * - 短提示页里出现登录 / 权限 / 不存在这类提示：终止，文案取该行原文。
 *
 * 旧实现 `ForumParseUtils.parseErrorMsg` 是对整段响应做子串匹配，正文里写一句「未登录」
 * 就会被判成登录失效并打断降级，所以整条链路换成这里。
 */
object ErrorClassifier {

    /** 短提示页的长度上限；超过它又没有楼层标记，按「模板变化 / 只拿到半页」处理 */
    const val SHORT_PAGE_LIMIT = 4096

    private const val HTML_POST_MARK = "post1strow"

    private const val MESSAGE_KEY = "__MESSAGE"

    /** `__MESSAGE` / 短提示行里认得出的说法，按优先级排列 */
    private val RULES: List<Pair<ErrorKind, List<String>>> = listOf(
        ErrorKind.NEED_LOGIN to listOf("未登录", "请先登录", "请登录", "尚未登录", "登录后"),
        ErrorKind.NO_PERMISSION to listOf("无权限", "没有权限", "权限不足", "无权访问", "禁止访问"),
        ErrorKind.LAST_PAGE to listOf("无此页"),
        ErrorKind.NOT_FOUND to listOf("不存在", "已被删除", "已删除", "被删除", "无法找到", "找不到"),
        ErrorKind.RATE_LIMITED to listOf("频繁"),
        ErrorKind.SERVER_BUSY to listOf("繁忙", "暂时不可用", "稍后再试")
    )

    /** 短提示页里只取像提示语的行，避免把导航、页脚文字当错误原因 */
    private val TIP_WORDS: List<String> = RULES.flatMap { it.second } + listOf("禁止", "无法", "稍后")

    /**
     * @param body 响应体
     * @param isHtml true 表示这条响应来自网页通道（HTML），false 表示 JSON / app_api
     * @return null 表示「说不清，继续换通道」
     */
    @JvmStatic
    fun classify(body: String?, isHtml: Boolean): Rejection? {
        if (body.isNullOrEmpty()) {
            return null
        }
        if (isHtml) {
            // 有楼层标记就是数据页：正文、签名里出现什么词都不影响，解析失败按截断处理
            if (body.contains(HTML_POST_MARK)) {
                return null
            }
            val message = envelopeMessage(body)
            if (message != null) {
                return Rejection(kindOf(message) ?: ErrorKind.SERVER_MESSAGE, message)
            }
            // 大页面又没有楼层标记：更可能是模板变了或只拿到半页，不拿它当错误页
            if (body.length > SHORT_PAGE_LIMIT) {
                return null
            }
            val tip = htmlTip(body) ?: return null
            val kind = kindOf(tip) ?: return null
            return Rejection(kind, tip)
        }
        val message = envelopeMessage(body) ?: return null
        return Rejection(kindOf(message) ?: ErrorKind.SERVER_MESSAGE, message)
    }

    /**
     * 取服务端说明：纯 JSON，或网页里 `window.script_muti_get_var_store={...}` 的形态。
     */
    private fun envelopeMessage(raw: String): String? {
        if (!raw.contains(MESSAGE_KEY)) {
            return null
        }
        val start = raw.indexOf('{')
        if (start < 0) {
            return null
        }
        return try {
            val root = JSON.parse(raw.substring(start).trim().trimEnd(';')) as? JSONObject ?: return null
            val data = root.get("data") as? JSONObject ?: return null
            val message = data.get(MESSAGE_KEY) as? JSONObject ?: return null
            clean(message.getString("1"))
        } catch (e: Exception) {
            null
        }
    }

    private fun kindOf(text: String): ErrorKind? {
        RULES.forEach { (kind, words) ->
            if (words.any { text.contains(it) }) {
                return kind
            }
        }
        return null
    }

    /** 剥掉脚本与标签，取第一行像提示语的短句 */
    private fun htmlTip(raw: String): String? {
        val text = raw
            .replace(Regex("(?is)<(script|style)[^>]*>.*?</\\1>"), " ")
            .replace(Regex("(?i)<br\\s*/?>"), "\n")
            .replace(Regex("(?s)<[^>]+>"), "\n")
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")
        return text.lineSequence()
            .map { it.trim() }
            .firstOrNull { line ->
                line.length in 2..30 &&
                    line.any { it in '\u4e00'..'\u9fa5' } &&
                    TIP_WORDS.any { line.contains(it) }
            }
    }

    private fun clean(text: String?): String? {
        if (text == null) {
            return null
        }
        val cleaned = text
            .replace("<br/>", " ")
            .replace("<br />", " ")
            .replace("<br>", " ")
            .replace('\n', ' ')
            .replace("&nbsp;", " ")
            .trim()
        return cleaned.ifEmpty { null }
    }
}
