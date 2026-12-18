package org.xjcraft.chunkdownloader.webdav;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.xjcraft.chunkdownloader.config.WebDavConfig;

import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

public class WebDavClientTest {

    @Rule
    public TemporaryFolder tmp = new TemporaryFolder();

    private HttpServer server;
    private WebDavClient client;
    private final AtomicReference<String> method = new AtomicReference<String>();
    private final AtomicReference<String> depth = new AtomicReference<String>();
    private final AtomicReference<String> auth = new AtomicReference<String>();
    private final AtomicReference<String> rawPath = new AtomicReference<String>();
    private volatile int status = 207;
    private volatile String body = "";

    @Before
    public void setUp() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", new HttpHandler() {
            @Override
            public void handle(HttpExchange exchange) throws IOException {
                method.set(exchange.getRequestMethod());
                depth.set(exchange.getRequestHeaders().getFirst("Depth"));
                auth.set(exchange.getRequestHeaders().getFirst("Authorization"));
                rawPath.set(exchange.getRequestURI().getRawPath());
                byte[] out = body.getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(status, out.length == 0 ? -1 : out.length);
                if (out.length > 0) {
                    OutputStream os = exchange.getResponseBody();
                    os.write(out);
                    os.close();
                }
                exchange.close();
            }
        });
        server.start();
        client = new WebDavClient("http://127.0.0.1:" + server.getAddress().getPort(),
                "reezhu", "secret");
    }

    @After
    public void tearDown() {
        server.stop(0);
    }

    private static String fileResponse(String href) {
        return "<?xml version=\"1.0\" encoding=\"utf-8\" ?>\n"
                + "<D:multistatus xmlns:D=\"DAV:\">\n"
                + "<D:response><D:href>" + href + "</D:href>"
                + "<D:propstat><D:prop><D:getcontentlength>42</D:getcontentlength>"
                + "<D:resourcetype/></D:prop><D:status>HTTP/1.1 200 OK</D:status>"
                + "</D:propstat></D:response>\n"
                + "</D:multistatus>";
    }

    private static String dirResponse(String href, String childHref) {
        return "<?xml version=\"1.0\" encoding=\"utf-8\" ?>\n"
                + "<D:multistatus xmlns:D=\"DAV:\">\n"
                + "<D:response><D:href>" + href + "</D:href>"
                + "<D:propstat><D:prop><D:resourcetype><D:collection/></D:resourcetype>"
                + "</D:prop><D:status>HTTP/1.1 200 OK</D:status></D:propstat></D:response>\n"
                + "<D:response><D:href>" + childHref + "</D:href>"
                + "<D:propstat><D:prop><D:getcontentlength>7</D:getcontentlength>"
                + "<D:resourcetype/></D:prop><D:status>HTTP/1.1 200 OK</D:status>"
                + "</D:propstat></D:response>\n"
                + "</D:multistatus>";
    }

    @Test
    public void statSendsPropfindDepthZeroWithBasicAuth() throws IOException {
        status = 207;
        body = fileResponse("/backup/mc-debian/MainLand/r.0.0.mca");
        DavEntry entry = client.stat("/backup/mc-debian/MainLand/r.0.0.mca");
        assertNotNull(entry);
        assertEquals("r.0.0.mca", entry.getName());
        assertEquals(42L, entry.getSize());
        assertEquals("PROPFIND", method.get());
        assertEquals("0", depth.get());
        assertEquals("Basic " + Base64.getEncoder().encodeToString(
                "reezhu:secret".getBytes(StandardCharsets.UTF_8)), auth.get());
    }

    @Test
    public void statReturnsNullOn404() throws IOException {
        status = 404;
        body = "";
        assertNull(client.stat("/backup/mc-debian/MainLand/missing.mca"));
    }

    @Test
    public void listSendsDepthOneAndExcludesSelf() throws IOException {
        status = 207;
        body = dirResponse("/backup/mc-debian/_history/MainLand/",
                "/backup/mc-debian/_history/MainLand/r.0.0.mca.20261018-2000");
        List<DavEntry> entries = client.list("/backup/mc-debian/_history/MainLand");
        assertEquals(1, entries.size());
        assertEquals("r.0.0.mca.20261018-2000", entries.get(0).getName());
        assertEquals("1", depth.get());
    }

    @Test
    public void listReturnsEmptyOn404() throws IOException {
        status = 404;
        body = "";
        assertTrue(client.list("/backup/mc-debian/_history/missing").isEmpty());
    }

    @Test
    public void listExcludesSelfWhenDirectoryNameHasSpace() throws IOException {
        status = 207;
        body = dirResponse("/backup/my%20dir/", "/backup/my%20dir/r.0.0.mca");
        List<DavEntry> entries = client.list("/backup/my dir");
        assertEquals(1, entries.size());
        assertEquals("r.0.0.mca", entries.get(0).getName());
        assertEquals("/backup/my%20dir", rawPath.get());
    }

    @Test
    public void listExcludesSelfWhenHrefIsAbsoluteUrl() throws IOException {
        status = 207;
        String base = "http://127.0.0.1:" + server.getAddress().getPort();
        body = dirResponse(base + "/backup/my%20dir/",
                base + "/backup/my%20dir/r.0.0.mca");
        List<DavEntry> entries = client.list("/backup/my dir");
        assertEquals(1, entries.size());
        assertEquals("r.0.0.mca", entries.get(0).getName());
        assertEquals("/backup/my%20dir", rawPath.get());
    }

    @Test
    public void listEncodesQuestionMarkAndExcludesSelf() throws IOException {
        status = 207;
        body = dirResponse("/backup/my%3Fdir/", "/backup/my%3Fdir/r.0.0.mca");
        List<DavEntry> entries = client.list("/backup/my?dir");
        assertEquals(1, entries.size());
        assertEquals("r.0.0.mca", entries.get(0).getName());
        assertEquals("/backup/my%3Fdir", rawPath.get());
    }

    @Test
    public void listEncodesHashAndExcludesSelf() throws IOException {
        status = 207;
        body = dirResponse("/backup/my%23dir/", "/backup/my%23dir/r.0.0.mca");
        List<DavEntry> entries = client.list("/backup/my#dir");
        assertEquals(1, entries.size());
        assertEquals("r.0.0.mca", entries.get(0).getName());
        assertEquals("/backup/my%23dir", rawPath.get());
    }

    @Test
    public void listEncodesLiteralPercentAndExcludesSelf() throws IOException {
        status = 207;
        body = dirResponse("/backup/50%25dir/", "/backup/50%25dir/r.0.0.mca");
        List<DavEntry> entries = client.list("/backup/50%dir");
        assertEquals(1, entries.size());
        assertEquals("r.0.0.mca", entries.get(0).getName());
        assertEquals("/backup/50%25dir", rawPath.get());
    }

    @Test
    public void listPreservesTrailingSlashInRequest() throws IOException {
        status = 207;
        body = dirResponse("/backup/my%20dir/", "/backup/my%20dir/r.0.0.mca");
        List<DavEntry> entries = client.list("/backup/my dir/");
        assertEquals(1, entries.size());
        assertEquals("r.0.0.mca", entries.get(0).getName());
        assertEquals("/backup/my%20dir/", rawPath.get());
    }

    @Test
    public void propfindErrorStatusThrows() {
        status = 500;
        body = "";
        try {
            client.stat("/backup/mc-debian/x");
            fail("expected IOException");
        } catch (IOException e) {
            assertTrue(e.getMessage().contains("500"));
        }
    }

    @Test
    public void downloadWritesFileAndReturnsBytes() throws IOException {
        status = 200;
        body = "hello-region";
        File target = tmp.newFile("r.0.0.mca.tmp");
        long written = client.download("/backup/mc-debian/MainLand/r.0.0.mca", target);
        assertEquals(12L, written);
        assertEquals("hello-region",
                new String(Files.readAllBytes(target.toPath()), StandardCharsets.UTF_8));
        assertEquals("GET", method.get());
    }

    @Test
    public void downloadEncodesPathOnce() throws IOException {
        status = 200;
        body = "x";
        File target = tmp.newFile("a.tmp");
        client.download("/backup/my dir/r.0.0.mca", target);
        assertEquals("/backup/my%20dir/r.0.0.mca", rawPath.get());
    }

    @Test
    public void downloadThrowsOn401() {
        status = 401;
        body = "";
        File target = new File(tmp.getRoot(), "x.tmp");
        try {
            client.download("/backup/mc-debian/MainLand/r.0.0.mca", target);
            fail("expected IOException");
        } catch (IOException e) {
            assertTrue(e.getMessage().contains("401"));
        }
        assertFalse(target.exists());
    }

    @Test
    public void downloadThrowsOn403WithoutCreatingTarget() {
        status = 403;
        body = "";
        File target = new File(tmp.getRoot(), "forbidden.tmp");
        try {
            client.download("/backup/mc-debian/MainLand/r.0.0.mca", target);
            fail("expected IOException");
        } catch (IOException e) {
            assertTrue(e.getMessage().contains("403"));
        }
        assertFalse(target.exists());
    }

    @Test
    public void downloadThrowsOn500() {
        status = 500;
        body = "";
        File target = new File(tmp.getRoot(), "err.tmp");
        try {
            client.download("/backup/mc-debian/MainLand/r.0.0.mca", target);
            fail("expected IOException");
        } catch (IOException e) {
            assertTrue(e.getMessage().contains("500"));
        }
        assertFalse(target.exists());
    }

    @Test
    public void propfindRedirectThrowsWithoutFollowing() {
        status = 301;
        body = "";
        try {
            client.stat("/backup/mc-debian/x");
            fail("expected IOException");
        } catch (IOException e) {
            assertTrue(e.getMessage().contains("301"));
        }
    }

    @Test
    public void downloadRedirectThrowsWithoutFollowing() {
        status = 302;
        body = "";
        File target = new File(tmp.getRoot(), "redirect.tmp");
        try {
            client.download("/backup/mc-debian/x", target);
            fail("expected IOException");
        } catch (IOException e) {
            assertTrue(e.getMessage().contains("302"));
        }
        assertFalse(target.exists());
    }

    @Test
    public void unconfiguredClientRejectsRequests() {
        WebDavClient empty = new WebDavClient("", "u", "p");
        assertFalse(empty.isConfigured());
        try {
            empty.stat("/backup/x");
            fail("expected IOException");
        } catch (IOException e) {
            assertTrue(e.getMessage().contains("WebDAV 未配置"));
        }
    }

    @Test
    public void configConstructorReadsCredentialsAndTrimsBaseUrlSlash() throws IOException {
        WebDavConfig config = new WebDavConfig();
        config.setBaseUrl("http://127.0.0.1:" + server.getAddress().getPort() + "/");
        config.setUser("reezhu");
        config.setPassword("secret");
        WebDavClient fromConfig = new WebDavClient(config);
        assertTrue(fromConfig.isConfigured());
        status = 207;
        body = fileResponse("/backup/x.mca");
        assertNotNull(fromConfig.stat("/backup/x.mca"));
        assertEquals("/backup/x.mca", rawPath.get());
        assertEquals("Basic " + Base64.getEncoder().encodeToString(
                "reezhu:secret".getBytes(StandardCharsets.UTF_8)), auth.get());
    }
}
