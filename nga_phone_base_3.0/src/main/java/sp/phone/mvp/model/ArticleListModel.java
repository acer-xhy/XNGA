package sp.phone.mvp.model;

import com.client.androidnga.core.parse.ErrorClassifier;
import com.client.androidnga.core.parse.ErrorKind;
import com.client.androidnga.core.parse.Rejection;
import com.client.androidnga.core.parse.ThreadInfoAppParse;
import com.client.androidnga.core.parse.ThreadInfoHtmlParse;
import com.client.androidnga.core.parse.ThreadInfoParse;
import com.trello.rxlifecycle3.android.FragmentEvent;

import org.apache.commons.io.FileUtils;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import gov.anzong.androidnga.base.util.ContextUtils;
import gov.anzong.androidnga.db.cache.ArticleBrowseStore;
import gov.anzong.androidnga.db.cache.CacheDao;
import gov.anzong.androidnga.db.cache.CacheDatabase;
import gov.anzong.androidnga.db.cache.CacheEntityMapper;
import gov.anzong.androidnga.db.cache.CachePageEntity;
import gov.anzong.androidnga.db.cache.CachePostEntity;
import gov.anzong.androidnga.db.cache.CacheTopicEntity;
import gov.anzong.androidnga.db.cache.PerfTrace;
import gov.anzong.androidnga.http.OnHttpCallBack;
import gov.anzong.androidnga.service.HtmlConfigService;
import io.reactivex.Observable;
import io.reactivex.ObservableOnSubscribe;
import io.reactivex.android.schedulers.AndroidSchedulers;
import io.reactivex.annotations.NonNull;
import io.reactivex.functions.Function;
import io.reactivex.schedulers.Schedulers;

import com.client.androidnga.core.data.model.ThreadBasicInfo;
import com.client.androidnga.core.data.model.ThreadInfo;
import com.client.androidnga.core.data.model.ThreadPageInfo;
import com.client.androidnga.core.data.model.ThreadPostInfo;
import com.justwen.androidnga.base.network.retrofit.RetrofitHelper;
import com.justwen.androidnga.base.network.retrofit.RetrofitService;
import sp.phone.mvp.contract.ArticleListContract;
import sp.phone.mvp.model.convert.ErrorConvertFactory;
import sp.phone.param.ArticleListParam;
import sp.phone.rxjava.BaseSubscriber;
import gov.anzong.androidnga.common.util.NLog;
import gov.anzong.androidnga.account.AccountDataScope;
import sp.phone.view.PageStripMetrics;

/**
 * 加载帖子内容
 * Created by Justwen on 2017/7/10.
 */

public class ArticleListModel extends BaseModel implements ArticleListContract.Model {

    private static final String TAG = ArticleListModel.class.getSimpleName();

    /**
     * 这次请求发起时所属的账号。
     *
     * 写库用的是"当前账号"，不是"发起时的账号"。异步请求在路上时用户切了号，
     * 回来这份数据就会被写进新账号的缓存库，而且是持久污染——刷新页面也不会自己好。
     * 所以落库前必须再比一次。
     */
    private String mRequestUid = "";

    /** 这份数据还是不是发起时那个账号 */
    private boolean isSameAccountAsRequest() {
        return mRequestUid.equals(AccountDataScope.INSTANCE.currentUid());
    }

    /**
     * 取数通道，按顺序逐级兜底，前一级解析失败才走下一级：
     *
     * 1. [ATTEMPT_JSON]：__output=8 的 JSON 直出（原生数据、包体最小）。
     * 2. [ATTEMPT_HTML]：同一个 read.php 的网页版，解析还原成原生数据。
     * 3. [ATTEMPT_APP_API]：官方 App 接口，网页也解析不出来时的最后一条数据通道。
     * 4. 内置浏览器：不在这里，由 Presenter 在三条通道都失败后按开关跳转。
     *
     * 不做重试（截断是服务端行为，重试只会重复拿到同一段残体），也不做截断补齐（会漏数据）。
     */
    private static final int ATTEMPT_JSON = 0;
    private static final int ATTEMPT_HTML = 1;
    private static final int ATTEMPT_APP_API = 2;

    private static final String HEADER_CONNECTION = "Connection";

    private static final String HEADER_CACHE_CONTROL = "Cache-Control";

    private static final String HEADER_PRAGMA = "Pragma";

    private RetrofitService mService;

    public ArticleListModel() {
        mService = (RetrofitService) RetrofitHelper.getInstance().getService(RetrofitService.class);
    }

    public String getUrl(ArticleListParam param) {
        StringBuilder url = new StringBuilder(getAvailableDomain()).append("/read.php?");
        appendTopicSelectors(url, param);
        url.append("&page=").append(param.page)
                .append("&__output=8&noprefix&v2");
        return url.toString();
    }

    /**
     * tid / pid / authorid 必须排在 page 前面。
     *
     * 实测：带 authorid 时，如果 page 写在 tid/authorid 前面，服务端会忽略 page，
     * 每次都返回作者的第 1 页（page=2、page=3 拿到的楼完全一样）；把选择条件放前面才正常翻页。
     */
    private void appendTopicSelectors(StringBuilder url, ArticleListParam param) {
        if (param.tid != 0) {
            url.append("tid=").append(param.tid).append('&');
        }
        if (param.pid != 0) {
            url.append("pid=").append(param.pid).append('&');
        }
        if (param.authorId != 0) {
            url.append("authorid=").append(param.authorId).append('&');
        }
    }

    @Override
    public void loadPage(ArticleListParam param, final OnHttpCallBack<ThreadInfo> callBack) {
        loadPage(param, null, callBack);
    }

    /**
     * 通道名：只用于排查日志与诊断文件命名。
     */
    private static String modeName(int attempt) {
        switch (attempt) {
            case ATTEMPT_HTML:
                return "html";
            case ATTEMPT_APP_API:
                return "app_api";
            default:
                return "json";
        }
    }

    /**
     * 通道对应的地址与请求方式：JSON / 网页都是 read.php 的 GET，app_api 是 POST。
     */
    private String requestUrl(ArticleListParam param, int attempt) {
        if (attempt == ATTEMPT_APP_API) {
            return getAvailableDomain() + "/app_api.php?__lib=post&__act=list";
        }
        return attempt == ATTEMPT_HTML ? getHtmlUrl(param) : getUrl(param);
    }

    private Map<String, String> appApiFields(ArticleListParam param) {
        Map<String, String> fields = new HashMap<>();
        fields.put("page", String.valueOf(param.page));
        if (param.tid != 0) {
            fields.put("tid", String.valueOf(param.tid));
        }
        if (param.pid != 0) {
            fields.put("pid", String.valueOf(param.pid));
        }
        if (param.authorId != 0) {
            fields.put("authorid", String.valueOf(param.authorId));
        }
        return fields;
    }

    /**
     * 发一次请求，只负责把响应体拿回来；解析与降级都在调用方。
     */
    private Observable<String> requestBody(ArticleListParam param, Map<String, String> header, int attempt) {
        final String url = requestUrl(param, attempt);
        final Map<String, String> requestHeader = buildRequestHeader(header, attempt);
        if (attempt == ATTEMPT_APP_API) {
            return mService.post(url, requestHeader, appApiFields(param));
        }
        // 补救通道强制走新建连接：那条已返回残体的连接可能还被复用
        RetrofitService service = attempt == ATTEMPT_JSON
                ? mService
                : RetrofitHelper.getInstance().getFreshConnectionService();
        return service.get(url, requestHeader);
    }

    /**
     * 按通道解析响应体。三条通道的产物都是同一种 ThreadInfo，后面入库、读回、渲染完全一致。
     */
    private ThreadInfo parseBody(String body, ArticleListParam param, int attempt) {
        switch (attempt) {
            case ATTEMPT_HTML:
                return ThreadInfoHtmlParse.parse(body, new HtmlConfigService(), param.page, param.tid);
            case ATTEMPT_APP_API:
                return ThreadInfoAppParse.parse(body, new HtmlConfigService());
            default:
                return ThreadInfoParse.parse(body, new HtmlConfigService());
        }
    }

    @Override
    public void loadPage(ArticleListParam param, Map<String, String> header, OnHttpCallBack<ThreadInfo> callBack) {
        mRequestUid = AccountDataScope.INSTANCE.currentUid();
        // 只看某人 / 只看楼主的独立页面完全走网络，不读缓存库
        loadPageInternal(param, header, callBack, ATTEMPT_JSON);
    }

    /**
     * 网页解析的地址：与 JSON 直出同一个 read.php，只是不再要 __output=8（那是 JSON 直出的开关）。
     */
    public String getHtmlUrl(ArticleListParam param) {
        StringBuilder url = new StringBuilder(getAvailableDomain()).append("/read.php?");
        appendTopicSelectors(url, param);
        url.append("page=").append(param.page);
        return url.toString();
    }

    private void loadPageInternal(final ArticleListParam param, final Map<String, String> header,
                                  final OnHttpCallBack<ThreadInfo> callBack, final int attempt) {
        final String mode = modeName(attempt);
        PerfTrace.INSTANCE.mark("net.attempt", param.tid, param.page,
                "mode=" + mode + " pid=" + param.pid);
        final String url = requestUrl(param, attempt);
        requestBody(param, header, attempt)
                .subscribeOn(Schedulers.io())
                // 解析要跑在后台，但用现成的 io 线程池即可：
                // newThread() 每次调用都会新建一条裸线程，进帖一次就多一条无复用的线程，
                // 解析本身只有几十毫秒，不值得为它付线程创建与销毁的代价。
                .observeOn(Schedulers.io())
                .compose(getLifecycleProvider().<String>bindUntilEvent(FragmentEvent.DETACH))
                .map(new Function<String, ThreadInfo>() {
                    @Override
                    public ThreadInfo apply(@NonNull String s) throws Exception {
                        long time = System.currentTimeMillis();
                        ThreadInfo data = null;
                        try {
                            data = parseBody(s, param, attempt);
                        } catch (Throwable t) {
                            writeDiag(diagName(mode + "_fail", param.tid, attempt), url, s, t);
                        }
                        NLog.e(TAG, mode + " time = " + (System.currentTimeMillis() - time));
                        if (data == null) {
                            writeDiag(diagName(mode + "_empty", param.tid, attempt), url, s, null);
                            // 只有能拿出结构证据的「明确拒绝」（登录失效、无权限、帖子不在、翻过头）才终止；
                            // 空响应、截断、模板变化都算说不清，按 S-05 继续换通道取数
                            throwIfRejected(s, attempt, mode, url, param);
                            throw new ServerException("NGA后台抽风了，请尝试右上角菜单中的使用内置浏览器打开");
                        }
                        // 服务端的错误包（如 {"error":...,"data":{"__MESSAGE":{"1":"找不到主题"}}}）
                        // 解析器会给出一个没有楼层的空壳，不能当成功数据渲染
                        if (isEmptyShell(data)) {
                            writeDiag(diagName(mode + "_shell", param.tid, attempt), url, s, null);
                            throwIfRejected(s, attempt, mode, url, param);
                        }
                        writeDiag(diagName(mode + "_ok", param.tid, attempt), url, s, null);
                        if (PerfTrace.INSTANCE.enabled()) {
                            PerfTrace.INSTANCE.mark("parse.ok", param.tid, param.page,
                                    "mode=" + mode + " " + describe(data));
                        }
                        return persistAndReload(param, data);
                    }
                })
                .observeOn(AndroidSchedulers.mainThread())
                .compose(getLifecycleProvider().<ThreadInfo>bindUntilEvent(FragmentEvent.DETACH))
                .subscribe(new BaseSubscriber<ThreadInfo>() {

                    @Override
                    public void onNext(@NonNull ThreadInfo threadData) {
                        callBack.onSuccess(threadData);
                    }

                    @Override
                    public void onError(@NonNull Throwable throwable) {
                        // 逐级降级：JSON 截断 → 网页 → app_api；三条都失败才把错误交给上层，
                        // 由 Presenter 决定要不要跳到第 4 级（内置浏览器）
                        if (throwable instanceof ServerException && attempt < ATTEMPT_APP_API) {
                            writeDiag("next_" + param.tid + "_a" + attempt, url,
                                    "switch to " + modeName(attempt + 1), throwable);
                            loadPageInternal(param, header, callBack, attempt + 1);
                            return;
                        }
                        callBack.onError(ErrorConvertFactory.getErrorMessage(throwable), throwable);
                    }
                });
    }

    private String diagName(String kind, int tid, int attempt) {
        return kind + "_" + tid + (attempt == 0 ? "" : "_a" + attempt);
    }

    /**
     * 「网络 → 库 → 界面」，都不拿网络数据顶替库里的那份：
     *
     * - 正常整页浏览：page 是整帖第 N 页，写进 cache_page 后从库里读回。
     * - 只看某人 / 只看楼主：独立页面、完全走网络，不写库、不从库里读。
     * - 按 pid 定位、搜索结果仍是片段，不入库。
     *
     * 写库失败、读不回来都当错误抛出去，不能让界面悄悄用另一份数据。
     */
    private ThreadInfo persistAndReload(ArticleListParam param, ThreadInfo data) {
        if (data == null) {
            return null;
        }
        if (PerfTrace.INSTANCE.enabled()) {
            PerfTrace.INSTANCE.mark("persist.enter", param.tid, param.page,
                    "pid=" + param.pid + " " + describe(data));
        }
        // 账号在请求路上被切走：这份数据属于上一个账号，写进当前账号的库就是持久污染。
        // 不写库，原样返给上层；上层（Presenter）同样会按账号比对，不显示它。
        if (!isSameAccountAsRequest()) {
            NLog.e(TAG, "skip persist: account changed during request");
            PerfTrace.INSTANCE.mark("persist.skip", param.tid, param.page, "reason=account");
            return data;
        }
        if (param.tid == 0 || param.page <= 0 || data.pageInfo == null) {
            PerfTrace.INSTANCE.mark("persist.skip", param.tid, param.page,
                    "reason=param tid=" + param.tid + " page=" + param.page);
            return data;
        }
        if (param.authorId != 0 || param.pid != 0 || param.searchPost != 0) {
            PerfTrace.INSTANCE.mark("persist.skip", param.tid, param.page,
                    "reason=scope authorid=" + param.authorId + " pid=" + param.pid
                            + " search=" + param.searchPost);
            return data;
        }
        try {
            ArticleBrowseStore.PersistOutcome outcome =
                    ArticleBrowseStore.INSTANCE.persistWithOutcome(param, data);
            PerfTrace.INSTANCE.mark("persist.done", param.tid, param.page, "outcome=" + outcome);
            if (outcome == ArticleBrowseStore.PersistOutcome.SKIPPED) {
                throw new IllegalStateException("页面写入本地库失败");
            }
            // 这一页此前库里没有（首次进这帖 / 首次翻到这页）：刚写进去的就是库里唯一那份，
            // 读回来只是把它再还原一遍——3 次查询 + 20 楼重建 + 楼中楼/附件 JSON 反序列化，全都可以省掉。
            // 渲染字段与读回完全一致（首次写入没有旧行可合并，不产生 previousHtml 等标注字段；
            // contentHash / verifiedAt 只用于云端比对，界面不读）。
            // 唯一要守的前提是楼层顺序：界面按 lou 升序排版，服务端顺序不对时仍走读库（库里按 lou 排序）。
            if (outcome == ArticleBrowseStore.PersistOutcome.INSERTED
                    && isSortedByLou(data.postInfoList)) {
                PerfTrace.INSTANCE.mark("persist.reload", param.tid, param.page, "skipped=inserted");
                return data;
            }
            ThreadInfo reloaded = ArticleBrowseStore.INSTANCE.load(param.tid, param.page);
            if (reloaded == null) {
                PerfTrace.INSTANCE.mark("persist.reload", param.tid, param.page, "null");
                throw new IllegalStateException("页面已入库，但读取失败");
            }
            if (PerfTrace.INSTANCE.enabled()) {
                PerfTrace.INSTANCE.mark("persist.reload", param.tid, param.page, describe(reloaded));
            }
            return reloaded;
        } catch (IllegalStateException e) {
            throw e;
        } catch (Throwable t) {
            NLog.e(TAG, "persist page failed: " + t.getMessage());
            throw new IllegalStateException("页面写入本地库失败");
        }
    }

    /** 排查用：把一页里和附件相关的关键形态压成一行（host / 0 楼 HTML 长度 / 附件数 / 原文长度） */
    private static String describe(ThreadInfo info) {
        if (info == null || info.postInfoList == null || info.postInfoList.isEmpty()) {
            return "posts=0";
        }
        ThreadPostInfo first = info.postInfoList.get(0);
        int attach = first == null || first.attachInfo == null ? -1 : first.attachInfo.size();
        int formatLen = first == null || first.formatHtml == null ? -1 : first.formatHtml.length();
        int rawLen = first == null || first.rawContent == null ? -1 : first.rawContent.length();
        String host = info.basicInfo == null ? "null" : String.valueOf(info.basicInfo.attachHost);
        return "posts=" + info.postInfoList.size() + " host=" + host
                + " f0=" + formatLen + " a0=" + attach + " r0=" + rawLen;
    }

    /**
     * 楼层是否已经按 lou 升序排列。界面按这个顺序排版，顺序不对时不能拿内存数据顶替读库结果。
     */
    private static boolean isSortedByLou(List<ThreadPostInfo> posts) {
        if (posts == null) {
            return false;
        }
        int last = Integer.MIN_VALUE;
        for (ThreadPostInfo post : posts) {
            if (post == null || post.lou < last) {
                return false;
            }
            last = post.lou;
        }
        return true;
    }

    /**
     * 按尝试序号构造请求头：网页补救请求强制新建连接并禁用缓存，避免复用那条已返回残体的连接。
     */
    private Map<String, String> buildRequestHeader(Map<String, String> baseHeader, int attempt) {
        Map<String, String> header = new HashMap<>();
        if (baseHeader != null) {
            header.putAll(baseHeader);
        }
        if (attempt > 0) {
            header.put(HEADER_CONNECTION, "close");
            header.put(HEADER_CACHE_CONTROL, "no-cache, no-store");
            header.put(HEADER_PRAGMA, "no-cache");
        }
        return header;
    }

    /**
     * 批量缓存专用：不绑 Fragment 生命周期，解析与回调都在后台线程完成。
     *
     * 前台的 [loadPageInternal] 会在页面 DETACH 时中断，而整帖缓存要跨页连续跑几十分钟，
     * 用户切走页面、锁屏都不能断，所以单独走这条链路。
     */
    public void fetchPageForCache(final ArticleListParam param, final OnHttpCallBack<ThreadInfo> callBack) {
        fetchPageForCacheInternal(param, callBack, ATTEMPT_JSON);
    }

    private void fetchPageForCacheInternal(final ArticleListParam param, final OnHttpCallBack<ThreadInfo> callBack,
                                           final int attempt) {
        final String mode = modeName(attempt);
        final String url = requestUrl(param, attempt);
        requestBody(param, null, attempt)
                .subscribeOn(Schedulers.io())
                .observeOn(Schedulers.io())
                .map(new Function<String, ThreadInfo>() {
                    @Override
                    public ThreadInfo apply(@NonNull String s) throws Exception {
                        ThreadInfo data = null;
                        try {
                            data = parseBody(s, param, attempt);
                        } catch (Throwable t) {
                            // 截断的 JSON 会让解析器直接抛异常（fastjson: invalid escape character EOI），
                            // 这里必须转成 ServerException，否则下面的降级兜底会被整个跳过。
                            writeDiag(diagName(mode + "_fail", param.tid, attempt), url, s, t);
                        }
                        if (data == null || isEmptyShell(data)) {
                            writeDiag(diagName(mode + (data == null ? "_empty" : "_shell"), param.tid, attempt), url, s, null);
                            // 明确拒绝不再继续试下一档：删帖 / 无权限 / 登录失效换通道也一样拿不到
                            throwIfRejected(s, attempt, mode, url, param);
                            throw new ServerException("数据解析失败，请稍后重试");
                        }
                        writeDiag(diagName(mode + "_ok", param.tid, attempt), url, s, null);
                        return data;
                    }
                })
                .subscribe(new io.reactivex.functions.Consumer<ThreadInfo>() {
                    @Override
                    public void accept(ThreadInfo data) {
                        callBack.onSuccess(data);
                    }
                }, new io.reactivex.functions.Consumer<Throwable>() {
                    @Override
                    public void accept(Throwable t) {
                        // 整帖缓存与前台走同一套降级顺序：JSON → 网页 → app_api。
                        // 这一层没有内置浏览器可跳，三条都失败就把错误交回上层。
                        if (t instanceof ServerException && attempt < ATTEMPT_APP_API) {
                            fetchPageForCacheInternal(param, callBack, attempt + 1);
                        } else {
                            // 文案统一走归一化：断网时 UnknownHostException.getMessage() 是英文原文，
                            // 直接上屏会变成 “Unable to resolve host ...”
                            callBack.onError(ErrorConvertFactory.getErrorMessage(t), t);
                        }
                    }
                });
    }

    @Override
    public void loadCachePage(ArticleListParam param, OnHttpCallBack<ThreadInfo> callBack) {
        if (param.isAnonymousLocal()) {
            loadAnonymousCachePage(param, callBack);
            return;
        }
        loadCachePageTimed(param, new OnHttpCallBack<ArticleBrowseStore.CachedPage>() {
            @Override
            public void onError(String text) {
                callBack.onError(text);
            }

            @Override
            public void onError(String msg, Throwable t) {
                callBack.onError(msg, t);
            }

            @Override
            public void onSuccess(ArticleBrowseStore.CachedPage data) {
                ThreadInfo info = data.getInfo();
                // 读库不经过解析层：先补内存池里已有的跨页引用，再交给上层。
                ThreadInfoParse.restoreQuotes(info, new HtmlConfigService());
                callBack.onSuccess(info);
            }
        });
    }

    /**
     * 匿名用户的本地缓存视图：按「本帖 + 匿名显示名」取出全部已缓存楼层，
     * 再按 20 条/页切片成标准 {@link ThreadInfo} 页面，交给普通帖子页渲染。
     *
     * 这里不读整页楼内容：匿名楼的 authorId 恒为 -1，整页里会混进别的匿名用户；
     * 只为补附件域名单独读 cache_page 的 attachHost 元信息。
     * 也不发网络：服务端没有匿名用户查询入口。
     *
     * totalRows 是「过滤后的缓存条数」而不是帖子总楼数，只用于算这个视图的页数；
     * 不落库、不参与「哪些楼被删」的判定，所以 rowsTrusted / rowsExact 都留 false。
     */
    private void loadAnonymousCachePage(ArticleListParam param, OnHttpCallBack<ThreadInfo> callBack) {
        Observable.create((ObservableOnSubscribe<ThreadInfo>) emitter -> {
            String uid = AccountDataScope.INSTANCE.currentUid();
            CacheDao dao = CacheDatabase.getInstance().cacheDao();
            List<CachePostEntity> all =
                    dao.loadAnonymousPosts(uid, param.tid, param.anonymousAuthor);
            CacheTopicEntity topic = dao.loadTopic(uid, param.tid);
            CachePageEntity firstPage = null;
            if (!all.isEmpty()) {
                firstPage = dao.loadPage(uid, param.tid, all.get(0).getPage());
            }

            int pageSize = PageStripMetrics.PAGE_SIZE;
            int from = Math.max(0, (param.page - 1) * pageSize);
            int to = Math.min(from + pageSize, all.size());

            ThreadInfo info = new ThreadInfo();
            info.pageInfo = topic != null
                    ? CacheEntityMapper.INSTANCE.toPageInfo(topic)
                    : fallbackAnonymousPageInfo(param);
            info.postInfoList = new ArrayList<>(Math.max(0, to - from));
            for (int i = from; i < to; i++) {
                info.postInfoList.add(CacheEntityMapper.INSTANCE.toPostInfo(all.get(i)));
            }
            info.totalRows = all.size();
            info.returnedRows = info.postInfoList.size();
            info.pageCapacity = pageSize;
            info.rowsTrusted = false;
            info.rowsExact = false;
            ThreadBasicInfo basicInfo = new ThreadBasicInfo();
            basicInfo.attachHost = firstPage == null ? null : firstPage.getAttachHost();
            info.basicInfo = basicInfo;

            // 匿名切片同样是缓存直出，未展开的跨页引用要在 IO 线程补一遍再交给 UI。
            ThreadInfoParse.restoreQuotes(info, new HtmlConfigService());
            emitter.onNext(info);
            emitter.onComplete();
        }).subscribeOn(Schedulers.io()).observeOn(AndroidSchedulers.mainThread())
                .subscribe(new BaseSubscriber<ThreadInfo>() {
                    @Override
                    public void onNext(ThreadInfo info) {
                        callBack.onSuccess(info);
                    }

                    @Override
                    public void onError(Throwable throwable) {
                        NLog.e(TAG, "load anonymous cache failed: " + throwable.getMessage());
                        callBack.onError("读取本地缓存失败！");
                    }
                });
    }

    /** 库里连帖子级信息都没有时的兜底：只保证标题栏有内容，不伪造作者身份 */
    private ThreadPageInfo fallbackAnonymousPageInfo(ArticleListParam param) {
        ThreadPageInfo pageInfo = new ThreadPageInfo();
        pageInfo.setTid(param.tid);
        pageInfo.setPage(param.page);
        pageInfo.setSubject(param.title);
        pageInfo.setAnonymity(true);
        // authorId / authorid 都留 0：这是过滤视图，不是帖子真实楼主
        return pageInfo;
    }

    /**
     * 读缓存的带时间版本：上层要知道这一页是多久以前写进库的，
     * 决定还要不要为同一页再打一次网络（见 ArticleListPresenter#startLoad）。
     */
    public void loadCachePageTimed(ArticleListParam param, OnHttpCallBack<ArticleBrowseStore.CachedPage> callBack) {
        Observable.create((ObservableOnSubscribe<ArticleBrowseStore.CachedPage>) emitter -> {
            ArticleBrowseStore.CachedPage page =
                    ArticleBrowseStore.INSTANCE.loadWithTime(param.tid, param.page);
            if (page == null) {
                emitter.onError(new Exception("page not cached"));
                emitter.onComplete();
                return;
            }
            emitter.onNext(page);
            emitter.onComplete();
        }).subscribeOn(Schedulers.io()).observeOn(AndroidSchedulers.mainThread())
                .subscribe(new BaseSubscriber<ArticleBrowseStore.CachedPage>() {
                    @Override
                    public void onNext(ArticleBrowseStore.CachedPage page) {
                        callBack.onSuccess(page);
                    }

                    @Override
                    public void onError(Throwable throwable) {
                        callBack.onError("读取缓存失败！");
                    }
                });
    }

    /**
     * 解析器对服务端的错误包也会返回对象，只是没有任何楼层。
     * 空壳不能当数据：写进缓存会变成一张空帖，前台会渲染成空白页。
     */
    private boolean isEmptyShell(ThreadInfo data) {
        return data.postInfoList == null || data.postInfoList.isEmpty();
    }

    /**
     * 「服务端明确拒绝」才终止取数链路，其余一律交给调用方按截断继续降级。
     *
     * 判定逻辑在 [ErrorClassifier]：只认结构证据（`__MESSAGE`、无楼层标记的短提示页），
     * 数据页里写什么词都不影响判定。
     */
    private void throwIfRejected(String body, int attempt, String mode, String url,
                                 ArticleListParam param) throws ServerRejectedException {
        Rejection rejection = ErrorClassifier.classify(body, attempt == ATTEMPT_HTML);
        if (rejection == null) {
            return;
        }
        // 文件名里带上分类，诊断目录一眼能看出这次是"终止"还是"截断"
        writeDiag(diagName(mode + "_reject_" + rejection.getKind().name(), param.tid, attempt), url, body, null);
        throw new ServerRejectedException(rejection.getKind(), ErrorConvertFactory.textOf(rejection));
    }

    /**
     * 诊断：把服务端返回原文与解析异常落盘，便于分析"为什么走 WebView 兜底"。
     * 数据写在应用外部目录 diag/ 下，可直接用 adb 读取；只保留最近 50 个 dump 文件。
     * 只在可调试构建启用，release 包不写这类文件。
     */
    private void writeDiag(String name, String url, String body, Throwable t) {
        if (!RetrofitHelper.isNetDiagEnabled()) {
            return;
        }
        try {
            File diagDir = new File(ContextUtils.getContext().getExternalFilesDir(null), "diag");
            if (!diagDir.exists() && !diagDir.mkdirs()) {
                return;
            }
            long now = System.currentTimeMillis();
            StringBuilder sb = new StringBuilder();
            sb.append("time=").append(new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.US).format(new java.util.Date(now))).append('\n');
            sb.append("url=").append(url).append('\n');
            sb.append("len=").append(body == null ? -1 : body.length()).append('\n');
            if (t != null) {
                sb.append("ERR=").append(android.util.Log.getStackTraceString(t)).append('\n');
            }
            sb.append(body == null ? "null" : body);
            FileUtils.write(new File(diagDir, name + "_" + now + ".txt"), sb.toString());

            // 追加一行汇总，便于快速筛选是"截断"还是"服务端报错"
            String summary = new java.text.SimpleDateFormat("MM-dd HH:mm:ss", java.util.Locale.US).format(new java.util.Date(now))
                    + " " + name + " len=" + (body == null ? -1 : body.length())
                    + (t == null ? " OK" : " ERR " + t.getClass().getSimpleName() + ": " + t.getMessage())
                    + '\n';
            try (java.io.FileWriter writer = new java.io.FileWriter(new File(diagDir, "summary.log"), true)) {
                writer.write(summary);
            }

            File[] files = diagDir.listFiles((dir, n) -> n.endsWith(".txt"));
            if (files != null && files.length > 50) {
                java.util.Arrays.sort(files, (a, b) -> Long.compare(a.lastModified(), b.lastModified()));
                for (int i = 0; i < files.length - 50; i++) {
                    //noinspection ResultOfMethodCallIgnored
                    files[i].delete();
                }
            }
        } catch (Throwable ignore) {
        }
    }

    public static class ServerException extends Exception {

        public ServerException(String message) {
            super(message);
        }
    }

    /**
     * 服务端明确拒绝（登录失效 / 无权限 / 帖子不存在 / 超出末页 / 限流 / 服务器繁忙）。
     *
     * 与 [ServerException] 的区别：这个终止取数链路，不再换通道；[ServerException] 表示
     * 「说不清」，前台还要继续试下一档，三档都失败才交给内置浏览器兜底。
     */
    public static class ServerRejectedException extends Exception {

        public final ErrorKind kind;

        public ServerRejectedException(ErrorKind kind, String message) {
            super(message);
            this.kind = kind;
        }
    }

}
