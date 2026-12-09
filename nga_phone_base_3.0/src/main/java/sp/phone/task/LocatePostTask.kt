package sp.phone.task

import com.client.androidnga.core.data.model.ThreadInfo
import com.client.androidnga.core.parse.ThreadInfoParse
import com.justwen.androidnga.base.network.retrofit.RetrofitHelper
import gov.anzong.androidnga.Utils
import gov.anzong.androidnga.account.AccountDataScope
import gov.anzong.androidnga.base.util.ThreadUtils
import gov.anzong.androidnga.db.cache.CacheDatabase
import java.util.concurrent.TimeUnit

/**
 * 热点回复「…… [原帖]」按 pid 找楼层。
 *
 * 为什么不能只靠 lou：服务端只给**当前页**的楼填 lou，热评引用的楼在别的页时
 * `hotreply` 那一条的 `lou` 固定是 0（实测 tid=48065998 的图片楼 pid=890289287
 * 在第 2 页 22 楼，接口照样下发 `"lou":0`）。早先直接按 `lou / 20` 算页，
 * 就会退回第 1 页顶端——用户看到的就是「点原帖没反应 / 跳错地方」。
 *
 * 服务端也没有「pid → 页码」的接口：`read.php?pid=…`（带不带 page 都一样）只回这一楼，
 * 楼号还被归零、`__PAGE` 恒为 1，拿不到它在第几页。所以这里只能自己按 pid 在页里二分：
 * 楼层按 lou 升序、pid 随发帖顺序递增，拿目标 pid 跟某一页的 pid 区间比大小，一次砍一半，
 * n 页最多 ⌈log2 n⌉ 次请求（4 页的帖子通常 1 次就中）。
 *
 * 先翻本地缓存库：目标楼以前浏览过（或整帖缓存过）就直接用它的 page / lou，不联网。
 */
object LocatePostTask {

    private const val FETCH_TIMEOUT_SECONDS = 10L

    /** 结果页从 1 起；page <= 0 表示没找到（楼层被删、页数不对、网络失败） */
    fun interface Callback {
        fun onTarget(page: Int, lou: Int)
    }

    /** 取一页的 (pid, lou)；整页取不到（网络失败、解析失败）返回 null */
    fun interface PageFetcher {
        fun fetch(page: Int): List<Pair<Int, Int>>?
    }

    /**
     * 解析目标楼所在页，回调在主线程。pageCount 用界面当前的页数，只作二分上界。
     */
    fun resolve(tid: Int, pid: Int, pageCount: Int, callback: Callback) {
        if (tid <= 0 || pid <= 0) {
            callback.onTarget(-1, -1)
            return
        }
        ThreadUtils.postOnSubThread {
            val target = fromCache(tid, pid)
                ?: search(pid, pageCount) { page -> fetchPage(tid, page) }
            ThreadUtils.postOnMainThread {
                if (target == null) {
                    callback.onTarget(-1, -1)
                } else {
                    callback.onTarget(target.first, target.second)
                }
            }
        }
    }

    /**
     * 纯逻辑：在 1..pageCount 里按 pid 二分找目标楼，返回（页, 楼号），找不到返回 null。
     *
     * 只按 pid 比较，不假设「pid 与 lou 一一对应」：删楼会让 lou 断档，但 pid 顺序不变。
     * 服务端对越界页码返回最后一页（实测 page=5/6 与 page=4 内容一致），所以页数估大了也不会误判；
     * 页码一律用命中的楼号反算（每页固定 20 格、删楼不补位），不拿「探的是第几页」当结果——
     * 越界那次探到的其实是末页的楼，照探的页号走会切到一个不存在的页。
     */
    fun search(pid: Int, pageCount: Int, fetcher: PageFetcher): Pair<Int, Int>? {
        if (pid <= 0 || pageCount <= 0) {
            return null
        }
        var lo = 1
        var hi = pageCount
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            val rows = fetcher.fetch(mid) ?: return null
            if (rows.isEmpty()) {
                return null
            }
            val hit = rows.firstOrNull { it.first == pid }
            if (hit != null) {
                return louToPage(hit.second) to hit.second
            }
            if (pid > rows.maxOf { it.first }) {
                lo = mid + 1
            } else {
                hi = mid - 1
            }
        }
        return null
    }

    /** 每页固定 20 格、删楼不补位，楼号除以 20 就能反算页码（与帖子页切页的口径一致） */
    private fun louToPage(lou: Int): Int = lou / 20 + 1

    private fun fromCache(tid: Int, pid: Int): Pair<Int, Int>? = runCatching {
        val uid = AccountDataScope.currentUid()
        CacheDatabase.getInstance().cacheDao().loadPostsByPid(uid, tid, listOf(pid))
            .firstOrNull()?.let { it.page to it.lou }
    }.getOrNull()

    private fun fetchPage(tid: Int, page: Int): List<Pair<Int, Int>>? {
        val body = runCatching {
            // getNGAHost() 自带结尾的斜杠
            val url = Utils.getNGAHost() + "read.php?tid=$tid&page=$page&__output=8&noprefix&v2"
            RetrofitHelper.getInstance()
                .service
                .get(url, emptyMap<String, String>())
                .timeout(FETCH_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                .blockingFirst()
        }.getOrNull() ?: return null
        // 只取 pid / lou，不要 HTML：这一段只是「查页」，页面本身交给切过去以后的正常加载
        // （带 HtmlConfigService 完整解析、正常落库）。拿这里的半成品落库会让那一页
        // 显示成 [img] 原文，切过去看到的是「裸 BBCode」而不是图片。
        val info: ThreadInfo = runCatching { ThreadInfoParse.parse(body, null) }.getOrNull() ?: return null
        if (info.postInfoList.isEmpty()) {
            return null
        }
        return info.postInfoList.map { it.pid to it.lou }
    }
}
