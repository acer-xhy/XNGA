package sp.phone.param

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 匿名本地视图的入口条件。
 *
 * 这条口径同时被三处依赖：AuthorOnlyActivity 不再因为 authorId 为负而 finish、
 * ArticleListModel 走本地缓存而不是网络、ArticleListFragment 保留原始楼号。
 * 所以单独钉住：开关与显示名必须同时成立，且 authorId=-1 仍算「作者过滤形态」。
 */
class ArticleListParamTest {

    @Test
    fun anonymousLocalRequiresSwitchAndName() {
        val param = ArticleListParam()
        assertFalse(param.isAnonymousLocal())

        param.localAnonymous = true
        assertFalse(param.isAnonymousLocal())

        param.anonymousAuthor = ""
        assertFalse(param.isAnonymousLocal())

        param.anonymousAuthor = "壬沈岑子谷钱"
        assertTrue(param.isAnonymousLocal())
    }

    @Test
    fun anonymousLocalKeepsAuthorFilteredShape() {
        val param = ArticleListParam()
        param.authorId = -1
        param.localAnonymous = true
        param.anonymousAuthor = "壬沈岑子谷钱"

        // 页面骨架用 authorId != 0 判断作者视图；匿名楼真实 id 就是 -1，不能被当成普通帖子
        assertTrue(param.isAuthorFiltered())
        assertTrue(param.isAnonymousLocal())
    }

    @Test
    fun cloneCopiesAnonymousFields() {
        val param = ArticleListParam()
        param.tid = 48097701
        param.localAnonymous = true
        param.anonymousAuthor = "壬沈岑子谷钱"

        val copy = param.clone() as ArticleListParam
        assertTrue(copy.isAnonymousLocal())
        assertTrue(copy.localAnonymous)
        assertTrue(copy.anonymousAuthor == param.anonymousAuthor)
        assertTrue(copy.tid == param.tid)
    }

    @Test
    fun equalsAndHashCodeUseSameAnonymousFields() {
        val first = ArticleListParam()
        val second = ArticleListParam()
        first.tid = 48097701
        second.tid = 48097701
        first.authorId = -1
        second.authorId = -1
        first.page = 1
        second.page = 1
        first.localAnonymous = true
        second.localAnonymous = true
        first.anonymousAuthor = "壬沈岑子谷钱"
        second.anonymousAuthor = "壬沈岑子谷钱"

        assertTrue(first.equals(second))
        assertEquals(first.hashCode(), second.hashCode())

        second.anonymousAuthor = "另一个匿名用户"
        assertFalse(first.equals(second))
    }
}
