package sp.phone.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FunctionUtilsJsLiteralTest {

    @Test
    fun apostropheDoesNotBreakOutOfString() {
        val out = FunctionUtils.toJsStringLiteral("Don't")
        assertEquals("\"Don't\"", out)
    }

    @Test
    fun quoteAndBackslashAreEscaped() {
        val out = FunctionUtils.toJsStringLiteral("a\"b\\c")
        assertTrue(out.startsWith("\""))
        assertTrue(out.endsWith("\""))
        assertTrue(out.contains("\\\""))
        assertTrue(out.contains("\\\\"))
    }

    @Test
    fun closingScriptTagCannotTerminateBlock() {
        val out = FunctionUtils.toJsStringLiteral("</script><script>alert(1)</script>")
        assertFalse(out.contains("</script>"))
        assertFalse(out.contains("<script>"))
        assertTrue(out.contains("\\u003c"))
    }

    @Test
    fun newlineIsEscaped() {
        val out = FunctionUtils.toJsStringLiteral("a\nb")
        assertFalse(out.contains("\n"))
        assertTrue(out.contains("\\n"))
    }
}
