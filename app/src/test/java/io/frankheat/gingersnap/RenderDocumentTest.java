package io.frankheat.gingersnap;

import java.net.URI;
import java.util.List;
import org.junit.Test;
import static io.frankheat.gingersnap.HttpCodec.*;
import static org.junit.Assert.*;

public class RenderDocumentTest {
    @Test
    public void samePageCannotBeRequestedAsAnAsset() throws Exception {
        var doc = new RenderDocument(URI.create("https://example.test:443"), true, false);
        assertNull(doc.resource("GET", "https://EXAMPLE.test/"));
        assertNull(doc.resource("GET", doc.url));
        assertNull(doc.resource("POST", "https://example.test/image"));
        assertNull(doc.resource("GET", URI.create(doc.url).resolve("/favicon.ico").toString()));
        assertEquals(
                URI.create("https://example.test:443/b.css?v=2"),
                doc.resource("GET", URI.create(doc.url).resolve("b.css?v=2").toString()));
    }

    @Test
    public void originIsDisposableAndNeverRequiredForCopyingLinks() throws Exception {
        URI page = URI.create("https://example.test/dir/page?lang=en");
        var doc = new RenderDocument(page, false, true);
        assertNotEquals(doc.url, new RenderDocument(page, false, true).url);
        String link = URI.create(doc.url).resolve("./detail?id=4#name").toString();
        assertEquals("https://example.test/dir/detail?id=4#name", doc.original(link));
        assertNull(doc.resource("GET", "https://example.test/a.css"));
        assertFalse(new RenderDocument(null, true, true).online);
    }

    @Test
    public void externalRequestAndDecodedDataBudgetsArePerPreview() throws Exception {
        var doc = new RenderDocument(URI.create("https://example.test/"), true, false);
        for (int i = 0; i < 64; i++)
            assertNotNull(doc.resource("GET", "https://example.test/" + i));
        assertNull(doc.resource("GET", "https://example.test/65"));
        assertTrue(doc.accept(24 * 1024 * 1024));
        assertFalse(doc.accept(1));
    }

    @Test
    public void availabilityTracksTheEditedMediaType() {
        var response =
                new Response(
                        200,
                        "OK",
                        List.of(new Header("Content-Type", "text/plain")),
                        new byte[] {1});
        assertFalse(RenderDocument.supported(response));
        for (String type :
                List.of("text/html; charset=UTF-8", "application/xhtml+xml", "image/svg+xml"))
            assertTrue(
                    RenderDocument.supportedDraft(
                            "HTTP/1.1 200 OK\nContent-Type: " + type + "\n\nx", response));
        assertFalse(
                RenderDocument.supportedDraft(
                        "HTTP/1.1 200 OK\nContent-Type: application/pdf\n\nx", response));
        assertFalse(
                RenderDocument.supportedDraft(
                        "HTTP/1.1 200 OK\nContent-Type: text/html", response));
    }

    @Test
    public void previewRestrictionsAndSiteRestrictionsBothApplyWithoutReports() {
        var doc = new RenderDocument(URI.create("https://example.test/"), true, true);
        String policy =
                doc.policy(
                        List.of(
                                new Header(
                                        "Content-Security-Policy",
                                        "script-src 'none'; report-uri /report; report-to group")));
        assertTrue(policy.contains("form-action 'none'"));
        assertTrue(policy.contains("script-src 'none'"));
        assertFalse(policy.contains("report"));
    }

    @Test
    public void redirectsStayWithinOriginAndCannotReplayCanonicalQuery() throws Exception {
        var doc = new RenderDocument(URI.create("https://example.test/?q=l'acqua"), true, true);
        assertTrue(doc.mainFrame(doc.url));
        assertFalse(doc.mainFrame("https://example.test/"));
        assertTrue(doc.url.endsWith("?q=l%27acqua"));
        assertNull(doc.resource("GET", doc.url));
        URI asset = URI.create("https://example.test/assets/a.css");
        assertEquals(URI.create("https://example.test/assets/b.css"), doc.redirect(asset, "b.css"));
        assertNull(doc.redirect(asset, "/?q=l%27acqua"));
        assertNull(doc.redirect(asset, "//other.test/a.css"));
        assertNull(doc.redirect(asset, "http://example.test/a.css"));
        assertNull(doc.redirect(asset, "https://example.test:444/a.css"));
    }

    @Test
    public void simultaneousRequestsShareTheRequestAndDataLimits() throws Exception {
        var doc = new RenderDocument(URI.create("https://example.test/"), true, false);
        var other = new RenderDocument(URI.create("https://example.test/"), true, false);
        var pool = java.util.concurrent.Executors.newFixedThreadPool(8);
        var start = new java.util.concurrent.CountDownLatch(1);
        try {
            var requests = new java.util.ArrayList<java.util.concurrent.Future<Boolean>>();
            var decoded = new java.util.ArrayList<java.util.concurrent.Future<Boolean>>();
            for (int i = 0; i < 100; i++) {
                String url = "https://example.test/res" + i;
                requests.add(
                        pool.submit(
                                () -> {
                                    start.await();
                                    return doc.resource("GET", url) != null;
                                }));
                decoded.add(pool.submit(() -> other.accept(1024 * 1024)));
            }
            start.countDown();
            int allowed = 0, accepted = 0;
            for (var req : requests) if (req.get()) allowed++;
            for (var size : decoded) if (size.get()) accepted++;
            assertEquals(24, accepted);
            assertEquals(64, allowed);
            assertEquals(0, other.decodeLimit());
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    public void wireLimitAccountsForInterleavedChunksAndUnknownLengths() throws Exception {
        var doc = new RenderDocument(URI.create("https://example.test/"), true, false);
        var a = doc.transfer();
        var b = doc.transfer();
        a.update(0, MAX_BODY);
        a.update(MAX_BODY / 2, MAX_BODY);
        b.update(MAX_BODY, -1);
        a.update(MAX_BODY, MAX_BODY);
        doc.transfer().update(MAX_BODY, -1);
        assertNull(doc.resource("GET", "https://example.test/extra"));
        assertThrows(java.io.IOException.class, () -> doc.transfer().update(1, -1));
        var fresh = new RenderDocument(URI.create("https://example.test/"), true, false);
        assertThrows(java.io.IOException.class, () -> fresh.transfer().update(0, MAX_BODY + 1));
    }
}
