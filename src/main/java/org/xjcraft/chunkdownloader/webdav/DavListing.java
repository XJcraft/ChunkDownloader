package org.xjcraft.chunkdownloader.webdav;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.IOException;
import java.io.StringReader;
import java.net.URI;
import java.net.URISyntaxException;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * PROPFIND 响应解析。纯函数，便于单测。
 */
public final class DavListing {

    private static final String DAV_NS = "DAV:";

    private DavListing() {
    }

    public static List<DavEntry> parsePropfind(String xml) throws IOException {
        Document doc;
        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setNamespaceAware(true);
            // 安全特性失败时保持 fail-closed：异常由外层转为 IOException。
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            factory.setFeature(
                    "http://apache.org/xml/features/disallow-doctype-decl", true);
            factory.setXIncludeAware(false);
            factory.setExpandEntityReferences(false);
            DocumentBuilder builder = factory.newDocumentBuilder();
            doc = builder.parse(new InputSource(new StringReader(xml)));
        } catch (Exception e) {
            throw new IOException("WebDAV PROPFIND 响应解析失败: " + e.getMessage(), e);
        }
        Element root = doc.getDocumentElement();
        List<DavEntry> result = new ArrayList<DavEntry>();
        if (root == null) {
            return result;
        }
        for (Element response : directChildren(root, "response")) {
            String href = directChildText(response, "href");
            if (href == null || href.isEmpty()) {
                continue;
            }
            String decoded = decodePath(href);
            boolean collection = false;
            boolean hasSize = false;
            long size = 0;
            Long modify = null;
            for (Element propstat : directChildren(response, "propstat")) {
                if (!isSuccessful(propstat)) {
                    continue;
                }
                Element prop = directChild(propstat, "prop");
                if (prop == null) {
                    continue;
                }
                if (!collection) {
                    Element resourcetype = directChild(prop, "resourcetype");
                    if (resourcetype != null
                            && directChild(resourcetype, "collection") != null) {
                        collection = true;
                    }
                }
                if (!hasSize) {
                    String sizeText = directChildText(prop, "getcontentlength");
                    if (sizeText != null && !sizeText.isEmpty()) {
                        size = parseLong(sizeText);
                        hasSize = true;
                    }
                }
                if (modify == null) {
                    String dateText = directChildText(prop, "getlastmodified");
                    if (dateText != null && !dateText.isEmpty()) {
                        Long parsed = parseDate(dateText);
                        if (parsed != null) {
                            modify = parsed;
                        }
                    }
                }
            }
            result.add(new DavEntry(href, nameOf(decoded), collection, size, modify));
        }
        return result;
    }

    private static Element directChild(Element parent, String localName) {
        for (Element child : directChildren(parent, localName)) {
            return child;
        }
        return null;
    }

    private static List<Element> directChildren(Element parent, String localName) {
        List<Element> result = new ArrayList<Element>();
        NodeList children = parent.getChildNodes();
        for (int i = 0; i < children.getLength(); i++) {
            if (children.item(i) instanceof Element) {
                Element child = (Element) children.item(i);
                if (DAV_NS.equals(child.getNamespaceURI())
                        && localName.equals(child.getLocalName())) {
                    result.add(child);
                }
            }
        }
        return result;
    }

    private static String directChildText(Element parent, String localName) {
        Element child = directChild(parent, localName);
        if (child == null) {
            return null;
        }
        String text = child.getTextContent();
        return text == null ? null : text.trim();
    }

    private static boolean isSuccessful(Element propstat) {
        String status = directChildText(propstat, "status");
        if (status == null || status.isEmpty()) {
            return true;
        }
        for (String token : status.split("\\s+")) {
            if (token.length() == 3
                    && Character.isDigit(token.charAt(0))
                    && Character.isDigit(token.charAt(1))
                    && Character.isDigit(token.charAt(2))) {
                int code = Integer.parseInt(token);
                return code >= 200 && code < 300;
            }
        }
        return false;
    }

    private static String decodePath(String href) {
        try {
            String path = new URI(href).getPath();
            return path == null ? href : path;
        } catch (URISyntaxException e) {
            return href;
        }
    }

    private static String nameOf(String decodedPath) {
        String p = decodedPath;
        while (p.endsWith("/")) {
            p = p.substring(0, p.length() - 1);
        }
        int slash = p.lastIndexOf('/');
        return slash < 0 ? p : p.substring(slash + 1);
    }

    private static long parseLong(String s) {
        if (s == null || s.isEmpty()) {
            return 0;
        }
        try {
            return Long.parseLong(s);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static Long parseDate(String s) {
        if (s == null || s.isEmpty()) {
            return null;
        }
        try {
            return ZonedDateTime.parse(s, DateTimeFormatter.RFC_1123_DATE_TIME)
                    .toInstant().toEpochMilli();
        } catch (Exception e) {
            return null;
        }
    }
}
