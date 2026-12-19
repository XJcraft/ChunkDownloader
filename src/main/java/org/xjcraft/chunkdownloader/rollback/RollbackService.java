package org.xjcraft.chunkdownloader.rollback;

import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.xjcraft.chunkdownloader.ChunkDownloader;
import org.xjcraft.chunkdownloader.config.AzureConfig;
import org.xjcraft.chunkdownloader.config.FtpConfig;
import org.xjcraft.chunkdownloader.config.WebDavConfig;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Two-phase rollback orchestration.
 *
 * Phase A (async): list history versions, download the selected one to the
 * plugin temp dir. No login lock, no player kick.
 * Phase B (main thread): lock logins, evict players, save/unload the region's
 * chunks across ticks, back up the original, overwrite in place.
 */
public class RollbackService {

    private static final int UNLOADS_PER_TICK = 64;
    private static final int MAX_UNLOAD_ROUNDS = 100;

    private final ChunkDownloader plugin;
    private final RollbackFiles files;
    private final RollbackTokenStore tokens;
    private final AtomicBoolean inProgress = new AtomicBoolean(false);

    public RollbackService(ChunkDownloader plugin) {
        this.plugin = plugin;
        this.files = new RollbackFiles(plugin.getDataFolder());
        this.tokens = new RollbackTokenStore(
                AzureConfig.config.getRollbackTokenTtlSeconds());
    }

    public RollbackTokenStore tokens() {
        return tokens;
    }

    public boolean isInProgress() {
        return inProgress.get();
    }

    public void startupCleanup() {
        files.purgeTmp();
    }

    private static RollbackBackend backend() {
        return RollbackBackend.from(AzureConfig.config.getRollbackBackend());
    }

    private static RemoteBackupClient remoteClient() {
        if (backend() == RollbackBackend.FTPS) {
            return new FtpsClient(FtpConfig.config);
        }
        return new WebDavRollbackClient(WebDavConfig.config);
    }

    private static String remoteRoot() {
        return backend() == RollbackBackend.FTPS
                ? FtpConfig.config.getFtpRollbackRoot()
                : WebDavConfig.config.getRoot();
    }

    private static String notConfiguredMessage() {
        return backend() == RollbackBackend.FTPS
                ? "未配置 FTP 回滚账号" : "未配置 WebDAV 账号";
    }

    /** world 名映射成远端 region 目录；未配置返回 null。 */
    public String remoteRegionDir(String worldName) {
        if (backend() == RollbackBackend.FTPS) {
            return FtpConfig.config.getRollbackWorlds().get(worldName);
        }
        return WebDavConfig.config.getWorlds().get(worldName);
    }

    /**
     * 本地 region 目录。新版世界格式把维度放在 dimensions/minecraft/&lt;维度&gt;/region，
     * 旧格式是 region / DIM-1 / DIM1。两种布局并存，按存在性探测。
     * getWorldFolder() 可能是相对路径（相对服务器工作目录），统一转绝对路径。
     */
    private static File resolveRegionDir(World world) {
        for (File dir : regionDirs(world)) {
            if (dir.isDirectory()) {
                return dir;
            }
        }
        return null;
    }

    private static List<File> regionDirs(World world) {
        File root = world.getWorldFolder().getAbsoluteFile();
        List<File> dirs = new ArrayList<File>();
        World.Environment env = world.getEnvironment();
        if (env == World.Environment.NETHER) {
            dirs.add(new File(root, "dimensions/minecraft/the_nether/region"));
            dirs.add(new File(root, "DIM-1/region"));
        } else if (env == World.Environment.THE_END) {
            dirs.add(new File(root, "dimensions/minecraft/the_end/region"));
            dirs.add(new File(root, "DIM1/region"));
        } else {
            dirs.add(new File(root, "dimensions/minecraft/overworld/region"));
            dirs.add(new File(root, "region"));
        }
        return dirs;
    }

    /** 阶段 A-1：列出可回滚版本（稳定路径上的最新版 + _history 历史版本）。回调在主线程执行。 */
    public void listVersions(final String ownerId, final String worldName,
                             final int regionX, final int regionZ,
                             final Callback<List<RollbackVersion>> callback) {
        final String dir = remoteRegionDir(worldName);
        if (dir == null) {
            callback.done(null, "世界 " + worldName + " 未配置备份目录映射");
            return;
        }
        final RemoteBackupClient client = remoteClient();
        if (!client.isConfigured()) {
            callback.done(null, notConfiguredMessage());
            return;
        }
        final String fileName = RegionPaths.regionFileName(regionX, regionZ);
        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, new Runnable() {
            @Override
            public void run() {
                String error = null;
                List<RollbackVersion> versions = new ArrayList<RollbackVersion>();
                try {
                    String root = remoteRoot();
                    RemoteEntry latest = client.stat(
                            RollbackPaths.latestPath(root, dir, fileName));
                    List<RemoteEntry> history =
                            client.list(RollbackPaths.historyDir(root, dir));
                    versions = RollbackVersions.collect(fileName, latest, history);
                } catch (Exception ex) {
                    error = ex.getMessage() == null ? ex.toString() : ex.getMessage();
                }
                final String err = error;
                final List<RollbackVersion> result = versions;
                plugin.getServer().getScheduler().runTask(plugin, new Runnable() {
                    @Override
                    public void run() {
                        callback.done(result, err);
                    }
                });
            }
        });
    }

    /** 阶段 A-2：下载选中版本（region + 同戳 entities）到插件临时目录。回调在主线程执行。 */
    public void download(final RollbackTokenStore.Entry entry, final String stamp,
                         final Callback<Downloaded> callback) {
        final String dir = remoteRegionDir(entry.getWorld());
        if (dir == null) {
            callback.done(null, "世界 " + entry.getWorld() + " 未配置备份目录映射");
            return;
        }
        final RemoteBackupClient client = remoteClient();
        if (!client.isConfigured()) {
            callback.done(null, notConfiguredMessage());
            return;
        }
        final String root = remoteRoot();
        final String name = entry.getRegionFileName();
        final File regionTmp = files.newTmpFile(name);
        final File entitiesTmp = files.newTmpFile("entities-" + name);
        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, new Runnable() {
            @Override
            public void run() {
                String error = null;
                boolean entities = false;
                try {
                    client.download(RollbackPaths.versionPath(root, dir, name, stamp),
                            regionTmp);
                    entities = downloadEntities(client, root, dir, name, stamp, entitiesTmp);
                } catch (Exception ex) {
                    error = ex.getMessage() == null ? ex.toString() : ex.getMessage();
                    if (regionTmp.exists()) {
                        regionTmp.delete();
                    }
                    if (entitiesTmp.exists()) {
                        entitiesTmp.delete();
                    }
                }
                final String err = error;
                final boolean withEntities = entities;
                plugin.getServer().getScheduler().runTask(plugin, new Runnable() {
                    @Override
                    public void run() {
                        callback.done(err == null
                                ? new Downloaded(regionTmp,
                                        withEntities ? entitiesTmp : null) : null, err);
                    }
                });
            }
        });
    }

    /**
     * 实体数据自 1.17 起放在与 region 平级的 entities/ 下，同一套文件名。
     * 旧世界（实体仍在 region 文件里）或该戳没有实体备份时返回 false，只回滚地形。
     */
    private boolean downloadEntities(RemoteBackupClient client, String root, String regionDir,
                                     String name, String stamp, File target) throws IOException {
        String entitiesDir = RollbackPaths.siblingDir(regionDir, "entities");
        if (RollbackPaths.isLatest(stamp)) {
            String path = RollbackPaths.latestPath(root, entitiesDir, name);
            if (client.stat(path) == null) {
                plugin.getLogger().warning("备份中没有最新版的实体数据，本次只回滚地形: "
                        + entitiesDir + "/" + name);
                return false;
            }
            client.download(path, target);
            return true;
        }
        String fileName = name + "." + stamp;
        for (RemoteEntry e : client.list(RollbackPaths.historyDir(root, entitiesDir))) {
            if (fileName.equals(e.getName())) {
                client.download(RollbackPaths.historyPath(root, entitiesDir, name, stamp),
                        target);
                return true;
            }
        }
        plugin.getLogger().warning("备份中没有 " + stamp + " 的实体数据，本次只回滚地形: "
                + entitiesDir + "/" + fileName);
        return false;
    }

    /** 阶段 B：主线程临界区。必须在主线程调用；完成后回调（仍在主线程），error 为 null 表示成功。 */
    public void apply(final World world, final int regionX, final int regionZ,
                      final Downloaded downloaded, final Callback<Void> callback) {
        if (!plugin.getServer().isPrimaryThread()) {
            throw new IllegalStateException("apply() 必须在主线程调用");
        }
        if (!inProgress.compareAndSet(false, true)) {
            callback.done(null, "已有回滚正在进行");
            return;
        }
        final File regionDir = resolveRegionDir(world);
        if (regionDir == null) {
            inProgress.set(false);
            callback.done(null, "找不到本地 region 目录，尝试过: " + regionDirs(world));
            return;
        }
        final File regionFile = new File(regionDir,
                RegionPaths.regionFileName(regionX, regionZ));
        if (!regionFile.isFile()) {
            inProgress.set(false);
            callback.done(null, "本地 region 文件不存在: " + regionFile);
            return;
        }
        final File entitiesFile = downloaded.entitiesTmp == null ? null
                : new File(new File(regionDir.getParentFile(), "entities"),
                        regionFile.getName());
        if (files.hasPendingMarker(regionFile)
                || (entitiesFile != null && files.hasPendingMarker(entitiesFile))) {
            inProgress.set(false);
            callback.done(null, "检测到未完成的回滚标记，请人工检查: "
                    + regionFile.getName() + ".rollback.pending");
            return;
        }

        evictPlayers(world, regionX, regionZ);
        unloadRegion(world, regionX, regionZ, 0, new Callback<Void>() {
            @Override
            public void done(Void ignored, String error) {
                String result = error;
                if (result == null) {
                    result = replace(world, regionFile, entitiesFile, downloaded);
                }
                inProgress.set(false);
                callback.done(null, result);
            }
        });
    }

    /**
     * 分 tick 卸载：单 tick 最多 UNLOADS_PER_TICK 个区块，避免主线程长时间阻塞。
     * 连续 MAX_UNLOAD_ROUNDS 轮仍有残留则失败。
     */
    private void unloadRegion(final World world, final int regionX, final int regionZ,
                              final int round, final Callback<Void> done) {
        if (round >= MAX_UNLOAD_ROUNDS) {
            done.done(null, "有区块无法卸载，已中止；文件未改动");
            return;
        }
        int baseX = regionX << 5;
        int baseZ = regionZ << 5;
        int unloaded = 0;
        boolean remaining = false;
        for (int dx = 0; dx < 32; dx++) {
            for (int dz = 0; dz < 32; dz++) {
                int cx = baseX + dx;
                int cz = baseZ + dz;
                if (!world.isChunkLoaded(cx, cz)) {
                    continue;
                }
                if (unloaded < UNLOADS_PER_TICK) {
                    world.unloadChunk(cx, cz, true);
                    unloaded++;
                } else {
                    remaining = true;
                }
            }
        }
        if (!remaining && unloaded == 0) {
            done.done(null, null);
            return;
        }
        plugin.getServer().getScheduler().runTask(plugin, new Runnable() {
            @Override
            public void run() {
                unloadRegion(world, regionX, regionZ, round + 1, done);
            }
        });
    }

    /**
     * region 和 entities 成对替换。任一写入失败则两者都从备份恢复，
     * 避免出现地形回到旧版本而实体留在新版本的不一致状态。
     */
    private String replace(World world, File regionFile, File entitiesFile,
                           Downloaded downloaded) {
        File regionBackup = null;
        File entitiesBackup = null;
        try {
            regionBackup = files.backupCopy(regionFile, world.getName());
            if (entitiesFile != null && entitiesFile.isFile()) {
                entitiesBackup = files.backupCopy(entitiesFile, world.getName());
            }
            files.markPending(regionFile);
            if (entitiesBackup != null) {
                files.markPending(entitiesFile);
            }
            try {
                files.overwriteInPlace(downloaded.regionTmp, regionFile);
                if (entitiesBackup != null) {
                    files.overwriteInPlace(downloaded.entitiesTmp, entitiesFile);
                }
            } catch (IOException writeError) {
                if (entitiesBackup != null) {
                    restore(entitiesBackup, entitiesFile);
                    files.clearPending(entitiesFile);
                }
                restore(regionBackup, regionFile);
                files.clearPending(regionFile);
                return "写入失败，已尝试从备份恢复: " + writeError.getMessage();
            }
            files.clearPending(regionFile);
            downloaded.regionTmp.delete();
            if (entitiesBackup != null) {
                files.clearPending(entitiesFile);
                downloaded.entitiesTmp.delete();
            }
            return null;
        } catch (Exception e) {
            if (entitiesBackup != null) {
                restore(entitiesBackup, entitiesFile);
                files.clearPending(entitiesFile);
            }
            if (regionBackup != null) {
                restore(regionBackup, regionFile);
                files.clearPending(regionFile);
            }
            return e.getMessage() == null ? e.toString() : e.getMessage();
        }
    }

    private void evictPlayers(World world, int regionX, int regionZ) {
        boolean kick = "kick".equalsIgnoreCase(
                AzureConfig.config.getRollbackKickMode());
        Location spawn = world.getSpawnLocation();
        for (Player p : new ArrayList<Player>(world.getPlayers())) {
            int rx = RegionPaths.regionOf(p.getLocation().getChunk().getX());
            int rz = RegionPaths.regionOf(p.getLocation().getChunk().getZ());
            if (rx != regionX || rz != regionZ) {
                continue;
            }
            if (kick) {
                p.kickPlayer("该区域正在回滚，请稍后重新登录");
            } else {
                p.teleport(spawn);
            }
        }
    }

    private void restore(File backup, File regionFile) {
        try {
            files.overwriteInPlace(backup, regionFile);
        } catch (IOException e) {
            plugin.getLogger().severe("回滚失败后无法恢复原文件 " + regionFile
                    + "，备份位于 " + backup + "，错误: " + e);
        }
    }

    private static String trimSlash(String s) {
        return RollbackPaths.trimSlashes(s);
    }

    /** 阶段 A 产物：已下载到临时目录的待替换文件。entitiesTmp 为 null 表示无实体备份。 */
    public static final class Downloaded {
        public final File regionTmp;
        public final File entitiesTmp;

        public Downloaded(File regionTmp, File entitiesTmp) {
            this.regionTmp = regionTmp;
            this.entitiesTmp = entitiesTmp;
        }
    }

    public interface Callback<T> {
        void done(T value, String error);
    }
}
