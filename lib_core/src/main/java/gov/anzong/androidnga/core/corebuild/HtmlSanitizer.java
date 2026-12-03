package gov.anzong.androidnga.core.corebuild;

import java.util.regex.Pattern;

/**
 * 正文 HTML 的最终清洗。
 *
 * <p>为什么要做在「最终 HTML」这一层，而不是在入口把正文整体转义：服务端下发的
 * {@code __output=8} 正文本身就不是纯 BBCode，里面已经带了 {@code <img src='http...'>}、
 * {@code <a href='...'>}、{@code <br/>} 这类 HTML（见 {@code ForumImageDecoder} 的匹配式）。
 * 入口统一转义会把这些合法标签一起打坏，正文里的图片和链接会变成字面量。</p>
 *
 * <p>清洗策略是「去能力」而不是「白名单重建」：删掉能执行脚本或导航的标签/属性，
 * 保留其余结构。原因是正文里的标签既有我们自己生成的，也有服务端生成的，重建白名单
 * 很容易漏掉某个排版标签导致整楼样式崩掉。</p>
 *
 * <p><b>这一层不是唯一防线。</b>正文 WebView 已经关掉 JavaScript（{@code LocalWebView}），
 * 即使这里漏掉某个向量，注入的 {@code onerror}/{@code onclick} 也没有执行环境。
 * 两层叠起来的目标是：UGC 最多只能改版面，不能执行脚本、不能带走凭证。</p>
 */
public final class HtmlSanitizer {

    /** 整段删除：脚本、内嵌框架、插件对象 */
    private static final Pattern SCRIPT_BLOCK =
            Pattern.compile("(?is)<script\\b[^>]*>.*?</script\\s*>");
    private static final Pattern SCRIPT_ORPHAN =
            Pattern.compile("(?is)<script\\b[^>]*/?>");
    private static final Pattern IFRAME_BLOCK =
            Pattern.compile("(?is)<iframe\\b[^>]*>.*?</iframe\\s*>");
    private static final Pattern OBJECT_BLOCK =
            Pattern.compile("(?is)<object\\b[^>]*>.*?</object\\s*>");

    /** 单标签删除：embed / meta / base */
    private static final Pattern EMBED_TAG =
            Pattern.compile("(?is)<embed\\b[^>]*>");
    private static final Pattern META_TAG =
            Pattern.compile("(?is)<meta\\b[^>]*>");
    private static final Pattern BASE_TAG =
            Pattern.compile("(?is)<base\\b[^>]*>");
    private static final Pattern FORM_TAG =
            Pattern.compile("(?is)</?form\\b[^>]*>");

    /** 事件处理器属性：onclick / onerror / onload ... */
    private static final Pattern EVENT_ATTR =
            Pattern.compile("(?i)\\s+on[a-z0-9_-]+\\s*=\\s*(\"[^\"]*\"|'[^']*'|[^\\s>]+)");

    /** iframe 的内联文档 */
    private static final Pattern SRCDOC_ATTR =
            Pattern.compile("(?i)\\s+srcdoc\\s*=\\s*(\"[^\"]*\"|'[^']*'|[^\\s>]+)");

    /** javascript: / vbscript: / data:text/html 协议 */
    private static final Pattern SCRIPT_URL =
            Pattern.compile("(?i)((?:href|src)\\s*=\\s*[\"']?)\\s*"
                    + "(?:javascript|vbscript|data:text/html)[^\"'\\s>]*");

    private HtmlSanitizer() {
    }

    public static String sanitize(String html) {
        if (html == null || html.isEmpty()) {
            return html;
        }
        String result = html;
        result = SCRIPT_BLOCK.matcher(result).replaceAll("");
        result = SCRIPT_ORPHAN.matcher(result).replaceAll("");
        result = IFRAME_BLOCK.matcher(result).replaceAll("");
        result = OBJECT_BLOCK.matcher(result).replaceAll("");
        result = EMBED_TAG.matcher(result).replaceAll("");
        result = META_TAG.matcher(result).replaceAll("");
        result = BASE_TAG.matcher(result).replaceAll("");
        result = FORM_TAG.matcher(result).replaceAll("");
        result = EVENT_ATTR.matcher(result).replaceAll("");
        result = SRCDOC_ATTR.matcher(result).replaceAll("");
        result = SCRIPT_URL.matcher(result).replaceAll("$1#");
        return result;
    }
}
