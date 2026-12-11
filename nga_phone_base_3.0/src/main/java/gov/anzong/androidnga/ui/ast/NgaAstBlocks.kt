package gov.anzong.androidnga.ui.ast

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.client.androidnga.core.ast.NgaNode
import com.justwen.androidnga.ui.compose.widget.GlideAsyncImage
import gov.anzong.androidnga.gallery.ImageZoomActivity
import gov.anzong.androidnga.ui.ast.NgaAstStyles.TABLE_BORDER
import sp.phone.rxjava.RxBus
import sp.phone.rxjava.RxEvent
import sp.phone.task.VoteTask
import sp.phone.util.ActivityUtils
import sp.phone.util.NgaLinkRouter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.floor

/**
 * 表格、楼中楼、附件、投票这四个块的布局都在这里。
 *
 * 表格的边框是「table 一圈外框 + 每个 td 一条左边线一条下边线」——
 * 这是 `style.css` 里 `table.default` 加 `ForumBasicDecoder` 给 td 拼的内联 style
 * 组合出来的真实效果，不是四边都描一遍。四边都描会让相邻单元格出现双线。
 */
@Composable
internal fun TableBlock(node: NgaNode.Tagged, textStyle: TextStyle) {
    val rows = node.children.filterIsInstance<NgaNode.Tagged>().filter { it.tag == "tr" }
    val loose = node.children.filterNot { it is NgaNode.Tagged && it.tag == "tr" }
    if (rows.isEmpty()) {
        RenderNodes(loose, textStyle)
        return
    }

    // 表格字号在 WebView 里是 CSS 的 21px，相对正文 24px 是 0.875，
    // 跟着正文一起缩放，不能写成绝对 sp。
    val cellStyle = textStyle.copy(
        fontSize = textStyle.fontSize * (NgaAstStyles.TABLE_FONT_PX / NgaAstStyles.BODY_FONT_PX)
    )
    val colCount = rows
        .maxOfOrNull { row -> rowCells(row).sumOf { cellSpan(it) } }
        ?.coerceAtLeast(1) ?: 1
    val weights = columnWeights(rows, colCount)
    val borderColor = TABLE_BORDER

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .border(NgaAstStyles.HAIRLINE, borderColor)
    ) {
        rows.forEach { row ->
            val cells = rowCells(row)
            if (cells.isEmpty()) {
                Box(
                    modifier = Modifier.padding(
                        horizontal = NgaAstStyles.TABLE_CELL_PADDING_H,
                        vertical = NgaAstStyles.TABLE_CELL_PADDING_V,
                    )
                ) {
                    RenderNodes(row.children, cellStyle)
                }
                return@forEach
            }
            Row(modifier = Modifier.fillMaxWidth()) {
                var column = 0
                cells.forEach { cell ->
                    val span = cellSpan(cell)
                    val weight = (column until (column + span).coerceAtMost(colCount))
                        .sumOf { weights[it].toDouble() }
                        .toFloat()
                    val cellModifier = Modifier
                        .weight(if (weight > 0f) weight else 1f)
                        .drawBehind { drawCellGrid(borderColor) }
                        .padding(
                            horizontal = NgaAstStyles.TABLE_CELL_PADDING_H,
                            vertical = NgaAstStyles.TABLE_CELL_PADDING_V,
                        )
                    Box(modifier = cellModifier) {
                        val cellNodes = trimEdgeBreaks(cell.children)
                        if (cell.tag == "th") {
                            RenderNodes(cellNodes, cellStyle.copy(fontWeight = FontWeight.Bold))
                        } else {
                            RenderNodes(cellNodes, cellStyle)
                        }
                    }
                    column += span
                }
            }
        }
    }
}

private fun rowCells(row: NgaNode.Tagged): List<NgaNode.Tagged> =
    row.children.filterIsInstance<NgaNode.Tagged>().filter { it.tag == "td" || it.tag == "th" }

private fun cellSpan(cell: NgaNode.Tagged): Int =
    (cell.attributes["colspan"]?.toIntOrNull() ?: 1).coerceIn(1, 16)

private fun cellWidthPercent(cell: NgaNode.Tagged): Float? =
    cell.attributes["width"]?.toFloatOrNull()?.takeIf { it > 0f && it <= 100f }

/**
 * 列宽：`[td width=30]` 是百分比，没写 width 的列均分剩下的百分比。
 * 全都写了 width 时按写的值走，总和不到 100 的差额不再补，交给 Row 的 weight 归一。
 */
private fun columnWeights(rows: List<NgaNode.Tagged>, colCount: Int): FloatArray {
    val weights = FloatArray(colCount)
    rows.forEach { row ->
        var column = 0
        rowCells(row).forEach { cell ->
            val span = cellSpan(cell)
            val width = cellWidthPercent(cell)
            if (width != null && span == 1 && column < colCount && weights[column] == 0f) {
                weights[column] = width
            }
            column += span
        }
    }
    val empty = weights.count { it <= 0f }
    if (empty > 0) {
        val used = weights.filter { it > 0f }.sum()
        val remaining = (100f - used).takeIf { it > 0f } ?: 100f
        val each = remaining / empty
        for (i in weights.indices) {
            if (weights[i] <= 0f) weights[i] = each
        }
    }
    return weights
}

/** 只画左边线和下边线，避免相邻单元格重叠成双线 */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawCellGrid(color: Color) {
    val stroke = 1.dp.toPx()
    drawLine(color, Offset(0f, 0f), Offset(0f, size.height), stroke)
    drawLine(color, Offset(0f, size.height - stroke / 2f), Offset(size.width, size.height - stroke / 2f), stroke)
}

/**
 * 楼中楼，对应 `html_comment_template.html`：
 * `<br/><br/>评论<hr/><br/>` + 一张 border 1px #a1a1a1 的表格，
 * 每行 td padding 8px，内容是 32px 圆头像 + 加粗「作者 (时间)」+ 正文。
 */
@Composable
internal fun CommentsBlock(comments: List<NgaAstComment>, textStyle: TextStyle) {
    if (comments.isEmpty()) return
    Spacer(Modifier.height(4.dp))
    Text(text = "评论", style = textStyle)
    HorizontalDivider()
    Spacer(Modifier.height(4.dp))
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .border(NgaAstStyles.HAIRLINE, NgaAstStyles.COMMENT_BORDER)
    ) {
        comments.forEachIndexed { index, comment ->
            if (index > 0) {
                HorizontalDivider(color = NgaAstStyles.COMMENT_BORDER, thickness = NgaAstStyles.HAIRLINE)
            }
            Row(modifier = Modifier.fillMaxWidth().padding(NgaAstStyles.COMMENT_CELL_PADDING)) {
                CommentAvatar(
                    model = comment.avatarUrl ?: "file:///android_asset/default_avatar.png",
                    contentDescription = comment.author,
                )
                Spacer(Modifier.width(6.dp))
                Column(modifier = Modifier.weight(1f)) {
                    // WebView 里「加粗作者 (时间)」和评论正文是连排的，中间不换行；
                    // 只有正文里出现块级元素（图片、引用等）时才退回上下两段。
                    val bodyNodes = comment.content?.nodes.orEmpty()
                    val diceResults = remember(comment.content, comment.authorId, comment.tid, comment.pid) {
                        evaluateDiceNodes(bodyNodes, comment.authorId, comment.tid, comment.pid)
                    }
                    val head = buildString {
                        append(comment.author.orEmpty())
                        if (!comment.postTime.isNullOrBlank()) append(" (").append(comment.postTime).append(")")
                    }
                    CompositionLocalProvider(LocalDiceResults provides diceResults) {
                        if (bodyNodes.any { isBlockNode(it) }) {
                            Text(text = head, style = textStyle.copy(fontWeight = FontWeight.Bold))
                            RenderNodes(bodyNodes, textStyle)
                        } else {
                            val inline = buildInlineText(bodyNodes)
                            val merged = buildAnnotatedString {
                                withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                                    append(head)
                                }
                                append(inline.text)
                            }
                            Text(
                                text = merged,
                                inlineContent = inline.inlineContent,
                                style = textStyle,
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * 附件，对应 `HtmlAttachmentBuilder`：`<br/><br/>附件<hr/><br/>` +
 * 一张 border 1px #b9986e、文字 #6b2d25 的表。
 *
 * 默认折叠，只留一行「显示全部附件（N）」入口，点开才铺出内容。
 * 早先这里是直接出缩略图、省一步点击，但正文已经内联过同一张图的楼层会上下各来一份，
 * 和 WebView 的表现对不上（网页版附件区本身就是折叠的），所以改成折叠。
 * 展开状态归调用方持有（[NgaAstPostView] 按楼层重置），这里只负责画和回报点击。
 */
@Composable
internal fun AttachmentBlock(
    attachments: List<NgaAstAttachment>,
    textStyle: TextStyle,
    expanded: Boolean,
    onExpand: () -> Unit,
) {
    if (attachments.isEmpty()) return
    Spacer(Modifier.height(4.dp))
    Text(text = "附件", style = textStyle)
    HorizontalDivider()
    if (!expanded) {
        Text(
            text = "显示全部附件（${attachments.size}）",
            style = textStyle.copy(color = NgaAstStyles.ATTACH_TEXT),
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onExpand() }
                .padding(vertical = 6.dp),
        )
        return
    }
    val context = LocalContext.current
    // 同一楼的图片附件当作一个画廊，点开可以在附件之间左右翻，和 WebView 点图行为一致
    val imageUrls = attachments.filter { it.isImage }.map { it.url }.toTypedArray()
    Spacer(Modifier.height(4.dp))
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .border(NgaAstStyles.HAIRLINE, NgaAstStyles.ATTACH_BORDER)
            .padding(6.dp)
    ) {
        attachments.forEach { attachment ->
            if (attachment.isImage) {
                // 图片附件：帖内直接出图，跟 WebView 点「点击显示附件」后的结果一致；
                // 点图走 App 内的 ImageZoomActivity（PhotoView，可缩放），不再踢到系统浏览器。
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            openInAppGallery(context, imageUrls, attachment.url)
                        }
                        .padding(vertical = 2.dp)
                ) {
                    // 附件缩略图的 url 本身就是最终地址（没有「原始形态」这一说），
                    // sizeKey 用默认的 url 即可，和加载完成后回写用的键是同一个
                    AstRemoteImage(url = attachment.thumbUrl ?: attachment.url)
                }
            } else {
                Text(
                    text = attachment.label,
                    style = textStyle.copy(color = NgaAstStyles.ATTACH_TEXT),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { openNgaLink(context, attachment.url) }
                        .padding(vertical = 2.dp),
                )
            }
        }
    }
}

/**
 * 热点回复，对应网页版 0 楼正文之后那组气泡。
 *
 * 网页版这块先有一行灰色小标题「热点回复」，再是「圆形头像 + 浅色气泡」：
 * 气泡第一行作者，下面是正文，末尾灰色的「…… [原帖]」指向被挑出来的那一楼。
 * 标题必须跟网页版一致——没有它，这组气泡和 0 楼正文之间没有界线，
 * 读者会以为是被引用的楼层内容。网页版标题是灰色、比正文小一号，这里照抄。
 */
@Composable
internal fun HotReplyBlock(
    replies: List<NgaAstHotReply>,
    textStyle: TextStyle,
    currentTid: Int = 0,
) {
    if (replies.isEmpty()) return
    val context = LocalContext.current
    val dark = NgaAstStyles.isDark()
    val background = NgaAstStyles.hotReplyBackground(dark)
    val border = NgaAstStyles.hotReplyBorder(dark)
    val shape = RoundedCornerShape(8.dp)
    val nameStyle = textStyle.copy(
        fontSize = textStyle.fontSize * 0.85f,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.primary,
    )
    val tailStyle = textStyle.copy(
        fontSize = textStyle.fontSize * 0.8f,
        color = LocalContentColor.current.copy(alpha = 0.55f),
    )
    // 网页版这行标题是灰色、比正文小一号，与气泡之间只隔一点点
    val titleStyle = textStyle.copy(
        fontSize = textStyle.fontSize * 0.95f,
        color = LocalContentColor.current.copy(alpha = 0.5f),
    )
    Spacer(Modifier.height(6.dp))
    Text(
        text = "热点回复",
        style = titleStyle,
        modifier = Modifier.padding(top = 2.dp, bottom = 4.dp),
    )
    Column(modifier = Modifier.fillMaxWidth()) {
        replies.forEach { reply ->
            Row(modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                CommentAvatar(
                    model = reply.avatarUrl ?: "file:///android_asset/default_avatar.png",
                    contentDescription = reply.author,
                )
                Spacer(Modifier.width(6.dp))
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(shape)
                        .background(background)
                        .border(NgaAstStyles.HAIRLINE, border, shape)
                        .padding(horizontal = 8.dp, vertical = 6.dp)
                ) {
                    reply.author?.takeIf { it.isNotBlank() }?.let {
                        Text(text = it, style = nameStyle)
                    }
                    val replyNodes = reply.content?.nodes.orEmpty()
                    val diceResults = remember(reply.content, reply.authorId, reply.tid, reply.pid) {
                        evaluateDiceNodes(replyNodes, reply.authorId, reply.tid, reply.pid)
                    }
                    CompositionLocalProvider(LocalDiceResults provides diceResults) {
                        RenderNodes(replyNodes, textStyle)
                    }
                    // 网页版这里就是一行小灰字，点了回到被引用的那一楼。
                    // 原来按 read.php?tid=…&pid=… 起新页面，帖子页看到 pid 就只请求那一楼，
                    // 于是变成「另开一个只有一楼的新帖子」；网页版是原地滚过去。
                    // 同帖时改发站内跳楼事件，由帖子页切页 + 定位；跨帖才退回 URL 打开。
                    Text(
                        text = "…… [原帖]",
                        style = tailStyle,
                        modifier = Modifier
                            .clickable {
                                if (!locateInThread(reply, currentTid)) {
                                    openNgaLink(
                                        context,
                                        "https://bbs.nga.cn/read.php?tid=${reply.tid}" +
                                            "&page=${maxOf(1, reply.lou / 20 + 1)}",
                                    )
                                }
                            }
                            .padding(top = 2.dp),
                    )
                }
            }
        }
    }
}

/**
 * 「…… [原帖]」的站内定位。
 *
 * 热点回复引用的都是本帖里的楼，所以只有在 tid 与当前帖一致时才算「就地跳」：
 * 发一个 [RxEvent.EVENT_ARTICLE_LOCATE_POST]，由帖子页按 `lou / 20` 切页，
 * 再把**真实楼层号**交给目标页按 `row.lou` 查下标定位（不用 `lou % 20`：
 * 每页固定 20 格、删楼不补位，缺过楼的页里两者对不上）。
 *
 * 但 lou 不一定可信：服务端只给**当前页**的楼填 lou，热评引的是别的页时那条
 * `hotreply` 固定下发 `lou: 0`（实测第 2 页 22 楼的图片楼也是 0）。这种只能把 pid
 * 交给帖子页，让它先翻页找到目标楼再切过去（[RxEvent.EVENT_ARTICLE_LOCATE_PID]）。
 * 主楼的 pid 恒为 0，所以「lou=0 且 pid=0」是合法的 0 楼，按原路径回首页顶。
 *
 * tid 对不上（理论上不会发生）就返回 false，调用方按 URL 打开帖子，不会点了没反应。
 * 楼号是负数（服务端标成无效楼）时不猜，同样交给 URL 兜底。
 */
private fun locateInThread(reply: NgaAstHotReply, currentTid: Int): Boolean {
    if (currentTid <= 0 || reply.tid != currentTid || reply.lou < 0) {
        return false
    }
    val event = when {
        reply.lou > 0 -> RxEvent(RxEvent.EVENT_ARTICLE_LOCATE_POST, reply.lou, reply.tid)
        reply.pid > 0 -> RxEvent(RxEvent.EVENT_ARTICLE_LOCATE_PID, reply.pid, reply.tid)
        else -> RxEvent(RxEvent.EVENT_ARTICLE_LOCATE_POST, 0, reply.tid)
    }
    RxBus.getInstance().post(event)
    return true
}

/**
 * 楼层内非内联位置的链接点击。
 *
 * 与 [NgaAstRenderer] 里给 RenderAst 装的那个 handler 同口径：先让应用内路由消化
 * （帖子 / 版块 / 用户 / 看图），消化不了才交给系统。附件、热点回复这些块级组件
 * 不在 RenderAst 的 CompositionLocalProvider 内，不能依赖 `LocalUriHandler.current`。
 */
internal fun openNgaLink(context: Context, url: String) {
    if (!runCatching { NgaLinkRouter.open(context, url) }.getOrDefault(false)) {
        NgaLinkRouter.openExternally(context, url)
    }
}

/**
 * 用 App 内的图片查看页打开，和 WebView 里点图走的是同一个 Activity
 * （`ImageZoomActivity`，PhotoView 支持双指缩放、左右翻页）。
 */
internal fun openInAppGallery(context: Context, urls: Array<String>, currentUrl: String) {
    runCatching {
        context.startActivity(
            Intent(context, ImageZoomActivity::class.java).apply {
                putExtra(ImageZoomActivity.KEY_GALLERY_URLS, urls)
                putExtra(ImageZoomActivity.KEY_GALLERY_CUR_URL, currentUrl)
            }
        )
    }
}

/**
 * 投票块，对应网页版首楼里的投票区。
 *
 * 普通投票按网页版的版式画：灰色「投票」小标题、每项一行「选项 + 单选框 + 票数占比 +
 * 进度条」，下面一行「共计 N 人投票 共计 N 票 最多选择 N 项」，最后是投票按钮。
 * 评分 / 总分 / 投注没有单选语义，仍按 `HtmlVoteBuilder` 的文字行显示；
 * 投注的输入动作留在菜单里的投票弹窗。
 *
 * 提交走 `VoteTask`，与网页版同一个 `nuke.php?__lib=vote&__act=vote` 入口；
 * 成功后只把票数、总票数和 done 并进当前模型，不整页重拉。
 */
@Composable
internal fun VoteBlock(vote: NgaAstVote, textStyle: TextStyle, tid: Int, readOnly: Boolean = false) {
    if (!vote.isPoll) {
        if (vote.lines.isEmpty()) return
        Spacer(Modifier.height(4.dp))
        HorizontalDivider()
        Column(modifier = Modifier.fillMaxWidth()) {
            vote.lines.forEach { line ->
                Text(text = line, style = textStyle)
            }
        }
        return
    }

    val dark = NgaAstStyles.isDark()
    val accent = MaterialTheme.colorScheme.primary
    var selected by remember(vote) { mutableStateOf(vote.doneIds) }
    val task = remember { VoteTask() }
    val canInteract = !readOnly && !vote.ended && !vote.voted && !vote.submitting

    Spacer(Modifier.height(4.dp))
    HorizontalDivider()
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Text(
            text = "投票",
            style = textStyle.copy(fontWeight = FontWeight.Bold),
            color = LocalContentColor.current.copy(alpha = 0.55f),
            modifier = Modifier.padding(vertical = 2.dp),
        )
        HorizontalDivider(color = LocalContentColor.current.copy(alpha = 0.2f))

        vote.options.forEach { option ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(enabled = canInteract) {
                        selected = toggleVoteSelection(selected, option.id, vote.maxSelect)
                    }
                    .padding(vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = option.label,
                    style = textStyle,
                    modifier = Modifier.weight(1f),
                )
                VoteMark(checked = option.id in selected, multi = vote.maxSelect > 1, accent = accent)
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "${option.count}票 ${formatVotePercent(vote.percentOf(option))}",
                    style = textStyle.copy(fontWeight = FontWeight.Bold, textAlign = TextAlign.End),
                    // 至少保留 96dp 并右对齐，常规票数下各行进度条左缘对齐；
                    // 极端大数或大字号时向左撑开，不再向右覆盖紧邻的进度条
                    modifier = Modifier.widthIn(min = 96.dp),
                    maxLines = 1,
                    softWrap = false,
                )
                Spacer(Modifier.width(8.dp))
                VoteBar(fraction = if (vote.totalVotes > 0) option.count.toFloat() / vote.totalVotes else 0f)
            }
        }

        Spacer(Modifier.height(2.dp))
        Text(text = voteSummary(vote), style = textStyle)
        Spacer(Modifier.height(6.dp))

        val buttonText = when {
            vote.submitting -> "提交中…"
            vote.voted -> "已投票"
            vote.ended -> "投票已结束"
            else -> "投票"
        }
        val canSubmit = canInteract && selected.isNotEmpty() && tid > 0
        val buttonBackground = NgaAstStyles.voteButton(dark)
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(2.dp))
                .background(if (canSubmit) buttonBackground else buttonBackground.copy(alpha = 0.45f))
                .clickable(enabled = canSubmit) {
                    vote.submitting = true
                    val ids = selected.toList()
                    task.execute(tid, ids) { success, message ->
                        vote.submitting = false
                        if (success) {
                            vote.applyVote(ids)
                            selected = vote.doneIds
                            ActivityUtils.showToast(message.ifBlank { "操作成功" })
                        } else {
                            ActivityUtils.showToast(message.ifBlank { "投票失败，请重试" })
                        }
                    }
                }
                .padding(horizontal = 14.dp, vertical = 5.dp),
        ) {
            Text(
                text = buttonText,
                style = textStyle,
                color = LocalContentColor.current.copy(alpha = if (canSubmit) 0.9f else 0.45f),
            )
        }
    }
}

/**
 * 点一行切换选中：单选直接替换，多选到上限时提示并不再增加
 * （网页版提交时才弹「不能投注超过 X 项」，这里点的时候就拦掉，少一次白提交）。
 */
private fun toggleVoteSelection(current: Set<String>, id: String, maxSelect: Int): Set<String> {
    if (maxSelect <= 1) return setOf(id)
    if (id in current) return current - id
    if (current.size >= maxSelect) {
        ActivityUtils.showToast("最多选择${maxSelect}项")
        return current
    }
    return current + id
}

@Composable
private fun VoteMark(checked: Boolean, multi: Boolean, accent: Color) {
    val shape = if (multi) RoundedCornerShape(2.dp) else CircleShape
    val borderColor = if (checked) accent else LocalContentColor.current.copy(alpha = 0.45f)
    Box(
        modifier = Modifier
            .size(16.dp)
            .clip(shape)
            .background(if (checked) accent.copy(alpha = 0.15f) else Color.Transparent)
            .border(1.2.dp, borderColor, shape),
        contentAlignment = Alignment.Center,
    ) {
        if (checked) {
            Box(
                modifier = Modifier
                    .size(if (multi) 8.dp else 7.dp)
                    .clip(shape)
                    .background(accent)
            )
        }
    }
}

/** 网页版投票结果右侧那条横条：浅色轨道 + 按占比填充的深色条 */
@Composable
private fun VoteBar(fraction: Float) {
    val dark = NgaAstStyles.isDark()
    Box(
        modifier = Modifier
            .width(68.dp)
            .height(10.dp)
            .clip(RoundedCornerShape(1.dp))
            .background(NgaAstStyles.voteTrack(dark)),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(fraction.coerceIn(0f, 1f))
                .fillMaxHeight()
                .background(NgaAstStyles.voteBar(dark)),
        )
    }
}

private fun voteSummary(vote: NgaAstVote): String {
    val summary = StringBuilder()
        .append("共计").append(vote.totalUsers).append("人投票")
        .append(" 共计").append(vote.totalVotes).append("票")
        .append(" 最多选择").append(vote.maxSelect).append("项")
    if (vote.endTime > 0) {
        val format = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())
        summary.append(" 结束时间 ").append(format.format(Date(vote.endTime * 1000L)))
    }
    return summary.toString()
}

private fun formatVotePercent(percent: Float): String {
    val floored = floor(percent * 10f) / 10f
    return String.format(Locale.US, "%.1f%%", floored)
}

/** 32px 圆头像，对应模板里的 `img.circle`；热点回复也复用这一套 */
@Composable
internal fun CommentAvatar(model: String?, contentDescription: String?) {
    Box(
        modifier = Modifier
            .size(NgaAstStyles.COMMENT_AVATAR_SIZE)
            .clip(CircleShape)
            .background(LocalContentColor.current.copy(alpha = 0.08f))
    ) {
        GlideAsyncImage(
            model = model,
            contentDescription = contentDescription,
            modifier = Modifier.size(NgaAstStyles.COMMENT_AVATAR_SIZE),
            contentScale = androidx.compose.ui.layout.ContentScale.Crop,
        )
    }
}
