package org.xjcraft.chunkdownloader;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.xjcraft.chunkdownloader.config.FtpConfig;

import static org.junit.Assert.assertEquals;

public class FtpUtilTest {

    private FtpConfig original;

    @Before
    public void setUp() {
        original = FtpConfig.config;
        FtpConfig cfg = new FtpConfig();
        cfg.setFtpHost("ftp.example.com");
        cfg.setFtpPort(21);
        cfg.setFtpUser("reader");
        cfg.setFtpPassword("pass123");
        cfg.setFtpRoot("");
        FtpConfig.config = cfg;
    }

    @After
    public void tearDown() {
        FtpConfig.config = original;
    }

    @Test
    public void basicPath() {
        assertEquals(
            "ftp://reader:pass123@ftp.example.com:21/map/MainLand/region/r.8.-6.mca",
            FtpUtil.buildUrl("map/MainLand/region/r.8.-6.mca")
        );
    }

    @Test
    public void leadingSlashInRelativePath() {
        assertEquals(
            "ftp://reader:pass123@ftp.example.com:21/map/MainLand/region/r.8.-6.mca",
            FtpUtil.buildUrl("/map/MainLand/region/r.8.-6.mca")
        );
    }

    @Test
    public void ftpRootNonEmpty() {
        FtpConfig.config.setFtpRoot("mapdata/");
        assertEquals(
            "ftp://reader:pass123@ftp.example.com:21/mapdata/map/MainLand/region/r.8.-6.mca",
            FtpUtil.buildUrl("map/MainLand/region/r.8.-6.mca")
        );
    }

    @Test
    public void specialCharsInPassword() {
        FtpConfig.config.setFtpPassword("p@ss:w/ord");
        assertEquals(
            "ftp://reader:p%40ss%3Aw%2Ford@ftp.example.com:21/map/r.1.1.mca",
            FtpUtil.buildUrl("map/r.1.1.mca")
        );
    }

    @Test
    public void nonDefaultPort() {
        FtpConfig.config.setFtpPort(2121);
        assertEquals(
            "ftp://reader:pass123@ftp.example.com:2121/map/r.1.1.mca",
            FtpUtil.buildUrl("map/r.1.1.mca")
        );
    }

    @Test
    public void spaceInPasswordBecomesPercent20() {
        FtpConfig.config.setFtpPassword("pa ss");
        assertEquals(
            "ftp://reader:pa%20ss@ftp.example.com:21/map/r.1.1.mca",
            FtpUtil.buildUrl("map/r.1.1.mca")
        );
    }
}
