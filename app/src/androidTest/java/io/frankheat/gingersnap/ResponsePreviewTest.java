package io.frankheat.gingersnap;

import android.content.Context;
import android.view.*;
import android.webkit.WebView;
import android.widget.*;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.*;
import org.junit.runner.RunWith;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import static io.frankheat.gingersnap.HttpCodec.*;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class ResponsePreviewTest {
    @Rule public final IsolatedProjectRule project = new IsolatedProjectRule();
    final List<String> hits = new CopyOnWriteArrayList<>();
    final Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
    final EditorPreferences prefs = new EditorPreferences(context);
    private HttpMessageView view;
    private ActivityScenario<MainActivity> scenario;
    private ServerSocket server;
    private URI base;
    private boolean resources, scripts;
    private Session session;
    private final CountDownLatch disconnected = new CountDownLatch(1);

    @Before
    public void setup() throws Exception {
        resources = prefs.resources();
        scripts = prefs.scripts();
        session = Session.get(context);
        session.changeProxyEnabled(true).get(15, TimeUnit.SECONDS);
        server = new ServerSocket(0, 10, InetAddress.getByName("127.0.0.1"));
        base = URI.create("http://127.0.0.1:" + server.getLocalPort() + "/dir/page");
        new Thread(
                        () -> {
                            while (!server.isClosed())
                                try (Socket client = server.accept()) {
                                    client.setSoTimeout(3000);
                                    var reader =
                                            new BufferedReader(
                                                    new InputStreamReader(
                                                            client.getInputStream(),
                                                            StandardCharsets.US_ASCII));
                                    String first = reader.readLine();
                                    if (first == null) continue;
                                    StringBuilder req = new StringBuilder(first);
                                    String line;
                                    while ((line = reader.readLine()) != null && !line.isEmpty())
                                        req.append(" ").append(line);
                                    hits.add(req.toString());
                                    if (first.startsWith("GET /dir/slow ")) {
                                        client.setSoTimeout(8000);
                                        if (client.getInputStream().read() == -1)
                                            disconnected.countDown();
                                        continue;
                                    }
                                    if (first.startsWith("GET /dir/go ")) {
                                        client.getOutputStream()
                                                .write(
                                                        "HTTP/1.1 302 Found\r\nLocation: app.js\r\nConnection: close\r\nContent-Length: 0\r\n\r\n"
                                                                .getBytes(
                                                                        StandardCharsets.US_ASCII));
                                        continue;
                                    }
                                    boolean script = first.contains("app.js");
                                    String body =
                                            script ? "document.title='external'" : "h1{color:red}";
                                    client.getOutputStream()
                                            .write(
                                                    ("HTTP/1.1 200 OK\r\nConnection: close\r\nContent-Type: "
                                                                    + (script
                                                                            ? "application/javascript"
                                                                            : "text/css")
                                                                    + "\r\nSet-Cookie: qa=foreign\r\nContent-Length: "
                                                                    + body.length()
                                                                    + "\r\n\r\n"
                                                                    + body)
                                                            .getBytes(StandardCharsets.US_ASCII));
                                } catch (IOException ignored) {
                                }
                        })
                .start();
        scenario = ActivityScenario.launch(MainActivity.class);
        scenario.onActivity(
                a -> {
                    view = new HttpMessageView(a, R.id.exchange_response);
                    a.addContentView(view, new FrameLayout.LayoutParams(-1, -1));
                    view.base(
                            new Request(
                                    "POST",
                                    base,
                                    List.of(new Header("Cookie", "qa=original")),
                                    new byte[0]));
                });
    }

    @After
    public void cleanup() throws Exception {
        if (scenario != null) scenario.close();
        if (server != null) server.close();
        prefs.save(prefs.wrap(), prefs.numbers(), prefs.json(), prefs.indent(), resources, scripts);
    }

    private Response html() {
        String body =
                "<html><head><title>static</title><link rel='stylesheet' href='a.css'></head><body><h1>Preview</h1><script>document.title='inline'</script><script src='app.js'></script><iframe src='frame'></iframe><img src='page'></body></html>";
        return new Response(
                200,
                "OK",
                List.of(
                        new Header("Content-Type", "text/html"),
                        new Header("Set-Cookie", "qa=stored")),
                body.getBytes(StandardCharsets.UTF_8));
    }

    private void render(boolean net, boolean js, String title) throws Exception {
        render(net, js, title, html());
    }

    private Response page(String html) {
        return new Response(
                200,
                "OK",
                List.of(new Header("Content-Type", "text/html")),
                html.getBytes(StandardCharsets.UTF_8));
    }

    private void render(boolean net, boolean js, String title, Response content) throws Exception {
        prefs.save(prefs.wrap(), prefs.numbers(), prefs.json(), prefs.indent(), net, js);
        scenario.onActivity(
                a -> {
                    view.chooseMode(HttpMessageDocument.Mode.PRETTY);
                    view.response(content);
                    view.openPreview();
                });
        UiWait.until(
                scenario,
                "title " + title,
                a -> {
                    if (!(view.getChildAt(view.getChildCount() - 1)
                            instanceof ResponsePreview preview)) return false;
                    return preview.getChildAt(0) instanceof WebView web
                            && web.getAlpha() == 1f
                            && title.equals(web.getTitle())
                            && web.getProgress() == 100;
                });
    }

    @Test
    public void offlineAndScriptsAreIndependent() throws Exception {
        render(false, false, "static");
        render(false, true, "inline");
        assertTrue(hits.toString(), hits.isEmpty());
    }

    @Test
    public void networkUsesAnonymousGetAndReloadsWithoutHistoryOrIntercept() throws Exception {
        long count = session.historyCount;
        boolean before = session.engine.intercepting();
        session.engine.setIntercept(true);
        try {
            render(true, false, "static");
            assertEquals(hits.toString(), 1, hits.size());
            assertTrue(hits.get(0).startsWith("GET /dir/a.css "));
            render(true, true, "external");
            assertEquals(hits.toString(), 3, hits.size());
            assertTrue(
                    hits.stream().noneMatch(r -> r.toLowerCase(Locale.ROOT).contains("cookie:")));
            session.flush().get(10, TimeUnit.SECONDS);
            assertEquals(count, session.historyCount);
        } finally {
            session.engine.setIntercept(before);
        }
    }

    @Test
    public void nativeImageIsDisposedOnHideAndOnlySupportedBodiesQualify() throws Exception {
        var bitmap =
                android.graphics.Bitmap.createBitmap(
                        10, 12, android.graphics.Bitmap.Config.ARGB_8888);
        var bytes = new ByteArrayOutputStream();
        assertTrue(bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, bytes));
        byte[] body = bytes.toByteArray();
        var png = List.of(new Header("Content-Type", "image/png"));
        Response image = new Response(200, "OK", png, body);
        assertTrue(RenderDocument.supported(image));
        assertFalse(RenderDocument.supported(new Response(206, "Partial Content", png, body)));
        assertFalse(RenderDocument.supported(new Response(200, "OK", png, new byte[0])));
        assertFalse(
                RenderDocument.supported(
                        new Response(
                                200,
                                "OK",
                                List.of(new Header("Content-Type", "application/json")),
                                body)));
        scenario.onActivity(
                a -> {
                    view.response(image);
                    view.openPreview();
                });
        UiWait.until(
                scenario,
                "decoded PNG",
                a -> {
                    ResponsePreview preview = view.findViewById(R.id.response_preview);
                    return preview != null
                            && preview.getChildAt(0) instanceof RenderImage img
                            && img.getDrawable().getIntrinsicHeight() == 12;
                });
        scenario.onActivity(
                a -> {
                    view.setVisibility(View.GONE);
                    assertFalse(view.previewing());
                });
        assertTrue(hits.isEmpty());
    }

    @Test
    public void canonicalQueryAndDocumentEncoding() throws Exception {
        scenario.onActivity(
                a ->
                        view.base(
                                new Request(
                                        "GET",
                                        URI.create("https://example.test/città?q=l'acqua"),
                                        List.of(),
                                        new byte[0])));
        render(
                false,
                false,
                "caffè",
                new Response(
                        200,
                        "OK",
                        List.of(new Header("Content-Type", "text/html")),
                        "<meta charset=windows-1252><title>caffè</title>"
                                .getBytes(java.nio.charset.Charset.forName("windows-1252"))));
        render(false, false, "città", page("<title>città</title>"));
        assertTrue(hits.isEmpty());
    }

    @Test
    public void redirectsAreAnonymousAndRelative() throws Exception {
        render(true, true, "external", page("<script src='go'></script>"));
        assertEquals(hits.toString(), 2, hits.size());
        assertTrue(hits.get(1).startsWith("GET /dir/app.js "));
    }

    @Test
    public void closingPreviewAbortsSlowTransfer() throws Exception {
        prefs.save(prefs.wrap(), prefs.numbers(), prefs.json(), prefs.indent(), true, false);
        scenario.onActivity(
                a -> {
                    view.response(page("<img src='slow'>"));
                    view.openPreview();
                });
        UiWait.until(scenario, "pending image", a -> !hits.isEmpty());
        scenario.onActivity(a -> view.chooseMode(HttpMessageDocument.Mode.RAW));
        assertTrue(disconnected.await(3, TimeUnit.SECONDS));
    }

    @Test
    public void javascriptCannotReadBrowserStateOrSendPost() throws Exception {
        String origin = "http://127.0.0.1:" + server.getLocalPort();
        var cookies = android.webkit.CookieManager.getInstance();
        String key = "qa" + server.getLocalPort();
        cookies.setCookie(origin, key + "=browser; Path=/");
        try {
            assertTrue(cookies.getCookie(origin).contains(key + "=browser"));
            Response active =
                    page(
                            "<script>let state='';try{state+=document.cookie}catch(e){}try{localStorage.setItem('test','1');state+='storage'}catch(e){}"
                                    + "fetch('submit',{method:'POST',body:'test'}).catch(()=>{});"
                                    + "let img=new Image();img.onload=img.onerror=()=>document.title=state||'isolated';img.src='pixel';</script>");
            render(false, true, "isolated", active);
            assertTrue(hits.isEmpty());
            render(true, true, "isolated", active);
            assertEquals(hits.toString(), 1, hits.size());
            assertTrue(hits.get(0).startsWith("GET /dir/pixel "));
            assertFalse(hits.get(0).toLowerCase(Locale.ROOT).contains("cookie:"));
            assertTrue(cookies.getCookie(origin).contains(key + "=browser"));
        } finally {
            cookies.setCookie(origin, key + "=; Max-Age=0; Path=/");
        }
    }

    @Test
    public void burstOfImagesStopsAtPreviewBudget() throws Exception {
        var html = new StringBuilder("<title>burst</title>");
        for (int i = 0; i < 80; i++) html.append("<img src='item").append(i).append("'>");
        render(true, false, "burst", page(html.toString()));
        assertEquals(64, hits.size());
        assertTrue(hits.stream().allMatch(line -> line.startsWith("GET /dir/item")));
    }
}
