package sp.phone.task

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 投票响应解析：投票页和网页版一样返回 `{"data":{"0":"操作成功"}}`，
 * 失败可能是 `error` 对象或数组，非 JSON（网关错误页）不能当成投成功。
 */
class VoteTaskTest {

    @Test
    fun successBodyIsParsed() {
        val result = VoteTask.parse("""{"data":{"0":"操作成功"},"time":1796802402}""")
        assertNotNull(result)
        assertTrue(result!!.success)
        assertEquals("操作成功", result.message)
    }

    @Test
    fun wrappedScriptPrefixIsStripped() {
        val result = VoteTask.parse(
            """window.script_muti_get_var_store={"data":{"0":"操作成功"}}"""
        )
        assertTrue(result!!.success)
    }

    @Test
    fun errorObjectIsReportedAsFailure() {
        val result = VoteTask.parse("""{"error":{"0":"您已经投过票了"}}""")
        assertFalse(result!!.success)
        assertEquals("您已经投过票了", result.message)
    }

    @Test
    fun errorArrayIsReportedAsFailure() {
        val result = VoteTask.parse("""{"error":["没有权限"]}""")
        assertFalse(result!!.success)
        assertEquals("没有权限", result.message)
    }

    @Test
    fun garbageBodyIsRejected() {
        assertNull(VoteTask.parse("<html>502 Bad Gateway</html>"))
        assertNull(VoteTask.parse(""))
        assertNull(VoteTask.parse("{}"))
    }
}
