package org.xjcraft.chunkdownloader.webdav;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class WebDavPathsTest {

    @Test
    public void joinRootAndRelative() {
        assertEquals(
                "/backup/mc-debian/MainLand/dimensions/minecraft/overworld/region/r.0.0.mca",
                WebDavPaths.join("/backup/mc-debian",
                        "MainLand/dimensions/minecraft/overworld/region/r.0.0.mca"));
    }

    @Test
    public void joinToleratesSlashes() {
        assertEquals("/backup/mc-debian/MainLand/r.1.1.mca",
                WebDavPaths.join("/backup/mc-debian/", "/MainLand/r.1.1.mca"));
    }

    @Test
    public void joinWithEmptyRoot() {
        assertEquals("/MainLand/r.1.1.mca",
                WebDavPaths.join("", "MainLand/r.1.1.mca"));
    }

    @Test
    public void encodePathKeepsSimplePaths() {
        assertEquals("/backup/mc-debian/MainLand/r.0.0.mca",
                WebDavPaths.encodePath("/backup/mc-debian/MainLand/r.0.0.mca"));
    }

    @Test
    public void encodePathEncodesSpacesPerSegment() {
        assertEquals("/backup/my%20dir/a%20b.txt",
                WebDavPaths.encodePath("/backup/my dir/a b.txt"));
    }

    @Test
    public void encodePathEncodesUtf8() {
        assertEquals("/backup/%E4%B8%AD%E6%96%87.txt",
                WebDavPaths.encodePath("/backup/中文.txt"));
    }

    @Test
    public void publicUrlJoinsBaseAndRelative() {
        assertEquals(
                "http://example.com:12468/MainLand/dimensions/minecraft/overworld/region/r.0.0.mca",
                WebDavPaths.publicUrl("http://example.com:12468",
                        "MainLand/dimensions/minecraft/overworld/region/r.0.0.mca"));
    }

    @Test
    public void publicUrlToleratesSlashes() {
        assertEquals("http://example.com:12468/MainLand/r.1.1.mca",
                WebDavPaths.publicUrl("http://example.com:12468/", "/MainLand/r.1.1.mca"));
    }

    @Test
    public void encodePathEncodesEncodingTraps() {
        assertEquals("/backup/a%2Bb.txt", WebDavPaths.encodePath("/backup/a+b.txt"));
        assertEquals("/backup/100%25.txt", WebDavPaths.encodePath("/backup/100%.txt"));
        assertEquals("/backup/a%3Fb.txt", WebDavPaths.encodePath("/backup/a?b.txt"));
        assertEquals("/backup/a%23b.txt", WebDavPaths.encodePath("/backup/a#b.txt"));
    }

    @Test
    public void encodePathNullReturnsEmpty() {
        assertEquals("", WebDavPaths.encodePath(null));
    }

    @Test
    public void publicUrlEncodesRelativePath() {
        assertEquals("http://example.com:12468/MainLand/my%20dir/r.0.0.mca",
                WebDavPaths.publicUrl("http://example.com:12468", "MainLand/my dir/r.0.0.mca"));
    }

    @Test
    public void publicUrlHistoryPath() {
        assertEquals("http://example.com:12468/_history/MainLand/region/r.1.1.mca.20261018-2000",
                WebDavPaths.publicUrl("http://example.com:12468",
                        "_history/MainLand/region/r.1.1.mca.20261018-2000"));
    }
}
