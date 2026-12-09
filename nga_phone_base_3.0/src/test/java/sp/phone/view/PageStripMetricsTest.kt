package sp.phone.view

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 分页与页码条的纯计算。
 *
 * 样本按真实数据取：tid=47288722 有 155,490 楼，进帖直接把主线程卡死的那个帖子；
 * 服务端 `__ROWS` 常比 `replies` 多 1（主楼），两种都要算成 7,775 页，且不许封顶。
 */
class PageStripMetricsTest {

    @Test
    fun pageCountOfRealHugeThreadIsNotClamped() {
        assertEquals(7775, PageStripMetrics.pageCount(155490))
        assertEquals(7775, PageStripMetrics.pageCount(155491))
        // 正好整除时不多算一页
        assertEquals(7774, PageStripMetrics.pageCount(155480))
        // 上限只受 Int 约束，不人为截断
        assertEquals(100000, PageStripMetrics.pageCount(2_000_000))
    }

    @Test
    fun pageCountOfSmallThreads() {
        assertEquals(1, PageStripMetrics.pageCount(1))
        assertEquals(1, PageStripMetrics.pageCount(20))
        assertEquals(2, PageStripMetrics.pageCount(21))
        assertEquals(5, PageStripMetrics.pageCount(100))
    }

    @Test
    fun pageCountIgnoresUnknownTotal() {
        assertEquals(0, PageStripMetrics.pageCount(0))
        assertEquals(0, PageStripMetrics.pageCount(-1))
        assertEquals(0, PageStripMetrics.pageCount(100, pageSize = 0))
    }

    @Test
    fun itemWidthSplitsWhenLimitIsSet() {
        assertEquals(200, PageStripMetrics.itemWidth(1000, 5, 168))
        // 一屏只放 1 个 = 整条宽度
        assertEquals(1000, PageStripMetrics.itemWidth(1000, 1, 168))
    }

    @Test
    fun itemWidthFallsBackToNaturalBeforeMeasure() {
        // 容器还没测量时按自然宽度，避免算出 0 宽导致点不到
        assertEquals(168, PageStripMetrics.itemWidth(0, 5, 168))
        assertEquals(168, PageStripMetrics.itemWidth(1000, 0, 168))
        assertEquals(1, PageStripMetrics.itemWidth(1000, 0, 0))
    }

    @Test
    fun centerOffsetNeverNegative() {
        assertEquals(400, PageStripMetrics.centerOffset(1000, 200))
        // item 比容器还宽时贴左侧，不能返回负数（scrollToPositionWithOffset 会把它当反向偏移）
        assertEquals(0, PageStripMetrics.centerOffset(100, 200))
        assertEquals(0, PageStripMetrics.centerOffset(0, 56))
    }
}
