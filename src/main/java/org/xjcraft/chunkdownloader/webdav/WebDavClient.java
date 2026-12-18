package org.xjcraft.chunkdownloader.webdav;

import org.xjcraft.chunkdownloader.config.WebDavConfig;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

/**
 * 最小 WebDAV 客户端：只做 PROPFIND（Depth 0/1）与 GET。
 * 使用 JDK 内置 HttpClient，Basic 认证预置 Authorization 头。
 */
public class WebDavClient {

    static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(15);
    static final Duration PROPFIND_TIMEOUT = Duration.ofSeconds(30);
    static final Duration DOWNLOAD_TIMEOUT = Duration.ofMinutes(30);

    /** 线程安全，全局复用；禁用重定向，避免把预置的 Authorization 头转发到其他主机。 */
    private static final HttpClient HTTP_CLIENT = HttpClient.newBuilder()
            .connectTimeout(CONNECT_TIMEOUT)
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();

    private final String baseUrl;
    private final String user;
    private final String password;

    public WebDavClient(WebDavConfig cfg) {
        this(cfg.getBaseUrl(), cfg.getUser(), cfg.getPassword());
    }

    public WebDavClient(String baseUrl, String user, String password) {
        String b = baseUrl == null ? "" : baseUrl.trim();
        while (b.endsWith("/")) {
            b = b.substring(0, b.length() - 1);
        }
        this.baseUrl = b;
        this.user = user == null ? "" : user;
        this.password = password == null ? "" : password;
    }

    public boolean isConfigured() {
        return !baseUrl.isEmpty() && !user.isEmpty() && !password.isEmpty();
    }

    /** PROPFIND Depth 0；404 返回 null。 */
    public DavEntry stat(String absolutePath) throws IOException {
        requireConfigured();
        List<DavEntry> entries = propfind(absolutePath, "0");
        return entries.isEmpty() ? null : entries.get(0);
    }

    /** PROPFIND Depth 1；排除目录自身；404 返回空列表。 */
    public List<DavEntry> list(String absoluteDir) throws IOException {
        requireConfigured();
        // 请求使用原始路径（仅由 encodePath 编码一次，保留尾部 '/'）；
        // 比对键经 encode→decode 归一化，与 href 的解码结果一致。
        String key = normalizeDirPath(WebDavPaths.encodePath(absoluteDir));
        List<DavEntry> entries = propfind(absoluteDir, "1");
        List<DavEntry> result = new ArrayList<DavEntry>();
        for (DavEntry e : entries) {
            if (normalizeDirPath(e.getHref()).equals(key)) {
                continue;
            }
            result.add(e);
        }
        return result;
    }

    /**
     * GET 流式写文件；非 2xx 抛 IOException 且不创建目标文件；返回写入字节数。
     * 若响应开始后中途失败，目标文件可能残留部分数据，调用方应清理。
     */
    public long download(String absolutePath, File target) throws IOException {
        requireConfigured();
        URI uri = URI.create(baseUrl + WebDavPaths.encodePath(absolutePath));
        HttpRequest request = HttpRequest.newBuilder(uri)
                .timeout(DOWNLOAD_TIMEOUT)
                .header("Authorization", basicAuth())
                .GET()
                .build();
        HttpResponse<InputStream> response;
        try {
            response = HTTP_CLIENT.send(request,
                    HttpResponse.BodyHandlers.ofInputStream());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("WebDAV 下载被中断", e);
        }
        int code = response.statusCode();
        try (InputStream in = response.body()) {
            if (code / 100 != 2) {
                throw new IOException(statusMessage("GET", code));
            }
            return Files.copy(in, target.toPath(), StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private List<DavEntry> propfind(String absolutePath, String depth)
            throws IOException {
        URI uri = URI.create(baseUrl + WebDavPaths.encodePath(absolutePath));
        HttpRequest request = HttpRequest.newBuilder(uri)
                .timeout(PROPFIND_TIMEOUT)
                .header("Authorization", basicAuth())
                .header("Depth", depth)
                .method("PROPFIND", HttpRequest.BodyPublishers.noBody())
                .build();
        HttpResponse<String> response;
        try {
            response = HTTP_CLIENT.send(request,
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("WebDAV 请求被中断", e);
        }
        int code = response.statusCode();
        if (code == 404) {
            return new ArrayList<DavEntry>();
        }
        if (code / 100 != 2) {
            throw new IOException(statusMessage("PROPFIND", code));
        }
        return DavListing.parsePropfind(response.body());
    }

    private static String statusMessage(String method, int code) {
        if (code == 401) {
            return "WebDAV 认证失败 (401)";
        }
        if (code == 403) {
            return "WebDAV 拒绝访问 (403)";
        }
        return "WebDAV " + method + " 失败 (" + code + ")";
    }

    private String basicAuth() {
        String raw = user + ":" + password;
        return "Basic " + Base64.getEncoder()
                .encodeToString(raw.getBytes(StandardCharsets.UTF_8));
    }

    private void requireConfigured() throws IOException {
        if (!isConfigured()) {
            throw new IOException("WebDAV 未配置: 缺少 baseUrl/user/password");
        }
    }

    /**
     * 归一化路径用于自身比对：支持绝对 URL 与根相对 href，
     * 对百分号编码的路径统一解码；无效 URI 退化为原始字符串。去掉尾部 '/'。
     */
    static String normalizeDirPath(String path) {
        String p = path == null ? "" : path.trim();
        try {
            String uriPath = new URI(p).getPath();
            if (uriPath != null) {
                p = uriPath;
            }
        } catch (URISyntaxException ignored) {
        }
        while (p.endsWith("/")) {
            p = p.substring(0, p.length() - 1);
        }
        return p;
    }
}
