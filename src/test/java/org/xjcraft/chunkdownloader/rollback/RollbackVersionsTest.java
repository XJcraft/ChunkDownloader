package org.xjcraft.chunkdownloader.rollback;

import org.junit.Test;

import java.time.ZoneId;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class RollbackVersionsTest {

    @Test
    public void latestComesFirstThenHistoryDescending() {
        RemoteEntry latest = new RemoteEntry("r.0.0.mca", 900L, 1797668395000L);
        List<RemoteEntry> history = Arrays.asList(
                new RemoteEntry("r.0.0.mca.20261217-0500", 800L, 1L),
                new RemoteEntry("r.0.0.mca.20261218-0018", 850L, 2L),
                new RemoteEntry("r.0.1.mca.20261219-0000", 860L, 3L),
                new RemoteEntry("r.0.0.mca.20261218-0018.partial", 10L, 4L));

        List<RollbackVersion> versions =
                RollbackVersions.collect("r.0.0.mca", latest, history);

        assertEquals(3, versions.size());
        assertTrue(versions.get(0).isLatest());
        assertEquals(1797668395000L, versions.get(0).getModifyMillis().longValue());
        assertEquals("20261218-0018", versions.get(1).getId());
        assertEquals("20261217-0500", versions.get(2).getId());
        assertFalse(versions.get(1).isLatest());
    }

    @Test
    public void withoutLatestOnlyHistoryIsListed() {
        List<RollbackVersion> versions = RollbackVersions.collect("r.0.0.mca", null,
                Arrays.asList(new RemoteEntry("r.0.0.mca.20261218-0018", 850L, null)));
        assertEquals(1, versions.size());
        assertEquals("20261218-0018", versions.get(0).getId());
    }

    @Test
    public void emptyWhenNeitherLatestNorHistory() {
        List<RollbackVersion> versions =
                RollbackVersions.collect("r.0.0.mca", null, Arrays.asList());
        assertTrue(versions.isEmpty());
    }

    @Test
    public void latestLabelIncludesFormattedSyncTime() {
        // 2026-12-19 16:19:55 HKT = 2026-12-19 08:19:55 UTC
        long millis = 1797668395000L;
        RollbackVersion latest = new RollbackVersion(RollbackPaths.LATEST, millis);
        assertEquals("最新备份 (同步于 2026-12-19 16:19)",
                latest.label(ZoneId.of("Asia/Shanghai")));
    }

    @Test
    public void latestLabelWithoutModifyTime() {
        RollbackVersion latest = new RollbackVersion(RollbackPaths.LATEST, null);
        assertEquals("最新备份", latest.label(ZoneId.of("Asia/Shanghai")));
    }

    @Test
    public void historyLabelUsesPrettyStamp() {
        RollbackVersion history = new RollbackVersion("20261218-0018", null);
        assertEquals("2026-12-18 00:18", history.label(ZoneId.of("Asia/Shanghai")));
    }
}
