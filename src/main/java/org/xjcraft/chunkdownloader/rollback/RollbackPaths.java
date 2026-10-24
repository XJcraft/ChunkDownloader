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

    private RollbackPaths() {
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
