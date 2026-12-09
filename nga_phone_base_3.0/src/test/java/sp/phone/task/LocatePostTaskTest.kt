package sp.phone.task

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * 热点回复按 pid 找页（[LocatePostTask.search]）。
 *
 * 样本按真实帖子的形状造：每页 20 格、楼号从 0 起，删楼只留空洞不补位，
 * pid 随楼号递增；第 1 页 0 楼是主楼，服务端给的 pid 恒为 0。
 * 真实用例见 tid=48065998：热评里的图片楼 pid=890289287，实际在第 2 页 22 楼，
 * 但接口下发的 hotreply 是 `"lou":0`，所以才需要按 pid 反查页码。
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
        override fun fetch(page: Int): List<Pair<Int, Int>>? {
            requested.add(page)
            if (page in failAt) {
                return null
            }
            return pages[page]
        }
    }

    @Test
    fun findsOnMiddlePageWithOneRequest() {
        val fetcher = Recorder(pages())
        assertEquals(2 to 25, LocatePostTask.search(125, 4, fetcher))
        // 4 页的帖子先从第 2 页试，正好命中就只发一次
        assertEquals(listOf(2), fetcher.requested)
    }

    @Test
    fun findsOnFirstPage() {
        val fetcher = Recorder(pages())
        assertEquals(1 to 5, LocatePostTask.search(105, 4, fetcher))
        assertEquals(listOf(2, 1), fetcher.requested)
    }

    @Test
    fun findsOnLastPage() {
        val fetcher = Recorder(pages())
        assertEquals(4 to 65, LocatePostTask.search(165, 4, fetcher))
        assertEquals(listOf(2, 3, 4), fetcher.requested)
    }

    @Test
    fun pidNotInThreadReturnsNull() {
        val fetcher = Recorder(pages())
        assertNull(LocatePostTask.search(999, 4, fetcher))
        // 一路往右找到底，每页只探一次
        assertEquals(listOf(2, 3, 4), fetcher.requested)
    }

    @Test
    fun pageCountTooLargeStillFindsTarget() {
        // 页数估大（回复数没刷新）时，服务端对越界页码返回最后一页，二分照样收敛到目标楼
        val real = pages()
        val clamped = object : LocatePostTask.PageFetcher {
            override fun fetch(page: Int): List<Pair<Int, Int>>? = real[if (page > 4) 4 else page]
        }
        assertEquals(4 to 65, LocatePostTask.search(165, 6, clamped))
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
        assertEquals(2 to 22, LocatePostTask.search(122, 3, fetcher))
    }

    @Test
    fun fetchFailureAborts() {
        val fetcher = Recorder(pages(), failAt = setOf(2))
        assertNull(LocatePostTask.search(125, 4, fetcher))
        assertEquals(listOf(2), fetcher.requested)
    }

    @Test
    fun invalidInputDoesNotHitNetwork() {
        val fetcher = Recorder(pages())
        assertNull(LocatePostTask.search(0, 4, fetcher))
        assertNull(LocatePostTask.search(125, 0, fetcher))
        assertEquals(emptyList<Int>(), fetcher.requested)
    }
}
