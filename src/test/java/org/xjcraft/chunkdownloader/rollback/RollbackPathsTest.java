package org.xjcraft.chunkdownloader.rollback;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class RollbackPathsTest {

    @Test
    public void siblingDirSwapsLastSegment() {
        assertEquals("MainLand/dimensions/minecraft/overworld/entities",
                RollbackPaths.siblingDir(
                        "MainLand/dimensions/minecraft/overworld/region", "entities"));
    }

    @Test
    public void siblingDirWithoutSlashKeepsSiblingOnly() {
        assertEquals("entities", RollbackPaths.siblingDir("region", "entities"));
    }

    @Test
    public void siblingDirForLegacyLayout() {
        assertEquals("MainLand_nether/DIM-1/entities",
                RollbackPaths.siblingDir("MainLand_nether/DIM-1/region", "entities"));
    }

    @Test
    public void historyDirTrimsSlashes() {
        assertEquals("/backup/mc-debian/_history/MainLand/region",
                RollbackPaths.historyDir("/backup/mc-debian/", "/MainLand/region/"));
        assertEquals("/backup/mc-debian/_history/MainLand/region",
                RollbackPaths.historyDir("backup/mc-debian", "MainLand/region"));
    }

    @Test
    public void historyPathAppendsFileAndStamp() {
        assertEquals("/backup/mc-debian/_history/MainLand/region/r.1.2.mca.20261018-2000",
                RollbackPaths.historyPath("/backup/mc-debian", "MainLand/region",
                        "r.1.2.mca", "20261018-2000"));
    }

    @Test
    public void historyDirWithEmptyRoot() {
        assertEquals("/_history/MainLand/region",
                RollbackPaths.historyDir("", "MainLand/region"));
    }

    @Test
    public void latestPathIsStablePathWithoutStamp() {
        assertEquals("/backup/mc-debian/MainLand/region/r.0.0.mca",
                RollbackPaths.latestPath("/backup/mc-debian/", "/MainLand/region/", "r.0.0.mca"));
        assertEquals("/MainLand/region/r.0.0.mca",
                RollbackPaths.latestPath("", "MainLand/region", "r.0.0.mca"));
    }

    @Test
    public void versionPathDispatchesLatestAndHistory() {
        assertEquals("/backup/mc-debian/MainLand/region/r.0.0.mca",
                RollbackPaths.versionPath("/backup/mc-debian", "MainLand/region",
                        "r.0.0.mca", RollbackPaths.LATEST));
        assertEquals("/backup/mc-debian/_history/MainLand/region/r.0.0.mca.20261018-2000",
                RollbackPaths.versionPath("/backup/mc-debian", "MainLand/region",
                        "r.0.0.mca", "20261018-2000"));
    }

    @Test
    public void isLatestOnlyMatchesSentinel() {
        assertEquals(true, RollbackPaths.isLatest(RollbackPaths.LATEST));
        assertEquals(false, RollbackPaths.isLatest("20261018-2000"));
        assertEquals(false, RollbackPaths.isLatest(null));
    }
}
