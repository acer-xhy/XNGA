package sp.phone.param

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ParamGuardTest {

    @Test
    fun pageIsClamped() {
        assertEquals(1, ParamGuard.page(0))
        assertEquals(1, ParamGuard.page(-5))
        assertEquals(3, ParamGuard.page(3))
        assertEquals(ParamGuard.MAX_PAGE, ParamGuard.page(999999))
    }

    @Test
    fun negativeIdsBecomeZero() {
        assertEquals(0, ParamGuard.nonNegative(-1))
        assertEquals(42, ParamGuard.nonNegative(42))
    }

    @Test
    fun signedIdKeepsNegativeBoardIds() {
        // 网事杂谈 fid=-7、二次元国家地理 fid=-44738 都是合法负 id，不能被钳成 0
        assertEquals(-7, ParamGuard.signedId(-7))
        assertEquals(-44738, ParamGuard.signedId(-44738))
        assertEquals(7, ParamGuard.signedId(7))
        assertEquals(ParamGuard.MAX_ABS_ID, ParamGuard.signedId(Int.MAX_VALUE))
        assertEquals(-ParamGuard.MAX_ABS_ID, ParamGuard.signedId(Int.MIN_VALUE))
    }

    @Test
    fun textIsTrimmedAndLimited() {
        assertEquals("abc", ParamGuard.limited("  abc  "))
        assertNull(ParamGuard.limited("   "))
        assertNull(ParamGuard.limited(null))
        assertEquals(ParamGuard.MAX_TEXT_LENGTH, ParamGuard.limited("x".repeat(200))!!.length)
    }

    @Test
    fun fidGroupOnlyAllowsSafeChars() {
        assertEquals("user", ParamGuard.fidGroup("user"))
        assertEquals("abc_123", ParamGuard.fidGroup("abc_123"))
        assertNull(ParamGuard.fidGroup("a&b=c"))
        assertNull(ParamGuard.fidGroup("a b"))
        assertNull(ParamGuard.fidGroup(""))
    }
}
