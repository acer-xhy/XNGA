package gov.anzong.androidnga.debug

/**
 * 原生正文渲染的模拟语料。
 *
 * 目标不是复刻某一个真实楼层，而是把 [com.client.androidnga.core.ast.NgaAstParser]
 * 可能产出的节点类型、常见组合、异常输入都各给一个可渲染样本。
 * 只存在于 debug 构建，不会进入 release 包。
 */
object NgaAstMockData {

    data class MockCase(
        val title: String,
        val raw: String,
        val signature: String? = null,
        val vote: String? = null,
        val showWebView: Boolean = false,
    )

    private val transparentPng = "file:///android_asset/ast_mock_image.png"

    val cases: List<MockCase> = listOf(
        MockCase(
            "01 纯文本 / 三种换行",
            "第一行\n第二行<br>第三行<br/>第四行<br />第五行"
        ),
        MockCase(
            "02 HTML 实体还原",
            "&amp; &lt; &gt; &nbsp; &#39; &amp;#160; &quot;"
        ),
        MockCase(
            "03 基础内联样式",
            "[b]粗体[/b] [i]斜体[/i] [u]下划线[/u] [del]删除线[/del] [b][i][u]叠加[/u][/i][/b]"
        ),
        MockCase(
            "04 颜色 / 字号",
            "[color=red]红色[/color] [color=#1677FF]十六进制蓝[/color] " +
                "[color=rgb(0,128,0)]RGB 绿[/color] [size=6]字号 6[/size] [size=150%]150%[/size]"
        ),
        MockCase(
            "05 对齐",
            "[align=left]左对齐[/align]\n[align=center]居中[/align]\n[align=right]右对齐[/align]"
        ),
        MockCase(
            "06 引用 / pid / uid",
            "[quote][pid=1,2,1]Reply[/pid] [b]Post by [uid=3]User[/uid] (2026-01-01):[/b]<br/>" +
                "引用正文第一行<br/>引用正文第二行[/quote]"
        ),
        MockCase(
            "07 嵌套引用",
            "[quote]外层[quote]内层[b]加粗[/b][/quote]回到外层[/quote]"
        ),
        MockCase(
            "08 表情 / 兼容无 s: 前缀",
            "[s:ac:哭笑] [s:ac:茶] [ac:哭] [s:ng:doge] [s:pst:开心] [s:ac:不存在]"
        ),
        MockCase(
            "09 提及 / 站内标识",
            "[@某人] [uid=123]用户[/uid] [tid=456]主题[/tid] [pid=789,456,1]楼层[/pid]"
        ),
        MockCase(
            "10 链接",
            "[url]https://example.com/plain[/url]\n" +
                "[url=https://example.com/a?b=1]带参数链接[/url]\n" +
                "[link=https://example.com/c]link 标签[/link]"
        ),
        MockCase(
            "11 图片",
            "[img]$transparentPng[/img]\n" +
                "[img]$transparentPng[/img]\n" +
                "[img]$transparentPng[/img]"
        ),
        MockCase(
            "12 媒体",
            "[flash=video]https://example.com/mock.mp4[/flash]\n" +
                "[video]https://example.com/mock2.mp4[/video]\n" +
                "[audio]https://example.com/mock.mp3[/audio]"
        ),
        MockCase(
            "13 折叠",
            "[collapse=展开标题]折叠内容 [b]加粗[/b] [s:ac:哭笑][/collapse]"
        ),
        MockCase(
            "14 列表 / 有序列表",
            "[list][*]第一项[/*][*]第二项[/*][/list]\n" +
                "[list=1][*]第一项[/*][*]第二项[/*][/list]"
        ),
        MockCase(
            "15 代码",
            "[code]val x = 1\nfun main() {\n    println(x)\n}[/code]"
        ),
        MockCase(
            "16 表格 / colspan / rowspan / td 宽度",
            "[table][tr][td1]A[/td1][td2 colspan=2]B[/td2][/tr]" +
                "[tr][td rowspan=2]C[/td][td]D[/td][td]E[/td][/tr]" +
                "[tr][td]F[/td][td]G[/td][/tr][/table]"
        ),
        MockCase(
            "17 骰子 / 分割线",
            "[dice]1d100[/dice] [dice]2d6+3[/dice]\n[hr]"
        ),
        MockCase(
            "18 未知标签：font / cnarmory",
            "[font=serif]未知字体仍保留文字[/font]\n" +
                "[cnarmory 风暴之鳞 含头三十公分]"
        ),
        MockCase(
            "19 未闭合 / 游离关闭标签",
            "[quote]未闭合引用 [b]粗体 [/i] 游离关闭 [/unknown]"
        ),
        MockCase(
            "20 深层嵌套 40 层 b",
            "[b]".repeat(40) + "深层文本" + "[/b]".repeat(40)
        ),
        MockCase(
            "21 长文本",
            (1..240).joinToString("") { "第${it}段" }
        ),
        MockCase(
            "22 签名",
            "正文带签名，开启签名开关时应在下方渲染。",
            "签名第一行<br/>[b]加粗签名[/b] [s:ac:茶]<br/>[collapse=签名折叠]签名折叠内容[/collapse]"
        ),
        MockCase(
            "23 混合内容",
            "[b]标题[/b]\n[quote]引用 [s:ac:goodjob][/quote]\n" +
                "[list][*]列表项[/*][/list]\n[table][tr][td]表格[/td][/tr][/table]\n" +
                "[url=https://example.com]链接[/url] [img]$transparentPng[/img]"
        ),
        MockCase(
            "24 站内相对链接与图片超链接",
            "[url]/read.php?tid=23437206[/url]\n" +
                "[url=/read.php?tid=9268613]相对路径带文字[/url]\n" +
                "[url=https://bbs.nga.cn/read.php?tid=23437206][img]$transparentPng[/img][/url]\n" +
                "[url=https://bbs.nga.cn]图文混合链接[img]$transparentPng[/img][/url]"
        ),
        MockCase(
            "25 标题与分割线 (=== / [h])",
            "===2020-12-11 10:11===<br/>上方是等号小标题<br/>======<br/>" +
                "[h]方括号标题[/h]<br/>[h][/h]<br/>[code]===代码块内的等号不变===[/code]"
        ),
        MockCase(
            "26 骰子加减法与连续多骰 (Mock seed)",
            "[dice]d3[/dice] [dice]2d6+3[/dice] [dice]d100-20[/dice]\n" +
                "[dice]6d100+20-10+30[/dice] [dice]D100[/dice] [dice]99d100[/dice]"
        ),
        MockCase(
            "27 站内标签跳转 ([tid]/[pid]/[uid]/[@])",
            "[tid=23437206]主题链接[/tid] [pid=492817254,23437206,1]楼层跳转[/pid]\n" +
                "[uid=61925574]用户主页[/uid] [uid=-1]匿名用户[/uid] [@测试用户]"
        ),
        MockCase(
            "28 补齐验屏：[at] / [br] / [item] / [hip]",
            "第一行[br]第二行：[at]慕之清遇[/at] 与 [at=慕之清遇]点我进主页[/at]<br/>" +
                "旧标签：[item]雷霆之怒[/item] 与 [hip]历史高亮[/hip]",
            showWebView = true,
        ),
        MockCase(
            "29 补齐验屏：[lessernuke] 与 [s:数字]",
            "[lessernuke]扣除 2 威望与 300 声望[/lessernuke]<br/>旧数字表情：[s:1] 对比新表情：[s:ac:哭笑]",
            showWebView = true,
        ),
        MockCase(
            "30 补齐验屏：[album] 相册（无标题/空行/混排）",
            "[album=示例相册]<br/>说明文字不套图<br/>[url=https://bbs.nga.cn]相册内链接[/url]<br/><br/>" +
                "[img]./mon_202004/27/a6Q5-gmoyK1xT1kS7y-8c.jpg[/img]<br/>./mon_202004/27/a6Q5-gmoyK1xT1kS7y-8c.jpg[/album]<br/>" +
                "[album]<br/>./mon_202004/27/a6Q5-gmoyK1xT1kS7y-8c.jpg<br/>[/album]",
            showWebView = true,
        ),
        MockCase(
            "31 补齐验屏：[l]/[r] 左右浮动图文绕排",
            "[l][b]左浮动块[/b]<br/>左侧两行文字[/l][r][b]右浮动块[/b]<br/>右侧两行文字[/r]" +
                "[align=center]居中标题[/align][h][/h]分隔线下方正常正文",
            showWebView = true,
        ),
        MockCase(
            "32 补齐验屏：媒体 [flash]/[flash=video/audio]/[video]/[audio]",
            "[flash]https://www.bilibili.com/video/BV16a4y1j7Hu[/flash]<br/>" +
                "[flash]https://example.com/demo.swf[/flash]<br/>" +
                "[flash=video]./mon_202112/18/demo.mp4[/flash]<br/>" +
                "[flash=audio]./mon_202112/17/demo.mp3[/flash]<br/>" +
                "[video]https://example.com/v.mp4[/video]<br/>" +
                "[audio]https://example.com/a.mp3[/audio]",
            showWebView = true,
        ),
        MockCase(
            "33 补齐验屏：game_ 评分卡组合标签",
            "[randomblock]<br/>[fixsize height 52 width 50 90][stripbr][symbol link]" +
                "[comment game_title_cn][style font 3 #444 line-height 1 width 100%]艾尔登法环[/style][/comment game_title_cn]" +
                "[style float left margin 1 0 1 1 width 9 height 7 background #b22222 align center border-radius 0.3 font 0 #fff]" +
                "[style font 4 line-height 1.3 innerHTML &#36;votedata_voteavgvalue][/style]" +
                "[style font 1 line-height 1.2]分[/style]" +
                "[/style]" +
                "[style float left margin 1 0 1 1 color #444]参与人数：[style innerHTML &#36;votedata_usernum][/style] 人[/style]" +
                "[/randomblock]",
            vote = "type~2~max~10~1~综合评分~_1~100,850",
            showWebView = true,
        ),
    )
}
