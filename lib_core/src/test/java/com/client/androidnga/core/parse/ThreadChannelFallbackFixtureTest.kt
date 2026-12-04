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
}
