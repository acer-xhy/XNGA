package com.client.androidnga.core.parse

import com.client.androidnga.core.data.model.ClientModel

object ThreadParseUtils {

    /**
     * 把服务端的 `#anony_` + 32 位十六进制匿名标识映射成六字显示名。
     *
     * 第 0/3 个字取单字符十六进制查天干地支，其余四个字取两位十六进制查姓氏表；
     * 姓氏表共 255 项（0..254），`FF` 越界时钳到最后一项「邝」，不能落回末尾空格。
     * 列表页与帖子页必须共用这一份规则，否则同一个 hash 可能生成两个名字。
     *
     * 异常输入兜底：短于 18 位无法完成六次切片时原样返回；非十六进制按 0；
     * 解码值统一 `coerceIn`，避免截断串或 `-1` 这类非标准串把列表页打崩。
     */
    fun parseAnonymousName(userName: String): String {
        if (userName.length < 18) {
            return userName
        }
        val builder = StringBuilder()
        val t1 = "甲乙丙丁戊己庚辛壬癸子丑寅卯辰巳午未申酉戌亥"
        val t2 =
            "王李张刘陈杨黄吴赵周徐孙马朱胡林郭何高罗郑梁谢宋唐许邓冯韩曹曾彭萧蔡潘田董袁于余叶蒋杜苏魏程吕丁沈任姚卢傅钟姜崔谭廖范汪陆金石戴贾韦夏邱方侯邹熊孟秦白江阎薛尹段雷黎史龙陶贺顾毛郝龚邵万钱严赖覃洪武莫孔汤向常温康施文牛樊葛邢安齐易乔伍庞颜倪庄聂章鲁岳翟殷詹申欧耿关兰焦俞左柳甘祝包宁尚符舒阮柯纪梅童凌毕单季裴霍涂成苗谷盛曲翁冉骆蓝路游辛靳管柴蒙鲍华喻祁蒲房滕屈饶解牟艾尤阳时穆农司卓古吉缪简车项连芦麦褚娄窦戚岑景党宫费卜冷晏席卫米柏宗瞿桂全佟应臧闵苟邬边卞姬师和仇栾隋商刁沙荣巫寇桑郎甄丛仲虞敖巩明佘池查麻苑迟邝"
        var i = 6
        for (j in 0..5) {
            val pos: Int
            if (j == 0 || j == 3) {
                pos = (userName.substring(i + 1, i + 2).toIntOrNull(16) ?: 0)
                        .coerceIn(0, t1.length - 1)
                builder.append(t1[pos])
            } else {
                pos = (userName.substring(i, i + 2).toIntOrNull(16) ?: 0)
                        .coerceIn(0, t2.length - 1)
                builder.append(t2[pos])
            }
            i += 2
        }
        return builder.toString()
    }

    fun parseClientModel(client: String?): ClientModel? {
        return client?.let {
            if (it.trim().isEmpty()) {
                return null
            }
            val clientAppCode = if (it.contains(" ")) {
                it.substring(0, it.indexOf(' '))
            } else {
                it
            }
            when (clientAppCode) {
                "1", "7" -> {
                    return ClientModel.IOS
                }

                "101" -> {
                    return ClientModel.IOS_BROWSER
                }

                "8" -> {
                    return ClientModel.ANDROID
                }

                "9", "103" -> {
                    return ClientModel.WP
                }

                "100" -> {
                    return ClientModel.ANDROID_BROWSER
                }

                else -> {
                    return ClientModel.UNKNOWN_BROWSER
                }
            }
        }
    }

}