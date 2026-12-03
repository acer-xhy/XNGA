package gov.anzong.androidnga.core.corebuild;

import java.util.List;

import com.client.androidnga.core.data.html.AttachmentData;
import com.client.androidnga.core.data.html.HtmlData;
import com.client.androidnga.core.image.NgaImageHost;

import gov.anzong.androidnga.base.util.StringUtils;

/**
 * 附件区。
 *
 * <p>这里原来用 {@code <button onclick='displayImg(...)'>} + 内联 {@code <script>} 做「点击才加载」。
 * 现在正文 WebView 关了 JavaScript，改成原生 {@code <details>}：点摘要展开时图片才进视口，
 * {@code loading="lazy"} 再把请求压到真正可见的那一刻，行为等价，但不再需要把服务端下发的
 * 附件地址放进 JS 字符串——那条路径上只要一个引号就能闭合字符串。</p>
 *
 * <p>附件地址统一走 https：附件本身是静态文件，但图床和站点同属 nga.cn，网页版登录后
 * 服务端可能种下域级 cookie，明文请求就有可能把凭证带出去，没必要为省一次 TLS 冒这个险。
 * 注意原生渲染那条路径（{@code NgaAstRenderPolicy.buildAttachments}）仍用 http 交给 Glide，
 * 那条路不带 cookie，两者口径不同是刻意的。</p>
 */
public class HtmlAttachmentBuilder implements IHtmlBuild {

    private static String attachmentUrl(AttachmentData attachment) {
        String host = attachment.getAttachmentHost();
        if (host == null || host.trim().isEmpty() || "null".equalsIgnoreCase(host.trim())) {
            host = NgaImageHost.ATTACH_HOST;
        }
        return "https://" + host.trim() + "/attachments/" + attachment.getAttachUrl();
    }

    private static void buildAudioAttachment(StringBuilder ret, AttachmentData attachment) {
        ret.append("<tr><td><a href='")
                .append(StringUtils.escapeHtml(attachmentUrl(attachment)))
                .append("'>nga_audio.mp3</a></td></tr>");
    }

    private static void buildVideoAttachment(StringBuilder ret, AttachmentData attachment) {
        ret.append("<tr><td><a href='")
                .append(StringUtils.escapeHtml(attachmentUrl(attachment)))
                .append("'>nga_video.mp4</a></td></tr>");
    }

    private static void buildImageAttachment(StringBuilder ret, AttachmentData attachment,
                                             List<String> imageUrls) {
        String attachUrl = attachmentUrl(attachment);
        String attachUrlThumb = attachUrl;
        if ("1".equals(attachment.getThumb())) {
            attachUrlThumb = attachUrlThumb + ".thumb.jpg";
        }
        // 属性值里的 & / 引号必须转义：附件地址来自服务端，不能假设它没有引号。
        String safeUrl = StringUtils.escapeHtml(attachUrl);
        String safeThumb = StringUtils.escapeHtml(attachUrlThumb);
        ret.append("<tr><td><details><summary>点击显示附件</summary><a href='")
                .append(safeUrl)
                .append("'><img style='max-width:100%' loading='lazy' src='")
                .append(safeThumb)
                .append("'/></a></details></td></tr>");
        if (!imageUrls.contains(attachUrl)) {
            imageUrls.add(attachUrl);
        }
    }

    @Override
    public CharSequence build(HtmlData htmlData, List<String> images) {
        if (htmlData.getAttachmentList() == null || htmlData.getAttachmentList().isEmpty()) {
            return "";
        }
        StringBuilder ret = new StringBuilder();
        ret.append("<br/><br/>附件<hr/><br/>");
        ret.append("<table style='border:1px solid #b9986e;padding:10px;color:#6b2d25;font-size:10'>");
        ret.append("<tbody>");
        int attachmentCount = 0;

        for (AttachmentData attach : htmlData.getAttachmentList()) {
            String attachUrl = attach.getAttachUrl();
            if (attachUrl == null) {
                continue;
            }
            if (attachUrl.contains("mp3")) {
                buildAudioAttachment(ret, attach);
            } else if (attachUrl.contains("mp4")) {
                buildVideoAttachment(ret, attach);
            } else {
                buildImageAttachment(ret, attach, images);
            }
            attachmentCount++;
        }

        ret.append("</tbody></table>");
        if (attachmentCount == 0) {
            return "";
        }
        return ret;
    }

    @Override
    public CharSequence build(HtmlData htmlData) {
        return build(htmlData, new java.util.ArrayList<>());
    }
}
