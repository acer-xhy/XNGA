package sp.phone.ui.fragment;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.ProgressDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuInflater;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.Nullable;
import androidx.coordinatorlayout.widget.CoordinatorLayout;
import androidx.fragment.app.DialogFragment;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;
import androidx.viewpager.widget.ViewPager;

import sp.phone.view.widget.FloatingActionsMenu;
import com.justwen.androidnga.base.activity.ARouterConstants;
import com.justwen.androidnga.base.router.Router;
import com.trello.rxlifecycle3.android.FragmentEvent;

import gov.anzong.androidnga.R;
import gov.anzong.androidnga.Utils;
import gov.anzong.androidnga.activity.AuthorOnlyActivity;
import gov.anzong.androidnga.activity.fragment.ForumWebFragment;
import gov.anzong.androidnga.account.AccountDataScope;
import gov.anzong.androidnga.base.util.ShareUtils;
import gov.anzong.androidnga.base.util.ThreadUtils;
import gov.anzong.androidnga.base.util.ToastUtils;
import gov.anzong.androidnga.db.cache.CacheDatabase;
import gov.anzong.androidnga.db.cache.CacheTopicEntity;
import gov.anzong.androidnga.db.cache.PerfTrace;
import sp.phone.common.PhoneConfiguration;
import sp.phone.common.UserManagerImpl;
import sp.phone.mvp.viewmodel.ArticleShareViewModel;
import sp.phone.param.ArticleListParam;
import sp.phone.param.ParamKey;
import sp.phone.rxjava.RxBus;
import sp.phone.rxjava.RxEvent;
import sp.phone.task.BookmarkTask;
import sp.phone.task.LocatePostTask;
import sp.phone.task.TopicCacheTask;
import sp.phone.theme.ThemeManager;
import sp.phone.ui.adapter.ArticlePagerAdapter;
import sp.phone.ui.fragment.dialog.GotoDialogFragment;
import sp.phone.util.ARouterUtils;
import sp.phone.util.ActivityUtils;
import sp.phone.util.StringUtils;
import sp.phone.view.PageStripMetrics;
import sp.phone.view.PageStripView;
import sp.phone.view.behavior.ScrollAwareFamBehavior;

/**
 * 帖子详情Fragment
 * Created by Justwen on 2017/7/9.
 */

public class ArticleTabFragment extends BaseRxFragment {

    public ViewPager mViewPager;

    private ArticlePagerAdapter mPagerAdapter;

    private ArticleListParam mRequestParam;

    public PageStripView mPageStrip;

    private static final String GOTO_TAG = "goto";

    public FloatingActionsMenu mFam;

    private int mReplyCount;

    /** 上一次已预热的滑动起点页，同一段滑动里避免每帧重复查找与落盘 */
    private int mLastPreloadAnchor = -1;

    private ScrollAwareFamBehavior mBehavior;

    /** 整帖缓存的进度对话框，任务本身不依赖它，界面销毁时只摘回调 */
    private ProgressDialog mCacheDialog;

    private TopicCacheTask mCacheTask;

    /** 从库里读到的待恢复页码，页数算出来后再真正切页 */
    private int mPendingRestorePage;

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Bundle args = getArguments();
        if (args != null) {
            mRequestParam = getArguments().getParcelable(ParamKey.KEY_PARAM);
        }

        ArticleShareViewModel viewModel = getActivityViewModel();
        viewModel.getReplyCount().observe(this, replyCount -> {
            mReplyCount = replyCount;
            // 作者视图的 totalRows 是该作者的发言数，普通视图是整帖回复数；
            // 两种都按「每页 20 条」算页数，界面不需要区分
            applyPageCount(PageStripMetrics.pageCount(mReplyCount));
        });
    }

    /** ViewPager 页数与页码条同步；页数变化（只看楼主逐页增长）时页码条也要跟着长 */
    private void applyPageCount(int count) {
        if (count <= 0) {
            return;
        }
        if (mPagerAdapter != null && count != mPagerAdapter.getCount()) {
            mPagerAdapter.setCount(count);
            if (mPageStrip != null) {
                // 页码条是惰性列表：这里只改 itemCount，不会按页数建 View
                mPageStrip.setTabOnScreenLimit(count <= 5 ? count : 0);
                mPageStrip.setPageCount(count);
                mPageStrip.setCurrentPage(mViewPager.getCurrentItem());
                scrollPageIntoView(mViewPager.getCurrentItem());
            }
        }
        applyPendingRestore();
    }

    @Nullable
    @Override
    public View onCreateView(LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {

        if (mConfig.isShowBottomTab()) {
            return inflater.inflate(R.layout.fragment_article_tab_bottom, container, false);
        } else {
            return inflater.inflate(R.layout.fragment_article_tab, container, false);
        }
    }

    @Override
    public void onViewCreated(View view, @Nullable Bundle savedInstanceState) {
        mViewPager = view.findViewById(R.id.pager);
        mPageStrip = view.findViewById(R.id.page_strip);
        if (mRequestParam != null && mRequestParam.isAnonymousLocal()) {
            // 两种页码布局都应有这个提示条；即使以后新增布局变体漏加，也不能因此崩溃
            View anonymousHint = view.findViewById(R.id.tv_anonymous_hint);
            if (anonymousHint != null) {
                anonymousHint.setVisibility(View.VISIBLE);
            }
        }
        // 点页码切页：邻页用滑动动画，跨很多页直接跳（平滑滚几千页会让 ViewPager 一页页穿过去）
        mPageStrip.setOnPageClickListener(this::onPageStripClick);
        // 双击页码栏：把当前页拉回本页顶端（长帖翻到半截时不用再一路往上划）
        mPageStrip.setOnDoubleTapListener(this::scrollCurrentPageToTop);
        mFam = view.findViewById(R.id.fab_menu);
        view.findViewById(R.id.fab_post).setOnClickListener(v -> reply());
        if (isAuthorOnlyPage()) {
            // 独立作者页是只读视图，回复仍可回到原帖，不在这个页面提供发帖入口
            view.findViewById(R.id.fab_post).setVisibility(View.GONE);
        }
        view.findViewById(R.id.fab_refresh).setOnClickListener(v -> refresh());
        updateFloatingMenu();
        mViewPager.addOnPageChangeListener(new ViewPager.SimpleOnPageChangeListener() {
            @Override
            public void onPageScrolled(int position, float positionOffset, int positionOffsetPixels) {
                // 手指一拖就连续回调，这时把即将露出的两侧页提前拉起来（缓存 + 网络）：
                // 翻页动画约 250~300ms，够这一页把数据备好，滑到就不再停在转圈上。
                // 不滑不触发，进帖首屏的加载不受影响。
                if (positionOffset <= 0f || positionOffset >= 1f) {
                    return;
                }
                // 同一段滑动每帧都会回调，按起点去重：一次滑动只预热一轮。
                // 不去重的话每帧两次查找 + 两次日志落盘，滑动本身就卡了。
                if (position == mLastPreloadAnchor) {
                    return;
                }
                mLastPreloadAnchor = position;
                preloadPageAt(position);
                preloadPageAt(position + 1);
            }

            @Override
            public void onPageSelected(int position) {
                mBehavior.animateIn(mFam);
                // 页码条原来靠 TabLayout 自己跟 ViewPager 联动，现在要显式同步
                mPageStrip.setCurrentPage(position);
                super.onPageSelected(position);
            }
        });

        mPageStrip.setTabOnScreenLimit(1);

        mFam.getAddFloatingActionButton().setOnLongClickListener(v -> {
            mBehavior.animateOut(mFam);
            return true;
        });
        super.onViewCreated(view, savedInstanceState);

        bindPager(initialPageCount());
        loadReadProgress();
    }

    /**
     * 提前加载某一页。只对 ViewPager 已经建出来的页生效（默认左右各一页），
     * 自己不去 instantiateItem，避免和 ViewPager 的 populate 抢状态。
     */
    private void preloadPageAt(int position) {
        if (mViewPager == null || mPagerAdapter == null) {
            return;
        }
        if (position < 0 || position >= mPagerAdapter.getCount()) {
            return;
        }
        // 按页号在已建的子 fragment 里找，不依赖 ViewPager 的 tag：
        // 实测这里 getFragments() 拿到的 fragment tag 全是 null，
        // 用 "android:switcher:<pagerId>:<position>" 查永远查不到。
        final int page = position + 1;
        ArticleListFragment target = findPageFragment(page);
        if (target == null) {
            StringBuilder sb = new StringBuilder();
            sb.append("pagerId=").append(mViewPager.getId()).append(" n=")
                    .append(getChildFragmentManager().getFragments().size());
            for (Fragment f : getChildFragmentManager().getFragments()) {
                sb.append(" [").append(f.getClass().getSimpleName());
                if (f instanceof ArticleListFragment) {
                    sb.append(':').append(((ArticleListFragment) f).getPage());
                }
                sb.append(']');
            }
            PerfTrace.INSTANCE.mark("preload.miss", mRequestParam == null ? 0 : mRequestParam.tid,
                    page, sb.toString());
            return;
        }
        PerfTrace.INSTANCE.mark("preload.hit", mRequestParam == null ? 0 : mRequestParam.tid,
                page, "");
        target.preloadPage();
    }

    private ArticleListFragment findPageFragment(int page) {
        for (Fragment f : getChildFragmentManager().getFragments()) {
            if (f instanceof ArticleListFragment && ((ArticleListFragment) f).getPage() == page) {
                return (ArticleListFragment) f;
            }
        }
        return null;
    }

    /**
     * 双击顶部页码栏：当前页回到本页第一条楼层。
     *
     * <p>只动当前页的列表，不切页；切页仍然靠单击 tab。
     * 当前页 fragment 还没建出来（比如刚切页）时什么都不做，下一次双击再试。
     */
    private void scrollCurrentPageToTop() {
        if (mViewPager == null) {
            return;
        }
        ArticleListFragment page = findPageFragment(mViewPager.getCurrentItem() + 1);
        if (page != null) {
            page.scrollToTop();
        }
    }

    private boolean isAuthorMode() {
        return mRequestParam != null && mRequestParam.authorId != 0;
    }    /** 是否是「只看某人」独立页面（从帖子页另开出来的只读作者视图） */
    private boolean isAuthorOnlyPage() {
        return isAuthorMode() && getActivity() instanceof AuthorOnlyActivity;
    }

    private int initialPageCount() {
        // 作者视图第一页的 totalRows 要等网络返回才知道，先按 1 页建 Pager，回来后再长
        if (isAuthorMode()) {
            return 1;
        }
        return mReplyCount > 0 ? PageStripMetrics.pageCount(mReplyCount) : 1;
    }

    /** 建 Pager 并和页码条绑起来；只看某人是等缓存任务结束后才调用 */
    private void bindPager(int count) {
        int safe = Math.max(count, 1);
        mPagerAdapter = new ArticlePagerAdapter(getChildFragmentManager(), mRequestParam);
        mPagerAdapter.setCount(safe);
        mViewPager.setAdapter(mPagerAdapter);
        mPageStrip.setTabOnScreenLimit(safe <= 5 ? safe : 0);
        mPageStrip.setPageCount(safe);
        mPageStrip.setCurrentPage(0);
    }

    /**
     * 打开帖子时读库里的阅读进度：页码交给 ViewPager 切页，页内位置交给对应页自行定位。
     * 读库放在后台线程，主线程只负责切页。
     */
    private void loadReadProgress() {
        if (mRequestParam == null || mRequestParam.tid == 0) {
            return;
        }
        // 只看某人/只看楼主的页和正常页不是同一套页码，不套用普通进度
        if (mRequestParam.authorId != 0) {
            return;
        }
        final int tid = mRequestParam.tid;
        ThreadUtils.postOnSubThread(() -> {
            CacheTopicEntity topic = CacheDatabase.getInstance().cacheDao()
                    .loadTopic(AccountDataScope.INSTANCE.currentUid(), tid);
            if (topic == null || topic.getReadPage() <= 0) {
                return;
            }
            final int page = topic.getReadPage();
            final int index = topic.getReadIndex();
            Activity activity = getActivity();
            if (activity == null) {
                return;
            }
            activity.runOnUiThread(() -> {
                if (!isAdded() || mViewPager == null) {
                    return;
                }
                mPendingRestorePage = page;
                getActivityViewModel().setRestoreProgress(page, index);
                applyPendingRestore();
            });
        });
    }

    /** 页数还没算出来时先不切，等回复数回调把 ViewPager 的页数补上 */
    private void applyPendingRestore() {
        if (mPendingRestorePage <= 0 || mViewPager == null || mPagerAdapter == null) {
            return;
        }
        if (mPagerAdapter.getCount() < mPendingRestorePage) {
            return;
        }
        int target = mPendingRestorePage - 1;
        mPendingRestorePage = 0;
        mViewPager.setCurrentItem(target, false);
        // 页码条刚跟着页数改过 itemCount，列表还没摆好位置；这里显式把它滚到当前页
        scrollPageIntoView(target);
    }

    /**
     * 页码条滚到指定页（居中）。
     *
     * <p>页码条自己在容器测量完之后算居中偏移、必要时隔一帧重试，这里不用再关心宽度。
     */
    private void scrollPageIntoView(int position) {
        if (mPageStrip != null) {
            mPageStrip.scrollToPage(position, true);
        }
    }

    /**
     * 点页码切页。
     *
     * <p>相邻页走滑动动画，跨页直接跳：`setCurrentItem(index, true)` 跨几千页时
     * ViewPager 会把中间那些页一路穿过去，每页都可能被实例化一次。
     */
    private void onPageStripClick(int index) {
        if (mViewPager == null) {
            return;
        }
        int distance = Math.abs(index - mViewPager.getCurrentItem());
        mViewPager.setCurrentItem(index, distance <= 1);
    }

    private void updateFloatingMenu() {
        CoordinatorLayout.LayoutParams lp = (CoordinatorLayout.LayoutParams) mFam.getLayoutParams();
        mBehavior = (ScrollAwareFamBehavior) lp.getBehavior();
        if (mConfig.isLeftHandMode()) {
            lp.gravity = Gravity.START | Gravity.BOTTOM;
            mFam.setExpandDirection(FloatingActionsMenu.EXPAND_UP, FloatingActionsMenu.LABELS_ON_RIGHT_SIDE);
            mFam.setLayoutParams(lp);
        }
    }

    @Override
    public void onResume() {
        // 必须先走 super：BaseRxFragment 在这里把 RESUME 推给 LifecycleProvider。
        // 反过来的话，订阅建立时 BehaviorSubject 当前值还是上次 onPause 留下的 PAUSE，
        // bindUntilEvent(PAUSE) 的 take(1) 一订阅就命中并直接完成，之后 [原帖] 全收不到。
        super.onResume();
        if (mFam != null) {
            mFam.collapse();
        }
        registerRxBus(FragmentEvent.PAUSE);
    }

    @Override
    public void onDestroyView() {
        // 只摘回调，不停任务：缓存要继续跑到结束，下次进页面读库即可看到结果
        if (mCacheDialog != null) {
            if (mCacheDialog.isShowing()) {
                mCacheDialog.dismiss();
            }
            mCacheDialog = null;
        }
        if (mCacheTask != null) {
            mCacheTask.setListener(null);
            mCacheTask = null;
        }
        super.onDestroyView();
    }

    public void reply() {
        Intent intent = new Intent();
        String tid = String.valueOf(mRequestParam.tid);
        intent.putExtra("prefix", "");
        intent.putExtra("tid", tid);
        intent.putExtra("action", "reply");
        if (!StringUtils.isEmpty(UserManagerImpl.getInstance().getUserName())) {// 登入了才能发
            intent.setClass(getContext(),
                    PhoneConfiguration.getInstance().postActivityClass);
        } else {
            ActivityUtils.startLoginActivity(getContext());
        }
        getActivity().startActivityForResult(intent, ActivityUtils.REQUEST_CODE_TOPIC_POST);
    }

    public void refresh() {
        mFam.collapse();
        getActivityViewModel().setRefreshPage(mViewPager.getCurrentItem() + 1);
        mRequestParam.page = mViewPager.getCurrentItem() + 1;
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        int itemId = item.getItemId();
        if (itemId == R.id.menu_add_bookmark) {
            BookmarkTask.execute(mRequestParam.tid);
        } else if (itemId == R.id.menu_goto_floor) {
            createGotoDialog();
        } else if (itemId == R.id.menu_share) {
            share();
        } else if (itemId == R.id.menu_copy_url) {
            copyUrl();
        } else if (itemId == R.id.menu_nightmode) {
            ThemeManager.getInstance().setNightMode(true);
        } else if (itemId == R.id.menu_daymode) {
            ThemeManager.getInstance().setNightMode(false);
        } else if (itemId == R.id.menu_download) {
            startCacheTopic();
        } else if (itemId == R.id.menu_only_author) {
            toggleOnlyAuthor();
        } else if (itemId == R.id.menu_open_by_browser) {
            ARouterUtils.build(ARouterConstants.ACTIVITY_FRAGMENT_TEMPLATE)
                    .withString("url", getCurrentUrl())
                    .withString("title", mRequestParam.title)
                    .withString("fragment", ForumWebFragment.class.getName())
                    .navigation(getContext());
        } else {
            return super.onOptionsItemSelected(item);
        }
        return true;
    }

    /**
     * 只看楼主：另开一个独立页面，完全走网络数据，不替换当前帖子页的数据源。
     */
    private void toggleOnlyAuthor() {
        if (mRequestParam == null || mRequestParam.loadCache || isAuthorMode()) {
            return;
        }
        int authorId = getActivityViewModel().getThreadAuthorId();
        if (authorId == 0) {
            ToastUtils.info("楼主的楼层还没加载出来，稍后再试");
            return;
        }
        Router.build(gov.anzong.androidnga.arouter.ARouterConstants.ACTIVITY_AUTHOR_ONLY)
                .withInt(ParamKey.KEY_TID, mRequestParam.tid)
                .withInt(ParamKey.KEY_AUTHOR_ID, authorId)
                .withString(ParamKey.KEY_TITLE, "只看楼主")
                .navigation(getContext());
    }

    /**
     * 缓存整帖：菜单入口。
     * 任务跑在独立线程，页面切走、锁屏都不会中断；只有点对话框的「取消」才会停。
     */
    private void startCacheTopic() {
        if (TopicCacheTask.isRunning()) {
            ToastUtils.info("正在缓存本帖，请稍候");
            return;
        }
        if (getContext() == null || mRequestParam == null || mRequestParam.tid == 0) {
            return;
        }
        final ProgressDialog dialog = new ProgressDialog(getContext());
        dialog.setProgressStyle(ProgressDialog.STYLE_HORIZONTAL);
        dialog.setMax(1);
        dialog.setProgress(0);
        dialog.setMessage("正在读取缓存状态...");
        dialog.setCancelable(false);
        dialog.setButton(DialogInterface.BUTTON_NEGATIVE, "取消", (d, which) -> {
            if (mCacheTask != null) {
                mCacheTask.cancel();
            }
        });
        dialog.show();
        mCacheDialog = dialog;

        mCacheTask = TopicCacheTask.start(mRequestParam.tid, new TopicCacheTask.Listener() {
            @Override
            public void onPrepared(int cachedPages, int totalPages) {
                updateCacheDialog(cachedPages, totalPages);
            }

            @Override
            public void onProgress(int page, int cachedPages, int totalPages) {
                updateCacheDialog(cachedPages, totalPages);
            }

            @Override
            public void onNeedConfirm(int totalPages, int totalRows, TopicCacheTask.ConfirmCallback callback) {
                // 回调已在主线程
                if (getContext() == null) {
                    callback.confirm(false);
                    return;
                }
                boolean tooLarge = totalRows > TopicCacheTask.MAX_POSTS_FOR_CACHE;
                String title = tooLarge ? "帖子过大，不建议缓存" : "本帖页数较多";
                String message = tooLarge
                        ? "本帖共 " + totalRows + " 楼（约 " + totalPages + " 页），逐页缓存耗时长、占用空间大，"
                        + "统计和日常阅读一般用不到整帖留存。仍要缓存吗？"
                        : "预计 " + totalPages + " 页，需要逐页请求，耗时较长。继续缓存吗？";
                new AlertDialog.Builder(getContext())
                        .setTitle(title)
                        .setMessage(message)
                        .setPositiveButton("继续", (d, w) -> callback.confirm(true))
                        .setNegativeButton("取消", (d, w) -> callback.confirm(false))
                        .setCancelable(false)
                        .show();
            }

            @Override
            public void onFinished(boolean cancelled, int cachedPages, String message) {
                if (mCacheDialog != null) {
                    if (mCacheDialog.isShowing()) {
                        mCacheDialog.dismiss();
                    }
                    mCacheDialog = null;
                }
                mCacheTask = null;
                ToastUtils.success(message);
            }
        });
    }

    private void updateCacheDialog(int cachedPages, int totalPages) {
        if (mCacheDialog == null || !mCacheDialog.isShowing()) {
            return;
        }
        int max = Math.max(totalPages, 1);
        mCacheDialog.setMax(max);
        mCacheDialog.setProgress(Math.min(cachedPages, max));
        mCacheDialog.setMessage("已缓存 " + cachedPages + " / " + totalPages + " 页");
    }

    private ArticleShareViewModel getActivityViewModel() {
        return getActivityViewModelProvider().get(ArticleShareViewModel.class);
    }

    private String getCurrentUrl() {
        StringBuilder builder = new StringBuilder();
        builder.append(Utils.getNGAHost()).append("read.php?");
        if (mRequestParam.pid != 0) {
            builder.append("pid=").append(mRequestParam.pid);
        } else {
            builder.append("tid=").append(mRequestParam.tid);
        }
        // 匿名本地视图的 authorId 是 -1 哨兵，不是可访问的论坛作者；分享/复制/内置浏览器
        // 只能拼原帖地址，不能带 authorid=-1
        if (mRequestParam.authorId > 0) {
            builder.append("&authorid=").append(mRequestParam.authorId);
        }
        return builder.toString();
    }

    private void copyUrl() {
        ClipboardManager clipboardManager = (ClipboardManager) getContext().getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboardManager != null) {
            ClipData clipData = ClipData.newPlainText("text", getCurrentUrl());
            clipboardManager.setPrimaryClip(clipData);
            showToast("已经复制至粘贴板");
        }
    }

    private void share() {
        String title = getString(R.string.share);
        StringBuilder builder = new StringBuilder();
        if (!TextUtils.isEmpty(getActivity().getTitle())) {
            builder.append("《").append(getActivity().getTitle()).append("》 - 艾泽拉斯国家地理论坛，地址：");
        }
        builder.append(getCurrentUrl());
        builder.append(" (分享自NGA安卓客户端开源版)");
        ShareUtils.INSTANCE.shareText(getContext(), title, builder.toString());
    }

    @Override
    public void onCreateOptionsMenu(Menu menu, MenuInflater inflater) {
        inflater.inflate(R.menu.article_list_option_menu, menu);
        super.onCreateOptionsMenu(menu, inflater);
    }

    @Override
    public void onPrepareOptionsMenu(Menu menu) {
        boolean filtered = mRequestParam != null && mRequestParam.authorId != 0;
        boolean authorOnlyPage = isAuthorOnlyPage();
        MenuItem onlyAuthor = menu.findItem(R.id.menu_only_author);
        if (onlyAuthor != null) {
            // 作者页是独立页面，不提供「只看楼主 / 显示全部楼层」切换；缓存只读页也不给
            boolean cacheMode = mRequestParam != null && mRequestParam.loadCache;
            onlyAuthor.setVisible(!cacheMode && !authorOnlyPage);
            onlyAuthor.setTitle("只看楼主");
        }
        // 跳楼按「楼层号 / 20」算页，作者视图的楼层号是页内连续编号，跳过去会错页
        menu.findItem(R.id.menu_goto_floor).setVisible(mReplyCount != 0 && !filtered);

        if (ThemeManager.getInstance().isNightModeFollowSystem()) {
            menu.findItem(R.id.menu_nightmode).setVisible(false);
            menu.findItem(R.id.menu_daymode).setVisible(false);
        } else if (ThemeManager.getInstance().isNightMode()) {
            menu.findItem(R.id.menu_nightmode).setVisible(false);
            menu.findItem(R.id.menu_daymode).setVisible(true);
        } else {
            menu.findItem(R.id.menu_nightmode).setVisible(true);
            menu.findItem(R.id.menu_daymode).setVisible(false);
        }

        if (mRequestParam.pid != 0 || mRequestParam.topicInfo == null || filtered) {
            menu.findItem(R.id.menu_download).setVisible(false);
        }
        super.onPrepareOptionsMenu(menu);
    }

    private void createGotoDialog() {

        Bundle args = new Bundle();
        args.putInt("page", mPagerAdapter.getCount());
        args.putInt("floor", mReplyCount);

        DialogFragment df = new GotoDialogFragment();
        df.setArguments(args);
        df.setTargetFragment(this, ActivityUtils.REQUEST_CODE_JUMP_PAGE);

        FragmentManager fm = getActivity().getSupportFragmentManager();

        Fragment prev = fm.findFragmentByTag(GOTO_TAG);
        if (prev != null) {
            fm.beginTransaction().remove(prev).commit();
        }
        df.show(fm, GOTO_TAG);

    }

    /**
     * 站内跳楼：热点回复的「…… [原帖]」只发事件，不另起帖子页。
     *
     * 目标楼层写进 Activity 级 ViewModel，跟切页一起带到目标页；
     * 目标页在数据真正填完后自己取（[ArticleListFragment#setData] / onResume），
     * 不靠固定延迟去赌它什么时候建好、什么时候注册好 RxBus。
     * 立即补发一次 GO_FLOOR 只是给「目标页已经存在」的情况提速，没人接也无妨。
     *
     * 两种事件：带 lou 的直接算页（[RxEvent#EVENT_ARTICLE_LOCATE_POST]），
     * 只有 pid 的（热评跨页引用时服务端不给楼号）先按 pid 找到页再走同一套。
     */
    @Override
    protected void accept(RxEvent rxEvent) {
        if (rxEvent.what == RxEvent.EVENT_ARTICLE_LOCATE_PID) {
            locateByPid(rxEvent);
            return;
        }
        if (rxEvent.what != RxEvent.EVENT_ARTICLE_LOCATE_POST) {
            return;
        }
        if (mRequestParam == null || mViewPager == null || mPagerAdapter == null) {
            return;
        }
        if (rxEvent.obj instanceof Integer && !rxEvent.obj.equals(mRequestParam.tid)) {
            return;
        }
        int lou = Math.max(0, rxEvent.arg);
        int count = mPagerAdapter.getCount();
        // 页码按「固定 20 格、删楼不补位」换算，位置一律交给目标页按 lou 现查
        int page = Math.min(lou / 20, Math.max(0, count - 1));
        jumpToLocatedFloor(page + 1, lou);
    }

    /**
     * 只知道 pid 的站内跳楼：先按 pid 找到它在第几页，再切页定位。
     *
     * 热评引用的是别的页的楼时，服务端那条 hotreply 的 lou 固定是 0，
     * 直接按 lou 算页会退回第 1 页顶端。找页在后台线程做（先翻缓存、再走 to=1、最后二分），
     * 回调回来时页面可能已经退出，所以每个字段都要重新判空。
     *
     * 结果分三态：找到了才跳；确认没有才提示「楼层不存在」；取不到（网络失败）单独提示，
     * 不能把断网说成「这楼被删了」。
     */
    private void locateByPid(RxEvent rxEvent) {
        if (mRequestParam == null || mViewPager == null || mPagerAdapter == null) {
            return;
        }
        if (rxEvent.obj instanceof Integer && !rxEvent.obj.equals(mRequestParam.tid)) {
            return;
        }
        // 单楼视图（read.php?pid=… 进来的页）整页只有这一个楼，翻页定位不适用：
        // 页码取自整帖回复数，探到了也只是切过去看看同一楼，探不到还会误报「楼层已删除」
        if (mRequestParam.pid != 0) {
            return;
        }
        // 作者页的楼号是按「作者发言顺序」重排的，pid 与普通分页对不上
        if (isAuthorMode()) {
            return;
        }
        final int pid = rxEvent.arg;
        if (pid <= 0) {
            return;
        }
        final int count = Math.max(1, mPagerAdapter.getCount());
        LocatePostTask.INSTANCE.resolve(mRequestParam.tid, pid, count, result -> {
            if (!isAdded() || mViewPager == null || mPagerAdapter == null) {
                return;
            }
            if (result.getStatus() == LocatePostTask.Status.FOUND) {
                jumpToLocatedFloor(result.getPage(), result.getLou());
            } else if (result.getStatus() == LocatePostTask.Status.MISSING) {
                ToastUtils.info(R.string.locate_floor_missing);
            } else {
                ToastUtils.info(R.string.network_error);
            }
        });
    }

    /** 切到 page（1 起）并让这一页滚到 lou；页码栏跟着滚到当前页 */
    private void jumpToLocatedFloor(int page, int lou) {
        int index = Math.max(0, page - 1);
        getActivityViewModel().requestLocateFloor(page, lou);
        mViewPager.setCurrentItem(index, false);
        RxBus.getInstance().post(new RxEvent(RxEvent.EVENT_ARTICLE_GO_FLOOR, index, lou));
        scrollPageIntoView(index);
    }

    @Override
    public void onActivityResult(int requestCode, int resultCode, Intent data) {
        if (requestCode == ActivityUtils.REQUEST_CODE_TOPIC_POST && resultCode == Activity.RESULT_OK) {
            getActivityViewModel().setRefreshPage(mViewPager.getCurrentItem() + 1);
        } else if (requestCode == ActivityUtils.REQUEST_CODE_JUMP_PAGE) {
            if (data.hasExtra("page")) {
                mViewPager.setCurrentItem(data.getIntExtra("page", 0));
            } else {
                int floor = data.getIntExtra("floor", 0);
                int count = mPagerAdapter == null ? 0 : mPagerAdapter.getCount();
                int page = count > 0 ? Math.min(floor / 20, count - 1) : 0;
                // 与热点回复的站内跳楼同一套：目标楼号写进 ViewModel 随页带过去
                getActivityViewModel().requestLocateFloor(page + 1, floor);
                mViewPager.setCurrentItem(page);
                RxBus.getInstance().post(new RxEvent(RxEvent.EVENT_ARTICLE_GO_FLOOR, page, floor));
            }
        } else {
            super.onActivityResult(requestCode, resultCode, data);
        }

    }

}
