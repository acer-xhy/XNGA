package sp.phone.common;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import gov.anzong.androidnga.BuildConfig;

/**
 * 应用内更新用的版本清单（Release 里上传的 update.json）数据模型。
 *
 * <p>新格式：
 * {@code { tag_name, version_name, version_code, body, html_url, prerelease,
 * apk: { name, size, sha256, url }, mirrors: [...] }}
 *
 * <p>安全边界：清单经由第三方公共镜像拉取且本身无签名，因此解析阶段强制校验
 * {@code apk.url} 与 {@code html_url} 必须指向本仓库（{@code BuildConfig.UPDATE_REPO}）
 * 的 GitHub Releases 路径，{@code mirrors} 必须为合法 {@code https://} 前缀；
 * 异常地址会被清空，防止被劫持镜像诱导用户跳转外部钓鱼页。
 *
 * <p>兼容只有 assets 数组的旧格式（tiger-git2022 的写法）。
 */
public class UpdateInfo {

    public String tagName = "";

    public String versionName = "";

    public long versionCode;

    public String body = "";

    public String htmlUrl = "";

    public String apkName = "";

    public long apkSize;

    public String sha256 = "";

    public String apkUrl = "";

    public boolean prerelease;

    public List<String> mirrors = new ArrayList<>();

    public static UpdateInfo parse(String json) {
        return parse(json, BuildConfig.UPDATE_REPO);
    }

    /**
     * 解析清单并按 {@code expectedRepo}（形如 {@code owner/repo}）校验下载与发布页链接白名单。
     */
    static UpdateInfo parse(String json, String expectedRepo) {
        if (json == null || json.trim().isEmpty()) {
            throw new IllegalArgumentException("empty update manifest json");
        }
        JSONObject root = JSON.parseObject(json);
        if (root == null) {
            throw new IllegalArgumentException("invalid update manifest json");
        }
        UpdateInfo info = new UpdateInfo();
        info.tagName = optString(root, "tag_name", "");
        String rawName = optString(root, "version_name", info.tagName);
        info.versionName = rawName.startsWith("v") || rawName.startsWith("V") ? rawName.substring(1) : rawName;
        info.versionCode = optLong(root, "version_code");
        info.body = optString(root, "body", "");
        info.htmlUrl = sanitizeReleaseUrl(optString(root, "html_url", ""), expectedRepo);
        info.prerelease = Boolean.TRUE.equals(root.getBoolean("prerelease"));

        JSONObject apk = root.getJSONObject("apk");
        if (apk != null) {
            info.apkName = optString(apk, "name", "");
            info.apkSize = optLong(apk, "size");
            info.sha256 = optString(apk, "sha256", "").toLowerCase(Locale.US);
            info.apkUrl = sanitizeReleaseUrl(optString(apk, "url", ""), expectedRepo);
        } else {
            JSONArray assets = root.getJSONArray("assets");
            if (assets != null) {
                for (int i = 0; i < assets.size(); i++) {
                    JSONObject asset = assets.getJSONObject(i);
                    if (asset == null) {
                        continue;
                    }
                    String name = optString(asset, "name", "");
                    if (name.endsWith(".apk")) {
                        info.apkName = name;
                        info.apkUrl = sanitizeReleaseUrl(
                                optString(asset, "browser_download_url", ""), expectedRepo);
                        break;
                    }
                }
            }
        }

        JSONArray mirrors = root.getJSONArray("mirrors");
        if (mirrors != null) {
            for (int i = 0; i < mirrors.size(); i++) {
                String mirror = sanitizeMirrorPrefix(mirrors.getString(i));
                if (!mirror.isEmpty()) {
                    info.mirrors.add(mirror);
                }
            }
        }
        if (info.mirrors.isEmpty()) {
            info.mirrors.addAll(UpdateChecker.DEFAULT_MIRRORS);
        }
        return info;
    }

    /**
     * 校验链接必须落在 {@code https://github.com/<expectedRepo>/releases/} 下，
     * 拒绝非 https、跨站主机、userinfo（{@code @}）与路径穿越（{@code ..}）。
     */
    static String sanitizeReleaseUrl(String rawUrl, String expectedRepo) {
        if (rawUrl == null || expectedRepo == null || expectedRepo.trim().isEmpty()) {
            return "";
        }
        String trimmed = rawUrl.trim();
        if (trimmed.isEmpty()) {
            return "";
        }
        try {
            URI uri = URI.create(trimmed);
            if (!"https".equalsIgnoreCase(uri.getScheme())) {
                return "";
            }
            if (!"github.com".equalsIgnoreCase(uri.getHost())) {
                return "";
            }
            if (uri.getRawUserInfo() != null || uri.getPort() != -1) {
                return "";
            }
            String path = uri.getRawPath();
            String requiredPrefix = "/" + expectedRepo.trim() + "/releases/";
            if (path == null || !path.startsWith(requiredPrefix)) {
                return "";
            }
            if (path.contains("..") || path.contains("\\")) {
                return "";
            }
            return trimmed;
        } catch (IllegalArgumentException e) {
            return "";
        }
    }

    /**
     * 校验镜像前缀必须是合法 {@code https://} 地址且不含 userinfo / 非默认端口 / query / fragment，统一补尾斜杠。
     */
    static String sanitizeMirrorPrefix(String rawMirror) {
        if (rawMirror == null) {
            return "";
        }
        String trimmed = rawMirror.trim();
        if (trimmed.isEmpty()) {
            return "";
        }
        try {
            URI uri = URI.create(trimmed);
            if (!"https".equalsIgnoreCase(uri.getScheme())) {
                return "";
            }
            if (uri.getHost() == null || uri.getHost().isEmpty()) {
                return "";
            }
            if (uri.getRawUserInfo() != null || uri.getPort() != -1
                    || uri.getRawQuery() != null || uri.getRawFragment() != null) {
                return "";
            }
            return trimmed.endsWith("/") ? trimmed : trimmed + "/";
        } catch (IllegalArgumentException e) {
            return "";
        }
    }

    private static String optString(JSONObject obj, String key, String fallback) {
        Object val = obj.get(key);
        if (val == null) {
            return fallback;
        }
        return String.valueOf(val);
    }

    private static long optLong(JSONObject obj, String key) {
        Object val = obj.get(key);
        if (val instanceof Number) {
            return ((Number) val).longValue();
        }
        if (val instanceof String) {
            try {
                return Long.parseLong(((String) val).trim());
            } catch (NumberFormatException ignored) {
                return 0L;
            }
        }
        return 0L;
    }

    /**
     * 有版本号且有合法下载地址才值得提示；sha256 缺失时仍可提示，只是不能应用内安装。
     */
    public boolean isUsable() {
        return versionCode > 0 && !apkUrl.isEmpty();
    }

    public boolean hasChecksum() {
        return apkSize > 0 && !sha256.isEmpty();
    }

    /**
     * 发布说明是中文在前、英文在 "---" 之后，弹窗只显示中文部分。
     */
    public String chineseNotes(int limit) {
        String notes = body == null ? "" : body;
        int separator = notes.indexOf("\n---");
        if (separator >= 0) {
            notes = notes.substring(0, separator);
        }
        notes = notes.trim();
        if (notes.length() > limit) {
            notes = notes.substring(0, limit) + "…";
        }
        return notes;
    }
}
