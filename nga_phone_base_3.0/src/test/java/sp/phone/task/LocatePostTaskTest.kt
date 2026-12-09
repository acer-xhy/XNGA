package sp.phone.task

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 热点回复按 pid 找页（[LocatePostTask]）。
 *
 * 样本按真实帖子的形状造：每页 20 格、楼号从 0 起，删楼只留空洞不补位，
 * pid 随楼号递增；第 1 页 0 楼是主楼，服务端给的 pid 恒为 0。
 * 真实用例见 tid=48065998：热评里的图片楼 pid=890289287，实际在第 2 页 22 楼，
 * 但接口下发的 hotreply 是 `"lou":0`，所以才需要按 pid 反查页码。
 * 主路（`to=1`）只在 [LocatePostTask.locate] 这一层被测，网络请求本身不在这里测。
 */
class LocatePostTaskTest {

    private fun pages(): Map<Int, List<Pair<Int, Int>>> = mapOf(
        // 第 1 页含主楼 pid=0，其余 pid = 100 + lou
        1 to (0..19).map { if (it == 0) 0 to 0 else (100 + it) to it },
        2 to (20..39).map { (100 + it) to it },
        3 to (40..59).map { (100 + it) to it },
        // 末页只有 14 格
        4 to (60..73).map { (100 + it) to it },
    )

    private class Recorder(
        private val pages: Map<Int, List<Pair<Int, Int>>>,
        private val failAt: Set<Int> = emptySet(),
    ) : LocatePostTask.PageFetcher {
        val requested = mutableListOf<Int>()
        override fun fetch(page: Int): LocatePostTask.PageFetch {
            requested.add(page)
            if (page in failAt) {
                return LocatePostTask.PageFetch.Failed
            }
            return LocatePostTask.PageFetch.Ok(pages[page].orEmpty())
        }
    }

    private class ProbeRecorder(
        private val result: LocatePostTask.Probe,
    ) : LocatePostTask.PidProbe {
        val requested = mutableListOf<Pair<Int, Int>>()
        override fun probe(tid: Int, pid: Int): LocatePostTask.Probe {
            requested.add(tid to pid)
            return result
        }
    }

    @Test
    fun findsOnMiddlePageWithOneRequest() {
        val fetcher = Recorder(pages())
        assertEquals(
            LocatePostTask.Search.Hit(2, 25),
            LocatePostTask.search(125, 4, fetcher),
        )
        // 4 页的帖子先从第 2 页试，正好命中就只发一次
        assertEquals(listOf(2), fetcher.requested)
    }

    @Test
    fun findsOnFirstPage() {
        val fetcher = Recorder(pages())
        assertEquals(
            LocatePostTask.Search.Hit(1, 5),
            LocatePostTask.search(105, 4, fetcher),
        )
        assertEquals(listOf(2, 1), fetcher.requested)
    }

    @Test
    fun findsOnLastPage() {
        val fetcher = Recorder(pages())
        assertEquals(
            LocatePostTask.Search.Hit(4, 65),
            LocatePostTask.search(165, 4, fetcher),
        )
        assertEquals(listOf(2, 3, 4), fetcher.requested)
    }

    @Test
    fun pidNotInThreadReturnsMiss() {
        val fetcher = Recorder(pages())
        assertEquals(LocatePostTask.Search.Miss, LocatePostTask.search(999, 4, fetcher))
        // 一路往右找到底，每页只探一次
        assertEquals(listOf(2, 3, 4), fetcher.requested)
    }

    @Test
    fun pageCountTooLargeStillFindsTarget() {
        // 页数估大（回复数没刷新）时，服务端对越界页码返回最后一页，二分照样收敛到目标楼
        val real = pages()
        val clamped = object : LocatePostTask.PageFetcher {
            override fun fetch(page: Int): LocatePostTask.PageFetch =
                LocatePostTask.PageFetch.Ok(real[if (page > 4) 4 else page].orEmpty())
        }
        assertEquals(
            LocatePostTask.Search.Hit(4, 65),
            LocatePostTask.search(165, 6, clamped),
        )
    }

    @Test
    fun deletedFloorsKeepPidOrder() {
        // 第 2 页缺了 21、24、25 楼：楼号断档，pid 顺序不变
        val gapped = mapOf(
            1 to (0..19).map { if (it == 0) 0 to 0 else (100 + it) to it },
            2 to listOf(120 to 20, 122 to 22, 123 to 23, 126 to 26),
            3 to (40..59).map { (100 + it) to it },
        )
        val fetcher = Recorder(gapped)
        assertEquals(
            LocatePostTask.Search.Hit(2, 22),
            LocatePostTask.search(122, 3, fetcher),
        )
    }

    @Test
    fun fetchFailureAborts() {
        val fetcher = Recorder(pages(), failAt = setOf(2))
        assertEquals(LocatePostTask.Search.Failed, LocatePostTask.search(125, 4, fetcher))
        assertEquals(listOf(2), fetcher.requested)
    }

    @Test
    fun invalidInputDoesNotHitNetwork() {
        val fetcher = Recorder(pages())
        assertEquals(LocatePostTask.Search.Miss, LocatePostTask.search(0, 4, fetcher))
        assertEquals(LocatePostTask.Search.Miss, LocatePostTask.search(125, 0, fetcher))
        assertEquals(emptyList<Int>(), fetcher.requested)
    }

    @Test
    fun probeHitSkipsBinarySearch() {
        // 主路拿到楼号就不再翻页：120 楼在第 7 页
        val probe = ProbeRecorder(LocatePostTask.Probe.Hit(7, 120))
        val fetcher = Recorder(pages())
        val result = LocatePostTask.locate(24882091, 481417265, 12, probe, fetcher)
        assertEquals(LocatePostTask.Result(LocatePostTask.Status.FOUND, 7, 120), result)
        assertEquals(listOf(24882091 to 481417265), probe.requested)
        assertEquals(emptyList<Int>(), fetcher.requested)
    }

    @Test
    fun probeFailedFallsBackToBinarySearch() {
        // 主路网络失败时二分还能救回来
        val probe = ProbeRecorder(LocatePostTask.Probe.Failed)
        val fetcher = Recorder(pages())
        val result = LocatePostTask.locate(48065998, 125, 4, probe, fetcher)
        assertEquals(LocatePostTask.Result(LocatePostTask.Status.FOUND, 2, 25), result)
        assertEquals(listOf(2), fetcher.requested)
    }

    @Test
    fun probeMissAndBinaryMissMeansMissing() {
        // 主路答了「没这楼」、二分也走完没找到：才敢说楼层不存在
        val probe = ProbeRecorder(LocatePostTask.Probe.Miss)
        val fetcher = Recorder(pages())
        val result = LocatePostTask.locate(48065998, 999, 4, probe, fetcher)
        assertEquals(LocatePostTask.Status.MISSING, result.status)
        assertEquals(0, result.page)
    }

    @Test
    fun probeFailedAndBinaryFailedMeansFailed() {
        // 两条路都没连上：是取不到，不能说楼层被删了
        val probe = ProbeRecorder(LocatePostTask.Probe.Failed)
        val fetcher = Recorder(pages(), failAt = setOf(2))
        val result = LocatePostTask.locate(48065998, 125, 4, probe, fetcher)
        assertEquals(LocatePostTask.Status.FAILED, result.status)
    }

    @Test
    fun probeFailedButBinaryFoundIsFound() {
        val probe = ProbeRecorder(LocatePostTask.Probe.Failed)
        val fetcher = Recorder(pages())
        val result = LocatePostTask.locate(48065998, 165, 4, probe, fetcher)
        assertEquals(LocatePostTask.Result(LocatePostTask.Status.FOUND, 4, 65), result)
    }

    @Test
    fun invalidInputSkipsBothPaths() {
        val probe = ProbeRecorder(LocatePostTask.Probe.Hit(2, 25))
        val fetcher = Recorder(pages())
        assertTrue(
            LocatePostTask.locate(0, 125, 4, probe, fetcher).status ==
                LocatePostTask.Status.FAILED
        )
        assertTrue(
            LocatePostTask.locate(48065998, 125, 0, probe, fetcher).status ==
                LocatePostTask.Status.FAILED
        )
        assertEquals(emptyList<Pair<Int, Int>>(), probe.requested)
        assertEquals(emptyList<Int>(), fetcher.requested)
    }
}
