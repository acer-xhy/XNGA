package gov.anzong.androidnga.core.decode

import com.client.androidnga.core.data.html.HtmlData
import com.client.androidnga.core.image.NgaImageHost
import gov.anzong.androidnga.base.util.StringUtils

/**
 * Created by Justwen on 2018/8/25.
 */
class ForumBasicDecoder : IForumDecoder {

    override fun decode(content: String, htmlData: HtmlData?): String {
        var content = content
        if (StringUtils.isEmpty(content)) {
            return ""
        }

        // 媒体地址（[flash=video] / [flash=audio]）要落到现役图床主机。
        // attachmentHost 来自服务端 `_ATTACH_BASE_VIEW`，可能是 null、空白或字面量 "null"，
        // 三种情况都退回 [NgaImageHost.ATTACH_HOST]；否则拼出来会是 `http://null/attachments`。
        val imageHost = htmlData?.attachmentHost
            ?.trim()
            ?.takeIf { it.isNotEmpty() && it != "null" }
            ?: NgaImageHost.ATTACH_HOST

        // s = StringUtils.unEscapeHtml(s);
        val quoteStyle: String = STYLE_QUOTE

        val styleLeft = "<div style='float:left' >"
        val styleRight = "<div style='float:right' >"
        content = StringUtils.replaceAll(content, IForumDecoder.ignoreCaseTag + "&amp;", "&")
        content =
            StringUtils.replaceAll(content, IForumDecoder.ignoreCaseTag + "\\[l\\]", styleLeft)
        content = StringUtils.replaceAll(content, IForumDecoder.ignoreCaseTag + "\\[/l\\]", endDiv)

        // content = StringUtils.replaceAll(content, "\\[L\\]", styleLeft);
        // content = StringUtils.replaceAll(content, "\\[/L\\]", endDiv);
        content =
            StringUtils.replaceAll(content, IForumDecoder.ignoreCaseTag + "\\[r\\]", styleRight)
        content = StringUtils.replaceAll(content, IForumDecoder.ignoreCaseTag + "\\[/r\\]", endDiv)

        // content = StringUtils.replaceAll(content, "\\[R\\]", styleRight);
        // content = StringUtils.replaceAll(content, "\\[/R\\]", endDiv);
        content = StringUtils.replaceAll(
            content,
            IForumDecoder.ignoreCaseTag + "\\[align=right\\]",
            styleAlignRight
        )
        content = StringUtils.replaceAll(
            content,
            IForumDecoder.ignoreCaseTag + "\\[align=left\\]",
            styleAlignLeft
        )
        content = StringUtils.replaceAll(
            content,
            IForumDecoder.ignoreCaseTag + "\\[align=center\\]",
            styleAlignCenter
        )
        content =
            StringUtils.replaceAll(content, IForumDecoder.ignoreCaseTag + "\\[/align\\]", endDiv)

        content = StringUtils.replaceAll(
            content,
            IForumDecoder.ignoreCaseTag
                    + "\\[b\\]Reply to \\[pid=(.+?),(.+?),(.+?)\\]Reply\\[/pid\\] (.+?)\\[/b\\]",
            "[quote]Reply to [b]<a href='" + htmlData?.nGAHost + "read.php?searchpost=1&pid=$1&tid=$2' style='font-weight: bold;color:#3181f4'>[Reply]</a> $4[/b][/quote]"
        )

        content = StringUtils.replaceAll(
            content,
            IForumDecoder.ignoreCaseTag
                    + "\\<b\\>Reply to \\[pid=(.+?),(.+?),(.+?)\\]Reply\\[/pid\\] (.+?)\\</b\\>",
            "[quote]Reply to <b><a href='" + htmlData?.nGAHost + "read.php?searchpost=1&pid=$1&tid=$2' style='font-weight: bold;color:#3181f4'>[Reply]</a> $4</b>[/quote]"
        )

        content = StringUtils.replaceAll(
            content,
            IForumDecoder.ignoreCaseTag + "\\[pid=(.+?),(.+?),(.+?)\\]Reply\\[/pid\\]",
            "<a href='" + htmlData?.nGAHost + "read.php?searchpost=1&pid=$1&tid=$2' style='font-weight: bold;color:#3181f4'>[Reply]</a>"
        )

        // 线性按行识别 `===标题===` / `======`，替代历史上因回溯卡死被注释的正则
        content = decodeHeadingDividers(content)
        content =
            StringUtils.replaceAll(content, IForumDecoder.ignoreCaseTag + "\\[quote\\]", quoteStyle)
        content =
            StringUtils.replaceAll(content, IForumDecoder.ignoreCaseTag + "\\[/quote\\]", endDiv)

        content = StringUtils.replaceAll(
            content,
            IForumDecoder.ignoreCaseTag + "\\[code\\]",
            quoteStyle + "Code:"
        )
        content = StringUtils.replaceAll(
            content,
            IForumDecoder.ignoreCaseTag + "\\[code(.+?)\\]",
            quoteStyle
        )
        content =
            StringUtils.replaceAll(content, IForumDecoder.ignoreCaseTag + "\\[/code\\]", endDiv)

        // reply
        // content = StringUtils.replaceAll(content, 
        // ignoreCaseTag +"\\[pid=\\d+\\]Reply\\[/pid\\]", "Reply");
        // content = StringUtils.replaceAll(content, 
        // ignoreCaseTag +"\\[pid=\\d+,\\d+,\\d\\]Reply\\[/pid\\]", "Reply");

        // topic
        content = StringUtils.replaceAll(
            content, IForumDecoder.ignoreCaseTag + "\\[tid=\\d+\\]Topic\\[/pid\\]",
            "Topic"
        )
        content = StringUtils.replaceAll(
            content, IForumDecoder.ignoreCaseTag + "\\[tid=?(\\d{0,50})\\]Topic\\[/tid\\]",
            "<a href='" + htmlData?.nGAHost + "read.php?tid=$1' style='font-weight: bold;color:#3181f4'>[Topic]</a>"
        )
        // reply
        // s =
        // s.replaceAll("\\[b\\]Reply to \\[pid=\\d+\\]Reply\\[/pid\\] (Post by .+ \\(\\d{4,4}-\\d\\d-\\d\\d \\d\\d:\\d\\d\\))\\[/b\\]"
        // , "Reply to Reply <b>$1</b>");
        // 转换 tag
        // [b]
        content = StringUtils.replaceAll(content, IForumDecoder.ignoreCaseTag + "\\[b\\]", "<b>")
        content = StringUtils.replaceAll(
            content,
            IForumDecoder.ignoreCaseTag + "\\[/b\\]",
            "</b>" /* "</font>" */
        )

        // item
        content = StringUtils.replaceAll(content, IForumDecoder.ignoreCaseTag + "\\[item\\]", "<b>")
        content =
            StringUtils.replaceAll(content, IForumDecoder.ignoreCaseTag + "\\[/item\\]", "</b>")

        content = StringUtils.replaceAll(content, IForumDecoder.ignoreCaseTag + "\\[u\\]", "<u>")
        content = StringUtils.replaceAll(content, IForumDecoder.ignoreCaseTag + "\\[/u\\]", "</u>")

        // 旧版数字表情 [s:1] 对应的 assets/a*.gif 已在历史提交 b14f0c48 中移除，
        // 不再生成指向缺失本地资源的 <img>，避免 WebView 渲染出裂图占位。
        content = content.replace(IForumDecoder.ignoreCaseTag + "<br/><br/>", "<br/>")
        // [url][/url]
        content = StringUtils.replaceAll(
            content,
            IForumDecoder.ignoreCaseTag + "\\[url\\]/([^\\[|\\]]+)\\[/url\\]",
            "<a href=\"" + htmlData?.nGAHost + "$1\" style='color:#3181f4'>" + htmlData?.nGAHost + "$1</a>"
        )
        content = StringUtils.replaceAll(
            content,
            IForumDecoder.ignoreCaseTag + "\\[url\\]([^\\[|\\]]+)\\[/url\\]",
            "<a href=\"$1\" style='color:#3181f4'>$1</a>"
        )
        content = StringUtils.replaceAll(
            content, IForumDecoder.ignoreCaseTag
                    + "\\[url=/([^\\[|\\]]+)\\]\\s*(.+?)\\s*\\[/url\\]",
            "<a href=\"" + htmlData?.nGAHost + "$1\" style='color:#3181f4'>$2</a>"
        )
        content = StringUtils.replaceAll(
            content, IForumDecoder.ignoreCaseTag
                    + "\\[url=([^\\[|\\]]+)\\]\\s*(.+?)\\s*\\[/url\\]",
            "<a href=\"$1\" style='color:#3181f4'>$2</a>"
        )
        content = StringUtils.replaceAll(
            content, IForumDecoder.ignoreCaseTag
                    + "\\[uid=?(\\d{0,50})\\](.+?)\\[\\/uid\\]", "$2"
        )
        content = StringUtils.replaceAll(
            content,
            IForumDecoder.ignoreCaseTag + "Post by\\s{0,}([^\\[\\s]{1,})\\s{0,}\\(",
            "Post by <a href='" + htmlData?.nGAHost + "nuke.php?func=ucp&username=$1' style='font-weight: bold;color:#3181f4'>[$1]</a> ("
        )
        content = StringUtils.replaceAll(
            content,
            IForumDecoder.ignoreCaseTag + "\\[@(.{2,20}?)\\]",
            "<a href='" + htmlData?.nGAHost + "nuke.php?func=ucp&username=$1' style='font-weight: bold;color:#3181f4'>[@$1]</a>"
        )
        content = StringUtils.replaceAll(
            content, IForumDecoder.ignoreCaseTag
                    + "\\[uid=-?(\\d{0,50})\\](.+?)\\[\\/uid\\]", "$2"
        )
        content = StringUtils.replaceAll(
            content, IForumDecoder.ignoreCaseTag
                    + "\\[hip\\](.+?)\\[\\/hip\\]",
            "$1"
        )
        content = StringUtils.replaceAll(
            content, IForumDecoder.ignoreCaseTag + "\\[tid=?(\\d{0,50})\\](.+?)\\[/tid\\]",
            "<a href='" + htmlData?.nGAHost + "read.php?tid=$1' style='font-weight: bold;color:#3181f4'>[$2]</a>"
        )
        content = StringUtils.replaceAll(
            content,
            IForumDecoder.ignoreCaseTag
                    + "\\[pid=(.+?)\\]\\[/pid\\]",
            "<a href='" + htmlData?.nGAHost + "read.php?pid=$1' style='font-weight: bold;color:#3181f4'>[Reply]</a>"
        )
        content = StringUtils.replaceAll(
            content,
            IForumDecoder.ignoreCaseTag
                    + "\\[pid=(.+?)\\](.+?)\\[/pid\\]",
            "<a href='" + htmlData?.nGAHost + "read.php?pid=$1' style='font-weight: bold;color:#3181f4'>[$2]</a>"
        )
        // flash - B 站视频链接：渲染为外链卡片，避免"像是可以就地播放"的播放器外观
        content = StringUtils.replaceAll(
            content,
            IForumDecoder.ignoreCaseTag + "\\[flash\\]((?:https?://)?(?:(?:www\\.|m\\.)?bilibili\\.com/video/|b23\\.tv/)[^\\[|\\]]+)\\[/flash\\]",
            buildVideoLinkCard(htmlData?.isDarkMode == true)
        )

        // flash - 其他链接：保留原占位图
        content = StringUtils.replaceAll(
            content,
            IForumDecoder.ignoreCaseTag + "\\[flash\\](http[^\\[|\\]]+)\\[/flash\\]",
            "<a href=\"$1\"><img src='file:///android_asset/flash.png' style= 'max-width:100%;' ></a>"
        )

        // color

        // content = StringUtils.replaceAll(content, "\\[color=([^\\[|\\]]+)\\]\\s*(.+?)\\s*\\[/color\\]"
        // ,"<b style=\"color:$1\">$2</b>");
        content = StringUtils.replaceAll(
            content, IForumDecoder.ignoreCaseTag + "\\[color=([^\\[|\\]]+)\\]",
            styleColor
        )
        content =
            StringUtils.replaceAll(content, IForumDecoder.ignoreCaseTag + "\\[/color\\]", "</span>")

        // lessernuke
        content = StringUtils.replaceAll(content, "\\[lessernuke\\]", lesserNukeStyle)
        content = StringUtils.replaceAll(content, "\\[/lessernuke\\]", endDiv)

        // [table][/table]
        content = StringUtils.replaceAll(
            content,
            IForumDecoder.ignoreCaseTag + "\\[table](.*?)\\[/table]",
            "<div><table cellspacing='0px' class='default'><tbody>$1</tbody></table></div>"
        )

        // [tr][/tr]
        content = StringUtils.replaceAll(
            content,
            IForumDecoder.ignoreCaseTag + "\\[tr](.*?)\\[/tr]",
            "<tr>$1</tr>"
        )
        // [td...]：统一解析 [td20]、[td colspan=2 rowspan=2]、[td colspan2 width30] 等全部组合，
        // 避免逐一枚举排列时漏掉带等号的多属性写法，同时保留 [tdN] 的百分比列宽。
        content = decodeTableCells(content)
        // 处理表格外面的额外空行
        content = StringUtils.replaceAll(content, "<([/]?(table|tbody|tr|td))><br/>", "<$1>")
        // [i][/i]
        content = StringUtils.replaceAll(
            content, IForumDecoder.ignoreCaseTag + "\\[i\\]",
            "<i style=\"font-style:italic\">"
        )
        content = StringUtils.replaceAll(content, IForumDecoder.ignoreCaseTag + "\\[/i\\]", "</i>")
        // [del][/del]
        content = StringUtils.replaceAll(
            content,
            IForumDecoder.ignoreCaseTag + "\\[del\\]",
            "<del class=\"gray\">"
        )
        content =
            StringUtils.replaceAll(content, IForumDecoder.ignoreCaseTag + "\\[/del\\]", "</del>")

        content = StringUtils.replaceAll(
            content, IForumDecoder.ignoreCaseTag + "\\[font=([^\\[|\\]]+)\\]",
            "<span style=\"font-family:$1\">"
        )
        content =
            StringUtils.replaceAll(content, IForumDecoder.ignoreCaseTag + "\\[/font\\]", "</span>")

        // size
        content = StringUtils.replaceAll(
            content, IForumDecoder.ignoreCaseTag + "\\[size=(\\d+)%?\\]",
            "<span style=\"font-size:$1%;line-height:$1%\">"
        )
        content =
            StringUtils.replaceAll(content, IForumDecoder.ignoreCaseTag + "\\[/size\\]", "</span>")

        // [list][/list]
        // TODO: 2018/9/18  部分页面里和 collapse 标签有冲突 http://bbs.nga.cn/read.php?tid=14949699
        content = StringUtils.replaceAll(
            content,
            IForumDecoder.IGNORE_CASE_TAG + "\\[list\\](.+?)\\[/list\\]",
            "<ul>$1</ul>"
        )
        content = StringUtils.replaceAll(content, IForumDecoder.IGNORE_CASE_TAG + "\\[list\\]", "")
        content = StringUtils.replaceAll(content, IForumDecoder.IGNORE_CASE_TAG + "\\[/list\\]", "")
        content = StringUtils.replaceAll(
            content,
            IForumDecoder.IGNORE_CASE_TAG + "\\[\\*\\](.+?)<br/>",
            "<li>$1</li>"
        )

        // [h][/h]：空内容作为分割线，非空内容作为带底边线的标题
        content = StringUtils.replaceAll(
            content,
            IForumDecoder.IGNORE_CASE_TAG + "\\[h]\\s*\\[/h]",
            HTML_HEADING_HR
        )
        content = StringUtils.replaceAll(
            content,
            IForumDecoder.IGNORE_CASE_TAG + "\\[h](.+?)\\[/h]",
            "<h4 style='$HTML_HEADING_STYLE'>$1</h4>"
        )

        // [collapse][/collapse]
        // 原来用 <button onclick='toggleCollapse(this,"标题")'> + display:none 控制显隐，标题直接进
        // JS 字符串、内容页又必须开 JS。改成原生 <details> 后不再需要脚本，标题只作为文本节点，
        // 同时对标题做 HTML 转义（转义组 1），避免它被当成标签解析。
        content = StringUtils.replaceAllEscaped(
            content,
            "\\[collapse=(.*?)](.*?)\\[/collapse]",
            "<details><summary>点击显示内容 : $1</summary><div name='collapse' class='collapse'>$2</div></details>",
            1
        )
        content = StringUtils.replaceAll(
            content,
            "\\[collapse](.*?)\\[/collapse]",
            "<details><summary>点击显示内容</summary><div name='collapse' class='collapse'>$1</div></details>"
        )

        // [flash=video]/flash]
        content = StringUtils.replaceAll(
            content,
            "\\[flash=video].(.*?)\\[/flash]",
            "<video src='http://$imageHost/attachments$1' controls='controls'></video>"
        )

        // 音频同样走 $imageHost。历史上这里写死过 `img.ngacn.cc`，那个域名现在 302 到已下线的
        // `img.nga.178.com`，等于音频永远取不到，别再改回去。
        content = StringUtils.replaceAll(
            content,
            "\\[flash=audio].(.*?)\\[/flash]",
            "<audio src='http://$imageHost/attachments$1&filename=nga_audio.mp3' controls='controls'></audio>"
        )

        // [flash][/flash]
        content = StringUtils.replaceAll(
            content,
            "\\[flash].(.*?)\\[/flash]",
            "<video src='http://$imageHost/attachments$1' controls='controls'></video>"
        )

        return content
    }

    /**
     * B 站视频的外链卡片（$1 由 replaceAll 填入原始链接）。
     * 不使用"播放器"外观，明确表达"这是要跳出去看的视频"。
     */
    private fun buildVideoLinkCard(darkMode: Boolean): String {
        val borderColor = if (darkMode) "#3d3d3d" else "#e5e5e5"
        val subColor = if (darkMode) "#9a9a9a" else "#888888"
        return "<a href=\"$1\" style=\"display:block;text-decoration:none;border:1px solid $borderColor;" +
                "border-radius:8px;padding:8px;margin:6px 0\">" +
                "<table style=\"width:100%;border-collapse:collapse\"><tr>" +
                "<td style=\"width:44px;vertical-align:middle\">" +
                "<img src=\"file:///android_asset/video_link.png\" style=\"width:40px;height:40px;display:block\">" +
                "</td>" +
                "<td style=\"vertical-align:middle;padding-left:10px\">" +
                "<div style=\"font-size:14px;font-weight:bold;color:#3181f4\">外部视频</div>" +
                "<div style=\"font-size:11px;color:$subColor;margin-top:2px\">bilibili.com · 点击用哔哩哔哩打开</div>" +
                "</td>" +
                "<td style=\"width:18px;text-align:right;vertical-align:middle;color:$subColor;font-size:14px\">&#8599;</td>" +
                "</tr></table></a>"
    }

    companion object {
        private const val lesserNukeStyle =
            "<div style='border:1px solid #B63F32;margin:10px 10px 10px 10px;padding:10px' > <span style='color:#EE8A9E'>用户因此贴被暂时禁言，此效果不会累加</span><br/>"
        private const val styleAlignRight = "<div style='text-align:right' >"
        private const val styleAlignLeft = "<div style='text-align:left' >"
        private const val styleAlignCenter = "<div style='text-align:center' >"
        private const val styleColor = "<span style='color:$1' >"
        private const val endDiv = "</div>"

        private const val STYLE_QUOTE = "<div class='quote' >"

        private const val HTML_HEADING_STYLE =
            "font-size:1.15em;font-weight:bold;border-bottom:1px solid #AAA;clear:both;margin:14px 0 6px 0;padding-bottom:2px;"
        private const val HTML_HEADING_HR =
            "<hr style='border:none;border-top:1px solid #AAA;margin:8px 0;clear:both;'/>"

        private val TD_OPEN_REGEX = Regex("(?i)\\[td(?:(\\d+)|\\s+([^\\]]+))?]")
        private val TD_ATTR_TOKEN_REGEX = Regex("(?i)(colspan|rowspan|width)=?(\\d+)")
        private val TD_CLOSE_REGEX = Regex("(?i)\\[/td\\d*]")
        private val CODE_OPEN_REGEX = Regex("(?i)\\[code[^\\]]*]")
        private val CODE_CLOSE_REGEX = Regex("(?i)\\[/code]")

        internal fun decodeTableCells(input: String): String {
            if (!input.contains("[td", ignoreCase = true) && !input.contains("[/td", ignoreCase = true)) {
                return input
            }
            val opened = TD_OPEN_REGEX.replace(input) { match ->
                var colspan: String? = null
                var rowspan: String? = null
                var width: String? = match.groupValues[1].takeIf { it.isNotEmpty() }
                val extra = match.groupValues[2].trim()
                if (extra.isNotEmpty()) {
                    extra.split(Regex("\\s+")).forEach { token ->
                        val attr = TD_ATTR_TOKEN_REGEX.matchEntire(token)
                        if (attr != null) {
                            when (attr.groupValues[1].lowercase()) {
                                "colspan" -> colspan = attr.groupValues[2]
                                "rowspan" -> rowspan = attr.groupValues[2]
                                "width" -> width = attr.groupValues[2]
                            }
                        } else if (token.all { it.isDigit() }) {
                            width = token
                        }
                    }
                }
                buildString {
                    append("<td")
                    if (colspan != null) append(" colspan='").append(colspan).append('\'')
                    if (rowspan != null) append(" rowspan='").append(rowspan).append('\'')
                    append(" style='")
                    val widthNum = width?.toIntOrNull()
                    if (widthNum != null && widthNum in 1..100) {
                        append("width:").append(widthNum).append("%;")
                    }
                    append("padding:4px 6px;border-left:1px solid #aaa;border-bottom:1px solid #aaa'>")
                }
            }
            return TD_CLOSE_REGEX.replace(opened, "</td>")
        }

        /**
         * 线性按行转换 `===标题===` / `======`，跳过 `[code]...[/code]` 块内部，
         * 时间复杂度 O(n)，无回溯风险。
         */
        internal fun decodeHeadingDividers(input: String): String {
            if (!input.contains("===")) return input
            val out = StringBuilder(input.length + 32)
            var index = 0
            var codeDepth = 0
            while (index < input.length) {
                var lineEnd = index
                var delimEnd = index
                while (lineEnd < input.length) {
                    if (input[lineEnd] == '\n') {
                        delimEnd = lineEnd + 1
                        break
                    }
                    if (input[lineEnd] == '\r') {
                        delimEnd = if (lineEnd + 1 < input.length && input[lineEnd + 1] == '\n') lineEnd + 2 else lineEnd + 1
                        break
                    }
                    val br = matchBrAt(input, lineEnd)
                    if (br > lineEnd) {
                        delimEnd = br
                        break
                    }
                    lineEnd++
                }
                if (delimEnd <= lineEnd) {
                    delimEnd = lineEnd
                }
                val line = input.substring(index, lineEnd)
                val delim = input.substring(lineEnd, delimEnd)
                val trimmed = line.trim()

                var emittedHeading = false
                if (codeDepth == 0 && trimmed.length >= 6 && trimmed.startsWith("===") && trimmed.endsWith("===")) {
                    var lead = 0
                    while (lead < trimmed.length && trimmed[lead] == '=') lead++
                    if (lead == trimmed.length) {
                        out.append(HTML_HEADING_HR)
                        emittedHeading = true
                    } else {
                        var trail = 0
                        while (trail < trimmed.length - lead && trimmed[trimmed.length - 1 - trail] == '=') trail++
                        if (lead >= 3 && trail >= 3) {
                            val inner = trimmed.substring(lead, trimmed.length - trail).trim()
                            if (inner.isEmpty()) {
                                out.append(HTML_HEADING_HR)
                            } else {
                                out.append("<h4 style='").append(HTML_HEADING_STYLE).append("'>")
                                    .append(inner).append("</h4>")
                            }
                            emittedHeading = true
                        }
                    }
                }

                if (!emittedHeading) {
                    out.append(line).append(delim)
                    codeDepth = (codeDepth + CODE_OPEN_REGEX.findAll(line).count() - CODE_CLOSE_REGEX.findAll(line).count())
                        .coerceAtLeast(0)
                }
                index = delimEnd
            }
            return out.toString()
        }

        private fun matchBrAt(text: String, index: Int): Int {
            if (index + 3 >= text.length || text[index] != '<') return -1
            if (!text.regionMatches(index, "<br", 0, 3, ignoreCase = true)) return -1
            val after = index + 3
            if (after < text.length && text[after] !in charArrayOf('>', '/', ' ', '\t')) return -1
            val close = text.indexOf('>', after)
            return if (close >= 0) close + 1 else -1
        }
    }
}
