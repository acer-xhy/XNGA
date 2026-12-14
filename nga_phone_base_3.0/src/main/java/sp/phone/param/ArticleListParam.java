package sp.phone.param;

import android.os.Parcel;
import android.os.Parcelable;

import java.util.Objects;

/**
 * Created by Justwen on 2017/7/9.
 */

public class ArticleListParam implements Parcelable, Cloneable {

    public int pid;

    public int tid;

    public int authorId;

    public int page;

    public int searchPost;

    public String title;

    public String content;

    public String topicInfo;

    public boolean loadCache;

    /**
     * 「匿名用户」的本地缓存视图。
     *
     * 服务端没有匿名用户查询入口，不能像普通作者页那样按 authorid 走网络；
     * 置 true 后 authorId 固定为 -1（匿名楼的真实 authorId 也是 -1），
     * 由 [sp.phone.mvp.model.ArticleListModel] 改读本地缓存，并按
     * {@link #anonymousAuthor} 过滤。不要和普通 authorId 过滤混用。
     */
    public boolean localAnonymous;

    /** 匿名楼层在界面上显示的六字名；只在 {@link #localAnonymous} 为 true 时有意义 */
    public String anonymousAuthor;

    public ArticleListParam() {

    }

    protected ArticleListParam(Parcel in) {
        pid = in.readInt();
        tid = in.readInt();
        authorId = in.readInt();
        page = in.readInt();
        searchPost = in.readInt();
        title = in.readString();
        content = in.readString();
        topicInfo = in.readString();
        loadCache = in.readInt() == 1;
        localAnonymous = in.readInt() == 1;
        anonymousAuthor = in.readString();
    }

    @Override
    public void writeToParcel(Parcel dest, int flags) {
        dest.writeInt(pid);
        dest.writeInt(tid);
        dest.writeInt(authorId);
        dest.writeInt(page);
        dest.writeInt(searchPost);
        dest.writeString(title);
        dest.writeString(content);
        dest.writeString(topicInfo);
        dest.writeInt(loadCache ? 1 : 0);
        dest.writeInt(localAnonymous ? 1 : 0);
        dest.writeString(anonymousAuthor);
    }

    @Override
    public int describeContents() {
        return 0;
    }

    public static final Creator<ArticleListParam> CREATOR = new Creator<ArticleListParam>() {
        @Override
        public ArticleListParam createFromParcel(Parcel in) {
            return new ArticleListParam(in);
        }

        @Override
        public ArticleListParam[] newArray(int size) {
            return new ArticleListParam[size];
        }
    };

    public int getPid() {
        return pid;
    }

    public int getTid() {
        return tid;
    }

    public int getAuthorId() {
        return authorId;
    }

    /** 只看某人（含只看楼主）：服务端按 authorid 过滤，totalRows 是该作者的发言数，页数按 20 条/页算 */
    public boolean isAuthorFiltered() {
        return authorId != 0;
    }

    /** 本帖某个匿名用户的本地缓存视图；必须同时满足开关与显示名，避免空名字匹配到别的楼 */
    public boolean isAnonymousLocal() {
        return localAnonymous && anonymousAuthor != null && !anonymousAuthor.isEmpty();
    }

    @Override
    public boolean equals(Object obj) {
        if (obj instanceof ArticleListParam) {
            return pid == ((ArticleListParam) obj).pid
                    && tid == ((ArticleListParam) obj).tid
                    && authorId == ((ArticleListParam) obj).authorId
                    && page == ((ArticleListParam) obj).page
                    && content == ((ArticleListParam) obj).content
                    && searchPost == ((ArticleListParam) obj).searchPost
                    && localAnonymous == ((ArticleListParam) obj).localAnonymous
                    && Objects.equals(anonymousAuthor, ((ArticleListParam) obj).anonymousAuthor);
        } else {
            return false;
        }
    }

    @Override
    public int hashCode() {
        return Objects.hash(pid, tid, authorId, page, content, searchPost,
                localAnonymous, anonymousAuthor);
    }

    @Override
    public Object clone() {
        try {
            return super.clone();
        } catch (CloneNotSupportedException e) {
            return null;
        }
    }
}
