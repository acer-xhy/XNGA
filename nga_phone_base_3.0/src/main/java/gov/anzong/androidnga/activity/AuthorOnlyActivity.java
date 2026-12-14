package gov.anzong.androidnga.activity;

import android.content.Intent;
import android.os.Bundle;

import sp.phone.param.ArticleListParam;
import sp.phone.param.ParamKey;

/**
 * 「只看某人 / 只看楼主」和「匿名用户缓存发言」共用的独立页面。
 *
 * 普通作者视图完全走网络，靠 authorId 走服务端过滤、不读不写帖子缓存；
 * 匿名用户没有服务端查询入口，改成本地缓存视图（{@link ArticleListParam#localAnonymous}），
 * 按本帖 + 匿名显示名过滤，页面骨架与普通作者视图完全一致。
 */
public class AuthorOnlyActivity extends ArticleListActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        Intent intent = getIntent();
        Bundle extras = intent.getExtras();
        ArticleListParam existing = extras == null ? null : extras.getParcelable(ParamKey.KEY_PARAM);
        int authorId = existing != null
                ? existing.authorId
                : (extras == null ? 0 : extras.getInt(ParamKey.KEY_AUTHOR_ID, 0));
        if (extras != null && existing == null) {
            ArticleListParam param = new ArticleListParam();
            param.tid = extras.getInt(ParamKey.KEY_TID, 0);
            param.authorId = authorId;
            param.page = 1;
            String title = extras.getString(ParamKey.KEY_TITLE);
            param.title = title != null ? title : "只看某人";
            Bundle paramBundle = new Bundle();
            paramBundle.putParcelable(ParamKey.KEY_PARAM, param);
            intent.putExtras(paramBundle);
        }
        super.onCreate(savedInstanceState);
        if (authorId == 0) {
            finish();
        }
    }
}
