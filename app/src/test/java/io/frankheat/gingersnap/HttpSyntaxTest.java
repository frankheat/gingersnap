package io.frankheat.gingersnap;

import org.junit.Test;
import java.util.*;
import static org.junit.Assert.*;
import static io.frankheat.gingersnap.HttpSyntax.*;

public class HttpSyntaxTest {
    private boolean has(String raw, String value, Kind kind) {
        return tokenize(raw).stream()
                .anyMatch(t -> t.kind() == kind && raw.substring(t.start(), t.end()).equals(value));
    }

    @Test
    public void queryDelimitersStayEncodedAndGithubKeepsOneTarget() {
        String target = "/shop?tag=a%26b&tag=x=y&empty=&flag";
        String raw = "GET " + target + " HTTP/1.1\r\n\r\n";
        assertTrue(has(raw, "a%26b", Kind.STRING));
        assertTrue(has(raw, "x=y", Kind.STRING));
        assertTrue(has(raw, "flag", Kind.KEY));
        assertTrue(has(raw, "empty", Kind.KEY));
        var github = tokenize(raw, false);
        assertEquals(3, github.size());
        assertEquals(new Token(4, 4 + target.length(), Kind.TARGET), github.get(1));
    }

    @Test
    public void petrolSeparatesJsonValuesAndUsesTheApprovedDarkColors() {
        var theme = new HttpTheme(true, AppSettings.MessageTheme.PETROL);
        assertEquals(0xff102023, theme.background);
        assertEquals(0xffffa3bc, theme.color(Kind.KEY));
        assertEquals(0xfffff8ed, theme.color(Kind.STRING));
        assertEquals(0xff90a6a7, theme.color(Kind.PUNCTUATION));
        assertNotEquals(theme.color(Kind.NULL), theme.color(Kind.LITERAL));
        assertNotEquals(theme.color(Kind.SUCCESS), theme.color(Kind.CLIENT_ERROR));
    }

    @Test
    public void requestHeadersQueryAndJsonAreRecognizedIndependently() {
        String raw =
                "POST /a%2Fb?q=%2B&limit=10 HTTP/1.1\r\nHost: example.com\r\nContent-Type: application/problem+json; charset=utf-8\r\n\r\n{\"name\":\"Gingersnap\",\"count\":-12.5e+2,\"active\":true,\"empty\":null}";
        assertTrue(has(raw, "POST", Kind.METHOD));
        assertTrue(has(raw, "/a%2Fb", Kind.TARGET));
        assertTrue(has(raw, "?", Kind.PUNCTUATION));
        assertTrue(has(raw, "q", Kind.KEY));
        assertTrue(has(raw, "%2B", Kind.STRING));
        assertTrue(has(raw, "&", Kind.PUNCTUATION));
        assertTrue(has(raw, "limit", Kind.KEY));
        assertTrue(has(raw, "10", Kind.STRING));
        assertTrue(has(raw, "Host", Kind.HEADER));
        assertTrue(has(raw, "\"name\"", Kind.KEY));
        assertTrue(has(raw, "\"Gingersnap\"", Kind.STRING));
        assertTrue(has(raw, "-12.5e+2", Kind.NUMBER));
        assertTrue(has(raw, "true", Kind.LITERAL));
        assertTrue(has(raw, "null", Kind.NULL));
    }

    @Test
    public void responseWithRepeaterMetadataAndLfIsSupported() {
        String raw =
                "404 · 20 ms · 22 B\n\nHTTP/1.1 404 Not Found\nContent-Type: text/plain\n\nHeader: this is body";
        assertTrue(has(raw, "404", Kind.CLIENT_ERROR));
        assertFalse(has(raw, "Header", Kind.HEADER));
    }

    @Test
    public void allHeaderValuesRemainOpaqueRegardlessOfContentType() {
        String raw =
                "POST /?x=1 HTTP/1.1\r\nHost: example.com\r\nContent-Type: application/json\r\nContent-Length: 42\r\nCookie: sid=abc; n=2\r\nLocation: /other?q=3\r\nX-Custom: true\r\n\r\n{\"ok\":true}";
        for (String value :
                List.of(
                        "example.com",
                        "application/json",
                        "42",
                        "sid=abc; n=2",
                        "/other?q=3",
                        "true")) assertTrue(has(raw, value, Kind.HEADER_VALUE));
        int body = raw.indexOf("\r\n\r\n");
        assertTrue(
                tokenize(raw).stream()
                        .filter(t -> t.start() > raw.indexOf('\n') && t.end() <= body)
                        .allMatch(
                                t ->
                                        t.kind() == Kind.HEADER
                                                || t.kind() == Kind.HEADER_VALUE
                                                || t.kind() == Kind.PUNCTUATION));
        assertTrue(has(raw, "\"ok\"", Kind.KEY));
    }

    @Test
    public void standardHttpThemeUsesUniformHeaderAndStatusScopes() {
        for (boolean dark : List.of(false, true)) {
            HttpTheme theme = new HttpTheme(dark, AppSettings.MessageTheme.GITHUB);
            assertEquals(theme.foreground, theme.color(Kind.HEADER_VALUE));
            assertEquals(theme.foreground, theme.color(Kind.PUNCTUATION));
            assertEquals(theme.color(Kind.SUCCESS), theme.color(Kind.CLIENT_ERROR));
            assertEquals(theme.color(Kind.SUCCESS), theme.color(Kind.SERVER_ERROR));
            assertNotEquals(theme.color(Kind.HEADER), theme.foreground);
            assertNotEquals(theme.background, theme.foreground);
        }
    }

    @Test
    public void allStatusClassesHaveDifferentSemanticKinds() {
        assertEquals(Kind.INFORMATIONAL, status(101));
        assertEquals(Kind.SUCCESS, status(204));
        assertEquals(Kind.REDIRECT, status(302));
        assertEquals(Kind.CLIENT_ERROR, status(403));
        assertEquals(Kind.SERVER_ERROR, status(502));
    }

    @Test
    public void escapedQuotesAndEmojiKeepValidUtf16Offsets() {
        String raw =
                "POST / HTTP/1.1\nContent-Type: application/json\n\n{\"emoji\":\"🚀\\\"ok\",\"last\":false}";
        assertTrue(has(raw, "\"🚀\\\"ok\"", Kind.STRING));
        assertTrue(has(raw, "\"last\"", Kind.KEY));
        assertTrue(has(raw, "false", Kind.LITERAL));
        for (Token t : tokenize(raw))
            assertTrue(t.start() >= 0 && t.end() <= raw.length() && t.start() < t.end());
    }

    @Test
    public void formValuesStayEncodedAndAreNotDecoded() {
        String raw =
                "POST / HTTP/1.1\nContent-Type: application/x-www-form-urlencoded\n\nuser=a%26b&token=%3D%2B";
        assertTrue(has(raw, "user", Kind.KEY));
        assertTrue(has(raw, "a%26b", Kind.STRING));
        assertTrue(has(raw, "%3D%2B", Kind.STRING));
    }

    @Test
    public void cookiesAreSplitWithoutChangingTheirContent() {
        String raw = "GET / HTTP/1.1\nCookie: sid=abc; lang=en\n\n";
        assertTrue(has(raw, "sid=abc; lang=en", Kind.HEADER_VALUE));
        assertFalse(has(raw, "sid", Kind.KEY));
    }

    @Test
    public void markupHandlesTagsAttributesCommentsAndEmbeddedLanguages() {
        String raw =
                "HTTP/1.1 200 OK\nContent-Type: text/html\n\n<!-- note --><div id=\"hello\">Hi</div><script>const ok = true; // comment\n</script><style>body { color: #abcdef; }</style>";
        assertTrue(has(raw, "<!-- note -->", Kind.COMMENT));
        assertTrue(has(raw, "div", Kind.TAG));
        assertTrue(has(raw, "id", Kind.ATTRIBUTE));
        assertTrue(has(raw, "\"hello\"", Kind.STRING));
        assertTrue(has(raw, "const", Kind.KEYWORD));
        assertTrue(has(raw, "// comment", Kind.COMMENT));
        assertTrue(has(raw, "color", Kind.KEY));
    }

    @Test
    public void jsonCanBeInferredWhenContentTypeIsMissing() {
        String raw = "HTTP/1.1 200 OK\n\n{\"ok\":true}";
        assertTrue(has(raw, "\"ok\"", Kind.KEY));
    }

    @Test
    public void browserBeaconsWithPlainTextHeadersStillHighlightJson() {
        String body = "{\"stats\":[{\"count\":42,\"active\":false}]}";
        for (String line : List.of("POST /stats HTTP/2", "HTTP/2 200 OK")) {
            String raw = line + "\r\ncontent-type: text/plain;charset=UTF-8\r\n\r\n" + body;
            assertTrue(has(raw, "\"stats\"", Kind.KEY));
            assertTrue(has(raw, "false", Kind.LITERAL));
            var index = new Index(raw, null, true);
            assertEquals(Kind.NUMBER, index.slice(raw.indexOf("42"), 2).get(0).kind());
        }
        String array = "\ufeff  [" + body + "]\n";
        assertEquals(
                Kind.KEY,
                new Index(array, "TEXT/PLAIN", true)
                        .slice(array.indexOf("\"stats\""), 1)
                        .get(0)
                        .kind());
    }

    @Test
    public void plainTextNeedsACompleteJsonContainer() {
        for (String body :
                List.of("true", "42", "[INFO] 42", "{\"x\":1} extra", "{\"x\":", "[1,]")) {
            assertTrue(new Index(body, "text/plain", true).slice(0, body.length()).isEmpty());
        }
    }

    @Test
    public void malformedEditingStatesAndShortPlaceholdersDoNotThrow() {
        for (String raw :
                List.of(
                        "",
                        "Waiting for response…",
                        "GET ",
                        "HTTP/1.1 x",
                        "POST / HTTP/1.1\nContent-Type: application/json\n\n{\"unfinished",
                        "HTTP/1.1 200 OK\nContent-Type: text/html\n\n<div x=\"",
                        "GET / HTTP/1.1\nHost")) tokenize(raw);
    }

    @Test
    public void limitsKeepLargeResponsesBounded() {
        String raw =
                "HTTP/1.1 200 OK\nContent-Type: application/json\n\n["
                        + "{\"x\":42},".repeat(50000)
                        + "]";
        List<Token> tokens = tokenize(raw);
        assertTrue(tokens.size() <= MAX_TOKENS);
        assertTrue(tokens.stream().allMatch(t -> t.end() <= MAX_CHARS));
    }

    @Test
    public void lexerDoesNotRewriteWhitespaceOrLineEndings() {
        String raw = "POST /?a=%2b HTTP/1.1\r\nX-Test:  two spaces\r\n\r\n{ \"x\" : 1 }\r\n";
        String before = new String(raw);
        tokenize(raw);
        assertEquals(before, raw);
    }

    @Test
    public void virtualizedHtmlKeepsAttributesAndValuesAcrossBoundaries() {
        String body =
                "<link href=\""
                        + "a".repeat(9000)
                        + "\" rel=modulepreload>\n<!--"
                        + "b".repeat(5000)
                        + "--><meta name=\"app\">";
        String raw = "HTTP/2 200 OK\r\nContent-Type: text/html\r\n\r\n" + body;
        for (String source : List.of(raw, body)) {
            var index =
                    new Index(
                            source, source.equals(body) ? "TEXT/HTML; charset=UTF-8" : null, true);
            assertEquals(List.of(new Token(0, 4096, Kind.STRING)), index.slice(4096, 4096));
            for (var entry :
                    Map.of(
                                    "rel",
                                    Kind.ATTRIBUTE,
                                    "modulepreload",
                                    Kind.STRING,
                                    "meta",
                                    Kind.TAG,
                                    "name",
                                    Kind.ATTRIBUTE,
                                    "bbbb",
                                    Kind.COMMENT)
                            .entrySet()) {
                int at = source.indexOf(entry.getKey());
                assertEquals(entry.getValue(), index.slice(at, 1).get(0).kind());
            }
        }
    }

    @Test
    public void indexedJsonContinuesBeyondInteractiveLexerLimits() {
        String source = "[" + "{\"value\":42},".repeat(25000) + "{\"done\":true}]";
        int start = source.indexOf("\"done\"");
        var index = new Index(source, "application/problem+json", true);
        assertEquals(Kind.KEY, index.slice(start, 6).get(0).kind());
        assertEquals(Kind.LITERAL, index.slice(start + 7, 4).get(0).kind());
        assertEquals(Kind.KEY, new Index(source, "text/plain", true).slice(start, 6).get(0).kind());
    }
}
