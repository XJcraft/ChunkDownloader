package org.xjcraft.chunkdownloader.rollback;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.xjcraft.chunkdownloader.webdav.WebDavClient;

import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;

import static org.junit.Assert.assertEquals;

public class WebDavRollbackClientTest {

    @Rule
    public TemporaryFolder tmp = new TemporaryFolder();

    private HttpServer server;
    private WebDavRollbackClient client;
    private volatile String body = "";

    @Before
    public void setUp() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", new HttpHandler() {
            @Override
            public void handle(HttpExchange exchange) throws IOException {
                byte[] out = body.getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(200, out.length == 0 ? -1 : out.length);
                if (out.length > 0) {
                    OutputStream os = exchange.getResponseBody();
                    os.write(out);
                    os.close();
                }
                exchange.close();
            }
        });
        server.start();
        client = new WebDavRollbackClient(new WebDavClient(
                "http://127.0.0.1:" + server.getAddress().getPort(), "u", "p"));
    }

    @After
    public void tearDown() {
        server.stop(0);
    }

    @Test
    public void listMapsFilesToRemoteEntriesAndSkipsCollections() throws IOException {
        body = "<?xml version=\"1.0\" encoding=\"utf-8\" ?>\n"
                + "<D:multistatus xmlns:D=\"DAV:\">\n"
                + "<D:response><D:href>/backup/_history/MainLand/</D:href>"
                + "<D:propstat><D:prop><D:resourcetype><D:collection/></D:resourcetype>"
                + "</D:prop></D:propstat></D:response>\n"
                + "<D:response><D:href>/backup/_history/MainLand/sub/</D:href>"
                + "<D:propstat><D:prop><D:resourcetype><D:collection/></D:resourcetype>"
                + "</D:prop></D:propstat></D:response>\n"
                + "<D:response><D:href>/backup/_history/MainLand/r.0.0.mca.20261018-2000</D:href>"
                + "<D:propstat><D:prop><D:getcontentlength>1234</D:getcontentlength>"
                + "<D:resourcetype/></D:prop></D:propstat></D:response>\n"
                + "</D:multistatus>";
        List<RemoteEntry> entries = client.list("/backup/_history/MainLand");
        assertEquals(1, entries.size());
        assertEquals("r.0.0.mca.20261018-2000", entries.get(0).getName());
        assertEquals(1234L, entries.get(0).getSize());
    }

    @Test
    public void downloadDelegatesToWebDavGet() throws IOException {
        body = "region-bytes";
        File target = tmp.newFile("r.0.0.mca.tmp");
        long written = client.download("/backup/_history/MainLand/r.0.0.mca.20261018-2000",
                target);
        assertEquals(12L, written);
        assertEquals("region-bytes",
                new String(Files.readAllBytes(target.toPath()), StandardCharsets.UTF_8));
    }

    @Test
    public void isConfiguredDelegates() {
        assertEquals(true, client.isConfigured());
    }
}
