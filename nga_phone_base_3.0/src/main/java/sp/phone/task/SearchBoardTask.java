package sp.phone.task;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import com.justwen.androidnga.base.network.retrofit.RetrofitHelper;

import gov.anzong.androidnga.activity.compose.board.ForumBoardViewModel;
import gov.anzong.androidnga.core.board.data.BoardEntity;
import io.reactivex.android.schedulers.AndroidSchedulers;
import io.reactivex.schedulers.Schedulers;
import sp.phone.http.OnSimpleHttpCallBack;
import sp.phone.rxjava.BaseSubscriber;
import sp.phone.util.StringUtils;

/**
 * Created by Justwen on 2018/10/12.
 */
public class SearchBoardTask {


    public static void execute(String boardName, OnSimpleHttpCallBack<BoardEntity> callBack) {
        RetrofitHelper.getInstance()
                .getService()
                // 必须是 https：这个请求会带上登录 cookie（RetrofitHelper 的 Cookie 拦截器），
                // 走明文等于把 ngaPassportUid/ngaPassportCid 直接交给链路上的任何人。
                // 同域同接口的 read.php?__output=8 一直跑在 https 上，换协议不改变服务端行为。
                .get("https://bbs.nga.cn/forum.php?&__output=8&key=" + StringUtils.encodeUrl(boardName, "gbk"))
                .subscribeOn(Schedulers.io())
                .observeOn(Schedulers.io())
                .map(s -> {
                    try {
                        JSONObject obj = JSON.parseObject(s).getJSONObject("data").getJSONObject("0");
                        int fid = obj.getInteger("fid");
                        String title = obj.getString("name");
                        BoardEntity board = ForumBoardViewModel.INSTANCE.findBoard(fid, 0);
                        if (board == null) {
                            board = new BoardEntity();
                            board.setFid(fid);
                            board.setName(title);
                        }
                        return board;

                    } catch (Exception e) {

                    }
                    return null;
                })
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(new BaseSubscriber<BoardEntity>() {
                    @Override
                    public void onNext(BoardEntity board) {
                        callBack.onResult(board);
                    }

                    @Override
                    public void onError(Throwable throwable) {
                        callBack.onResult(null);
                    }
                });
    }
}
