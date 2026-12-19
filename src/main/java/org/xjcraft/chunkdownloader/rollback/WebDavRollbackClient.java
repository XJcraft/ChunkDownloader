package org.xjcraft.chunkdownloader.rollback;

import org.xjcraft.chunkdownloader.config.WebDavConfig;
import org.xjcraft.chunkdownloader.webdav.DavEntry;
import org.xjcraft.chunkdownloader.webdav.WebDavClient;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** WebDAV 回滚后端：PROPFIND 列目录 + GET 下载。 */
public class WebDavRollbackClient implements RemoteBackupClient {

    private final WebDavClient client;

    public WebDavRollbackClient(WebDavConfig cfg) {
        this(new WebDavClient(cfg));
    }

    public WebDavRollbackClient(WebDavClient client) {
        this.client = client;
    }

    @Override
    public boolean isConfigured() {
        return client.isConfigured();
    }

    @Override
    public List<RemoteEntry> list(String remoteDir) throws IOException {
        List<RemoteEntry> result = new ArrayList<RemoteEntry>();
        for (DavEntry e : client.list(remoteDir)) {
            if (e.isCollection()) {
                continue;
            }
            result.add(new RemoteEntry(e.getName(), e.getSize(), e.getModify()));
        }
        return result;
    }

    @Override
    public RemoteEntry stat(String remotePath) throws IOException {
        DavEntry e = client.stat(remotePath);
        if (e == null || e.isCollection()) {
            return null;
        }
        return new RemoteEntry(e.getName(), e.getSize(), e.getModify());
    }

    @Override
    public long download(String remotePath, File target) throws IOException {
        return client.download(remotePath, target);
    }
}
