package gov.anzong.androidnga.ui.ast

import com.client.androidnga.core.ast.NgaAstParser
import com.client.androidnga.core.ast.NgaDocument
import com.client.androidnga.core.ast.NgaNode
import com.client.androidnga.core.data.html.AttachmentData
import com.client.androidnga.core.data.model.ThreadPostInfo
import com.client.androidnga.core.image.NgaImageHost
import kotlin.math.roundToInt

/**
 * 判断一个楼层能不能走原生渲染。
 *
 * 分流原则是「按布局能力」而不是「按字段有无」：
 * 只要 Compose 这边能摆出版式，就走原生；只有布局能力够不上的才回退 WebView。
 *
 * 回退（C 级，布局能力不足）：
 * - `[l]` / `[r]` 浮动图文绕排 —— Compose 的 Text 不支持文字环绕
 * - `[font]` 字体族 —— 系统字体缺字就还原不了
 * - `[style]` 任意 CSS —— 等于要一个 CSS 引擎
 * - 表格 `rowspan` / 嵌套表格 —— 没有跨行原语
 * - `[album]` / `[bilibili]` / `[crypt]` / `[randomblock]` 等未实现标签
 *
 * 不再回退（A/B 级已经实现）：
 * - `subject`：作为标题块渲染，对应模板里的 `div.title`
 * - `alterInfo`：NGA 的楼层操作状态码（`[L6 ...]` / `[A0 ...]`），正常楼层不渲染
 * - `comments`：楼中楼，按 `html_comment_template.html` 的版式渲染
 * - `attachInfo`：附件，按 `HtmlAttachmentBuilder` 的版式渲染
 * - `vote`：普通投票就地选择并提交（见 [VoteBlock]）；评分、总分、投注仍按 `HtmlVoteBuilder` 文字口径渲染并保留菜单弹窗
 */
object NgaAstRenderPolicy {

    /** 这些标签能原生渲染；不在表里的一律回退 */
    private val SUPPORTED_TAGS = setOf(
        "b", "i", "u", "del", "color", "size", "url", "link",
        "uid", "tid", "pid", "at", "dice", "align", "item", "h", "hip", "comment",
        "quote", "collapse", "table", "tr", "td", "th",
        "list", "*", "code", "img", "flash", "video", "audio", "hr"
    )

    @JvmStatic
    fun canUseAst(row: ThreadPostInfo): Boolean = parsePostIfSupported(row) != null

    /**
     * 这楼会走原生渲染，且投票是能内联操作的单选 / 多选投票。
     * 菜单里的「投票」是 WebView 弹窗，对这种楼已经重复，调用方据此把入口隐藏；
     * 投注、评分、总分和回退 WebView 的楼仍保留菜单入口。
     *
     * 这里会整楼解析一次；手头已经有 AST 的调用方走下面那个重载，别重复解析。
     */
    fun isVoteHandledInline(row: ThreadPostInfo): Boolean =
        isVoteHandledInline(parsePostIfSupported(row))

    /** 已解析楼层版本的判定，给持有 AST 缓存的调用方用（见 `ArticleListAdapter.isVoteHandledInline`） */
    fun isVoteHandledInline(post: NgaAstPost?): Boolean = post?.vote?.isPoll == true

    @JvmStatic
    fun parsePostIfSupported(row: ThreadPostInfo): NgaAstPost? {
        val raw = row.rawContent ?: return null
        if (raw.isBlank()) return null
        if (row.formatHtml.isNullOrBlank()) return null
        // 楼中楼展开后的独立楼层仍然走 WebView，避免和楼中楼块重复
        if (row.isComment) return null

        val content = NgaAstParser.parse(raw)
        if (!supports(content)) return null

        val signature = row.signature
            ?.takeIf { it.isNotBlank() }
            ?.let { NgaAstParser.parse(it) }
        if (signature != null && !supports(signature)) return null

        val comments = row.comments.map { comment ->
            val body = comment.rawContent
                ?.let { stripCommentAuthor(it) }
                ?.takeIf { it.isNotBlank() }
                ?.let { NgaAstParser.parse(it) }
            if (body != null && !supports(body)) return null
            NgaAstComment(
                author = comment.author,
                avatarUrl = comment.avatarUrl,
                postTime = comment.postDate,
                content = body,
                authorId = comment.authorId.takeIf { it > 0 } ?: row.authorId,
                tid = comment.tid.takeIf { it > 0 } ?: row.tid,
                pid = comment.pid.takeIf { it > 0 } ?: row.pid,
            )
        }

        return NgaAstPost(
            content = content,
            signature = signature,
            tid = row.tid,
            subject = row.subject?.takeIf { it.isNotBlank() },
            comments = comments,
            attachments = buildAttachments(row.attachInfo),
            vote = buildVote(row.vote),
            hotReplies = buildHotReplies(row),
            pid = row.pid,
            authorId = row.authorId,
            // 直接传引用，不是拷贝：图片加载完成后渲染层往这张表里写，
            // 等于同时写回了内存楼层对象，下次落库 / 再进帖子都能直接用上。
            imageSizes = row.imageSizes,
        )
    }

    /**
     * 热点回复（只有 0 楼有）。
     *
     * 它是网页版正文后的一个附加区块，不参与「整楼能不能原生渲染」的判定：
     * 某一条解析不了（含未支持的标签）就丢掉这一条，其余照画，整楼不回退 WebView。
     */
    private fun buildHotReplies(row: ThreadPostInfo): List<NgaAstHotReply> {
        if (row.hotReplies.isEmpty()) return emptyList()
        return row.hotReplies.mapNotNull { reply ->
            val body = reply.rawContent
                ?.takeIf { it.isNotBlank() }
                ?.let { NgaAstParser.parse(it) }
                ?: return@mapNotNull null
            if (!supports(body)) return@mapNotNull null
            NgaAstHotReply(
                tid = reply.tid.takeIf { it > 0 } ?: row.tid,
                pid = reply.pid,
                lou = reply.lou,
                author = reply.author,
                avatarUrl = reply.avatarUrl,
                postTime = reply.postDate,
                content = body,
                authorId = reply.authorId,
            )
        }
    }

    @JvmStatic
    fun parseIfSupported(row: ThreadPostInfo): NgaDocument? = parsePostIfSupported(row)?.content

    @JvmStatic
    fun supports(document: NgaDocument): Boolean = document.nodes.all { supportsNode(it) }

    private fun supportsNode(node: NgaNode): Boolean = when (node) {
        is NgaNode.Text, is NgaNode.Break, is NgaNode.Sticker, is NgaNode.Mention,
        is NgaNode.Image, is NgaNode.Media -> true

        is NgaNode.Tagged -> {
            when {
                node.tag !in SUPPORTED_TAGS -> false
                // 跨行单元格没有对应布局原语
                (node.tag == "td" || node.tag == "th") &&
                    (node.attributes["rowspan"]?.toIntOrNull() ?: 1) > 1 -> false
                // 表格套表格
                node.tag == "table" && containsTag(node.children, "table") -> false
                else -> node.children.all { supportsNode(it) }
            }
        }
    }

    private fun containsTag(nodes: List<NgaNode>, tag: String): Boolean =
        nodes.any {
            it is NgaNode.Tagged && (it.tag == tag || containsTag(it.children, tag))
        }

    /**
     * 评论的 rawContent 形如 `[b]作者[/b]时间\n正文`，
     * `HtmlCommentBuilder` 会把第一个 `[/b]` 之前的部分切掉，这里保持同一口径。
     */
    private fun stripCommentAuthor(raw: String): String {
        val end = raw.indexOf("[/b]")
        return if (end >= 0) raw.substring(end + 4) else raw
    }

    /**
     * 附件域名兜底。
     *
     * 取值必须跟网页版一致：网页 `<head>` 里是 `__ATTACH_BASE_VIEW = 'img.nga.cn'`。
     * 早先这里（以及 ForumImageDecoder）用的是 `img.nga.178.com`，那个域名在移动网络下
     * 经常解析不出来，表现为图片白框、点开报 DNS 错误。
     */
    private val defaultAttachHost = NgaImageHost.ATTACH_HOST

    private fun buildAttachments(list: List<AttachmentData>): List<NgaAstAttachment> {
        if (list.isEmpty()) return emptyList()
        return list.map { attachment ->
            val relative = attachment.attachUrl.orEmpty()
            val host = attachment.attachmentHost
                ?.trim()
                ?.takeIf { it.isNotBlank() && it != "null" }
                ?.trimEnd('/')
                ?: defaultAttachHost
            val url = when {
                relative.startsWith("http://", true) || relative.startsWith("https://", true) -> relative
                else -> "http://$host/attachments/$relative"
            }
            val thumbUrl = if (url.startsWith("http", true) && attachment.thumb == "1") "$url.thumb.jpg" else url
            val name = relative.substringAfterLast('/').ifBlank { relative }
            val isImage = !relative.contains("mp3") && !relative.contains("mp4")
            val label = when {
                relative.contains("mp3") -> "♪ 音频：$name"
                relative.contains("mp4") -> "▶ 视频：$name"
                else -> "图片附件：$name"
            }
            NgaAstAttachment(label = label, url = url, thumbUrl = thumbUrl, isImage = isImage)
        }
    }

    /**
     * 与 `HtmlVoteBuilder.build` 同一份数据，但解析成可交互的结构：
     * `vote` 是 `key~value` 交替拼接的串，选项号是纯数字，
     * 每个选项的 `_<id>` 是「票数,投注额,投票人数」。
     *
     * - type 1 且没有投注上下限：普通投票，交给 [VoteBlock] 画成网页版那套单选 + 进度条；
     * - type 1 带 min/max：投注，仍走菜单里的 WebView 弹窗，这里只保留文字行；
     * - type 2 / 3：评分与总分，沿用 `HtmlVoteBuilder` 的文字口径。
     *
     * 选项顺序必须按服务端下发的顺序保留（LinkedHashMap），网页版就是按这个顺序排的。
     */
    private fun buildVote(raw: String?): NgaAstVote? {
        if (raw.isNullOrBlank()) return null
        return runCatching {
            val parts = raw.split("~")
            val map = LinkedHashMap<String, String>()
            var index = 0
            while (index + 1 < parts.size) {
                map[parts[index]] = parts[index + 1]
                index += 2
            }
            val type = map["type"]?.trim()?.toIntOrNull() ?: 1
            val maxSelect = (map["max_select"]?.toIntOrNull() ?: 1).coerceAtLeast(1)
            val minBet = map["min"]?.toIntOrNull() ?: 0
            val maxBet = map["max"]?.toIntOrNull() ?: 0
            val endTime = map["end"]?.toLongOrNull() ?: 0L
            // done 是投注结算的胜出项，不是「我投过」；普通投票从不下发，原样带给渲染层
            val done = map["done"]
                .orEmpty()
                .split(",")
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .toSet()

            when (type) {
                1 -> {
                    val userCounts = mutableListOf<Int>()
                    val options = map.entries
                        .filter { it.key.toIntOrNull() != null }
                        .map { entry ->
                            val values = map["_${entry.key}"]?.split(",")
                            userCounts.add(values?.getOrNull(2)?.toIntOrNull() ?: 0)
                            NgaAstVoteOption(
                                id = entry.key,
                                label = entry.value,
                                count = values?.getOrNull(0)?.toIntOrNull() ?: 0,
                                bet = values?.getOrNull(1)?.toIntOrNull() ?: 0,
                            )
                        }
                    if (options.isEmpty()) return@runCatching null
                    val totalVotes = options.sumOf { it.count }
                    // 第三列只在其中一项上给真值，取最大值；全为 0 时退回总票数
                    val totalUsers = userCounts.maxOrNull()?.takeIf { it > 0 } ?: totalVotes
                    val lines = if (minBet > 0 || maxBet > 0) {
                        buildList {
                            add("本楼有投票/投注内容，在菜单中点击投票/投注按钮")
                            options.forEach { add("${it.label}　${it.count}人") }
                        }
                    } else {
                        emptyList()
                    }
                    NgaAstVote(
                        type = 1,
                        options = options,
                        maxSelect = maxSelect,
                        totalVotes = totalVotes,
                        totalUsers = totalUsers,
                        endTime = endTime,
                        done = done,
                        minBet = minBet,
                        maxBet = maxBet,
                        lines = lines,
                    )
                }

                2 -> {
                    val lines = mutableListOf<String>()
                    map.entries
                        .filter { it.key.toIntOrNull() != null }
                        .forEach { entry ->
                            val score = voteScore(map, entry.key)
                            lines.add("总分：${score.first}分")
                            lines.add("共计${score.second}人评分")
                        }
                    if (lines.isEmpty()) null else NgaAstVote(type = 2, lines = lines)
                }

                3 -> {
                    val lines = map.entries
                        .filter { it.key.toIntOrNull() != null }
                        .map { "总分：${it.value}" }
                    if (lines.isEmpty()) null else NgaAstVote(type = 3, lines = lines)
                }

                else -> null
            }
        }.getOrElse {
            NgaAstVote(lines = listOf("本楼有投票/投注内容,长按本楼在菜单中点击投票/投注按钮"))
        }
    }

    /** 对应 `HtmlVoteBuilder.getVoteScore`，返回 (分数, 人数) */
    private fun voteScore(map: Map<String, String>, id: String): Pair<String, String> {
        val values = map["_$id"]?.split(",") ?: return "0" to "0"
        val max = map["max"]?.toFloatOrNull() ?: 1f
        val count = values.getOrNull(0)?.toFloatOrNull() ?: 0f
        val sum = values.getOrNull(1)?.toFloatOrNull() ?: 0f
        val total = count * max
        val score = if (total == 0f) 0f else (sum * 1000 / total).roundToInt() / 100f
        return score.toString() to count.toInt().toString()
    }
}
