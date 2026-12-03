package gov.anzong.androidnga.core.corebuild;

import android.text.TextUtils;

import gov.anzong.androidnga.base.util.StringUtils;
import gov.anzong.androidnga.common.util.FileUtils;
import com.client.androidnga.core.data.html.CommentData;
import com.client.androidnga.core.data.html.HtmlData;
import gov.anzong.androidnga.core.decode.ForumDecoder;

/**
 * Created by Justwen on 2018/8/28.
 */
public class HtmlCommentBuilder implements IHtmlBuild {

    private volatile static String sFormattedHtml;


    private static String getFormattedHtml() {
        if (sFormattedHtml == null) {
            sFormattedHtml = FileUtils.readAssetToString("html/html_comment_template.html");
        }
        return sFormattedHtml;
    }

    @Override
    public CharSequence build(HtmlData htmlData) {

        if (htmlData.getCommentList() == null || htmlData.getCommentList().isEmpty()) {
            return "";
        }
        StringBuilder ret = new StringBuilder();
        for (CommentData comment : htmlData.getCommentList()) {
            String author = comment.getAuthor();
            String avatarUrl = comment.getAvatarUrl(); //FunctionUtils.parseAvatarUrl(comment.getJs_escap_avatar());
            if (TextUtils.isEmpty(avatarUrl)) {
                avatarUrl = "file:///android_asset/default_avatar.png";
            }
            String content = comment.getContent();
            int end = content.indexOf("[/b]");
            String time = '(' + comment.getPostTime() + ')';
            content = content.substring(end + 4);
            content = ForumDecoder.decode(content, htmlData, null);
            // 昵称、头像地址、时间都是服务端下发的 UGC/半 UGC：昵称是文本（只堵标签入口），
            // 头像地址在 src='...' 属性里（引号必须转义，否则一个引号就能加 onerror）。
            ret.append(String.format(
                    "<tr><td width='10%%'> <img class='circle' src='%s' />  <span style='font-weight:bold'>%s %s</span>%s</td></tr>",
                    StringUtils.escapeHtml(avatarUrl),
                    StringUtils.escapeHtmlTag(author),
                    StringUtils.escapeHtmlTag(time),
                    content));

        }

        String htmlText = getFormattedHtml();
        return String.format(htmlText, ret.toString());
    }
}
