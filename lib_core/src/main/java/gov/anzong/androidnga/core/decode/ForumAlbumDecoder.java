package gov.anzong.androidnga.core.decode;

import com.client.androidnga.core.data.html.HtmlData;
import gov.anzong.androidnga.base.util.StringUtils;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Created by Justwen on 2018/8/25.
 *
 * 在解码管线中位于 {@link ForumBasicDecoder} 之后、{@link ForumImageDecoder} 之前：
 * 支持 `[album=标题]...[/album]` 与无标题 `[album]...[/album]`，跳过空行，
 * 避免对已有 `[img]`/`[url]`/`<a>`/`<img>` 或纯文字说明重复包裹 `[img]`。
 */
public class ForumAlbumDecoder implements IForumDecoder {

    private static final Pattern ALBUM_PATTERN =
            Pattern.compile("(?is)\\[album(?:=([^\\]]*))?\\](.*?)\\[/album\\]");
    private static final Pattern LINE_SPLIT = Pattern.compile("(?i)<br\\s*/?>|\\r?\\n");

    @Override
    public String decode(String content, HtmlData htmlData) {
        if (content == null || content.isEmpty()) {
            return content == null ? "" : content;
        }
        if (!content.toLowerCase(Locale.ROOT).contains("[album")) {
            return content;
        }
        String quoteStyle = (htmlData != null && htmlData.isDarkMode())
                ? "<div style='background:#000000;padding:5px;border:1px solid #888' >"
                : "<div style='background:#E8E8E8;padding:5px;border:1px solid #888' >";

        Matcher matcher = ALBUM_PATTERN.matcher(content);
        StringBuffer sb = new StringBuffer(content.length());
        while (matcher.find()) {
            String rawTitle = matcher.group(1);
            String title = rawTitle == null ? "" : rawTitle.trim();
            String body = matcher.group(2) == null ? "" : matcher.group(2);

            StringBuilder block = new StringBuilder();
            block.append("<br/>").append(quoteStyle);
            if (!title.isEmpty()) {
                block.append("相册列表:").append(StringUtils.escapeHtml(title)).append("<br/>");
            } else {
                block.append("相册列表<br/>");
            }

            String[] lines = LINE_SPLIT.split(body);
            boolean hasItem = false;
            for (String rawLine : lines) {
                String line = rawLine.trim();
                if (line.isEmpty()) {
                    continue;
                }
                if (hasItem) {
                    block.append("<br/><br/>");
                }
                if (shouldWrapAsImage(line)) {
                    block.append("[img]").append(line).append("[/img]");
                } else {
                    block.append(line);
                }
                hasItem = true;
            }
            block.append("</div>");
            matcher.appendReplacement(sb, Matcher.quoteReplacement(block.toString()));
        }
        matcher.appendTail(sb);
        return sb.toString();
    }

    private static boolean shouldWrapAsImage(String line) {
        String lower = line.toLowerCase(Locale.ROOT);
        if (lower.contains("[img") || lower.contains("[/img")
                || lower.contains("[url") || lower.contains("<a ")
                || lower.contains("<img")) {
            return false;
        }
        return lower.startsWith("./")
                || lower.startsWith("http://")
                || lower.startsWith("https://")
                || lower.startsWith("//")
                || lower.startsWith("mon_")
                || lower.startsWith("attachments/")
                || lower.startsWith("/attachments/");
    }
}
