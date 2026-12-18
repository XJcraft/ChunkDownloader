package org.xjcraft.chunkdownloader.webdav;

import org.junit.Test;

import java.io.IOException;
import java.time.Instant;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class DavListingTest {

    private static final String SAMPLE =
            "<?xml version=\"1.0\" encoding=\"utf-8\" ?>\n"
            + "<D:multistatus xmlns:D=\"DAV:\">\n"
            + "<D:response>\n"
            + "<D:href>/backup/.probe/</D:href>\n"
            + "<D:propstat><D:prop>\n"
            + "<D:displayname>.probe</D:displayname>\n"
            + "<D:getlastmodified>Thu, 17 Dec 2026 16:08:07 GMT</D:getlastmodified>\n"
            + "<D:resourcetype><D:collection/></D:resourcetype>\n"
            + "</D:prop><D:status>HTTP/1.1 200 OK</D:status></D:propstat>\n"
            + "</D:response>\n"
            + "<D:response>\n"
            + "<D:href>/backup/.probe/r.0.0.mca.20261019-0400</D:href>\n"
            + "<D:propstat><D:prop>\n"
            + "<D:displayname>r.0.0.mca.20261019-0400</D:displayname>\n"
            + "<D:getcontentlength>1</D:getcontentlength>\n"
            + "<D:getlastmodified>Thu, 17 Dec 2026 16:08:07 GMT</D:getlastmodified>\n"
            + "<D:resourcetype/>\n"
            + "</D:prop><D:status>HTTP/1.1 200 OK</D:status></D:propstat>\n"
            + "</D:response>\n"
            + "<D:response>\n"
            + "<D:href>/backup/.probe/with%20space.txt</D:href>\n"
            + "<D:propstat><D:prop><D:resourcetype/></D:prop>\n"
            + "<D:status>HTTP/1.1 200 OK</D:status></D:propstat>\n"
            + "</D:response>\n"
            + "</D:multistatus>";

    @Test
    public void parsesCollectionAndFiles() throws IOException {
        List<DavEntry> entries = DavListing.parsePropfind(SAMPLE);
        assertEquals(3, entries.size());

        DavEntry dir = entries.get(0);
        assertTrue(dir.isCollection());
        assertEquals(".probe", dir.getName());
        assertEquals(Long.valueOf(Instant.parse("2026-12-17T16:08:07Z").toEpochMilli()),
                dir.getModify());

        DavEntry file = entries.get(1);
        assertFalse(file.isCollection());
        assertEquals("r.0.0.mca.20261019-0400", file.getName());
        assertEquals(1L, file.getSize());
        assertEquals("/backup/.probe/r.0.0.mca.20261019-0400", file.getHref());
    }

    @Test
    public void decodesPercentEncodedHrefAndToleratesMissingProps() throws IOException {
        List<DavEntry> entries = DavListing.parsePropfind(SAMPLE);
        DavEntry spaced = entries.get(2);
        assertEquals("with space.txt", spaced.getName());
        assertEquals(0L, spaced.getSize());
        assertNull(spaced.getModify());
    }

    @Test(expected = IOException.class)
    public void malformedXmlThrows() throws IOException {
        DavListing.parsePropfind("<not-xml");
    }

    @Test
    public void emptyMultistatusYieldsEmptyList() throws IOException {
        assertTrue(DavListing.parsePropfind(
                "<D:multistatus xmlns:D=\"DAV:\"/>").isEmpty());
    }

    @Test
    public void invalidSizeAndDateFallBackToDefaults() throws IOException {
        String xml = "<D:multistatus xmlns:D=\"DAV:\">"
                + "<D:response><D:href>/a.txt</D:href>"
                + "<D:propstat><D:prop>"
                + "<D:getcontentlength>not-a-number</D:getcontentlength>"
                + "<D:getlastmodified>not-a-date</D:getlastmodified>"
                + "<D:resourcetype/>"
                + "</D:prop></D:propstat></D:response>"
                + "</D:multistatus>";
        List<DavEntry> entries = DavListing.parsePropfind(xml);
        assertEquals(1, entries.size());
        assertEquals("a.txt", entries.get(0).getName());
        assertEquals(0L, entries.get(0).getSize());
        assertNull(entries.get(0).getModify());
    }

    @Test(expected = IOException.class)
    public void doctypeIsRejected() throws IOException {
        DavListing.parsePropfind(
                "<!DOCTYPE x [<!ENTITY e SYSTEM \"file:///etc/passwd\">]>"
                + "<D:multistatus xmlns:D=\"DAV:\">&e;</D:multistatus>");
    }

    @Test
    public void ignoresFailedPropstatBeforeSuccessfulOne() throws IOException {
        String xml = "<D:multistatus xmlns:D=\"DAV:\">"
                + "<D:response><D:href>/backup/a.mca</D:href>"
                + "<D:propstat><D:prop>"
                + "<D:getcontentlength/><D:getlastmodified/>"
                + "</D:prop><D:status>HTTP/1.1 404 Not Found</D:status></D:propstat>"
                + "<D:propstat><D:prop>"
                + "<D:getcontentlength>42</D:getcontentlength>"
                + "<D:getlastmodified>Thu, 17 Dec 2026 16:08:07 GMT</D:getlastmodified>"
                + "<D:resourcetype/>"
                + "</D:prop><D:status>HTTP/1.1 200 OK</D:status></D:propstat>"
                + "</D:response></D:multistatus>";
        List<DavEntry> entries = DavListing.parsePropfind(xml);
        assertEquals(1, entries.size());
        DavEntry entry = entries.get(0);
        assertEquals(42L, entry.getSize());
        assertEquals(Long.valueOf(Instant.parse("2026-12-17T16:08:07Z").toEpochMilli()),
                entry.getModify());
    }

    @Test
    public void ignoresNestedElementsOutsideProp() throws IOException {
        String xml = "<D:multistatus xmlns:D=\"DAV:\">"
                + "<D:response><D:href>/backup/a.mca</D:href>"
                + "<D:lockdiscovery><D:activelock>"
                + "<D:getcontentlength>999</D:getcontentlength>"
                + "<D:getlastmodified>Thu, 17 Dec 2026 16:08:07 GMT</D:getlastmodified>"
                + "</D:activelock></D:lockdiscovery>"
                + "<D:propstat><D:prop><D:resourcetype/></D:prop>"
                + "<D:status>HTTP/1.1 200 OK</D:status></D:propstat>"
                + "</D:response></D:multistatus>";
        List<DavEntry> entries = DavListing.parsePropfind(xml);
        assertEquals(1, entries.size());
        assertEquals(0L, entries.get(0).getSize());
        assertNull(entries.get(0).getModify());
    }

    @Test
    public void decodesAbsoluteUrlAndUtf8Hrefs() throws IOException {
        String xml = "<D:multistatus xmlns:D=\"DAV:\">"
                + "<D:response><D:href>http://host/backup/a%20b.txt</D:href>"
                + "<D:propstat><D:prop><D:resourcetype/></D:prop>"
                + "<D:status>HTTP/1.1 200 OK</D:status></D:propstat></D:response>"
                + "<D:response><D:href>/backup/%E4%B8%AD%E6%96%87.txt</D:href>"
                + "<D:propstat><D:prop><D:resourcetype/></D:prop>"
                + "<D:status>HTTP/1.1 200 OK</D:status></D:propstat></D:response>"
                + "</D:multistatus>";
        List<DavEntry> entries = DavListing.parsePropfind(xml);
        assertEquals(2, entries.size());
        assertEquals("a b.txt", entries.get(0).getName());
        assertEquals("http://host/backup/a%20b.txt", entries.get(0).getHref());
        assertEquals("中文.txt", entries.get(1).getName());
    }

    @Test
    public void skipsResponsesWithoutHrefOrWithEmptyHref() throws IOException {
        String xml = "<D:multistatus xmlns:D=\"DAV:\">"
                + "<D:response><D:propstat><D:prop><D:resourcetype/></D:prop>"
                + "<D:status>HTTP/1.1 200 OK</D:status></D:propstat></D:response>"
                + "<D:response><D:href></D:href>"
                + "<D:propstat><D:prop><D:resourcetype/></D:prop>"
                + "<D:status>HTTP/1.1 200 OK</D:status></D:propstat></D:response>"
                + "<D:response><D:href>   </D:href>"
                + "<D:propstat><D:prop><D:resourcetype/></D:prop>"
                + "<D:status>HTTP/1.1 200 OK</D:status></D:propstat></D:response>"
                + "</D:multistatus>";
        assertTrue(DavListing.parsePropfind(xml).isEmpty());
    }
}
