package sp.phone.util;

import android.text.TextUtils;

import com.justwen.androidnga.base.router.Router;

import gov.anzong.androidnga.R;
import gov.anzong.androidnga.arouter.ARouterConstants;
import gov.anzong.androidnga.base.util.ContextUtils;
import sp.phone.param.ArticleListParam;
import sp.phone.param.ParamKey;

/**
 * 匿名用户「查看此人」的统一入口。
 *
 * 匿名楼服务端没有可查询的 uid（authorId 恒为 -1），不能走普通作者页的 authorid 网络过滤。
 * 这里把「本帖 + 匿名显示名」交给 {@link sp.phone.mvp.model.ArticleListModel} 读本地缓存，
 * 页面骨架仍复用 {@link gov.anzong.androidnga.activity.AuthorOnlyActivity} 与标准帖子楼层样式。
 *
 * 匿名名按帖生成：同一帖内同名视为同一人，换帖会换名，所以 tid 与 author 必须一起传。
 */
public final class AnonymousPostsViewer {

    private AnonymousPostsViewer() {
    }

    /**
     * 打开某帖里指定匿名用户的本地缓存发言。
     *
     * @param tid    帖子 id；<= 0 或 author 为空时直接忽略，避免拿空名字匹配到别的楼
     * @param author 匿名楼层在界面上显示的六字名
     */
    public static void open(int tid, String author) {
        if (tid <= 0 || TextUtils.isEmpty(author)) {
            return;
        }
        ArticleListParam param = new ArticleListParam();
        param.tid = tid;
        // 匿名楼的真实 authorId 就是 -1；作者页据此进入「只看某人」的页面形态，
        // 数据源由 localAnonymous 改成本地缓存，不会真的发出 authorid=-1 的请求。
        param.authorId = -1;
        param.page = 1;
        param.loadCache = true;
        param.localAnonymous = true;
        param.anonymousAuthor = author;
        param.title = ContextUtils.getContext().getString(R.string.anonymous_posts_title, author);
        Router.build(ARouterConstants.ACTIVITY_AUTHOR_ONLY)
                .withParcelable(ParamKey.KEY_PARAM, param)
                .navigation();
    }
}
