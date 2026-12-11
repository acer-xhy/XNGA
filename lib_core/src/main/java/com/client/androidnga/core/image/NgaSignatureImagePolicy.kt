package com.client.androidnga.core.image

import java.util.Locale

/**
 * 签名档外链图片白名单判定，与 NGA 网页版 `js_commonui.js` / `js_bbscode_core.js` 对齐：
 *
 * - **仅作用于签名档**（正文外链图不受限制）；
 * - 站内相对附件路径（`./...`、`/attachments/...`）、站内图床域名以及 NGA 网页版
 *   `commonui.checkOtherImg` / `ubbcode.checkSigImg` 白名单内的第三方图床放行；
 * - 其余外链（如已退役的 `sig.ngacn.cc`、任意野图床、以及利用前缀拼接伪装的域名如
 *   `card.exophase.com.genshin-card1.getloli.com`）拒绝作为图片加载，由渲染层降级为可点击链接。
 *
 * 匹配基于解析后的精确 `host`（小写）与路径前缀，而不是宽松前缀正则，防止子域/拼接绕过。
 */
object NgaSignatureImagePolicy {

    /** 精确放行的主机名（NGA 站内图床 + 网页版 `commonui.checkOtherImg` / `checkSigImg` 白名单） */
    private val ALLOWED_EXACT_HOSTS = setOf(
        // NGA 站内图床与附件/用户文件主机
        "ngaimg.178.com",
        "img.nga.donews.com",
        "img.nga.bnbsky.com",
        "user-file.nga.cn",
        "user-file.nga.178.com",
        "img.db.178.com",
        "db.178.com",
        "db1.178.com",
        // 网页版 ubbcode.checkSigImg 游戏卡片主机（严格按 host 匹配）
        "card.psnprofiles.com",
        "card.exophase.com",
        // 网页版 commonui.checkOtherImg 白名单（对齐 js_commonui.js）
        "imgs.aixifan.com",
        "image.sinajs.cn",
        "pic-bucket.ws.126.net",
        "nimg.ws.126.net",
        "steampipe.steamcontent.tnkjmec.com",
        "st.dl.eccdnx.com",
        "st.dl.bscstorage.net",
        "st.dl.pinyuncloud.com",
        "dl.steam.ksyna.com",
        "cdn.mileweb.cs.steampowered.com.8686c.com",
        "cdn-ws.content.steamchina.com",
        "cdn-qc.content.steamchina.com",
        "cdn-ali.content.steamchina.com",
        "cdn.cloudflare.steamstatic.com",
        "pic.imgdb.cn",
        "liquipedia.net",
        "dota2.fandom.com",
        "redive.estertion.win",
        "bestdori.com",
        "imgbb.com",
        "i.ibb.co",
        "shp.qpic.cn",
        "ricochet.cn",
        "dragalialost.akamaized.net",
        "sh0wer1ee.gitee.io",
        "shadowverse.com",
        "shadowverse.jp",
        "sv.163.com",
        "sv.res.netease.com",
        "shadowverse-portal.com",
        "imgchr.com",
        "img.vim-cn.com",
        "web.hycdn.cn",
        "prts.wiki",
        "news.fate-go.jp",
        "game.bilibili.com",
        "i0.hdslb.com",
        "fgo.wiki",
        "m.qpic.cn",
        "upload-bbs.mihoyo.com",
        "images.contentstack.io",
        "img.expreview.com",
        "techpowerup.com",
        "hearthstone.nosdn.127.net",
        "nie.res.netease.com",
        "smhtv-pic.tga.qq.com",
        "upload-bbs.miyoushe.com",
        "sbwsz.com",
        "xyoss.g.com.cn",
        "shadowverse-wb.com",
        "webview11.shadowverse-wb.jp",
        "hs.res.netease.com",
    )

    /** 带编号或单级子域通配的主机规则（严格锚定整串 host） */
    private val ALLOWED_HOST_PATTERNS = listOf(
        Regex("^img[0-9]?\\.nga\\.cn$"),
        Regex("^img[0-9]?\\.ngacn\\.cc$"),
        Regex("^img[0-9]?\\.nga\\.178\\.com$"),
        Regex("^img[0-9]?\\.ngabbs\\.com$"),
        Regex("^pic[0-9]?\\.178\\.com$"),
        Regex("^pic[0-9]+\\.zhimg\\.com$"),
        Regex("^[a-z0-9]+\\.sinaimg\\.cn$"),
        Regex("^[a-z0-9]+\\.csgo\\.wmsj\\.cn$"),
        Regex("^[a-z0-9]+\\.dota2\\.wmsj\\.cn$"),
        Regex("^docimg[0-9]+\\.docs\\.qq\\.com$"),
        Regex("^[a-z0-9]+\\.hypergryph\\.com$"),
    )

    /** 需同时校验路径前缀的主机规则（与网页版 `checkOtherImg` / `checkSigImg` 一致） */
    private val ALLOWED_HOST_PATH_PREFIXES = mapOf(
        "clan.akamai.steamstatic.com" to "/images/",
        "ossweb-img.qq.com" to "/upload/webplat/info/lol/",
        "img.crawler.qq.com" to "/cfwebcap/",
        "static.gametalk.qq.com" to "/image/",
        "steamsignature.com" to "/card/",
    )

    /**
     * 判断签名档内的图片地址是否允许自动加载显示。
     *
     * @param rawUrl `[img]` 内的原始地址（可为相对路径 `./mon_...` 或完整 `http(s)://...`）
     */
    @JvmStatic
    fun isAllowed(rawUrl: String?): Boolean {
        val trimmed = rawUrl?.trim().orEmpty()
        if (trimmed.isEmpty()) return false
        if (trimmed.startsWith("./") || trimmed.startsWith("/attachments/")) return true
        if (trimmed.startsWith("file:///android_asset/", ignoreCase = true)) return true

        val parsed = parseHttpHostAndPath(trimmed) ?: return false
        val host = parsed.first
        val path = parsed.second

        if (host in ALLOWED_EXACT_HOSTS) return true
        if (ALLOWED_HOST_PATTERNS.any { it.matches(host) }) return true

        val requiredPrefix = ALLOWED_HOST_PATH_PREFIXES[host]
        if (requiredPrefix != null) {
            return path.startsWith(requiredPrefix, ignoreCase = true)
        }
        return false
    }

    /**
     * 解析 `http://` / `https://` URL 的小写 host（去端口、拒绝 userinfo 伪造）与路径。
     * 不依赖 `java.net.URI` 严苛字符校验，避免合法图床 URL 含空格或中文参数时误判为非法。
     */
    private fun parseHttpHostAndPath(url: String): Pair<String, String>? {
        val schemeEnd = when {
            url.startsWith("https://", ignoreCase = true) -> 8
            url.startsWith("http://", ignoreCase = true) -> 7
            else -> return null
        }
        val pathStart = url.indexOfAny(charArrayOf('/', '?', '#'), startIndex = schemeEnd)
        val authority = if (pathStart == -1) {
            url.substring(schemeEnd)
        } else {
            url.substring(schemeEnd, pathStart)
        }
        if (authority.isEmpty() || '@' in authority) return null

        val colonIdx = authority.indexOf(':')
        val host = (if (colonIdx == -1) authority else authority.substring(0, colonIdx))
            .lowercase(Locale.ROOT)
        if (host.isEmpty()) return null

        val path = if (pathStart == -1 || url[pathStart] != '/') {
            "/"
        } else {
            val queryOrFrag = url.indexOfAny(charArrayOf('?', '#'), startIndex = pathStart)
            if (queryOrFrag == -1) url.substring(pathStart) else url.substring(pathStart, queryOrFrag)
        }
        return host to path
    }
}
