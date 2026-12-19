package org.xjcraft.chunkdownloader.rollback;

import java.util.ArrayList;
import java.util.List;

/**
 * 把“稳定路径上的最新版 + _history 里的历史版本”合并成回滚清单。纯函数。
 */
public final class RollbackVersions {

    private RollbackVersions() {
    }

    /**
     * @param regionFileName 目标 region 文件名，如 r.0.0.mca
     * @param latest         稳定路径上的文件；不存在（404）时传 null
     * @param historyEntries _history/<dir> 下的条目（可含目录、其他 region、partial）
     * @return 最新版（若有）排第一，其后为按戳倒序的历史版本
     */
    public static List<RollbackVersion> collect(String regionFileName, RemoteEntry latest,
                                                List<RemoteEntry> historyEntries) {
        List<RollbackVersion> result = new ArrayList<RollbackVersion>();
        if (latest != null) {
            result.add(new RollbackVersion(RollbackPaths.LATEST, latest.getModify()));
        }
        List<String> stamps = new ArrayList<String>();
        if (historyEntries != null) {
            for (RemoteEntry e : historyEntries) {
                String stamp = RegionPaths.versionStamp(regionFileName, e.getName());
                if (stamp != null) {
                    stamps.add(stamp);
                }
            }
        }
        for (String stamp : FtpListing.sortStampsDescending(
                stamps.toArray(new String[0]))) {
            result.add(new RollbackVersion(stamp, null));
        }
        return result;
    }
}
