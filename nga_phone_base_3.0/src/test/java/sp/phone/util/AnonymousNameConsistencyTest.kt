package sp.phone.util

import com.client.androidnga.core.parse.ThreadParseUtils
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 匿名显示名是本地缓存回查的唯一键。列表页和帖子页必须用同一套规则，
 * 否则同一个 hash 在列表里是「邝」、在帖子里是空格或空字，会造成漏命中。
 */
class AnonymousNameConsistencyTest {

    @Test
    fun fixtureHashKeepsKnownName() {
        assertEquals(
            "丙曲刘丑尚邱",
            ThreadParseUtils.parseAnonymousName("#anony_29f03eb8c43d13276695d84d0fa76c93")
        )
    }

    @Test
    fun ffSurnameMapsToLastTableEntryInsteadOfTrailingSpace() {
        // hash 第 1/2、3/4、7/8、9/10 位都是 FF，姓氏必须落在表尾「邝」
        assertEquals(
            "甲邝邝甲邝邝",
            ThreadParseUtils.parseAnonymousName("#anony_0ffff00ffff0000000000000000000000")
        )
    }

    @Test
    fun shortInputReturnsOriginalInsteadOfCrashing() {
        assertEquals(
            "#anony_",
            ThreadParseUtils.parseAnonymousName("#anony_")
        )
    }

    @Test
    fun negativeHexSlotClampsToFirstTableEntry() {
        // 第 1/2 位是非法十六进制 "-1"：必须钳到 0，不能 t2[-1] 越界
        val malformed = "#anony_" + "0" + "-1" + "0".repeat(29)
        assertEquals(39, malformed.length)
        assertEquals(
            "甲王王甲王王",
            ThreadParseUtils.parseAnonymousName(malformed)
        )
    }
}
