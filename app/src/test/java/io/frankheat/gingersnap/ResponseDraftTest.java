package io.frankheat.gingersnap;

import org.junit.Test;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.GZIPOutputStream;
import static io.frankheat.gingersnap.HttpCodec.*;
import static org.junit.Assert.*;

public class ResponseDraftTest {
    @Test
    public void emptyResponsesShowOnlyHeadersEvenWithRepresentationMetadata() throws Exception {
        for (int status : List.of(304, 204, 205, 200)) {
            boolean head = status == 200;
            var headers = new ArrayList<Header>();
            headers.add(new Header("content-encoding", "gzip"));
            if (head || status == 304) headers.add(new Header("content-length", "1234"));
            Response original = new Response(status, "", headers, new byte[0], Protocol.HTTP_2);
            String expected = "HTTP/2 " + status + "\n" + headerText(headers) + "\n";
            assertEquals(expected, original.preview());
            assertEquals(
                    RequestDraft.BodyRestriction.NONE,
                    ResponseDraft.bodyAccess(original).restriction());
            for (var mode :
                    List.of(HttpMessageDocument.Mode.RAW, HttpMessageDocument.Mode.PRETTY)) {
                String text = expected.replace("\n", "\r\n");
                assertEquals(text, HttpMessageDocument.response(original, mode).allText());
                assertEquals(text, ResponseDraft.display(original, mode));
                Response edited =
                        ResponseDraft.resolve(
                                original, text.replace("gzip", "deflate"), mode, head);
                assertEquals(0, edited.content().length());
                assertEquals("deflate", header(edited.headers(), "Content-Encoding"));
                if (head || status == 304)
                    assertEquals("1234", header(edited.headers(), "Content-Length"));
                assertThrows(
                        IOException.class,
                        () -> ResponseDraft.resolve(original, text + "body", mode, head));
            }
        }
    }

    @Test
    public void emptyIsDifferentFromOmittedOrCorruptContent() {
        var headers = List.of(new Header("Content-Encoding", "gzip"));
        for (var body : List.of(MessageBody.omitted(), MessageBody.of(new byte[] {1, 2}))) {
            var response = new Response(200, "OK", headers, body, Protocol.HTTP_1_1, List.of());
            assertEquals(
                    RequestDraft.BodyRestriction.DECODING_FAILED,
                    ResponseDraft.bodyAccess(response).restriction());
        }
    }

    @Test
    public void prettyIsPresentationOnlyUntilBodyChanges() throws Exception {
        Response original =
                new Response(
                        200,
                        "OK",
                        List.of(
                                new Header("Content-Type", "application/json"),
                                new Header("Content-Length", "7"),
                                new Header("Set-Cookie", "a=1"),
                                new Header("Set-Cookie", "b=2")),
                        "{\"a\":1}".getBytes(StandardCharsets.UTF_8));
        String pretty = ResponseDraft.display(original, HttpMessageDocument.Mode.PRETTY);
        assertSame(
                original,
                ResponseDraft.resolve(original, pretty, HttpMessageDocument.Mode.PRETTY, false));
        Response edited =
                ResponseDraft.resolve(
                        original,
                        pretty.replace("200 OK", "201 Created").replace("\"a\": 1", "\"a\": 123"),
                        HttpMessageDocument.Mode.PRETTY,
                        false);
        assertEquals(201, edited.status());
        assertEquals("Created", edited.reason());
        assertEquals(
                Integer.toString(edited.body().length), header(edited.headers(), "Content-Length"));
        assertEquals(
                2, edited.headers().stream().filter(h -> h.name().equals("Set-Cookie")).count());
        assertTrue(new String(edited.body(), StandardCharsets.UTF_8).contains("123"));
    }

    @Test
    public void compressedResponsesRoundTripAndEditsAreReencoded() throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (var zip = new GZIPOutputStream(bytes)) {
            zip.write("{\"a\":1}".getBytes(StandardCharsets.UTF_8));
        }
        Response original =
                new Response(
                        200,
                        "OK",
                        List.of(
                                new Header("Content-Type", "application/json"),
                                new Header("Content-Encoding", "gzip")),
                        bytes.toByteArray());
        String pretty = ResponseDraft.display(original, HttpMessageDocument.Mode.PRETTY);
        assertSame(
                original,
                ResponseDraft.resolve(original, pretty, HttpMessageDocument.Mode.PRETTY, false));
        Response edited =
                ResponseDraft.resolve(
                        original,
                        pretty.replace("\"a\": 1", "\"a\": 2"),
                        HttpMessageDocument.Mode.PRETTY,
                        false);
        assertTrue(
                new String(
                                BodyContent.decode(edited.body(), edited.headers(), MAX_BODY),
                                StandardCharsets.UTF_8)
                        .contains("\"a\": 2"));
    }

    @Test
    public void binaryBodiesAndTrailersAreNotRewrittenByHeaderEdits() throws Exception {
        Response original =
                new Response(
                        200,
                        "OK",
                        List.of(new Header("Content-Type", "application/octet-stream")),
                        new byte[] {0, (byte) 255, 3},
                        Protocol.HTTP_2,
                        List.of(new Header("checksum", "value")));
        String raw = ResponseDraft.display(original, HttpMessageDocument.Mode.RAW);
        Response edited =
                ResponseDraft.resolve(
                        original, raw.replace("200", "202"), HttpMessageDocument.Mode.RAW, false);
        assertEquals(202, edited.status());
        assertArrayEquals(original.body(), edited.body());
        assertEquals(original.trailers(), edited.trailers());
        assertFalse(ResponseDraft.bodyEditable(original));
    }

    @Test
    public void responseCharsetAndProtocolValidationAreExplicit() throws Exception {
        Response original =
                new Response(
                        200,
                        "OK",
                        List.of(new Header("Content-Type", "text/plain; charset=ISO-8859-1")),
                        "café".getBytes(StandardCharsets.ISO_8859_1));
        String raw = ResponseDraft.display(original, HttpMessageDocument.Mode.RAW);
        Response edited =
                ResponseDraft.resolve(
                        original, raw.replace("café", "déjà"), HttpMessageDocument.Mode.RAW, false);
        assertArrayEquals("déjà".getBytes(StandardCharsets.ISO_8859_1), edited.body());
        for (String invalid :
                List.of(
                        raw.replace("HTTP/1.1", "HTTP/2"),
                        raw.replace("200 OK", "101 Switching Protocols"),
                        raw.replace("200 OK", "204 No Content"))) {
            try {
                ResponseDraft.resolve(original, invalid, HttpMessageDocument.Mode.RAW, false);
                fail("Must reject incompatible response");
            } catch (IOException expected) {
            }
        }
    }
}
