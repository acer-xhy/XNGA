package sp.phone.task;

import androidx.annotation.NonNull;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.justwen.androidnga.base.network.retrofit.RetrofitHelper;
import com.justwen.androidnga.base.network.retrofit.RetrofitService;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import gov.anzong.androidnga.R;
import gov.anzong.androidnga.base.util.ContextUtils;
import io.reactivex.android.schedulers.AndroidSchedulers;
import io.reactivex.schedulers.Schedulers;
import sp.phone.rxjava.BaseSubscriber;

/**
 * 提交投票。
 *
 * 和网页版 `vote.js` 走同一个入口：
 * `nuke.php?__lib=vote&raw=3&lite=js&__act=vote&tid=<tid>&voteid=<选项号逗号分隔>`。
 * 原生投票块原来只能看结果、要去菜单里的 WebView 弹窗才能投，这里把提交动作接到原生 UI。
 */
public class VoteTask {

    /** 投票结果回调，成功时 message 是服务端提示（通常是「操作成功」） */
    public interface OnVoteResultListener {

        void onVoteResult(boolean success, String message);
    }

    private static final String RESPONSE_PREFIX = "window.script_muti_get_var_store=";

    private final RetrofitService mService;

    public VoteTask() {
        mService = RetrofitHelper.getInstance().getService();
    }

    public void execute(int tid, List<String> voteIds, OnVoteResultListener listener) {
        if (tid <= 0) {
            listener.onVoteResult(false, "当前页面不支持投票");
            return;
        }
        if (voteIds == null || voteIds.isEmpty()) {
            listener.onVoteResult(false, "至少选择一项");
            return;
        }
        Map<String, String> query = new HashMap<>();
        query.put("__lib", "vote");
        query.put("raw", "3");
        query.put("lite", "js");
        query.put("__act", "vote");
        query.put("tid", String.valueOf(tid));
        query.put("voteid", join(voteIds));

        mService.post(query)
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(new BaseSubscriber<String>() {
                    @Override
                    public void onNext(@NonNull String body) {
                        VoteResult result = parse(body);
                        if (result == null) {
                            // 既不是成功结构也不是错误结构，不能当成投上了
                            listener.onVoteResult(false, ContextUtils.getString(R.string.network_error));
                            return;
                        }
                        listener.onVoteResult(result.success, result.message);
                    }

                    @Override
                    public void onError(@NonNull Throwable throwable) {
                        super.onError(throwable);
                        listener.onVoteResult(false, ContextUtils.getString(R.string.network_error));
                    }
                });
    }

    private static String join(List<String> ids) {
        StringBuilder builder = new StringBuilder();
        for (String id : ids) {
            if (builder.length() > 0) {
                builder.append(',');
            }
            builder.append(id);
        }
        return builder.toString();
    }

    /** 供单测覆盖响应结构解析：只认 data / error 两种标准结构，其余一律当失败 */
    static VoteResult parse(String body) {
        if (body == null || body.isEmpty()) {
            return null;
        }
        String json = body;
        int prefixIndex = json.indexOf(RESPONSE_PREFIX);
        if (prefixIndex >= 0) {
            json = json.substring(prefixIndex + RESPONSE_PREFIX.length());
        }
        JSONObject root;
        try {
            root = JSON.parseObject(json);
        } catch (Exception e) {
            return null;
        }
        if (root == null) {
            return null;
        }
        JSONObject data = root.getJSONObject("data");
        if (data != null) {
            String message = data.getString("0");
            if (message != null && !message.isEmpty()) {
                return new VoteResult(true, message);
            }
        }
        Object error = root.get("error");
        if (error instanceof JSONObject) {
            String message = ((JSONObject) error).getString("0");
            if (message != null && !message.isEmpty()) {
                return new VoteResult(false, message);
            }
        } else if (error instanceof JSONArray) {
            JSONArray array = (JSONArray) error;
            String message = array.isEmpty() ? null : array.getString(0);
            if (message != null && !message.isEmpty()) {
                return new VoteResult(false, message);
            }
        }
        Object direct = root.get("0");
        if (direct instanceof String && !((String) direct).isEmpty()) {
            // 部分接口直接把提示放在根上的 "0"
            return new VoteResult(true, (String) direct);
        }
        return null;
    }

    static final class VoteResult {

        final boolean success;

        final String message;

        VoteResult(boolean success, String message) {
            this.success = success;
            this.message = message;
        }
    }
}
