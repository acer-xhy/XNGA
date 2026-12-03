package gov.anzong.androidnga.common.util

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Cookie 只能发给 NGA 的会话域。这里锁住两个容易回归的点：
 * 图片子域（明文传输）不能拿到凭证；伪造后缀不能命中。
 */
class ForumUtilsHostTest {

    private val domains = arrayOf("bbs.nga.cn", "nga.178.com", "ngabbs.com")

    @Test
    fun sessionHostsAreAllowed() {
        assertTrue(ForumUtils.isNgaHost("bbs.nga.cn", domains))
        assertTrue(ForumUtils.isNgaHost("nga.178.com", domains))
        assertTrue(ForumUtils.isNgaHost("ngabbs.com", domains))
    }

    @Test
    fun imageSubdomainsAreRejected() {
        assertFalse(ForumUtils.isNgaHost("img.nga.178.com", domains))
        assertFalse(ForumUtils.isNgaHost("img.nga.cn", domains))
    }

    @Test
    fun thirdPartyAndLookalikeAreRejected() {
        assertFalse(ForumUtils.isNgaHost("app.myauth.us", domains))
        assertFalse(ForumUtils.isNgaHost("evilnga.cn", domains))
        assertFalse(ForumUtils.isNgaHost("nga.cn.evil.com", domains))
        assertFalse(ForumUtils.isNgaHost(null, domains))
    }
}
