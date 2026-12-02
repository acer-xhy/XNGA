package com.justwent.androidnga.bu.login

import android.annotation.SuppressLint
import android.os.Bundle
import android.view.ViewGroup
import android.webkit.JsResult
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.Composable
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.ViewModelProvider
import com.justwen.androidnga.base.activity.ARouterConstants
import com.justwen.androidnga.ui.compose.BaseComposeActivity

class LoginActivity : BaseComposeActivity() {

    private val viewModel: LoginViewModel by lazy {
        ViewModelProvider(this)[LoginViewModel::class.java]
    }

    /**
     * 进入页面时是否已经有登录态。
     *
     * 换账号场景下进来就已经是登录状态，不能一进来就判定成功并关闭，否则用户根本看不到
     * 登录页；只有「进来时没登录、操作之后变成已登录」才自动收尾。
     */
    private var hadSessionAtEntry = false

    /** 防止确认框回调和 URL 回调同时命中，导致重复 finish。 */
    private var closing = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        hadSessionAtEntry = viewModel.checkLoginResult(LoginViewModel.URL_LOGIN)
    }

    @Composable
    override fun ContentView() {
        LoginWebView(
            url = LoginViewModel.URL_LOGIN,
            onLoginCallback = { url, message ->
                if (viewModel.checkLoginResult(Pair(url, message))) {
                    closeWithLoginResult()
                    true
                } else {
                    false
                }
            },
            onUrlChanged = {
                // 密码登录、扫码登录成功时网页都会改写 cookie，未必经过确认框，这里按 cookie 兜底。
                // 只查登录页所在域的 cookie：页面跳去 bbs.nga.cn 之后当前 URL 的 cookie 未必有 uid。
                if (!hadSessionAtEntry && viewModel.checkLoginResult(LoginViewModel.URL_LOGIN)) {
                    closeWithLoginResult()
                }
            }
        )
    }

    override fun finish() {
        if (viewModel.checkLoginResult()) {
            setResult(RESULT_OK)
        }
        super.finish()
    }

    /**
     * 登录成功后关掉网页，回到发起登录的页面。
     *
     * 之前这里只 setResult 不关闭，网页会继续跳到 NGA 首页、停在这个 WebView 里，用户得
     * 自己按返回键退出，看起来就像「登录完进了内置浏览器」。
     */
    private fun closeWithLoginResult() {
        if (closing) {
            return
        }
        closing = true
        setResult(RESULT_OK)
        finish()
    }

    @SuppressLint("SetJavaScriptEnabled")
    @Composable
    fun LoginWebView(
        url: String,
        onLoginCallback: (String, String) -> Boolean,
        onUrlChanged: (String) -> Unit = {}
    ) {
        AndroidView(
            factory = { context ->
                WebView(context).apply {
                    webChromeClient = object : WebChromeClient() {

                        override fun onJsConfirm(
                            view: WebView?,
                            url: String?,
                            message: String?,
                            result: JsResult?
                        ): Boolean {
                            if (url != null && message != null && onLoginCallback(url, message)) {
                                // 登录成功的确认框直接放行，不弹系统对话框：页面马上要关掉，
                                // 再让用户点一次「是否返回首页」没有意义。其他确认框照常显示。
                                result?.confirm()
                                return true
                            }
                            return super.onJsConfirm(view, url, message, result)
                        }

                    }
                    webViewClient = object : WebViewClient() {

                        override fun onPageFinished(view: WebView?, url: String?) {
                            super.onPageFinished(view, url)
                            view?.evaluateJavascript(HIDE_THIRD_PARTY_LOGIN_JS, null)
                        }

                        override fun shouldOverrideUrlLoading(
                            view: WebView?,
                            request: WebResourceRequest?
                        ): Boolean {
                            request?.url?.let {
                                val target = it.toString()
                                viewModel.currentUrl = target
                                onUrlChanged(target)
                                view?.loadUrl(target)
                            }
                            return true
                        }
                    }
                    getSettings().apply {
                        javaScriptEnabled = true
                        javaScriptCanOpenWindowsAutomatically = true
                    }
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                }
            }, update = {
                it.loadUrl(url)
            })
    }

    private companion object {

        /**
         * 隐藏网页登录页上的 QQ / 微博入口。
         *
         * 这两个图标不是客户端的控件，是 NGA 网页按 `__client` 位掩码动态渲染出来的
         * `<a>`，客户端没接这两家 SDK，实测 QQ 点下去只会退回账号密码表单、微博授权页
         * 也走不完登录，留着只会误导用户。
         *
         * 之所以用注入而不是改 UA：位掩码由网页按 UA 里的 `Nga_Official` / `NGA_skull` /
         * `NGA_Harmony` 标记计算，任何一条分支都会带上 QQ 和微博，没有「精简模式」可切。
         *
         * 三个必须点：登录页是 iframe 套 iframe，选择器只在当前文档生效，得递归进同源
         * 子文档；底部区域会被网页重新渲染（二维码刷新、切换到密码表单都会重建一遍），
         * 只在加载完成时隐藏一次会被覆盖回去，所以挂 MutationObserver 持续跟随；后插入的
         * iframe 没有 observer，另用低频定时器补挂，跑满 60 秒即撤。
         *
         * 同时按 title 和 href 匹配：视图切换后 title 文案未必一致，href 里的 `to=1`（QQ）
         * 和 `to=2`（微博）是稳定的。网页改版导致全都匹配不到时只是不生效，不会抛错影响登录。
         */
        const val HIDE_THIRD_PARTY_LOGIN_JS = """
            (function(){
              var SEL = 'a[title*="QQ"], a[title*="微博"], a[href*="__act=oauth&to=1"], a[href*="__act=oauth&to=2"]';
              function hideIn(doc){
                try{
                  var list = doc.querySelectorAll(SEL);
                  for (var i = 0; i < list.length; i++){
                    if (list[i].style.display !== 'none') list[i].style.display = 'none';
                  }
                  var frames = doc.querySelectorAll('iframe');
                  for (var j = 0; j < frames.length; j++){
                    try{ if (frames[j].contentDocument) watch(frames[j].contentDocument); }catch(e){}
                  }
                }catch(e){}
              }
              function watch(doc){
                try{
                  hideIn(doc);
                  if (!doc.__ngaTpObs){
                    doc.__ngaTpObs = new MutationObserver(function(){ hideIn(doc); });
                    doc.__ngaTpObs.observe(doc.documentElement, {childList: true, subtree: true});
                  }
                }catch(e){}
              }
              watch(document);
              var n = 0;
              var timer = setInterval(function(){
                watch(document);
                if (++n > 120) clearInterval(timer);
              }, 500);
            })();
        """
    }

}
