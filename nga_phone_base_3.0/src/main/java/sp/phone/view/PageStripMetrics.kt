package sp.phone.view

/**
 * 帖子分页与页码条共用的纯计算，抽出来是为了能跑 JVM 单测（不碰 Android 框架）。
 *
 * 页数口径：**服务端给多少楼就是多少页，不做上限钳制**。155,490 楼的帖子就是 7,775 页，
 * 这是真实数据，裁掉会让跳页、恢复进度、按 pid 找页的上界全部错位。总行数 <= 0 才当作「还不知道」。
 */
object PageStripMetrics {

    /** 每页固定 20 格（服务端删楼不补位，页码一律按 20 格换算） */
    const val PAGE_SIZE = 20

    /** 页码条 item 的自然宽度（dp）：5 位页码（万页帖）也放得下 */
    const val NATURAL_ITEM_WIDTH_DP = 56

    /**
     * 页数 = ceil(totalRows / pageSize)。
     *
     * 用整数运算而不是 `ceil(x / 20.0f)`：浮点在几百万行时会有精度误差，
     * 而页数错一页会让末页判定、进度恢复一起错。totalRows <= 0 或 pageSize <= 0 返回 0，
     * 由调用方当作「还不知道页数」，不要当成 1 页。
     */
    @JvmStatic
    @JvmOverloads
    fun pageCount(totalRows: Int, pageSize: Int = PAGE_SIZE): Int {
        if (totalRows <= 0 || pageSize <= 0) {
            return 0
        }
        // 先除后补，避免 totalRows + pageSize - 1 在 Int.MAX 附近溢出
        val pages = totalRows / pageSize
        return if (totalRows % pageSize == 0) pages else pages + 1
    }

    /**
     * 页码条 item 宽度：limit > 0 按「一屏固定 N 个」均分，否则用自然宽度。
     *
     * 容器还没测量（width == 0）时一律返回自然宽度——此时均分会算出 0，
     * 让 item 宽度为 0 的话接下来连点击都点不到；等 onSizeChanged 再按均分重算。
     */
    @JvmStatic
    fun itemWidth(containerWidth: Int, limit: Int, naturalWidth: Int): Int =
        if (limit > 0 && containerWidth > 0) {
            (containerWidth / limit).coerceAtLeast(1)
        } else {
            naturalWidth.coerceAtLeast(1)
        }

    /** 让某个 item 居中的滚动偏移（从列表起始处算），结果不为负 */
    @JvmStatic
    fun centerOffset(containerWidth: Int, itemWidth: Int): Int =
        ((containerWidth - itemWidth) / 2).coerceAtLeast(0)
}
