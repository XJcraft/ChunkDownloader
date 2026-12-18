package org.xjcraft.chunkdownloader.rollback;

public enum RollbackBackend {
    WEBDAV, FTPS;

    public static RollbackBackend from(String value) {
        if (value != null && "FTPS".equalsIgnoreCase(value.trim())) {
            return FTPS;
        }
        return WEBDAV;
    }
}
