package sp.phone.task

import com.client.androidnga.core.data.model.ThreadInfo
import com.client.androidnga.core.parse.ThreadInfoParse
import com.justwen.androidnga.base.network.retrofit.RetrofitHelper
import gov.anzong.androidnga.Utils
import gov.anzong.androidnga.account.AccountDataScope
import gov.anzong.androidnga.base.util.ThreadUtils
import gov.anzong.androidnga.db.cache.CacheDatabase
import okhttp3.Request
import java.nio.charset.Charset
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * 热点回复「…… [原帖]」按 pid 找楼层。
 *
 * 为什么不能只靠 lou：服务端只给**当前页**的楼填 lou，热评引用的楼在别的页时
 * `hotreply` 那一条的 `lou` 固定是 0（实测 tid=48065998 的图片楼 pid=890289287
 * 在第 2 页 22 楼，接口照样下发 `"lou":0`）。早先直接按 `lou / 20` 算页，
 * 就会退回第 1 页顶端——用户看到的就是「点原帖没反应 / 跳错地方」。
 *
 * 找页走两条路，先网页再二分：
 *
 * 1. **主路 `read.php?tid=..&pid=..&to=1`**，和网页版「[原帖]」同一个入口。
 *    服务端按 pid 自己算页，302 到 `read.php?tid=..&page=N#pid..Anchor`，
 *    落地页里目标楼带 `<a id='pid<pid>Anchor'></a><a name='l<lou>'>`，
 *    一次请求就能读到真实楼号（实测 0.25～0.38s；与二分结果在 4 个样本上全一致）。
 *    代价是整页 HTML 回来（约 48KB），比一页 JSON（约 18KB）重。
 * 2. **兜底：按 pid 在页里二分**。楼层按 lou 升序、pid 随发帖顺序递增，
 *    拿目标 pid 跟某一页的 pid 区间比大小，一次砍一半，n 页最多 ⌈log2 n⌉ 次请求。
 *    主路没拿到（网络失败、页里没这个锚点、pid 实际属于别的帖）才走这里。
 *
 * 两条都没成时区分「不存在」和「取不到」：网络失败不能报成「楼层已被删除」。
 * 先翻本地缓存库：目标楼以前浏览过（或整帖缓存过）就直接用它的 page / lou，不联网。
 */
object LocatePostTask {

    private const val FETCH_TIMEOUT_SECONDS = 10L

    /** FOUND 有位置；MISSING 确认没这一楼；FAILED 取不到（网络 / 解析失败），不能断言不存在 */
    enum class Status { FOUND, MISSING, FAILED }

    /** page 从 1 起；MISSING / FAILED 时 page、lou 都是 0 */
    data class Result(val status: Status, val page: Int = 0, val lou: Int = 0) {
        companion object {
            val MISSING = Result(Status.MISSING)
            val FAILED = Result(Status.FAILED)
        }
    }

    fun interface Callback {
        fun onResult(result: Result)
    }

    /** 取一页的 (pid, lou)：解析成功给 [PageFetch.Ok]，网络 / 解析失败才给 [PageFetch.Failed] */
    fun interface PageFetcher {
        fun fetch(page: Int): PageFetch
    }

    /** 按 pid 直接问服务端（`to=1`） */
    fun interface PidProbe {
        fun probe(tid: Int, pid: Int): Probe
    }

    sealed class PageFetch {
        data class Ok(val rows: List<Pair<Int, Int>>) : PageFetch()
        object Failed : PageFetch()
    }

    sealed class Probe {
        data class Hit(val page: Int, val lou: Int) : Probe()

        /** 服务端答了，但没有这一楼（或这个 pid 实际属于别的帖） */
        object Miss : Probe()
        object Failed : Probe()
    }

    sealed class Search {
        data class Hit(val page: Int, val lou: Int) : Search()
        object Miss : Search()
        object Failed : Search()
    }

    /**
     * 解析目标楼所在页，回调在主线程。pageCount 用界面当前的页数，只作二分的上界。
     *
     * 探测跑在自建单线程上：`ThreadUtils.postOnSubThread` 是 core=0 + 无界队列的池，
     * 实际恒 1 条线程、全 App 串行，一次探测最长十秒，不能压在那条线上。
     * 同一 (tid, pid) 的重复点击合并成一次请求，结果一起回。
     */
    fun resolve(tid: Int, pid: Int, pageCount: Int, callback: Callback) {
        if (tid <= 0 || pid <= 0) {
            callback.onResult(Result.FAILED)
            return
        }
        val key = (tid.toLong() shl 32) or pid.toLong()
        synchronized(inflight) {
            val waiters = inflight[key]
            if (waiters != null) {
                waiters.add(callback)
                return
            }
            inflight[key] = mutableListOf(callback)
        }
        executor.execute {
            val cached = fromCache(tid, pid)
            val result = if (cached != null) {
                Result(Status.FOUND, cached.first, cached.second)
            } else {
                runCatching {
                    locate(
                        tid,
                        pid,
                        pageCount,
                        PidProbe { threadId, postId -> probeByPid(threadId, postId) },
                        PageFetcher { page -> fetchPage(tid, page) },
                    )
                }.getOrElse { Result.FAILED }
            }
            val waiters = synchronized(inflight) { inflight.remove(key) }.orEmpty()
            ThreadUtils.postOnMainThread { waiters.forEach { it.onResult(result) } }
        }
    }

    /**
     * 纯逻辑：主路探测 → 兜底二分。两条都没成时按「主路到底连上没有」区分 MISSING / FAILED。
     */
    fun locate(tid: Int, pid: Int, pageCount: Int, probe: PidProbe, fetcher: PageFetcher): Result {
        if (tid <= 0 || pid <= 0 || pageCount <= 0) {
            return Result.FAILED
        }
        val probed = probe.probe(tid, pid)
        if (probed is Probe.Hit) {
            return Result(Status.FOUND, probed.page, probed.lou)
        }
        return when (val searched = search(pid, pageCount, fetcher)) {
            is Search.Hit -> Result(Status.FOUND, searched.page, searched.lou)
            Search.Failed -> Result.FAILED
            // 二分走完没命中：主路也没连上时才敢说「取不到」，否则就是真没有
            Search.Miss -> if (probed is Probe.Failed) Result.FAILED else Result.MISSING
        }
    }

    /**
     * 纯逻辑：在 1..pageCount 里按 pid 二分找目标楼，命中返回（页, 楼号）。
     *
     * 只按 pid 比较，不假设「pid 与 lou 一一对应」：删楼会让 lou 断档，但 pid 顺序不变。
     * 服务端对越界页码返回最后一页（实测 page=5/6 与 page=4 内容一致），所以页数估大了也不会误判；
     * 页码一律用命中的楼号反算（每页固定 20 格、删楼不补位），不拿「探的是第几页」当结果——
     * 越界那次探到的其实是末页的楼，照探的页号走会切到一个不存在的页。
     */
    fun search(pid: Int, pageCount: Int, fetcher: PageFetcher): Search {
        if (pid <= 0 || pageCount <= 0) {
            return Search.Miss
        }
        var lo = 1
        var hi = pageCount
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            val rows = when (val page = fetcher.fetch(mid)) {
                is PageFetch.Ok -> page.rows
                PageFetch.Failed -> return Search.Failed
            }
            if (rows.isEmpty()) {
                return Search.Miss
            }
            val hit = rows.firstOrNull { it.first == pid }
            if (hit != null) {
                return Search.Hit(louToPage(hit.second), hit.second)
            }
            if (pid > rows.maxOf { it.first }) {
                lo = mid + 1
            } else {
                hi = mid - 1
            }
        }
        return Search.Miss
    }

    /** 每页固定 20 格、删楼不补位，楼号除以 20 就能反算页码（与帖子页切页的口径一致） */
    private fun louToPage(lou: Int): Int = lou / 20 + 1

    private fun fromCache(tid: Int, pid: Int): Pair<Int, Int>? = runCatching {
        val uid = AccountDataScope.currentUid()
        CacheDatabase.getInstance().cacheDao().loadPostsByPid(uid, tid, listOf(pid))
            .firstOrNull()?.let { it.page to it.lou }
    }.getOrNull()

    /**
     * 主路：`to=1` 让服务端算页。
     *
     * 服务端回 302 到 `read.php?tid=..&page=N#pid..Anchor`（实测同页 / 跨页 / 带不带 Referer
     * 都是 302），跟随重定向后落地页里目标楼带 `<a id='pid<pid>Anchor'></a><a name='l<lou>'>`，
     * 直接读楼号，页码按 `lou / 20 + 1` 反算，与切页口径一致。
     *
     * 三种情况判 Miss（交给二分）：落地页 tid 不是本帖（pid 实际在别的帖，实测有这种 302）、
     * 页面里没有这个锚点、读到的楼号 <= 0（单楼视图会把楼号归零，不可信）。
     */
    private fun probeByPid(tid: Int, pid: Int): Probe = runCatching {
        // getNGAHost() 自带结尾的斜杠
        val url = Utils.getNGAHost() + "read.php?tid=$tid&pid=$pid&to=1"
        val request = Request.Builder().url(url).get().build()
        probeClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                return Probe.Failed
            }
            val body = response.body?.bytes() ?: return Probe.Failed
            // 跟随 302 之后的地址；tid 对不上说明这个 pid 不在本帖
            val landedTid = Regex("[?&]tid=(\\d+)")
                .find(response.request.url.toString())
                ?.groupValues?.get(1)?.toIntOrNull()
            if (landedTid != null && landedTid != tid) {
                return Probe.Miss
            }
            val lou = Regex("id='pid" + pid + "Anchor'></a><a name='l(\\d+)'")
                .find(String(body, Charset.forName("GB18030")))
                ?.groupValues?.get(1)?.toIntOrNull() ?: return Probe.Miss
            if (lou <= 0) {
                return Probe.Miss
            }
            Probe.Hit(louToPage(lou), lou)
        }
    }.getOrElse { Probe.Failed }

    private fun fetchPage(tid: Int, page: Int): PageFetch {
        val body = runCatching {
            // getNGAHost() 自带结尾的斜杠
            val url = Utils.getNGAHost() + "read.php?tid=$tid&page=$page&__output=8&noprefix&v2"
            RetrofitHelper.getInstance()
                .service
                .get(url, emptyMap<String, String>())
                .timeout(FETCH_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                .blockingFirst()
        }.getOrNull() ?: return PageFetch.Failed
        // 只取 pid / lou，不要 HTML：这一段只是「查页」，页面本身交给切过去以后的正常加载
        // （带 HtmlConfigService 完整解析、正常落库）。拿这里的半成品落库会让那一页
        // 显示成 [img] 原文，切过去看到的是「裸 BBCode」而不是图片。
        val info: ThreadInfo = runCatching { ThreadInfoParse.parse(body, null) }.getOrNull()
            ?: return PageFetch.Failed
        return PageFetch.Ok(info.postInfoList.map { it.pid to it.lou })
    }

    /** 探测的自建单线程：串行执行，也不去挤共享池 */
    private val executor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "locate-post").apply { isDaemon = true }
    }

    /** 进行中的 (tid, pid) -> 等结果的回调；重复点击合并成一次请求 */
    private val inflight = ConcurrentHashMap<Long, MutableList<Callback>>()

    /**
     * 探测用客户端：cookie / UA / 诊断落盘都沿用 RetrofitHelper 那套拦截器，
     * 只把超时压短一点——一页 HTML 十秒还回不来就没必要再等。
     */
    private val probeClient by lazy {
        RetrofitHelper.getInstance()
            .createOkHttpClientBuilder()
            .connectTimeout(FETCH_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .readTimeout(FETCH_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .build()
    }
}
