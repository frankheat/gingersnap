package io.frankheat.gingersnap;

import java.io.IOException;
import java.net.URI;
import java.util.*;
import static io.frankheat.gingersnap.HttpCodec.*;

/** One captured representation. Never use a formatted editor string as the wire body. */
final class RenderDocument {
    static boolean supported(Response response) {
        if (response == null
                || response.content().isEmpty()
                || !response.content().omission().isEmpty()
                || response.status() == 206) return false;
        return supportedType(response.headers());
    }

    // Only inspect a bounded prefix when opening the menu. Decode the draft on selection.
    static boolean supportedDraft(CharSequence text, Response response) {
        if (response == null || !response.content().omission().isEmpty()) return false;
        String prefix = text.subSequence(0, Math.min(MAX_HEAD + 8, text.length())).toString();
        try {
            int start = RequestDraft.bodyStart(prefix);
            if (start == text.length() && response.content().isEmpty()) return false;
            Head head =
                    readHead(
                            new java.io.ByteArrayInputStream(
                                    prefix.substring(0, start)
                                            .getBytes(
                                                    java.nio.charset.StandardCharsets.ISO_8859_1)));
            String[] status = head.line().split(" ", 3);
            return status.length >= 2 && !status[1].equals("206") && supportedType(head.headers());
        } catch (IOException invalid) {
            return false;
        }
    }

    private static boolean supportedType(List<Header> headers) {
        return switch (HttpMessageDocument.mediaType(headers)) {
            case "text/html",
                    "application/xhtml+xml",
                    "image/svg+xml",
                    "image/png",
                    "image/jpeg",
                    "image/gif",
                    "image/webp" ->
                    true;
            case "image/avif" -> android.os.Build.VERSION.SDK_INT >= 31;
            default -> false;
        };
    }

    static boolean raster(String type) {
        return type.startsWith("image/") && !type.equals("image/svg+xml");
    }

    private final URI source;
    private final String origin;
    final String url;
    final boolean online, scripts;
    private int remaining = 64;
    private static final int LIMIT = 24 * 1024 * 1024;
    private int bytes = LIMIT;
    private long wire = LIMIT;

    RenderDocument(URI source, boolean online, boolean scripts) {
        this.source = source;
        this.online = online && source != null;
        this.scripts = scripts;
        // A fresh origin keeps the captured site out of the browser's security context.
        origin =
                (source == null ? "https" : source.getScheme().toLowerCase(Locale.ROOT))
                        + "://"
                        + UUID.randomUUID()
                        + ".invalid";
        url = source == null ? origin + "/" : origin + browserTarget(source);
    }

    private static String browserTarget(URI uri) {
        URI normalized = URI.create(uri.normalize().toASCIIString());
        String target = target(normalized);
        int query = target.indexOf('?');
        return query < 0
                ? target
                : target.substring(0, query) + target.substring(query).replace("'", "%27");
    }

    boolean mainFrame(String link) {
        // Chromium canonicalizes the path and query before dispatching the initial request.
        // The random origin belongs exclusively to this one navigation.
        return link.startsWith(origin + "/");
    }

    String original(String link) {
        if (source != null && link.startsWith(origin + "/"))
            return source.getScheme() + "://" + host(source) + link.substring(origin.length());
        return link;
    }

    synchronized URI resource(String method, String link) throws IOException {
        if (!online || !"GET".equals(method) || remaining <= 0 || bytes <= 0 || wire <= 0)
            return null;
        if (link.equals(origin + "/favicon.ico")) return null;
        URI url = uri(original(link));
        if (sameDocument(url) || url.getHost().toLowerCase(Locale.ROOT).endsWith(".invalid"))
            return null;
        remaining--;
        return url;
    }

    private boolean sameDocument(URI url) {
        return sameOrigin(source, url) && browserTarget(source).equals(browserTarget(url));
    }

    URI redirect(URI from, String location) throws IOException {
        if (location.isBlank()) return null;
        URI next = uri(from.resolve(location.trim()).toASCIIString());
        // A redirect must not expand the set of origins allowed by the page.
        return sameOrigin(from, next) ? resource("GET", next.toString()) : null;
    }

    private static boolean sameOrigin(URI source, URI url) {
        return source.getScheme().equalsIgnoreCase(url.getScheme())
                && source.getHost().equalsIgnoreCase(url.getHost())
                && effectivePort(source) == effectivePort(url);
    }

    private static int effectivePort(URI url) {
        if (url.getPort() != -1) return url.getPort();
        return "https".equalsIgnoreCase(url.getScheme()) ? 443 : 80;
    }

    HttpTransport.Progress transfer() {
        return new HttpTransport.Progress() {
            private long last;

            @Override
            public void update(long received, long total) throws IOException {
                synchronized (RenderDocument.this) {
                    wire -= received - last;
                    last = received;
                    if (wire < 0
                            || received > MAX_BODY
                            || total > MAX_BODY
                            || total - received > wire)
                        throw new IOException("Preview resource limit exceeded");
                }
            }
        };
    }

    synchronized int decodeLimit() {
        return Math.min(MAX_BODY, bytes);
    }

    synchronized boolean accept(int size) {
        if (size < 0 || size > bytes) return false;
        bytes -= size;
        return true;
    }

    String policy(List<Header> headers) {
        StringBuilder policies = new StringBuilder(previewPolicy());
        // Keep the site's restrictions too, without sending violation reports.
        for (Header header : headers) {
            if (!header.name().equalsIgnoreCase("Content-Security-Policy")) continue;
            for (String policy : header.value().split(",")) {
                policies.append(", ");
                for (String item : policy.split(";")) {
                    String directive = item.trim();
                    String name = directive.split("\\s+", 2)[0];
                    if (!directive.isEmpty()
                            && !name.equalsIgnoreCase("report-uri")
                            && !name.equalsIgnoreCase("report-to"))
                        policies.append(directive).append("; ");
                }
            }
        }
        return policies.toString();
    }

    private String previewPolicy() {
        String external = online ? " https: http:" : "";
        return "sandbox"
                + (scripts ? " allow-scripts" : "")
                + "; default-src 'none'; base-uri 'none'; form-action 'none'; frame-src 'none'; worker-src 'none';"
                + " img-src data:"
                + external
                + "; font-src data:"
                + external
                + "; style-src 'unsafe-inline'"
                + external
                + (scripts ? "; script-src 'unsafe-inline'" + external : "")
                + (scripts && online ? "; connect-src https: http:" : "");
    }
}
