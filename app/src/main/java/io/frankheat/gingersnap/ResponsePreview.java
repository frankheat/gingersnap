package io.frankheat.gingersnap;

import android.content.*;
import android.view.*;
import android.webkit.*;
import android.widget.*;
import androidx.webkit.WebViewCompat;
import androidx.webkit.WebViewFeature;
import java.io.*;
import java.net.URI;
import java.util.Map;
import java.util.concurrent.*;
import static io.frankheat.gingersnap.HttpCodec.*;

/** Lives for one explicit selection of Render. Never loads the captured URL in the browser. */
@android.annotation.SuppressLint("ViewConstructor")
final class ResponsePreview extends FrameLayout {
    private static final ExecutorService DECODE = Executors.newFixedThreadPool(2);
    // WebView can call shouldInterceptRequest concurrently. Use cancellable workers so
    // closing a preview interrupts only its own transport calls, never WebView's threads.
    private final ExecutorService resources =
            new ThreadPoolExecutor(2, 2, 0L, TimeUnit.MILLISECONDS, new ArrayBlockingQueue<>(64));
    private final java.util.Set<Future<?>> calls = ConcurrentHashMap.newKeySet();
    private final Runnable interaction;
    private final RenderDocument document;
    private final ProxyEngine engine;
    private final Future<?> pending;
    private WebView web;
    private volatile boolean closed;

    ResponsePreview(Context context, URI base, Response response, Runnable interaction) {
        super(context);
        this.interaction = interaction;
        setId(R.id.response_preview);
        var prefs = new EditorPreferences(context);
        String type = HttpMessageDocument.mediaType(response.headers());
        boolean raster = RenderDocument.raster(type);
        engine = !raster && prefs.resources() ? Session.get(context).engine : null;
        document = new RenderDocument(base, engine != null && engine.running(), prefs.scripts());
        pending =
                DECODE.submit(
                        () -> {
                            try {
                                byte[] bytes =
                                        BodyContent.decode(
                                                response.content(), response.headers(), MAX_BODY);
                                if (closed) return;
                                if (raster) {
                                    var image = RenderImage.decode(context, bytes);
                                    post(
                                            () -> {
                                                if (!closed)
                                                    addView(new RenderImage(context, image));
                                            });
                                } else {
                                    String encoding = encoding(response, bytes);
                                    post(
                                            () -> {
                                                if (!closed)
                                                    display(
                                                            type,
                                                            encoding,
                                                            bytes,
                                                            document.policy(response.headers()));
                                            });
                                }
                            } catch (IOException | RuntimeException e) {
                                post(this::failed);
                            }
                        });
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent event) {
        // Select the response pane even when its text list is hidden. Keep the gesture
        // with WebView or the image viewer for scrolling, zooming and text selection.
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN && !closed) interaction.run();
        return super.dispatchTouchEvent(event);
    }

    private void failed() {
        if (closed) return;
        stopResources();
        releaseWeb();
        TextView error = new TextView(getContext());
        error.setText(R.string.message_render_failed);
        error.setGravity(Gravity.CENTER);
        addView(error);
    }

    @android.annotation.SuppressLint("SetJavaScriptEnabled")
    private void display(String type, String encoding, byte[] bytes, String policy) {
        try {
            web = new WebView(getContext());
            if (WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE))
                WebViewCompat.setProfile(web, "GingersnapRender");
            web.setAlpha(0f);
            web.setImportantForAutofill(IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
            web.setSaveEnabled(false);
            WebSettings settings = web.getSettings();
            settings.setDefaultTextEncodingName("UTF-8");
            settings.setAllowFileAccess(false);
            settings.setAllowContentAccess(false);
            settings.setBlockNetworkLoads(true);
            settings.setCacheMode(WebSettings.LOAD_NO_CACHE);
            settings.setDomStorageEnabled(false);
            settings.setGeolocationEnabled(false);
            settings.setSupportMultipleWindows(true);
            settings.setJavaScriptEnabled(document.scripts);
            settings.setBuiltInZoomControls(true);
            settings.setDisplayZoomControls(false);
            settings.setUseWideViewPort(true);
            settings.setLoadWithOverviewMode(true);
            settings.setTextZoom(100);
            if (android.os.Build.VERSION.SDK_INT >= 33)
                settings.setAlgorithmicDarkeningAllowed(false);
            web.setDownloadListener((url, agent, disposition, mime, length) -> {});
            web.setWebChromeClient(
                    new WebChromeClient() {
                        @Override
                        public void onPermissionRequest(PermissionRequest request) {
                            request.deny();
                        }

                        @Override
                        public boolean onJsAlert(
                                WebView view, String url, String text, JsResult result) {
                            result.cancel();
                            return true;
                        }

                        @Override
                        public boolean onJsConfirm(
                                WebView view, String url, String text, JsResult result) {
                            result.cancel();
                            return true;
                        }

                        @Override
                        public boolean onJsPrompt(
                                WebView view,
                                String url,
                                String text,
                                String value,
                                JsPromptResult result) {
                            result.cancel();
                            return true;
                        }
                    });
            web.setOnLongClickListener(
                    v -> {
                        WebView.HitTestResult hit = web.getHitTestResult();
                        if (hit == null
                                || hit.getExtra() == null
                                || (hit.getType() != WebView.HitTestResult.SRC_ANCHOR_TYPE
                                        && hit.getType()
                                                != WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE))
                            return false;
                        String link = document.original(hit.getExtra());
                        var popup = new PopupMenu(getContext(), v);
                        popup.getMenu()
                                .add("Copy link")
                                .setOnMenuItemClickListener(
                                        item -> {
                                            getContext()
                                                    .getSystemService(ClipboardManager.class)
                                                    .setPrimaryClip(
                                                            ClipData.newPlainText("Link", link));
                                            return true;
                                        });
                        popup.show();
                        return true;
                    });
            web.setWebViewClient(
                    new WebViewClient() {
                        private final java.util.concurrent.atomic.AtomicBoolean served =
                                new java.util.concurrent.atomic.AtomicBoolean();

                        @Override
                        public boolean shouldOverrideUrlLoading(
                                WebView view, WebResourceRequest request) {
                            return true;
                        }

                        @Override
                        public WebResourceResponse shouldInterceptRequest(
                                WebView view, WebResourceRequest request) {
                            if (closed) return denied();
                            String url = request.getUrl().toString();
                            if (request.isForMainFrame()) {
                                if (!document.mainFrame(url) || !served.compareAndSet(false, true))
                                    return denied();
                                return new WebResourceResponse(
                                        type,
                                        encoding,
                                        200,
                                        "OK",
                                        Map.of(
                                                "Content-Security-Policy",
                                                policy,
                                                "Cache-Control",
                                                "no-store",
                                                "Referrer-Policy",
                                                "no-referrer",
                                                "X-DNS-Prefetch-Control",
                                                "off"),
                                        new ByteArrayInputStream(bytes));
                            }
                            return resource(request.getMethod(), url);
                        }

                        @Override
                        public void onPageCommitVisible(WebView view, String url) {
                            if (view != web || closed) return;
                            view.postVisualStateCallback(
                                    0,
                                    new WebView.VisualStateCallback() {
                                        @Override
                                        public void onComplete(long id) {
                                            if (view == web && !closed) view.setAlpha(1f);
                                        }
                                    });
                        }

                        @Override
                        public void onReceivedError(
                                WebView view, WebResourceRequest req, WebResourceError error) {
                            if (req.isForMainFrame() && view == web)
                                post(ResponsePreview.this::failed);
                        }

                        @Override
                        public boolean onRenderProcessGone(
                                WebView view, RenderProcessGoneDetail detail) {
                            if (view == web) failed();
                            return true;
                        }
                    });
            addView(web);
            web.loadUrl(document.url);
        } catch (RuntimeException failure) {
            failed();
        }
    }

    private static String encoding(Response response, byte[] data) {
        // Let Chromium detect BOM, HTML meta and XML declarations without an HTTP charset.
        for (String part : header(response.headers(), "Content-Type").split(";")) {
            int at = part.indexOf('=');
            if (at > 0 && part.substring(0, at).trim().equalsIgnoreCase("charset"))
                return BodyContent.charset(response.headers()).name();
        }
        String prefix =
                new String(
                                data,
                                0,
                                Math.min(1024, data.length),
                                java.nio.charset.StandardCharsets.ISO_8859_1)
                        .toLowerCase(java.util.Locale.ROOT);
        boolean utf16 =
                data.length >= 2
                        && ((data[0] == (byte) 0xff && data[1] == (byte) 0xfe)
                                || (data[0] == (byte) 0xfe && data[1] == (byte) 0xff));
        if (utf16
                || (prefix.contains("<meta") && prefix.contains("charset"))
                || (prefix.contains("<?xml") && prefix.contains("encoding"))
                || prefix.startsWith("@charset")) return null;
        return "UTF-8";
    }

    private WebResourceResponse resource(String method, String url) {
        if (closed || !document.online || engine == null || !"GET".equals(method)) return denied();
        FutureTask<WebResourceResponse> call = new FutureTask<>(() -> fetch(method, url));
        calls.add(call);
        try {
            if (closed || resources.isShutdown()) return denied();
            resources.execute(call);
            return call.get();
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
            return denied();
        } catch (ExecutionException | CancellationException | RejectedExecutionException failed) {
            return denied();
        } finally {
            call.cancel(true);
            calls.remove(call);
        }
    }

    private WebResourceResponse fetch(String method, String url) throws IOException {
        URI uri = document.resource(method, url);
        var visited = new java.util.HashSet<URI>();
        while (uri != null && !closed && visited.add(uri)) {
            Response result = engine.renderResource(uri, document.transfer());
            if (closed) return denied();
            switch (result.status()) {
                case 301, 302, 303, 307, 308 -> {
                    if (visited.size() >= 4) return denied();
                    uri = document.redirect(uri, header(result.headers(), "Location"));
                }
                case 200 -> {
                    if (!result.content().omission().isEmpty()) return denied();
                    String type = HttpMessageDocument.mediaType(result.headers());
                    byte[] data =
                            BodyContent.decode(
                                    result.content(), result.headers(), document.decodeLimit());
                    if (closed || !document.accept(data.length)) return denied();
                    return new WebResourceResponse(
                            type,
                            encoding(result, data),
                            200,
                            "OK",
                            Map.of("Cache-Control", "no-store"),
                            new ByteArrayInputStream(data));
                }
                default -> {
                    return denied();
                }
            }
        }
        return denied();
    }

    private static WebResourceResponse denied() {
        return new WebResourceResponse(
                "text/plain",
                "UTF-8",
                403,
                "Blocked",
                Map.of(),
                new ByteArrayInputStream(new byte[0]));
    }

    private void releaseWeb() {
        if (web == null) return;
        WebView old = web;
        web = null;
        removeView(old);
        old.destroy();
    }

    private void stopResources() {
        resources.shutdownNow();
        for (Future<?> call : calls) call.cancel(true);
    }

    void close() {
        closed = true;
        pending.cancel(true);
        stopResources();
        releaseWeb();
        removeAllViews();
    }
}
