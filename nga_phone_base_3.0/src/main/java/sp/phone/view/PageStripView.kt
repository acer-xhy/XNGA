package sp.phone.view

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.util.AttributeSet
import android.util.TypedValue
import android.view.GestureDetector
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import gov.anzong.androidnga.R
import sp.phone.theme.ThemeManager

/**
 * 帖子页的页码条（第 1 页、第 2 页……）。
 *
 * **为什么不是 TabLayout**：TabLayout 是「一页一个 View」，调用方按页数建 tab。
 * 155,490 楼的帖子有 7,775 页，主线程会一次性建 7,775 个 TabView（每个都要 inflate 一个
 * AppCompatTextView），建完触发重建时再全量移除；建的过程中主线程不回 Looper，消息队列越堆越长，
 * 移除阶段每个 tab 的 detach 又要扫一遍队列 —— 实测主线程 100% CPU 十几分钟、两次 ANR。
 * 这里换成横向 RecyclerView：页数只影响 `adapter.itemCount`，真正建出来的 View 永远只有可见的十几个，
 * 页数是 5 还是 7,775 都只有一次的绑定成本。
 *
 * **调用约束**：只在主线程使用（直接改 adapter 状态并刷新）。顺序上先
 * [setTabOnScreenLimit] / [setPageCount]（或 [setPageLabels]），再 [setCurrentPage]
 * （否则新页数尚未生效，目标页会被按旧 `pageCount` 提前钳制）；
 * 页数缩小时由 [setPageCount] / [setPageLabels] 内部负责把已选中的旧下标钳回有效范围。
 *
 * **别再退回「按页数建 View」**：一旦有人把 itemCount 换成真实 View 数量（或者套回 TabLayout），
 * 上面那个 ANR 就会原样复现，且只在超长帖触发，日常自测发现不了。
 */
class PageStripView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : RecyclerView(context, attrs, defStyleAttr) {

    private val stripAdapter = StripAdapter()

    /** 总页数，至少 1（还没拿到回复数时也显示一页，和旧行为一致） */
    private var pageCount = 1

    /** 当前选中页下标（0 起） */
    private var selectedIndex = 0

    /** 缓存页那种「页码不连续」的场景用它给 item 贴文案；null 表示按下标 +1 显示 */
    private var labels: List<String>? = null

    /** 大于 0 表示一屏固定显示这么多页（宽度均分），0 表示自然宽度、可横滑 */
    private var onScreenLimit = 0

    private var onPageClickListener: OnPageClickListener? = null

    private var onDoubleTapListener: OnDoubleTapListener? = null

    private var doubleTapDetector: GestureDetector? = null

    private val naturalItemWidth = dp(PageStripMetrics.NATURAL_ITEM_WIDTH_DP.toFloat())

    private val accent: Int = runCatching {
        ThemeManager.getInstance().getAccentColor(context)
    }.getOrNull()?.takeIf { it != 0 } ?: Color.rgb(0, 130, 200)

    /** 选中页用主文字色、其余用次要文字色，配合 itemView.isSelected 由 ColorStateList 自动切换 */
    private val textColors: ColorStateList = run {
        val styled = context.obtainStyledAttributes(
            intArrayOf(android.R.attr.textColorPrimary, android.R.attr.textColorSecondary)
        )
        val primary = styled.getColorStateList(0)?.defaultColor ?: Color.DKGRAY
        val secondary = styled.getColorStateList(1)?.defaultColor ?: primary
        styled.recycle()
        ColorStateList(
            arrayOf(intArrayOf(android.R.attr.state_selected), intArrayOf()),
            intArrayOf(primary, secondary)
        )
    }

    init {
        layoutManager = LinearLayoutManager(context, HORIZONTAL, false)
        adapter = stripAdapter
        // 选中态切换只改两个 item，不需要动画；动画反而会在快速翻页时积压
        itemAnimator = null
        overScrollMode = OVER_SCROLL_NEVER
    }

    private fun dp(value: Float): Int = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP, value, resources.displayMetrics
    ).toInt()

    private fun itemWidth(): Int = PageStripMetrics.itemWidth(width, onScreenLimit, naturalItemWidth)

    /** 页码数量变化后刷新列表。只影响可见 item，不会按页数建 View */
    fun setPageCount(count: Int) {
        val safe = if (count > 0) count else 1
        if (safe == pageCount && labels == null) {
            return
        }
        pageCount = safe
        labels = null
        selectedIndex = selectedIndex.coerceIn(0, safe - 1)
        stripAdapter.notifyDataSetChanged()
    }

    /** 缓存页那种「页码不连续」的场景（只列已缓存的页），文案按传入列表走，条数就是总页数 */
    fun setPageLabels(pageLabels: List<String>) {
        pageCount = if (pageLabels.isEmpty()) 1 else pageLabels.size
        labels = ArrayList(pageLabels)
        selectedIndex = selectedIndex.coerceIn(0, pageCount - 1)
        stripAdapter.notifyDataSetChanged()
    }

    /**
     * @param tabLimit 大于 0 表示一屏固定显示这么多页（宽度均分，对应旧 TabLayout 的 MODE_FIXED），
     *                 0 表示按内容宽度滚动（MODE_SCROLLABLE）
     */
    fun setTabOnScreenLimit(tabLimit: Int) {
        val safe = tabLimit.coerceAtLeast(0)
        if (safe == onScreenLimit) {
            return
        }
        onScreenLimit = safe
        stripAdapter.notifyDataSetChanged()
    }

    /** 高亮第 index 页并把它滚到中间（跟随 ViewPager 翻页） */
    fun setCurrentPage(index: Int) {
        val target = index.coerceIn(0, (pageCount - 1).coerceAtLeast(0))
        if (target == selectedIndex) {
            return
        }
        val previous = selectedIndex
        selectedIndex = target
        if (previous in 0 until pageCount) {
            stripAdapter.notifyItemChanged(previous)
        }
        stripAdapter.notifyItemChanged(target)
        scrollToPage(target, center = true)
    }

    /** 点击某一页的回调，参数是页下标（0 起） */
    fun setOnPageClickListener(listener: OnPageClickListener) {
        onPageClickListener = listener
    }

    /** 双击整条页码栏的回调（帖子页用来「回到本页顶端」），只旁听不消费事件 */
    fun setOnDoubleTapListener(listener: OnDoubleTapListener) {
        onDoubleTapListener = listener
    }

    /**
     * 把第 position 页滚到中间。
     *
     * 页码条只在容器测量完之后才算得出居中偏移，所以 width == 0 时挂到下一帧再试；
     * retry 限制次数，避免控件一直不可见时无限 post。
     */
    @JvmOverloads
    fun scrollToPage(position: Int, center: Boolean = true, retry: Int = 2) {
        if (pageCount <= 0) {
            return
        }
        val target = position.coerceIn(0, pageCount - 1)
        val containerWidth = width
        if (containerWidth == 0) {
            if (retry > 0 && isAttachedToWindow) {
                post { scrollToPage(target, center, retry - 1) }
            }
            return
        }
        val linearLayoutManager = layoutManager as? LinearLayoutManager ?: return
        val offset = if (center) PageStripMetrics.centerOffset(containerWidth, itemWidth()) else 0
        linearLayoutManager.scrollToPositionWithOffset(target, offset)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w == oldw) {
            return
        }
        // onSizeChanged 发生在布局阶段，这里直接 notify 会撞上「computing a layout」，挪到下一帧
        post {
            stripAdapter.notifyDataSetChanged()
            scrollToPage(selectedIndex, center = true)
        }
    }

    /**
     * 双击只在 dispatchTouchEvent 里旁听，不拦截、不消费：单击切页、横滑翻页都保持原样。
     *
     * 不能放到 onInterceptTouchEvent：手指按下后子 View 会请求父级不要拦截，
     * 那之后父级就收不到后续事件，双击永远凑不齐（旧 TabLayout 实现时代踩过同一个坑）。
     */
    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (onDoubleTapListener != null) {
            val detector = doubleTapDetector ?: GestureDetector(
                context,
                object : GestureDetector.SimpleOnGestureListener() {
                    override fun onDown(e: MotionEvent): Boolean = true

                    override fun onDoubleTap(e: MotionEvent): Boolean {
                        onDoubleTapListener?.onDoubleTap()
                        return true
                    }
                }
            ).also { doubleTapDetector = it }
            detector.onTouchEvent(ev)
        }
        return super.dispatchTouchEvent(ev)
    }

    private inner class StripAdapter : Adapter<StripHolder>() {

        override fun getItemCount(): Int = pageCount

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): StripHolder {
            val holder = StripHolder(
                LayoutInflater.from(parent.context)
                    .inflate(R.layout.item_article_page_strip, parent, false)
            )
            holder.text.setTextColor(textColors)
            holder.indicator.background = ColorDrawable(accent)
            holder.itemView.setOnClickListener {
                val position = holder.bindingAdapterPosition
                if (position != NO_POSITION) {
                    onPageClickListener?.onPageClick(position)
                }
            }
            return holder
        }

        override fun onBindViewHolder(holder: StripHolder, position: Int) {
            val width = itemWidth()
            val params = holder.itemView.layoutParams
            if (params.width != width) {
                params.width = width
                holder.itemView.layoutParams = params
            }
            holder.text.text = labels?.getOrNull(position) ?: (position + 1).toString()
            val selected = position == selectedIndex
            // selected 会由 ViewGroup 派发给子 View，ColorStateList 据此换文字色
            holder.itemView.isSelected = selected
            holder.indicator.visibility = if (selected) View.VISIBLE else View.INVISIBLE
        }
    }

    /** 点页码的回调。用 fun interface 而不是 Kotlin 函数类型，Java 那边才能直接传方法引用（返回 void 也能匹配） */
    fun interface OnPageClickListener {
        fun onPageClick(index: Int)
    }

    /** 双击页码栏的回调，同上 */
    fun interface OnDoubleTapListener {
        fun onDoubleTap()
    }

    private class StripHolder(itemView: View) : ViewHolder(itemView) {
        val text: TextView = itemView.findViewById(R.id.page_text)
        val indicator: View = itemView.findViewById(R.id.page_indicator)
    }
}
