package org.xjcraft.chunkdownloader.config;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class ConfigDefaultsTest {

    @Test
    public void webDavDefaults() {
        WebDavConfig cfg = new WebDavConfig();
        assertEquals("/backup/mc-debian", cfg.getRoot());
        assertEquals("r.%x%.%y%.mca", cfg.getFname());
        assertEquals("", cfg.getBaseUrl());
        assertEquals("", cfg.getPublicBaseUrl());
        assertEquals("MainLand/dimensions/minecraft/overworld/region",
                cfg.getWorlds().get("MainLand"));
        assertEquals("MainLand_nether/dimensions/minecraft/the_nether/region",
                cfg.getWorlds().get("MainLand_nether"));
        assertEquals("MainLand_the_end/dimensions/minecraft/the_end/region",
                cfg.getWorlds().get("MainLand_the_end"));
    }

    @Test
    public void ftpDefaults() {
        FtpConfig cfg = new FtpConfig();
        assertEquals(21, cfg.getFtpPort());
        assertTrue(cfg.isFtpPassive());
        assertFalse(cfg.isFtpTrustAllCerts());
        assertEquals("MainLand/dimensions/minecraft/overworld/region",
                cfg.getRollbackWorlds().get("MainLand"));
    }

    @Test
    public void azureConfigDefaults() {
        AzureConfig cfg = new AzureConfig();
        assertEquals(AzureConfig.ShareMethod.ONEDRIVE, cfg.getShareMethod());
        assertEquals("WEBDAV", cfg.getRollbackBackend());
        assertEquals(AzureConfig.ShareMethod.WEBDAV,
                AzureConfig.ShareMethod.valueOf("WEBDAV"));
    }
}
