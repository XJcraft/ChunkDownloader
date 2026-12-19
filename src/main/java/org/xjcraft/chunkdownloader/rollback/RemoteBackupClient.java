package org.xjcraft.chunkdownloader.rollback;

import java.io.File;
import java.io.IOException;
import java.util.List;

/** 回滚后端抽象：FTPS 与 WebDAV 两种实现。 */
public interface RemoteBackupClient {
    boolean isConfigured();

    List<RemoteEntry> list(String remoteDir) throws IOException;

    /** 查询单个远端文件；不存在返回 null，目录也返回 null。 */
    RemoteEntry stat(String remotePath) throws IOException;

    long download(String remotePath, File target) throws IOException;
}
