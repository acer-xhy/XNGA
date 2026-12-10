package com.client.androidnga.core.parse

import com.alibaba.fastjson2.JSON
import com.alibaba.fastjson2.JSONObject
import com.client.androidnga.core.data.bean.ThreadAttachBean
import com.client.androidnga.core.data.bean.ThreadBean
import com.client.androidnga.core.data.bean.ThreadPageBean
import com.client.androidnga.core.data.bean.ThreadPostBean
import com.client.androidnga.core.data.bean.ThreadUserBean
import com.client.androidnga.core.data.model.ThreadInfo
import com.client.androidnga.core.image.NgaImageHost
import gov.anzong.androidnga.core.IHtmlConfigService

/**
 * 服务端 __output=8 的 JSON 直出会间歇性被截断（同一帖、同一身份稳定卡在同一位置），
 * 但同一时刻 read.php 的网页（HTML）是完整的。
 *
 * 这里把网页数据还原成与 JSON 通道相同的 [ThreadBean] 结构
 * （网页端缺失的 `__T.lastmodify`、楼层 `vote`/`alterinfo`/`level` 等置 0 或 null，由下游按未知处理），
 * 再交给 [ThreadInfoParse.parseThreadInfo] 走原有的原生解析 / 渲染流程，
 * 不截断、不补齐、不丢楼层，用户看到的仍是原生帖子界面。
 */
class ThreadInfoHtmlParse {

    companion object {

        private const val DEFAULT_ATTACH_BASE_VIEW = NgaImageHost.ATTACH_BASE_VIEW

        /**
         * 每楼在网页里的起始标记：<tr id='post1strow0' ...>
         */
        private const val ROW_MARK = "id='post1strow"

        private const val DEFAULT_PAGE_SIZE = 20

        /** 附件脚本的调用前缀（不含左括号）；参数整体按括号配对读取，不再靠正则猜边界 */
        private const val ATTACH_CALL = "ubbcode.attach.load"

        /** 参数开头必须是这两个选择器：同名函数在页面里还有别的调用形态，不能一律当附件块 */
        private val ATTACH_HEADER = Regex("^\\s*'postattach\\d+'\\s*,\\s*'postcontent\\d+'\\s*,")

        /** 数组结束后紧跟的第一个字符串参数就是 pid */
        private val ATTACH_PID = Regex("^\\s*,\\s*'(\\d+)'")

        /**
         * 赞数在网页里不是独立标签，而是塞在楼层按钮脚本的参数里：
         * `commonui.postArg.proc(1, ..., '0,104,0', '22', ...)`。
         *
         * js_read.js 的参数表把这个位置叫 `recommend`，注释写「推荐值,支持,反对」，
         * 取用时 `m.score = i[1]`、`m.score_2 = i[2]`，界面上那对点赞/反对按钮的数字就是它。
         * 实测与 app_api 的 `vote_good` 逐楼一致（19 / 104 / 78 / 31 …）。
         *
         * 只认「引号包起来的三段数字」这一种形态：正文里出现的数字都在 html 转义与 ubbcode 里，
         * 不会被这条正则命中。
         */
        private val VOTE_TRIPLE =
            Regex("commonui\\.postArg\\.proc\\([\\s\\S]{0,800}?'-?\\d+,(-?\\d+),(-?\\d+)'")

        @JvmStatic
        @JvmOverloads
        fun parse(
            html: String,
            config: IHtmlConfigService?,
            page: Int = 1,
            tid: Int = 0
        ): ThreadInfo? {
            return ThreadInfoHtmlParse().parseHtml(html, config, page, tid)
        }

        /**
         * 从一层楼的片段里取赞数。
         *
         * 取不到推荐值时返回 0：与改动前一致，不会把「本来没有」写成别的数字。
         */
        @JvmStatic
        internal fun parseScore(segment: String): Int =
            VOTE_TRIPLE.find(segment)?.groupValues?.get(1)?.toIntOrNull() ?: 0
    }

    fun parseHtml(html: String, config: IHtmlConfigService?, page: Int, tid: Int): ThreadInfo? {
        if (html.isEmpty() || !html.contains(ROW_MARK)) {
            // 不是帖子页（错误页 / 登录页 / 权限不足），交给原有失败逻辑
            return null
        }
        val rowSegments = splitRows(html)
        if (rowSegments.isEmpty()) {
            return null
        }

        val meta = parsePageMeta(html)
        val currentPage = if (meta.currentPage > 0) meta.currentPage else maxOf(page, 1)
        val pageSize = if (meta.pageSize > 0) meta.pageSize else DEFAULT_PAGE_SIZE
        val realTid = if (meta.tid > 0) meta.tid else tid

        val userMap = parseUsers(html)
        val subject = parseSubject(html)
        val attachMap = parseAttachments(html)
        val posts = parsePosts(rowSegments, meta.fid, realTid, currentPage, pageSize, userMap, attachMap)
        if (posts.isEmpty()) {
            return null
        }

        val threadBean = ThreadBean(
            __GLOBAL = buildGlobal(html),
            __T = ThreadPageBean(
                author = null,
                authorid = meta.authorid,
                digest = 0,
                fid = meta.fid,
                jdata = null,
                // 网页没有线程级的「最后修改时间」：整张页面里既没有这个字段，也没有任何可用的时间标记
                // （「本帖最后由…编辑」只出现在被编辑过的楼层上，是楼层级时间）。写 0，由缓存检查按「未知」处理。
                lastmodify = 0,
                // 最后回复时间有：与 replies 同出 `postArg.setDefault`，不读它就是白丢一个版本信号
                lastpost = meta.lastPost,
                lastposter = null,
                locked = 0,
                post_misc_var = null,
                postdate = 0,
                quote_from = 0,
                quote_to = null,
                recommend = 0,
                replies = meta.replies,
                subject = subject,
                this_visit_rows = posts.size,
                tid = realTid,
                topic_misc = null,
                tpid = 0,
                type = meta.type
            ),
            __U = userMap,
            __R = posts,
            __R__ROWS = posts.size,
            __R__ROWS_PAGE = pageSize,
            __ROWS = posts.size,
            __PAGE = currentPage
        )

        val threadInfo = ThreadInfoParse().parseThreadInfo(html, threadBean, config) ?: return null
        // 网页只给出当前页的楼层，判断不了「哪些 lou 被删了」，所以行数一律标成不可信。
        threadInfo.rowsTrusted = false
        // 总楼层数优先取 postArg.setDefault 的 replies（与 JSON 的 __ROWS 完全一致），
        // 取不到时按 __PAGE 里的总页数估算，保证分页不会少。
        // 有 replies 时是精确值（写缓存当基线用），估算值不是，所以单独标一个 rowsExact——
        // 不能拿 rowsTrusted 代替：它管的是「能不能判删楼」，这里管的是「能不能当楼层总数基线」。
        threadInfo.totalRows = when {
            meta.hasReplies -> meta.replies + 1
            meta.totalPages > 0 && currentPage >= meta.totalPages ->
                (meta.totalPages - 1) * meta.pageSize + posts.size
            meta.totalPages > 0 -> meta.totalPages * meta.pageSize
            else -> posts.size
        }
        threadInfo.rowsExact = meta.hasReplies
        return threadInfo
    }

    // ------------------------------------------------------------------
    // 楼层
    // ------------------------------------------------------------------

    private fun splitRows(html: String): List<String> {
        val starts = mutableListOf<Int>()
        var index = html.indexOf(ROW_MARK)
        while (index >= 0) {
            starts.add(index)
            index = html.indexOf(ROW_MARK, index + ROW_MARK.length)
        }
        if (starts.isEmpty()) {
            return emptyList()
        }
        val segments = mutableListOf<String>()
        for (i in starts.indices) {
            val end = if (i + 1 < starts.size) starts[i + 1] else minOf(html.length, starts[i] + 40000)
            segments.add(html.substring(starts[i], end))
        }
        return segments
    }

    private fun parsePosts(
        segments: List<String>,
        fid: Int,
        tid: Int,
        currentPage: Int,
        pageSize: Int,
        userMap: MutableMap<String, String>,
        attachMap: Map<Int, List<ThreadAttachBean>>
    ): Map<String, ThreadPostBean> {
        val posts = LinkedHashMap<String, ThreadPostBean>()
        segments.forEachIndexed { index, segment ->
            val rowPart = segment.substringBefore("</tr>")
            // 即使取不到作者（楼层被屏蔽 / 结构异常）也要保留这一楼，不能丢数据。
            // uid 必须允许负号：匿名楼的锚点是 `uid=-1`（部分场景 `-2`），只写 \d+ 会把它读成 0，
            // 随后被 ensureUser 补成「UID:0」，界面上就没有匿名名了 —— 数据其实在 commonui.userInfo.setAll 的 "-1" 条目里。
            val authorId = firstGroup(rowPart, "uid=(-?\\d+)' id='postauthor")?.toIntOrNull() ?: 0
            val pid = firstGroup(rowPart, "id='pid(\\d+)Anchor'")?.toIntOrNull() ?: 0
            val anchorLou = firstGroup(rowPart, "name='l(\\d+)'")?.toIntOrNull()
            val postDate = firstGroup(rowPart, "id='postdate\\d+'[^>]*>([^<]*)<")?.let { unescape(it).trim() }
            val subject = firstGroup(rowPart, "<h3 id='postsubject\\d+'>([\\s\\S]*?)</h3>")
                ?.let { normalize(it) }
                ?.trim()
                ?: ""
            val content = parseContent(rowPart)
            val fromClient = firstGroup(segment, "postArg\\.proc[\\s\\S]*?'(\\d+ [^'\\n]{0,24})'")
            // 赞数：网页把「推荐值,支持,反对」写成一层楼的脚本参数，支持数才是界面上那个赞
            val score = parseScore(segment)

            val postBean = ThreadPostBean().apply {
                this.tid = tid
                this.fid = fid
                this.authorid = authorId
                this.pid = pid
                this.subject = subject
                this.content = content
                this.postdate = postDate
                this.from_client = fromClient
                // 不读这一项，回退到网页解析时整页赞数恒为 0，而且会被原样写进缓存，刷新也不恢复
                this.score = score
                this.lou = resolveLou(anchorLou, currentPage, pageSize, index)
                this.level = null
                this.alterinfo = null
                this.vote = null
                // 附件在网页里不是正文 img，而是行间的 ubbcode.attach.load(...)：
                // 不还原这一块，回退到网页解析时「附件」区整块消失，正文里的相对路径也没人接。
                this.attachs = attachMap[pid]?.let { list ->
                    list.withIndex().associate { it.index.toString() to it.value }
                }
            }
            posts[posts.size.toString()] = postBean
            ensureUser(userMap, authorId)
        }
        return posts
    }

    private fun parseContent(rowPart: String): String {
        val raw = firstGroup(rowPart, "<p id='postcontent\\d+'[^>]*>([\\s\\S]*?)</p>")
            ?: firstGroup(rowPart, "<span id='postcontent\\d+'[^>]*>([\\s\\S]*?)</span>")
            ?: ""
        return normalize(raw)
    }

    /**
     * 网页正文是与 JSON 完全相同的 UBB 文本，只是用 <br/> 表示换行、并对少量字符做了 HTML 转义。
     */
    /**
     * 网页版把附件塞在行间的 `ubbcode.attach.load('postattachN','postcontentN',[ {...} ],'pid','tid','uid','ts','lou')`，
     * 正文（postcontent）里只有指向附件的相对路径 BBCode，真正的文件清单在这儿。
     *
     * 按第一个参数（pid）索引：它与 `id='pidNAnchor'` 一一对应；lou 会因分页起点、删楼而偏移，对不上。
     * 解析不出来时返回空表，楼层照常产出，只是没有附件区（与改动前一致，不会更差）。
     *
     * 用括号配对而不是一条正则：真机上出现过单楼 68 条附件的帖子，数组长到任何固定长度的
     * 惰性匹配窗口都会提前收尾；附件名里带 `]` 或 `)` 时，纯字符类匹配还会把边界算错，
     * 结果是整块附件静默消失、不报错。这里先定位调用、再按引号感知的括号配对取数组。
     */
    internal fun parseAttachments(html: String): Map<Int, List<ThreadAttachBean>> {
        val result = HashMap<Int, List<ThreadAttachBean>>()
        var cursor = 0
        while (true) {
            val marker = html.indexOf(ATTACH_CALL, cursor)
            if (marker < 0) {
                break
            }
            val argsOpen = marker + ATTACH_CALL.length
            val argsClose = findClosing(html, argsOpen)
            if (argsClose < 0) {
                // 脚本被写坏了：后面的边界都不可信，停在这里，已解析到的照常返回
                break
            }
            cursor = argsClose + 1

            val args = html.substring(argsOpen + 1, argsClose)
            if (!ATTACH_HEADER.containsMatchIn(args)) {
                continue
            }
            val arrayOpen = args.indexOf('[')
            if (arrayOpen < 0) {
                continue
            }
            val arrayClose = findClosing(args, arrayOpen)
            if (arrayClose < 0) {
                continue
            }
            val pid = ATTACH_PID.find(args.substring(arrayClose + 1))
                ?.groupValues?.get(1)?.toIntOrNull() ?: continue
            val list = parseAttachArray(args.substring(arrayOpen + 1, arrayClose))
            if (list.isNotEmpty()) {
                result[pid] = list
            }
        }
        return result
    }

    /**
     * 从 [openIndex]（指向左括号）起找配对的右括号并返回其下标，找不到返回 -1。
     *
     * 必须跳过字符串字面量：附件名、描述里出现括号时按裸字符计数会把边界算歪。
     * 同时识别 `\` 转义，避免 `\'` 提前结束字符串。
     */
    private fun findClosing(text: String, openIndex: Int): Int {
        val open = text[openIndex]
        val close = when (open) {
            '(' -> ')'
            '[' -> ']'
            '{' -> '}'
            else -> return -1
        }
        var depth = 0
        var quote = ' '
        var escaped = false
        var i = openIndex
        while (i < text.length) {
            val c = text[i]
            if (quote != ' ') {
                when {
                    escaped -> escaped = false
                    c == '\\' -> escaped = true
                    c == quote -> quote = ' '
                }
            } else {
                when (c) {
                    '\'', '"' -> quote = c
                    open -> depth++
                    close -> {
                        depth--
                        if (depth == 0) {
                            return i
                        }
                    }
                }
            }
            i++
        }
        return -1
    }

    /**
     * 数组体是 JS 字面量（单引号、键名不带引号），不是 JSON，不能直接丢给 fastjson2。
     * 每个元素形如 `{aid:'',url:'mon_202611/28/x.jpg',name:'x.jpg',type:'img',thumb:'56',dscp:'',size:'84',url_utf8_org_name:'temp.jpg'}`。
     */
    internal fun parseAttachArray(body: String): List<ThreadAttachBean> {
        val list = mutableListOf<ThreadAttachBean>()
        val objectPattern = Regex("\\{([^{}]*)\\}")
        val fieldPattern = Regex("([A-Za-z_][A-Za-z0-9_]*)\\s*:\\s*'([^']*)'")
        for (objectMatch in objectPattern.findAll(body)) {
            val fields = HashMap<String, String>()
            for (field in fieldPattern.findAll(objectMatch.groupValues[1])) {
                fields[field.groupValues[1]] = field.groupValues[2]
            }
            val url = fields["url"] ?: continue
            if (url.isEmpty()) {
                continue
            }
            list.add(
                ThreadAttachBean().apply {
                    this.attachurl = url
                    this.name = fields["name"] ?: url.substringAfterLast('/')
                    this.type = fields["type"] ?: "img"
                    this.thumb = fields["thumb"]
                    this.dscp = fields["dscp"]
                    this.aid = fields["aid"]
                    this.size = fields["size"]?.toIntOrNull() ?: 0
                    this.url_utf8_org_name = fields["url_utf8_org_name"]
                    this.ext = this.name?.substringAfterLast('.', "")
                }
            )
        }
        return list
    }

    private fun normalize(raw: String): String {
        var content = raw.replace(Regex("(?i)<br\\s*/?>"), "\n")
        content = unescape(content)
        while (content.endsWith("\n")) {
            content = content.substring(0, content.length - 1)
        }
        return content
    }

    private fun unescape(raw: String): String {
        if (!raw.contains('&')) {
            return raw
        }
        var text = raw
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&apos;", "'")
            .replace("&#39;", "'")
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")
        text = Regex("&#x([0-9a-fA-F]+);").replace(text) { match ->
            val code = match.groupValues[1].toIntOrNull(16)
            if (code != null) String(Character.toChars(code)) else match.value
        }
        text = Regex("&#(\\d+);").replace(text) { match ->
            val code = match.groupValues[1].toIntOrNull()
            if (code != null) String(Character.toChars(code)) else match.value
        }
        return text
    }

    /**
     * 楼层号：网页里的 <a name='lN'> 是页内序号，除首页外需要按当前页换算成全局楼层号。
     * 若服务端直接给出全局楼层号（大于等于换算值），则以服务端为准。
     */
    private fun resolveLou(anchor: Int?, currentPage: Int, pageSize: Int, index: Int): Int {
        val base = (maxOf(currentPage, 1) - 1) * pageSize
        val computed = base + index
        return if (anchor == null || anchor >= computed) anchor ?: computed else computed
    }

    // ------------------------------------------------------------------
    // 用户信息（commonui.userInfo.setAll 里的 JSON 与 JSON 输出的 __U 结构一致）
    // ------------------------------------------------------------------

    private fun parseUsers(html: String): MutableMap<String, String> {
        val userMap = LinkedHashMap<String, String>()
        val json = extractJsonObject(html, "commonui.userInfo.setAll(") ?: return userMap
        val jsonObject = try {
            JSON.parseObject(json)
        } catch (e: Throwable) {
            null
        } ?: return userMap

        for ((key, value) in jsonObject) {
            if (value == null || (value is JSONObject && value.isEmpty())) {
                continue
            }
            if (value is JSONObject) {
                // fastjson 会把值为 null 的字段写进 Kotlin 的非空字段，导致解析用户信息时崩溃，
                // 这里去掉 null 字段，让 ThreadUserBean 使用默认值。
                val clean = JSONObject()
                for ((k, v) in value) {
                    if (v != null) {
                        clean[k] = v
                    }
                }
                userMap[key] = clean.toJSONString()
            } else {
                userMap[key] = JSON.toJSONString(value)
            }
        }

        val groups = try {
            JSON.parseObject(userMap["__GROUPS"] ?: "{}")
        } catch (e: Throwable) {
            null
        }
        if (groups != null) {
            var changed = false
            for ((uid, userJson) in userMap) {
                if (uid.startsWith("__")) {
                    continue
                }
                val memberId = try {
                    JSON.parseObject(userJson, ThreadUserBean::class.java).memberid
                } catch (e: Throwable) {
                    null
                }
                if (memberId == null) {
                    // 没有用户组信息时补一个空组，避免解析用户信息时取不到 group 而整帖失败
                    try {
                        val user = JSON.parseObject(userJson)
                        user?.put("memberid", "-1")
                        if (user != null) {
                            userMap[uid] = user.toJSONString()
                        }
                    } catch (e: Throwable) {
                        // ignore
                    }
                }
                val groupKey = memberId ?: "-1"
                if (!groups.containsKey(groupKey)) {
                    val group = JSONObject()
                    group["0"] = ""
                    groups[groupKey] = group
                    changed = true
                }
            }
            if (changed || !userMap.containsKey("__GROUPS")) {
                userMap["__GROUPS"] = groups.toJSONString()
            }
        }
        return userMap
    }

    /**
     * 用户在 __U 里缺失时（网页对被屏蔽账号不输出资料），补一份最小资料，保证不会因为 NPE 整帖解析失败。
     *
     * 注意这条分支与「匿名楼层」不是一回事：匿名楼在 __U 里是有条目的（键为 -1），
     * 只是条目里不带 rvrc / postnum，走的是正常解析路径。这里补的是连条目都没有的账号。
     */
    private fun ensureUser(userMap: MutableMap<String, String>, authorId: Int) {
        val key = authorId.toString()
        if (userMap.containsKey(key)) {
            return
        }
        val user = JSONObject()
        user["uid"] = authorId
        user["username"] = "UID:$authorId"
        user["memberid"] = "-1"
        // 不补 postnum / rvrc：资料本来就没拿到，占位成 "0" 会显示成"这个号一帖没发过"
        // 和"0.0 威望"，留着缺失即可，解析出的 postCount / reputation 都是 null，
        // 由显示层统一显示「未知」。
        user["yz"] = "0"
        user["buffs"] = JSONObject()
        userMap[key] = user.toJSONString()

        val groups = try {
            JSON.parseObject(userMap["__GROUPS"] ?: "{}")
        } catch (e: Throwable) {
            null
        } ?: return
        if (!groups.containsKey("-1")) {
            val group = JSONObject()
            group["0"] = ""
            groups["-1"] = group
            userMap["__GROUPS"] = groups.toJSONString()
        }
    }

    // ------------------------------------------------------------------
    // 帖子级信息
    // ------------------------------------------------------------------

    private class PageMeta {
        var fid = 0
        var tid = 0
        var authorid = 0
        var type = 0
        var replies = 0

        /**
         * 是否真的从 `postArg.setDefault` 读到了 replies。
         *
         * 不能用 `replies > 0` 代替：0 回复的帖子 replies 就是 0，这时「replies + 1 = 1 楼」依然是精确值；
         * 只有整段参数缺失（下标 11 取不到）才算拿不到，才要走总页数估算。
         */
        var hasReplies = false

        /** 帖子最后回复时间（Unix 秒）。与 replies 同出 `postArg.setDefault`，是线程级的，同一帖每一页都一样 */
        var lastPost = 0
        var currentPage = 0
        var totalPages = 0
        var pageSize = DEFAULT_PAGE_SIZE
    }

    private fun parsePageMeta(html: String): PageMeta {
        val meta = PageMeta()
        firstGroup(html, "__CURRENT_PAGE\\s*=\\s*(\\d+)")?.toIntOrNull()?.let { meta.currentPage = it }
        // __PAGE = {0:'/read.php?tid=xxx',1: 总页数, 2: 当前页, 3: 每页楼层数}
        Regex("__PAGE\\s*=\\s*\\{\\s*0:[^,]*,\\s*1:(\\d+),\\s*2:(\\d+),\\s*3:(\\d+)")
            .find(html)?.let { match ->
                meta.totalPages = match.groupValues[1].toIntOrNull() ?: 0
                if (meta.currentPage <= 0) {
                    meta.currentPage = match.groupValues[2].toIntOrNull() ?: 0
                }
                val rowsPerPage = match.groupValues[3].toIntOrNull() ?: 0
                if (rowsPerPage >= DEFAULT_PAGE_SIZE) {
                    meta.pageSize = rowsPerPage
                }
            }

        val args = firstGroup(html, "commonui\\.postArg\\.setDefault\\(([\\s\\S]*?)\\)")
            ?.let { splitArguments(it) }
        if (args != null && args.size >= 4) {
            meta.fid = args.getOrNull(0)?.toIntOrNull() ?: 0
            meta.tid = args.getOrNull(2)?.toIntOrNull() ?: 0
            meta.authorid = args.getOrNull(3)?.toIntOrNull() ?: 0
            meta.type = args.getOrNull(10)?.toIntOrNull() ?: 0
            meta.replies = args.getOrNull(11)?.toIntOrNull() ?: 0
            // 下标 11 是真的存在才算拿到 replies：0 回复也是精确值，只有整段缺失才要走估算
            meta.hasReplies = args.getOrNull(11)?.toIntOrNull() != null
            // 第 12 位是帖子最后回复时间，第 13 位是本轮格数。
            // 实测（tid 48033369 第 1 页 / 第 6 页，tid 48031199 第 1 页）与 JSON `__T.lastpost` 逐值相同，
            // 且末页的 lastpost 正好等于该页最后一楼的时间 —— 是线程级时间，不是本页最后一楼的时间。
            meta.lastPost = args.getOrNull(12)?.toIntOrNull() ?: 0
        }
        // 最后一页的实参是"本页楼层数"（不是每页楼层数），每页固定按 20 楼换算即可
        if (meta.pageSize < DEFAULT_PAGE_SIZE) {
            meta.pageSize = DEFAULT_PAGE_SIZE
        }
        return meta
    }

    private fun buildGlobal(html: String): String {
        val attachBaseView = firstGroup(html, "__ATTACH_BASE_VIEW\\s*=\\s*'([^']+)'")
            ?.let { if (it.contains("/attachments")) it else "$it/attachments" }
            ?: DEFAULT_ATTACH_BASE_VIEW
        val global = JSONObject()
        global["_ATTACH_BASE_VIEW"] = attachBaseView
        return global.toJSONString()
    }

    private fun parseSubject(html: String): String {
        val fromFirstPost = firstGroup(html, "<h3 id='postsubject0'>([\\s\\S]*?)</h3>")
        if (!fromFirstPost.isNullOrBlank()) {
            return normalize(fromFirstPost).trim()
        }
        val title = firstGroup(html, "<title>([\\s\\S]*?)</title>") ?: return ""
        return unescape(title).replace(" NGA玩家社区", "").trim()
    }

    // ------------------------------------------------------------------
    // 基础工具
    // ------------------------------------------------------------------

    private fun firstGroup(source: String, pattern: String): String? {
        val match = Regex(pattern).find(source) ?: return null
        return if (match.groups.size > 1) match.groupValues[1] else match.value
    }

    /**
     * 从 "commonui.userInfo.setAll(" 之后取出配对的 JSON 对象（对象内部有嵌套与字符串，需要按括号层级匹配）。
     */
    private fun extractJsonObject(source: String, anchor: String): String? {
        val start = source.indexOf(anchor)
        if (start < 0) {
            return null
        }
        val begin = source.indexOf('{', start)
        if (begin < 0) {
            return null
        }
        var depth = 0
        var inString = false
        var escape = false
        for (i in begin until source.length) {
            val c = source[i]
            if (inString) {
                when {
                    escape -> escape = false
                    c == '\\' -> escape = true
                    c == '"' -> inString = false
                }
            } else {
                when (c) {
                    '"' -> inString = true
                    '{' -> depth++
                    '}' -> {
                        depth--
                        if (depth == 0) {
                            return source.substring(begin, i + 1)
                        }
                    }
                }
            }
        }
        return null
    }

    /**
     * 拆分 JS 函数实参：逗号分隔，但要跳过双引号字符串与嵌套括号里的逗号。
     */
    private fun splitArguments(source: String): List<String> {
        val result = mutableListOf<String>()
        val builder = StringBuilder()
        var inString = false
        var escape = false
        var depth = 0
        for (c in source) {
            when {
                inString -> {
                    if (escape) {
                        builder.append(c)
                        escape = false
                    } else if (c == '\\') {
                        builder.append(c)
                        escape = true
                    } else {
                        if (c == '"') {
                            inString = false
                        } else {
                            builder.append(c)
                        }
                    }
                }
                c == '"' -> inString = true
                c == '(' || c == '[' || c == '{' -> {
                    depth++
                    builder.append(c)
                }
                c == ')' || c == ']' || c == '}' -> {
                    depth--
                    builder.append(c)
                }
                (c == ',' && depth == 0) -> {
                    result.add(builder.toString().trim())
                    builder.setLength(0)
                }
                else -> builder.append(c)
            }
        }
        val tail = builder.toString().trim()
        if (tail.isNotEmpty()) {
            result.add(tail)
        }
        return result
    }
}
