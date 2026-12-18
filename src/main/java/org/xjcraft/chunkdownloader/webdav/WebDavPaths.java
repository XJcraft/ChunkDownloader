package org.xjcraft.chunkdownloader.webdav;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

/**
 * WebDAV 路径与公开下载链接换算。纯函数，不依赖 Bukkit。
 */
public final class WebDavPaths {

    private WebDavPaths() {
    }

    /** 拼接 root 与相对路径，结果以 / 开头且无重复斜杠。 */
    public static String join(String root, String relative) {
        String r = trimSlashes(root);
        String p = trimSlashes(relative);
        String joined = r.isEmpty() ? p : (p.isEmpty() ? r : r + "/" + p);
        return "/" + joined;
    }

    /**
     * 按 '/' 分段做 UTF-8 百分号编码，保留 '/'，空格编码为 %20。
     *
     * <p>输入必须是未编码的原始路径；本方法不幂等，不要传入已编码的路径。
     * 传入 null 返回空字符串。</p>
     */
    public static String encodePath(String path) {
        if (path == null) {
            return "";
        }
        String[] segments = path.split("/", -1);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < segments.length; i++) {
            if (i > 0) {
                sb.append('/');
            }
            sb.append(encodeSegment(segments[i]));
        }
        return sb.toString();
    }

    /** 公开下载链接：publicBaseUrl + "/" + 编码后的 relativePath。 */
    public static String publicUrl(String publicBaseUrl, String relativePath) {
        String base = trimSlashes(publicBaseUrl);
        String p = encodePath(trimSlashes(relativePath));
        if (base.isEmpty()) {
            return "/" + p;
        }
        return base + "/" + p;
    }

    /** 去掉首尾所有 '/'；null 视为空字符串。 */
    public static String trimSlashes(String s) {
        if (s == null) {
            return "";
        }
        String r = s;
        while (r.startsWith("/")) {
            r = r.substring(1);
        }
        while (r.endsWith("/")) {
            r = r.substring(0, r.length() - 1);
        }
        return r;
    }

    private static String encodeSegment(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8).replace("+", "%20");
    }
}
