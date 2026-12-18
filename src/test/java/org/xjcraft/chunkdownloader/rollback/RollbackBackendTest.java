package org.xjcraft.chunkdownloader.rollback;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class RollbackBackendTest {

    @Test
    public void nullOrEmptyDefaultsToWebDav() {
        assertEquals(RollbackBackend.WEBDAV, RollbackBackend.from(null));
        assertEquals(RollbackBackend.WEBDAV, RollbackBackend.from(""));
        assertEquals(RollbackBackend.WEBDAV, RollbackBackend.from("   "));
    }

    @Test
    public void ftpsIsCaseInsensitive() {
        assertEquals(RollbackBackend.FTPS, RollbackBackend.from("FTPS"));
        assertEquals(RollbackBackend.FTPS, RollbackBackend.from("ftps"));
        assertEquals(RollbackBackend.FTPS, RollbackBackend.from(" Ftps "));
    }

    @Test
    public void webdavAndUnknownMapToWebDav() {
        assertEquals(RollbackBackend.WEBDAV, RollbackBackend.from("WEBDAV"));
        assertEquals(RollbackBackend.WEBDAV, RollbackBackend.from("webdav"));
        assertEquals(RollbackBackend.WEBDAV, RollbackBackend.from("s3"));
    }
}
