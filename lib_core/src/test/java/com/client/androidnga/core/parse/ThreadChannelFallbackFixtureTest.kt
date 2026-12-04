package com.client.androidnga.core.parse

import com.alibaba.fastjson2.JSON
import com.alibaba.fastjson2.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 三档取数通道的真实报文回归。
 *
 * 夹具在 `lib_core/src/test/resources/fixtures/thread/`，是线上 curl 抓包（原 GB18030 已转存 UTF-8），
 * 清单见同目录 `manifest.json`。每个用例都是同一个帖子、同一页的三档报文：
 *
 * - `48031199`：JSON 直出被服务端截断（残体停在正文中间）→ 第一档必然失败，这就是降级的起因；
 * - `48033369`：同一帖这次抓到的 JSON 是完整的（早前也抓到过 11 KB 的残体）→ 三档都应能解析。
 *
 * 断言盯着三件事：JSON 残体不能装成整页、网页与 app_api 都要能解析出这一页全部楼层、
 * 两档兜底的产物（楼号 / pid / 赞数）逐楼一致。赞数是 0.1.2 修的字段，网页那份若漏读会直接变全 0。
 *
 * 解析时 config 传 null：这里只验数据，不验渲染 HTML，也就不需要 assets 模板。
 */
class ThreadChannelFallbackFixtureTest {

    private val manifest: JSONObject = JSON.parseObject(readResource("fixtures/thread/manifest.json"))

    private fun readResource(path: String): String =
        javaClass.classLoader!!.getResource(path)?.readText()
            ?: throw IllegalStateException("缺少测试夹具：$path")

    private fun cases(): List<JSONObject> = manifest.getJSONArray("cases").map { it as JSONObject }

    private fun fixture(case: JSONObject, channel: String): String =
        readResource("fixtures/thread/" + case.getJSONObject("channels").getJSONObject(channel).getString("file"))

    private fun louList(case: JSONObject): List<Int> = case.getJSONArray("lou_list").map { it as Int }

    @Test
    fun truncatedJsonNeverParses() {
        val truncated = cases().filter {
            it.getJSONObject("channels").getJSONObject("json").getString("state") == "truncated"
        }
        assertTrue("夹具里至少要留一份被截断的 JSON", truncated.isNotEmpty())

        for (case in truncated) {
            val tid = case.getIntValue("tid")
            // 截断的残体可能让 fastjson 直接抛，也可能只解析出半截 Bean，两种都算第一档失败
            val parsed = runCatching { ThreadInfoParse.parse(fixture(case, "json"), null) }
            assertTrue(
                "tid=$tid 的 JSON 直出是残体，不能当整页用",
                parsed.isFailure || parsed.getOrNull() == null
            )
        }
    }

    @Test
    fun completeJsonParsesWholePage() {
        val complete = cases().filter {
            it.getJSONObject("channels").getJSONObject("json").getString("state") == "complete"
        }
        assertTrue("夹具里要留一份完整的 JSON 作为对照", complete.isNotEmpty())

        for (case in complete) {
            val tid = case.getIntValue("tid")
            val info = ThreadInfoParse.parse(fixture(case, "json"), null)
            assertNotNull("tid=$tid 完整 JSON 应能解析", info)
            assertEquals("tid=$tid 楼层数", case.getIntValue("rows"), info!!.postInfoList.size)
            assertEquals("tid=$tid 楼号", louList(case), info.postInfoList.map { it.lou })
            // 整帖总楼数只用来算分页，不能被当成这一页的循环上限（那样会白烧几十毫秒）
            assertEquals("tid=$tid 总楼数", case.getIntValue("vrows"), info.totalRows)
        }
    }

    @Test
    fun htmlFallbackParsesEveryFloor() {
        for (case in cases()) {
            val tid = case.getIntValue("tid")
            val info = ThreadInfoHtmlParse.parse(fixture(case, "html"), null, 1, tid)
            assertNotNull("tid=$tid 网页通道应能解析出整页", info)

            val posts = info!!.postInfoList
            assertEquals("tid=$tid 楼层数", case.getIntValue("rows"), posts.size)
            assertEquals("tid=$tid 楼号", louList(case), posts.map { it.lou })
            // 赞数藏在网页的行内脚本里，读不出来就退化成全 0
            assertEquals("tid=$tid 最高赞数", case.getIntValue("max_score"), posts.maxOf { it.score })
        }
    }

    @Test
    fun appApiFallbackParsesEveryFloor() {
        for (case in cases()) {
            val tid = case.getIntValue("tid")
            val info = ThreadInfoAppParse.parse(fixture(case, "app_api"), null)
            assertNotNull("tid=$tid app_api 通道应能解析出整页", info)

            val posts = info!!.postInfoList
            assertEquals("tid=$tid 楼层数", case.getIntValue("rows"), posts.size)
            assertEquals("tid=$tid 楼号", louList(case), posts.map { it.lou })
            assertEquals("tid=$tid 总楼数取 vrows", case.getIntValue("vrows"), info.totalRows)
        }
    }

    /**
     * 两档兜底的产物必须是同一批楼层：楼号、pid、赞数逐楼一致。
     * 任何一边漏读字段（附件、赞数历史上都漏过），这里就会红。
     */
    @Test
    fun fallbackChannelsAgreeFloorByFloor() {
        for (case in cases()) {
            val tid = case.getIntValue("tid")
            val html = ThreadInfoHtmlParse.parse(fixture(case, "html"), null, 1, tid)!!.postInfoList
            val app = ThreadInfoAppParse.parse(fixture(case, "app_api"), null)!!.postInfoList

            assertEquals("tid=$tid 两档楼号", html.map { it.lou }, app.map { it.lou })
            for (i in html.indices) {
                assertEquals("tid=$tid 第 $i 楼 pid", html[i].pid, app[i].pid)
                assertEquals("tid=$tid 第 ${html[i].lou} 楼赞数", html[i].score, app[i].score)
            }
        }
    }

    /**
     * 帖子级版本信号（最后回复时间 / 最后修改时间）在三条通道里的分布不一样，这里把它钉住：
     *
     * | 通道 | lastPost | lastModify |
     * | --- | --- | --- |
     * | JSON `__output=8` | `__T.lastpost` | `__T.lastmodify` |
     * | 网页 `read.php` | `postArg.setDefault` 第 12 位（与 `replies` 相邻） | 没有（页面里连「编辑」字样都没有） |
     * | app_api | 没有（只有页级的 `postdatetimestamp`） | 没有 |
     *
     * 网页这份以前一律写 0，看着像「服务端没给」，实际是解析器没读——和赞数漏读是同一类错误。
     * 断言分两层：网页必须读出与 JSON 相同的 lastPost；app_api 两个都必须是 0，一旦哪天服务端补了字段，
     * 这条会红，提醒我们去补解析，而不是继续当「没有」。
     */
    @Test
    fun versionSignalFollowsItsChannel() {
        for (case in cases()) {
            val tid = case.getIntValue("tid")
            val channels = case.getJSONObject("channels")

            val htmlInfo = ThreadInfoHtmlParse.parse(fixture(case, "html"), null, 1, tid)!!
            assertNotNull("tid=$tid 网页通道应带 pageInfo", htmlInfo.pageInfo)
            assertTrue(
                "tid=$tid 网页通道的 lastPost 必须从 postArg.setDefault 读出来，不能留 0",
                htmlInfo.pageInfo!!.lastPost > 0
            )
            assertEquals("tid=$tid 网页通道没有线程级修改时间", 0, htmlInfo.pageInfo!!.lastModify)

            // JSON 完整时，两条通道的 lastPost 必须逐值相同（同一帖、同一时刻）
            if (channels.getJSONObject("json").getString("state") == "complete") {
                val jsonInfo = ThreadInfoParse.parse(fixture(case, "json"), null)!!
                assertEquals(
                    "tid=$tid 网页与 JSON 的 lastPost 应一致",
                    jsonInfo.pageInfo!!.lastPost,
                    htmlInfo.pageInfo!!.lastPost
                )
            }

            val appInfo = ThreadInfoAppParse.parse(fixture(case, "app_api"), null)!!
            assertEquals("tid=$tid app_api 没有 lastPost", 0, appInfo.pageInfo!!.lastPost)
            assertEquals("tid=$tid app_api 没有 lastModify", 0, appInfo.pageInfo!!.lastModify)
        }
    }

    /**
     * 逐楼逐字段对账：网页通道与 app_api 通道解析出来的同一批楼层，**每个要显示的字段都必须一样**。
     *
     * 这条用例是给「解析器漏读」兜底的：赞数（0.1.2 之前恒 0）、`lastpost`（0.1.2）、匿名作者名
     * （`uid=-1` 被正则读成 0，显示成「UID:0」）三次都是同一类错误——数据一直在报文里，只是解析器没读。
     * 只比条数、或只比挑出来的几个字段，就会一直漏；这里把界面会用到的字段一次性全比一遍，
     * 以后任何一条通道少读一个字段，这条直接红，不用等到装机看见。
     */
    @Test
    fun htmlMatchesAppApiPerFloorOnEveryDisplayedField() {
        for (case in cases()) {
            val tid = case.getIntValue("tid")
            val htmlInfo = ThreadInfoHtmlParse.parse(fixture(case, "html"), null, 1, tid)!!
            val appInfo = ThreadInfoAppParse.parse(fixture(case, "app_api"), null)!!

            val htmlByFloor = htmlInfo.postInfoList.associateBy { it.lou }
            val appByFloor = appInfo.postInfoList.associateBy { it.lou }
            assertEquals("tid=$tid 两档的楼层集合应一致", appByFloor.keys, htmlByFloor.keys)

            for ((lou, app) in appByFloor) {
                val html = htmlByFloor.getValue(lou)
                assertEquals("tid=$tid lou=$lou pid", app.pid, html.pid)
                assertEquals("tid=$tid lou=$lou 赞数", app.score, html.score)
                assertEquals("tid=$tid lou=$lou 作者名", app.author, html.author)
                assertEquals("tid=$tid lou=$lou 匿名标记", app.isAnonymous, html.isAnonymous)
            }
        }
    }

    /**
     * 楼层总数的「精确 / 估算」跟着通道走，且和 `rowsTrusted`（能不能判删楼）是两件事：
     *
     * - 网页有 `replies` 时 `totalRows = replies + 1`，与 JSON `__ROWS` 逐值一致 → `rowsExact = true`，
     *   但 `rowsTrusted` 仍是 false（删楼不补位，这个数判不了删除）；
     * - 网页取不到 `replies`（只能按总页数估）→ `rowsExact = false`，这种值不许写进缓存当基线；
     * - JSON / app_api 本来就是服务端给的精确值。
     */
    @Test
    fun rowsExactFollowsItsChannel() {
        for (case in cases()) {
            val tid = case.getIntValue("tid")
            val channels = case.getJSONObject("channels")

            val htmlInfo = ThreadInfoHtmlParse.parse(fixture(case, "html"), null, 1, tid)!!
            assertTrue("tid=$tid 网页通道读到了 replies，行数应是精确值", htmlInfo.rowsExact)
            assertTrue("tid=$tid 网页行数仍不能用来判删楼", !htmlInfo.rowsTrusted)

            if (channels.getJSONObject("json").getString("state") == "complete") {
                val jsonInfo = ThreadInfoParse.parse(fixture(case, "json"), null)!!
                assertTrue("tid=$tid JSON 行数是精确值", jsonInfo.rowsExact)
                assertEquals(
                    "tid=$tid 网页与 JSON 的楼层总数应一致",
                    jsonInfo.totalRows,
                    htmlInfo.totalRows
                )
            }

            val appInfo = ThreadInfoAppParse.parse(fixture(case, "app_api"), null)!!
            assertTrue("tid=$tid app_api 行数是精确值", appInfo.rowsExact)
        }
    }

    /**
     * 网页拿不到 `replies`（`postArg.setDefault` 参数不足 12 位）时，只能按总页数估算，
     * 这种估算值必须被标成不可当基线——否则缓存里的真实楼层总数会被估算值覆盖。
     */
    @Test
    fun htmlWithoutRepliesIsNotExact() {
        val case = cases().first { it.getIntValue("tid") == 48031199 }
        val html = fixture(case, "html")
        // 只保留前 11 位参数：下标 11（replies）取不到，逼它走总页数估算
        val truncatedArgs = html.replace(
            Regex("commonui\\.postArg\\.setDefault\\(([\\s\\S]*?)\\)"),
            "commonui.postArg.setDefault(-7,0,48031199,0,0,0,0,-7,0,0,0)"
        )
        assertTrue("替换应命中 setDefault 参数", truncatedArgs != html)

        val info = ThreadInfoHtmlParse.parse(truncatedArgs, null, 1, 48031199)!!
        assertTrue("拿不到 replies 时行数不能算精确值", !info.rowsExact)
        assertTrue("估算出来的行数仍要够分页用", info.totalRows > 0)
        assertTrue("估算值不能比本页实际楼数还少", info.totalRows >= info.postInfoList.size)

        // 同一份页面的精确值（replies + 1）与估算值必须不同：正因为不同，才不能拿估算值覆盖缓存基线
        val exact = ThreadInfoHtmlParse.parse(html, null, 1, 48031199)!!
        assertTrue("原文应能读出精确行数", exact.rowsExact)
        assertTrue(
            "估算值与精确值应不同（否则这条用例证明不了风险）",
            info.totalRows != exact.totalRows
        )
    }
}
