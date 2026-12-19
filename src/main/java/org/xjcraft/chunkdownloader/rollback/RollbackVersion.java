package org.xjcraft.chunkdownloader.rollback;

import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;

/**
 * 回滚清单里的一项：历史版本（id 为 YYYYMMDD-HHMM）或最新版（id 为 {@link RollbackPaths#LATEST}）。
 */
public final class RollbackVersion {

    private final String id;
    /** 仅最新版有：远端稳定文件的修改时间（毫秒），可能为 null。 */
    private final Long modifyMillis;

    public RollbackVersion(String id, Long modifyMillis) {
        this.id = id;
        this.modifyMillis = modifyMillis;
    }

    public String getId() {
        return id;
    }

    public Long getModifyMillis() {
        return modifyMillis;
    }

    public boolean isLatest() {
        return RollbackPaths.isLatest(id);
    }

    /** 玩家的版本列表里显示的文字。 */
    public String label(ZoneId zone) {
        if (!isLatest()) {
            return prettyStamp(id);
        }
        if (modifyMillis == null) {
            return "最新备份";
        }
        ZonedDateTime t = Instant.ofEpochMilli(modifyMillis).atZone(zone);
        return String.format("最新备份 (同步于 %04d-%02d-%02d %02d:%02d)",
                t.getYear(), t.getMonthValue(), t.getDayOfMonth(),
                t.getHour(), t.getMinute());
    }

    /** 20261018-2000 -> 2026-10-18 20:00；LATEST -> 最新备份；其他原样返回。 */
    public static String prettyStamp(String stamp) {
        if (RollbackPaths.isLatest(stamp)) {
            return "最新备份";
        }
        if (stamp == null || stamp.length() != 13 || stamp.charAt(8) != '-') {
            return String.valueOf(stamp);
        }
        return stamp.substring(0, 4) + "-" + stamp.substring(4, 6) + "-"
                + stamp.substring(6, 8) + " " + stamp.substring(9, 11) + ":"
                + stamp.substring(11, 13);
    }
}
