package org.xjcraft.chunkdownloader;

import org.bukkit.Chunk;
import org.bukkit.World;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.xjcraft.annotation.RCommand;
import org.xjcraft.api.CommonCommandExecutor;
import org.xjcraft.chunkdownloader.config.AzureConfig;
import org.xjcraft.chunkdownloader.config.HttpConfig;
import org.xjcraft.chunkdownloader.config.WebDavConfig;
import org.xjcraft.chunkdownloader.rollback.FtpListing;
import org.xjcraft.chunkdownloader.rollback.RegionPaths;
import org.xjcraft.chunkdownloader.rollback.RollbackPaths;
import org.xjcraft.chunkdownloader.rollback.RollbackService;
import org.xjcraft.chunkdownloader.rollback.RollbackTokenStore;
import org.xjcraft.chunkdownloader.rollback.RollbackVersion;
import org.xjcraft.chunkdownloader.webdav.DavEntry;
import org.xjcraft.chunkdownloader.webdav.WebDavClient;
import org.xjcraft.chunkdownloader.webdav.WebDavPaths;
import org.xjcraft.utils.StringUtil;

import java.io.IOException;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

public class CDCommand implements CommonCommandExecutor {
    private final ChunkDownloader plugin;
    private final RollbackService rollbackService;

    public CDCommand(ChunkDownloader plugin, RollbackService rollbackService) {
        this.plugin = plugin;
        this.rollbackService = rollbackService;
    }

    @RCommand(value = "my", desc = "获取我所在区块", sender = RCommand.Sender.PLAYER)
    public void get(CommandSender player) {
        Chunk chunk = ((Player) player).getLocation().getChunk();
        HashMap<String, String> placeholder = new HashMap<String, String>() {{
            put("x", (chunk.getX() >> 5) + "");
            put("y", (chunk.getZ() >> 5) + "");
        }};
        String worldName = chunk.getWorld().getName();

        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, new Runnable() {
            @Override
            public void run() {
                if (AzureConfig.config.getShareMethod() == AzureConfig.ShareMethod.WEBDAV) {
                    sendWebDavShare(player, worldName, placeholder);
                    return;
                }
                if (AzureConfig.config.getShareMethod() == AzureConfig.ShareMethod.HTTP) {
                    String fname = StringUtil.applyPlaceHolder(HttpConfig.config.getFname(), placeholder);
                    String p = HttpConfig.config.getWorlds().getOrDefault(worldName, worldName);
                    String path = String.format(p, fname);
                    System.out.println("get url for: " + path);

                    String url = HttpUtil.buildUrl(path);
                    plugin.getServer().getScheduler().runTask(plugin, () ->
                            plugin.getServer().dispatchCommand(plugin.getServer().getConsoleSender(),
                                    String.format("tellraw %s [\"\",{\"text\":\"点此下载我所在的区块\",\"color\":\"blue\",\"bold\":false,\"underlined\":true,\"click_event\":{\"action\":\"open_url\",\"url\":\"%s\"}}]",
                                            player.getName(), url))
                    );
                    return;
                }

                String fname = StringUtil.applyPlaceHolder(AzureConfig.config.getFname(), placeholder);
                String p = AzureConfig.config.getWorlds().getOrDefault(worldName, worldName);
                final String path = String.format(p, fname);
                System.out.println("get url for: " + path);

                plugin.getServer().getScheduler().runTask(plugin, () ->
                        plugin.getServer().dispatchCommand(plugin.getServer().getConsoleSender(),
                                String.format("tellraw %s [\"\",{\"text\":\"正在查询文件：%s\",\"color\":\"white\"}]",
                                        player.getName(), fname)));

                if (AzureConfig.config.getShareMethod() == AzureConfig.ShareMethod.FTP) {
                    String url = FtpUtil.buildUrl(path);
                    plugin.getServer().getScheduler().runTask(plugin, () ->
                        plugin.getServer().dispatchCommand(plugin.getServer().getConsoleSender(),
                                String.format("tellraw %s [\"\",{\"text\":\"点此复制FTP下载地址\",\"color\":\"green\",\"bold\":false,\"underlined\":true,\"click_event\":{\"action\":\"copy_to_clipboard\",\"value\":\"%s\"}}]",
                                        player.getName(), url))
                    );
                    return;
                }

                String url = OneDriveUtil.getFileDownloadUrl(path);
                plugin.getServer().getScheduler().runTask(plugin, () -> {
                    plugin.getServer().dispatchCommand(plugin.getServer().getConsoleSender(),
                            String.format("tellraw %s [\"\",{\"text\":\"点此下载我所在的区块\",\"color\":\"blue\",\"bold\":false,\"underlined\":true,\"click_event\":{\"action\":\"open_url\",\"url\":\"%s\"}}]",
                                    player.getName(), url));

                });
                List<OneDriveUtil.VersionUrl> downloadUrls = OneDriveUtil.getFileVersionDownloadUrls(path);
                plugin.getServer().getScheduler().runTask(plugin, () -> {
                    plugin.getServer().dispatchCommand(plugin.getServer().getConsoleSender(),
                            String.format("tellraw %s [\"\",{\"text\":\"历史记录\",\"color\":\"dark_gray\",\"bold\":true}]",
                                    player.getName()));
                    for (OneDriveUtil.VersionUrl pair : downloadUrls) {
                        String time = pair.getTime();
                        String version = pair.getUrl();
                        plugin.getServer().dispatchCommand(plugin.getServer().getConsoleSender(),
                                String.format("tellraw %s [\"\",{\"text\":\"%s\",\"color\":\"blue\",\"bold\":false,\"underlined\":true,\"click_event\":{\"action\":\"open_url\",\"url\":\"%s\"}}]",
                                        player.getName(),time, version));
                    }
                });
            }
        });
    }

    @RCommand(value = "rollback", desc = "热回滚当前位置所在 region（OP）",
            sender = RCommand.Sender.PLAYER, permisson = "chunk.rollback",
            defaultUser = RCommand.Permisson.OP)
    public void rollbackHere(CommandSender sender) {
        Player player = (Player) sender;
        World world = player.getWorld();
        int regionX = RegionPaths.regionOf(player.getLocation().getChunk().getX());
        int regionZ = RegionPaths.regionOf(player.getLocation().getChunk().getZ());
        listFor(sender, player.getUniqueId().toString(), world, regionX, regionZ);
    }

    @RCommand(value = "rollback", desc = "热回滚指定 region（控制台/OP）",
            permisson = "chunk.rollback",
            defaultUser = RCommand.Permisson.OP)
    public void rollbackAt(CommandSender sender, String worldName, Integer regionX, Integer regionZ) {
        World world = plugin.getServer().getWorld(worldName);
        if (world == null) {
            sender.sendMessage("世界不存在: " + worldName);
            return;
        }
        String owner = sender instanceof Player
                ? ((Player) sender).getUniqueId().toString() : "CONSOLE";
        listFor(sender, owner, world, regionX, regionZ);
    }

    private void listFor(final CommandSender sender, final String owner,
                         final World world, final int regionX, final int regionZ) {
        sender.sendMessage("正在查询历史版本: " + world.getName()
                + " region " + regionX + "," + regionZ);
        rollbackService.listVersions(owner, world.getName(), regionX, regionZ,
                new RollbackService.Callback<List<RollbackVersion>>() {
                    @Override
                    public void done(List<RollbackVersion> versions, String error) {
                        if (error != null) {
                            sender.sendMessage("查询失败: " + error);
                            return;
                        }
                        if (versions.isEmpty()) {
                            sender.sendMessage("该 region 没有可回滚的历史版本");
                            return;
                        }
                        List<String> ids = new ArrayList<String>();
                        for (RollbackVersion v : versions) {
                            ids.add(v.getId());
                        }
                        RollbackTokenStore.Entry entry = rollbackService.tokens().create(
                                owner, world.getName(), regionX, regionZ,
                                RegionPaths.regionFileName(regionX, regionZ), ids,
                                System.currentTimeMillis() / 1000);
                        int i = 0;
                        for (RollbackVersion version : versions) {
                            // 确认命令必须是 2 个参数，才能命中 rollback@2；
                            // 若写成 "/cd rollback confirm <token> <index>" 会变成 3 个参数，
                            // 被 rollbackAt 抢走。
                            final String cmd = String.format(
                                    "/cd rollback %s %d", entry.getToken(), i);
                            outputVersionLine(sender, i,
                                    version.label(ZoneId.systemDefault()), cmd);
                            i++;
                        }
                    }
                });
    }

    @RCommand(value = "rollback", desc = "确认回滚 <token> <序号>",
            permisson = "chunk.rollback",
            defaultUser = RCommand.Permisson.OP)
    public void rollbackConfirm(CommandSender sender, String token, Integer index) {
        final String owner = sender instanceof Player
                ? ((Player) sender).getUniqueId().toString() : "CONSOLE";
        RollbackTokenStore.Entry entry = rollbackService.tokens().take(
                token, owner, System.currentTimeMillis() / 1000, index);
        if (entry == null) {
            sender.sendMessage("token 无效、已过期或序号越界");
            return;
        }
        final String stamp = entry.stampAt(index);
        World world = plugin.getServer().getWorld(entry.getWorld());
        if (world == null) {
            sender.sendMessage("世界不存在: " + entry.getWorld());
            return;
        }
        sender.sendMessage("正在下载版本 " + prettyStamp(stamp) + " ...");
        final World targetWorld = world;
        final int regionX = entry.getRegionX();
        final int regionZ = entry.getRegionZ();
        final CommandSender initiator = sender;
        rollbackService.download(entry, stamp, new RollbackService.Callback<RollbackService.Downloaded>() {
            @Override
            public void done(RollbackService.Downloaded downloaded, String error) {
                if (error != null) {
                    initiator.sendMessage("下载失败: " + error);
                    return;
                }
                rollbackService.apply(targetWorld, regionX, regionZ, downloaded,
                        new RollbackService.Callback<Void>() {
                            @Override
                            public void done(Void ignored, String applyError) {
                                if (applyError != null) {
                                    initiator.sendMessage("回滚失败: " + applyError);
                                    plugin.getLogger().warning("回滚失败: " + applyError);
                                } else {
                                    String what = downloaded.entitiesTmp != null
                                            ? "地形+实体" : "仅地形（无该戳实体备份）";
                                    initiator.sendMessage("回滚完成(" + what + "): "
                                            + targetWorld.getName()
                                            + " region " + regionX + "," + regionZ
                                            + " -> " + prettyStamp(stamp));
                                    plugin.getLogger().info("热回滚完成: " + targetWorld.getName()
                                            + " region " + regionX + "," + regionZ
                                            + " -> " + stamp + " (" + what + ")");
                                }
                            }
                        });
            }
        });
    }

    private void outputVersionLine(CommandSender sender, int index,
                                   String stamp, String command) {
        if (sender instanceof Player) {
            // 版本时间戳与 token 都只含数字/字母/连字符，可安全嵌入 JSON
            plugin.getServer().dispatchCommand(plugin.getServer().getConsoleSender(),
                    String.format(
                            "tellraw %s [\"\",{\"text\":\"[%d] %s\",\"color\":\"blue\",\"underlined\":true,\"click_event\":{\"action\":\"run_command\",\"value\":\"%s\"}}]",
                            sender.getName(), index, stamp, command));
        } else {
            sender.sendMessage("[" + index + "] " + stamp + "  (" + command + ")");
        }
    }

    /**
     * WebDAV 分享：PROPFIND 探测最新版是否存在，存在则发公开下载链接与历史版本链接。
     * 在异步线程调用；tellraw 由 tellRaw() 切回主线程。
     */
    private void sendWebDavShare(final CommandSender player, final String worldName,
                                 final HashMap<String, String> placeholder) {
        final WebDavConfig cfg = WebDavConfig.config;
        final String fname = StringUtil.applyPlaceHolder(cfg.getFname(), placeholder);
        final String dir = RollbackPaths.trimSlashes(
                cfg.getWorlds().getOrDefault(worldName, worldName));
        final String relativePath = dir + "/" + fname;

        WebDavClient client = new WebDavClient(cfg);
        if (!client.isConfigured()) {
            tellRaw(player, jsonText("WebDAV 未配置", "red"));
            return;
        }
        DavEntry latest;
        try {
            latest = client.stat(WebDavPaths.join(cfg.getRoot(), relativePath));
        } catch (IOException | RuntimeException e) {
            plugin.getLogger().warning("WebDAV 查询失败: " + e.getMessage());
            tellRaw(player, jsonText("查询失败: " + e.getMessage(), "red"));
            return;
        }
        if (latest == null) {
            tellRaw(player, jsonText("该区块尚未备份（文件不存在）", "yellow"));
            return;
        }
        tellRaw(player, linkJson("点此下载我所在的区块",
                WebDavPaths.publicUrl(cfg.getPublicBaseUrl(), relativePath), "blue"));

        List<String> stamps;
        try {
            List<String> found = new ArrayList<String>();
            for (DavEntry e : client.list(RollbackPaths.historyDir(cfg.getRoot(), dir))) {
                if (e.isCollection()) {
                    continue;
                }
                String stamp = RegionPaths.versionStamp(fname, e.getName());
                if (stamp != null) {
                    found.add(stamp);
                }
            }
            stamps = FtpListing.sortStampsDescending(found.toArray(new String[0]));
        } catch (IOException | RuntimeException e) {
            plugin.getLogger().warning("WebDAV 历史版本查询失败: " + e.getMessage());
            tellRaw(player, jsonText("历史版本查询失败: " + e.getMessage(), "red"));
            return;
        }
        if (stamps.isEmpty()) {
            return;
        }
        tellRaw(player, "{\"text\":\"历史记录\",\"color\":\"dark_gray\",\"bold\":true}");
        for (String stamp : stamps) {
            String url = WebDavPaths.publicUrl(cfg.getPublicBaseUrl(),
                    "_history/" + dir + "/" + fname + "." + stamp);
            tellRaw(player, linkJson(prettyStamp(stamp), url, "blue"));
        }
    }

    private void tellRaw(final CommandSender player, final String textJson) {
        plugin.getServer().getScheduler().runTask(plugin, () ->
                plugin.getServer().dispatchCommand(
                        plugin.getServer().getConsoleSender(),
                        String.format("tellraw %s [\"\",%s]", player.getName(), textJson)));
    }

    private static String jsonText(String text, String color) {
        return "{\"text\":\"" + escapeJson(text) + "\",\"color\":\"" + color + "\"}";
    }

    private static String linkJson(String text, String url, String color) {
        return "{\"text\":\"" + escapeJson(text) + "\",\"color\":\"" + color
                + "\",\"bold\":false,\"underlined\":true,\"click_event\":"
                + "{\"action\":\"open_url\",\"url\":\"" + escapeJson(url) + "\"}}";
    }

    private static String escapeJson(String s) {
        if (s == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '\\':
                    sb.append("\\\\");
                    break;
                case '"':
                    sb.append("\\\"");
                    break;
                case '\n':
                    sb.append("\\n");
                    break;
                case '\r':
                    sb.append("\\r");
                    break;
                case '\t':
                    sb.append("\\t");
                    break;
                default:
                    if (c < 0x20) {
                        sb.append(String.format("\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
            }
        }
        return sb.toString();
    }

    private static String prettyStamp(String stamp) {
        return RollbackVersion.prettyStamp(stamp);
    }
}
