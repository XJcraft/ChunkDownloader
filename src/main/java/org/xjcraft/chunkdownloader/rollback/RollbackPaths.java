package org.xjcraft.chunkdownloader.rollback;

/**
 * 远端备份目录换算。
 *
 * 1.17+ 世界把地形和实体拆成平级目录：
 *   dimensions/minecraft/overworld/region/r.X.Z.mca
 *   dimensions/minecraft/overworld/entities/r.X.Z.mca
 * 备份脚本按同样的目录结构归档，历史版本在 _history/ 下镜像一份。
 */
public final class RollbackPaths {

    /**
     * 稳定路径上的“最新版”在版本清单里的标识。备份脚本每轮把有变化的文件
     * 上传到稳定路径、旧版降级进 _history/，所以稳定路径本身也是一份快照
     * （最近一次同步时上传的版本），只是文件名不带戳。
     */
    public static final String LATEST = "LATEST";

    private RollbackPaths() {
    }

    public static boolean isLatest(String stamp) {
        return LATEST.equals(stamp);
    }

    /** <root>/<dir>/<fileName>，即稳定路径（最新版）。 */
    public static String latestPath(String rollbackRoot, String dir, String fileName) {
        String root = trimSlashes(rollbackRoot);
        String d = trimSlashes(dir);
        return (root.isEmpty() ? "" : "/" + root)
                + (d.isEmpty() ? "" : "/" + d) + "/" + fileName;
    }

    /** 版本标识 -> 远端绝对路径；LATEST 走稳定路径，其余走 _history。 */
    public static String versionPath(String rollbackRoot, String dir,
                                     String fileName, String stamp) {
        if (isLatest(stamp)) {
            return latestPath(rollbackRoot, dir, fileName);
        }
        return historyPath(rollbackRoot, dir, fileName, stamp);
    }

    /** 由 region 目录推出平级目录，如 ".../overworld/region" -> ".../overworld/entities"。 */
    public static String siblingDir(String dir, String sibling) {
        int slash = dir.lastIndexOf('/');
        String parent = slash < 0 ? "" : dir.substring(0, slash + 1);
        return parent + sibling;
    }

    /** _history/<root>/<dir> */
    public static String historyDir(String rollbackRoot, String dir) {
        String root = trimSlashes(rollbackRoot);
        return (root.isEmpty() ? "" : "/" + root) + "/_history/" + trimSlashes(dir);
    }

    /** _history/<root>/<dir>/<fileName>.<stamp> */
    public static String historyPath(String rollbackRoot, String dir,
                                     String fileName, String stamp) {
        return historyDir(rollbackRoot, dir) + "/" + fileName + "." + stamp;
    }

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
}
