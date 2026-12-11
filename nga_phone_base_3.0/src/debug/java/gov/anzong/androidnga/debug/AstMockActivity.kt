package gov.anzong.androidnga.debug

import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.ComponentActivity
import com.client.androidnga.core.ast.NgaAstParser
import com.client.androidnga.core.data.html.HtmlData
import com.client.androidnga.core.data.model.ThreadPostInfo
import gov.anzong.androidnga.base.util.PreferenceUtils
import gov.anzong.androidnga.common.PreferenceKey
import gov.anzong.androidnga.core.HtmlConvertFactory
import gov.anzong.androidnga.ui.ast.NgaAstPost
import gov.anzong.androidnga.ui.ast.NgaAstPostView
import gov.anzong.androidnga.ui.ast.NgaAstRenderPolicy
import sp.phone.view.webview.LocalWebView

/**
 * Debug-only 的 AST + WebView 渲染验收页。
 *
 * 启动方式（斜杠左边是装机包名，右边是组件类名，别混）：
 * adb shell am start -n com.xhy.ngaclient.debug/gov.anzong.androidnga.debug.AstMockActivity
 * 支持按标题关键词过滤，方便直接定位单个/一组验证用例：
 * adb shell am start -n com.xhy.ngaclient.debug/gov.anzong.androidnga.debug.AstMockActivity --es filter "28"
 */
class AstMockActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        title = "AST 全类型模拟数据"
        PreferenceUtils.putData(PreferenceKey.SHOW_SIGNATURE, true)

        val filter = intent?.getStringExtra("filter")?.trim().orEmpty()
        val selectedCases = if (filter.isEmpty()) {
            NgaAstMockData.cases
        } else {
            NgaAstMockData.cases.filter { it.title.contains(filter, ignoreCase = true) }
        }

        val scrollView = ScrollView(this)
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(12), dp(12), dp(24))
        }
        scrollView.addView(
            column,
            ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )

        val header = TextView(this).apply {
            text = if (filter.isEmpty()) {
                "AST 全类型模拟数据 · ${selectedCases.size} 个 case"
            } else {
                "AST/WebView 模拟数据（filter=$filter）· ${selectedCases.size} 个 case"
            }
            textSize = 16f
            setTypeface(Typeface.DEFAULT, Typeface.BOLD)
            setPadding(0, 0, 0, dp(12))
        }
        column.addView(header)

        selectedCases.forEachIndexed { index, case ->
            val nativePost = NgaAstRenderPolicy.parsePostIfSupported(case.toPostInfo())

            val titleView = TextView(this).apply {
                text = case.title
                textSize = 14f
                setTypeface(Typeface.DEFAULT, Typeface.BOLD)
                setPadding(0, dp(12), 0, dp(4))
            }
            column.addView(titleView)

            val statusView = TextView(this).apply {
                text = if (nativePost != null) {
                    "原生可渲染"
                } else {
                    "策略回退 WebView"
                }
                textSize = 12f
                setTextColor(if (nativePost != null) Color.rgb(0, 128, 0) else Color.rgb(180, 40, 40))
                setPadding(0, 0, 0, dp(4))
            }
            column.addView(statusView)

            if (nativePost != null || !case.showWebView) {
                val previewPost = nativePost ?: NgaAstParser.parse(case.raw).let { content ->
                    NgaAstPost(
                        content,
                        case.signature
                            ?.takeIf { it.isNotBlank() }
                            ?.let { NgaAstParser.parse(it) }
                    )
                }
                val postView = NgaAstPostView(this).apply {
                    setPost(previewPost)
                }
                column.addView(
                    postView,
                    LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    )
                )
            }

            if (case.showWebView) {
                val webLabel = TextView(this).apply {
                    text = "WebView 生产管线预览（HtmlConvertFactory）"
                    textSize = 11f
                    setTextColor(Color.rgb(49, 129, 244))
                    setPadding(0, dp(6), 0, dp(2))
                }
                column.addView(webLabel)

                val images = mutableListOf<String>()
                val htmlData = HtmlData(case.raw).apply {
                    isDarkMode = false
                    isShowImage = true
                    emotionSize = 60
                    nGAHost = "https://bbs.nga.cn/"
                    tid = "23437206"
                    pid = "492817254"
                    uid = "61925574"
                    signature = case.signature
                    vote = case.vote
                }
                val html = HtmlConvertFactory.convert(htmlData, images)
                val webView = LocalWebView(this).apply {
                    webViewClientEx.setImgUrls(images)
                    setBackgroundColor(Color.rgb(255, 253, 245))
                    setOnFirstFrameListener { requestLayout() }
                    loadDataWithBaseURL(null, html, "text/html", "utf-8", null)
                }
                column.addView(
                    webView,
                    LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    )
                )
            }

            if (index != selectedCases.lastIndex) {
                column.addView(
                    View(this).apply {
                        setBackgroundColor(Color.argb(40, 128, 128, 128))
                    },
                    LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)).apply {
                        topMargin = dp(8)
                        bottomMargin = dp(8)
                    }
                )
            }
        }

        setContentView(scrollView)
    }

    private fun NgaAstMockData.MockCase.toPostInfo(): ThreadPostInfo {
        val caseSignature = signature
        val caseVote = vote
        return ThreadPostInfo().apply {
            tid = 23437206
            pid = 492817254
            authorId = 61925574
            formatHtml = "<html>mock</html>"
            rawContent = raw
            signature = caseSignature
            vote = caseVote
        }
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()
}
