package io.frankheat.gingersnap;

import android.content.*;
import android.view.*;
import android.widget.*;
import androidx.test.core.app.ActivityScenario;
import androidx.test.platform.app.InstrumentationRegistry;
import com.google.android.material.bottomnavigation.BottomNavigationView;
import org.junit.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.BooleanSupplier;
import static org.junit.Assert.*;
import static io.frankheat.gingersnap.HttpCodec.*;
import static io.frankheat.gingersnap.ProxyEngine.Exchange;

public class BehaviorSettingsFlowTest {
    @Rule public final IsolatedProjectRule isolated = new IsolatedProjectRule();
    private Session session;
    private Context context;
    private ActivityScenario<MainActivity> scenario;
    private final Map<String, Object> saved = new HashMap<>();
    private SharedPreferences preferences;
    private final String[] keys = {
        "network_proxy_connect",
        "network_proxy_read",
        "network_tools_override",
        "network_tools_connect",
        "network_tools_read",
        "editor_wrap",
        "editor_numbers",
        "editor_json",
        "editor_indent",
        "render_resources",
        "render_scripts"
    };

    @Before
    public void setup() {
        context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        session = Session.get(context);
        preferences = context.getSharedPreferences("settings", 0);
        for (String key : keys)
            if (preferences.contains(key)) saved.put(key, preferences.getAll().get(key));
    }

    @After
    public void cleanup() {
        if (scenario != null) scenario.close();
        var edit = preferences.edit();
        for (String key : keys) {
            Object value = saved.get(key);
            if (value instanceof Boolean b) edit.putBoolean(key, b);
            else if (value instanceof Integer i) edit.putInt(key, i);
            else edit.remove(key);
        }
        edit.commit();
        new AppSettings(context).applyNetworkTimeouts();
    }

    private void await(BooleanSupplier condition) throws Exception {
        long end = System.currentTimeMillis() + 10000;
        while (!condition.getAsBoolean() && System.currentTimeMillis() < end) Thread.sleep(30);
        assertTrue(condition.getAsBoolean());
    }

    private void open(int id) {
        if (scenario == null) scenario = ActivityScenario.launch(MainActivity.class);
        scenario.onActivity(
                a -> {
                    ((BottomNavigationView) a.findViewById(R.id.navigation))
                            .setSelectedItemId(R.id.nav_settings);
                    SettingsTestNavigation.click(a, id);
                });
    }

    private View tag(MainActivity a, String tag) {
        return a.getWindow().getDecorView().findViewWithTag(tag);
    }

    private void awaitTag(String name) throws Exception {
        await(
                () -> {
                    boolean[] found = {false};
                    scenario.onActivity(a -> found[0] = tag(a, name) != null);
                    return found[0];
                });
    }

    @Test
    public void capturePageSavesWithoutRebuildingSwitchesAndPersistsAcrossReopen()
            throws Exception {
        open(R.id.settings_capture);
        awaitTag("capture_limit:1");
        View[] choice = {null};
        scenario.onActivity(
                a -> {
                    choice[0] = tag(a, "capture_limit:1");
                    assertEquals(View.GONE, tag(a, "capture_limit_help").getVisibility());
                    choice[0].performClick();
                    assertEquals(View.VISIBLE, tag(a, "capture_limit_help").getVisibility());
                });
        await(
                () -> {
                    try {
                        return session.capturePolicy(session.projectId()).get().limit()
                                == 64 * 1024;
                    } catch (Exception e) {
                        throw new AssertionError(e);
                    }
                });
        scenario.onActivity(a -> assertSame(choice[0], tag(a, "capture_limit:1")));
        scenario.onActivity(a -> a.findViewById(R.id.behavior_reset).performClick());
        undo();
        String owner = session.projectId();
        assertEquals(64 * 1024, session.capturePolicy(owner).get().limit());
        scenario.close();
        scenario = null;
        session.closeProject().get();
        session.openProject(owner).get();
        assertEquals(64 * 1024, session.capturePolicy(owner).get().limit());
    }

    private void timeout(MainActivity a, String tagName, String value) {
        tag(a, tagName).performClick();
        var dialog = ((BehaviorSettingsView) tag(a, "behavior_settings")).timeoutDialog;
        EditText input = dialog.getWindow().getDecorView().findViewWithTag(tagName + "_input");
        input.setText(value);
        dialog.getButton(-1).performClick();
        if (value.equals("0")) {
            assertTrue(dialog.isShowing());
            dialog.dismiss();
        } else assertFalse(dialog.isShowing());
    }

    private void undo() throws Exception {
        await(
                () -> {
                    boolean[] ready = {false};
                    scenario.onActivity(
                            a -> {
                                View action =
                                        a.findViewById(
                                                com.google.android.material.R.id.snackbar_action);
                                ready[0] = action != null && action.isShown();
                            });
                    return ready[0];
                });
        scenario.onActivity(
                a ->
                        a.findViewById(com.google.android.material.R.id.snackbar_action)
                                .performClick());
    }

    @Test
    public void networkPageRejectsInvalidValuesAndSeparatesTools() throws Exception {
        open(R.id.settings_network);
        NetworkTimeouts original = new AppSettings(context).networkTimeouts(false);
        scenario.onActivity(
                a -> {
                    timeout(a, "network_connect", "0");
                });
        assertEquals(original, new AppSettings(context).networkTimeouts(false));
        scenario.onActivity(
                a -> {
                    timeout(a, "network_connect", "12");
                    timeout(a, "network_read", "45");
                    ((CompoundButton) tag(a, "network_override")).setChecked(true);
                    timeout(a, "network_tools_connect", "8");
                    timeout(a, "network_tools_read", "90");
                });
        assertEquals(new NetworkTimeouts(12, 45), NetworkTimeouts.current(false));
        assertEquals(new NetworkTimeouts(8, 90), NetworkTimeouts.current(true));
        scenario.onActivity(
                a -> {
                    a.findViewById(R.id.behavior_reset).performClick();
                });
        assertEquals(NetworkTimeouts.DEFAULT, NetworkTimeouts.current(false));
        assertEquals(NetworkTimeouts.DEFAULT, NetworkTimeouts.current(true));
        undo();
        assertEquals(new NetworkTimeouts(12, 45), NetworkTimeouts.current(false));
        assertEquals(new NetworkTimeouts(8, 90), NetworkTimeouts.current(true));
    }

    @Test
    public void automaticNetworkAndEditorChoicesSurviveRecreation() throws Exception {
        open(R.id.settings_network);
        scenario.onActivity(
                a -> {
                    timeout(a, "network_connect", "17");
                    ((CompoundButton) tag(a, "network_override")).setChecked(true);
                    timeout(a, "network_tools_read", "91");
                });
        scenario.recreate();
        scenario.onActivity(
                a -> {
                    assertEquals(17, NetworkTimeouts.current(false).connect());
                    assertTrue(((CompoundButton) tag(a, "network_override")).isChecked());
                    assertEquals(91, NetworkTimeouts.current(true).read());
                });
        open(R.id.settings_editor);
        scenario.onActivity(
                a -> {
                    ((CompoundButton) tag(a, "editor_wrap")).setChecked(false);
                    tag(a, "editor_indent:1").performClick();
                    ((CompoundButton) tag(a, "render_resources")).setChecked(true);
                    ((CompoundButton) tag(a, "render_scripts")).setChecked(true);
                    assertTrue(new EditorPreferences(a).resources());
                    assertTrue(new EditorPreferences(a).scripts());
                    assertFalse(new EditorPreferences(a).wrap());
                    assertEquals(4, new EditorPreferences(a).indent());
                    a.findViewById(R.id.behavior_reset).performClick();
                    assertTrue(new EditorPreferences(a).wrap());
                    assertFalse(new EditorPreferences(a).resources());
                    assertFalse(new EditorPreferences(a).scripts());
                    assertEquals(2, new EditorPreferences(a).indent());
                });
        undo();
        scenario.recreate();
        scenario.onActivity(
                a -> {
                    assertFalse(((CompoundButton) tag(a, "editor_wrap")).isChecked());
                    assertTrue(((CompoundButton) tag(a, "render_resources")).isChecked());
                    assertTrue(((CompoundButton) tag(a, "render_scripts")).isChecked());
                    assertTrue(((CompoundButton) tag(a, "editor_indent:1")).isChecked());
                });
    }

    @Test
    public void editorOptionsApplyToTypingAndBothNumberedViews() {
        scenario = ActivityScenario.launch(MainActivity.class);
        scenario.onActivity(
                a -> {
                    new EditorPreferences(a).save(false, false, false, 4);
                    var field = new NumberedMessageEditText(a);
                    field.setInputType(
                            android.text.InputType.TYPE_CLASS_TEXT
                                    | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE);
                    field.setText("POST / HTTP/1.1\nContent-Type: application/json\n\n");
                    field.setSelection(field.length());
                    var input =
                            field.onCreateInputConnection(
                                    new android.view.inputmethod.EditorInfo());
                    assertNotNull(input);
                    input.commitText("{", 1);
                    assertTrue(field.getText().toString().endsWith("\n{"));
                    field.numbering(1, true, 3, false);
                    field.measure(
                            View.MeasureSpec.makeMeasureSpec(240, View.MeasureSpec.EXACTLY),
                            View.MeasureSpec.makeMeasureSpec(2000, View.MeasureSpec.AT_MOST));
                    field.layout(0, 0, 240, field.getMeasuredHeight());
                    assertEquals(0, field.numberForVisualLine(0));
                    var text = new NumberedMessageTextView(a);
                    text.setText("abcdefgh ".repeat(30));
                    text.numbering(true, 1, true, 1, false);
                    text.measure(
                            View.MeasureSpec.makeMeasureSpec(240, View.MeasureSpec.EXACTLY),
                            View.MeasureSpec.makeMeasureSpec(2000, View.MeasureSpec.AT_MOST));
                    text.layout(0, 0, 240, text.getMeasuredHeight());
                    assertEquals(1, text.getLayout().getLineCount());
                    assertEquals(0, text.numberForVisualLine(0));
                    new EditorPreferences(a).save(true, true, true, 4);
                    var assisted = new NumberedMessageEditText(a);
                    assisted.setInputType(
                            android.text.InputType.TYPE_CLASS_TEXT
                                    | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE);
                    assisted.setText("POST / HTTP/1.1\nContent-Type: application/json\n\n");
                    assisted.setSelection(assisted.length());
                    assisted.onCreateInputConnection(new android.view.inputmethod.EditorInfo())
                            .commitText("{", 1);
                    assertTrue(assisted.getText().toString().endsWith("{\n    \n}"));
                });
    }

    @Test
    public void settingsPagesHaveReadableLightAndDarkLayouts() throws Exception {
        var settings = new AppSettings(context);
        int previous = settings.themeMode();
        try {
            for (int mode :
                    new int[] {
                        androidx.appcompat.app.AppCompatDelegate.MODE_NIGHT_NO,
                        androidx.appcompat.app.AppCompatDelegate.MODE_NIGHT_YES
                    }) {
                settings.setThemeMode(mode);
                InstrumentationRegistry.getInstrumentation()
                        .runOnMainSync(
                                () ->
                                        androidx.appcompat.app.AppCompatDelegate
                                                .setDefaultNightMode(mode));
                for (int page :
                        new int[] {
                            R.id.settings_capture, R.id.settings_network, R.id.settings_editor
                        }) {
                    open(page);
                    if (page == R.id.settings_capture) awaitTag("capture_limit:1");
                    scenario.onActivity(
                            a -> {
                                var view =
                                        (BehaviorSettingsView)
                                                a.getWindow()
                                                        .getDecorView()
                                                        .findViewWithTag("behavior_settings");
                                assertNotNull(view);
                                assertTrue(view.getWidth() > 100);
                                assertNotNull(a.findViewById(R.id.behavior_reset));
                                String selected =
                                        page == R.id.settings_capture
                                                ? "capture_bodies:0"
                                                : page == R.id.settings_editor
                                                        ? "editor_indent:0"
                                                        : null;
                                if (selected != null) {
                                    var chip =
                                            (com.google.android.material.chip.Chip)
                                                    tag(a, selected);
                                    int background =
                                            chip.getChipBackgroundColor()
                                                    .getColorForState(chip.getDrawableState(), 0);
                                    assertTrue(
                                            "Selected chip text contrast",
                                            androidx.core.graphics.ColorUtils.calculateContrast(
                                                            chip.getCurrentTextColor(), background)
                                                    >= 4.5);
                                }
                            });
                    Thread.sleep(300);
                    var bitmap =
                            InstrumentationRegistry.getInstrumentation()
                                    .getUiAutomation()
                                    .takeScreenshot();
                    String label =
                            page == R.id.settings_capture
                                    ? "capture"
                                    : page == R.id.settings_network ? "network" : "editor";
                    try (var output =
                            new FileOutputStream(
                                    new File(
                                            context.getCacheDir(),
                                            "behavior-"
                                                    + label
                                                    + (mode
                                                                    == androidx.appcompat.app
                                                                            .AppCompatDelegate
                                                                            .MODE_NIGHT_NO
                                                            ? "-light.png"
                                                            : "-dark.png")))) {
                        bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, output);
                    } finally {
                        bitmap.recycle();
                    }
                }
                scenario.onActivity(
                        a ->
                                a.setRequestedOrientation(
                                        android.content.pm.ActivityInfo
                                                .SCREEN_ORIENTATION_LANDSCAPE));
                await(
                        () -> {
                            boolean[] landscape = {false};
                            scenario.onActivity(
                                    a ->
                                            landscape[0] =
                                                    a.getResources().getConfiguration().orientation
                                                            == android.content.res.Configuration
                                                                    .ORIENTATION_LANDSCAPE);
                            return landscape[0];
                        });
                open(R.id.settings_network);
                scenario.onActivity(
                        a -> {
                            var scroll = (ScrollView) a.findViewById(R.id.settings_screen);
                            scroll.fullScroll(View.FOCUS_DOWN);
                            assertNotNull(a.findViewById(R.id.behavior_reset));
                        });
                Thread.sleep(300);
                var landscape =
                        InstrumentationRegistry.getInstrumentation()
                                .getUiAutomation()
                                .takeScreenshot();
                try (var output =
                        new FileOutputStream(
                                new File(
                                        context.getCacheDir(),
                                        "behavior-network-landscape"
                                                + (mode
                                                                == androidx.appcompat.app
                                                                        .AppCompatDelegate
                                                                        .MODE_NIGHT_NO
                                                        ? "-light.png"
                                                        : "-dark.png")))) {
                    landscape.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, output);
                } finally {
                    landscape.recycle();
                }
                scenario.onActivity(
                        a ->
                                a.setRequestedOrientation(
                                        android.content.pm.ActivityInfo
                                                .SCREEN_ORIENTATION_PORTRAIT));
                scenario.close();
                scenario = null;
            }
        } finally {
            settings.setThemeMode(previous);
            InstrumentationRegistry.getInstrumentation()
                    .runOnMainSync(
                            () ->
                                    androidx.appcompat.app.AppCompatDelegate.setDefaultNightMode(
                                            previous));
        }
    }

    private Exchange exchange(String id, byte[] bytes) {
        return new Exchange(
                id,
                1,
                "Browser",
                new Request(
                        "POST",
                        URI.create("https://example.com/a"),
                        List.of(new Header("Content-Length", Integer.toString(bytes.length))),
                        bytes),
                new Response(
                        200,
                        "OK",
                        List.of(new Header("Content-Length", Integer.toString(bytes.length))),
                        bytes),
                "Completed",
                1,
                "");
    }

    @Test
    public void captureMetadataAndOriginalsSurviveReloadAndPolicyChanges() throws Exception {
        String name = "capture-policy-" + UUID.randomUUID() + ".db";
        byte[] bytes = new byte[80 * 1024];
        Arrays.fill(bytes, (byte) 'x');
        HistoryStore store = new HistoryStore(context, name);
        try {
            store.saveCapturePolicy(
                    "default", new CapturePolicy(CapturePolicy.Bodies.BOTH, 64 * 1024));
            var complete = exchange("limited", bytes);
            store.save(
                    "default",
                    new Exchange(
                            complete.id(),
                            complete.time(),
                            complete.source(),
                            complete.request(),
                            null,
                            "Pending",
                            0,
                            ""));
            store.saveCapturePolicy("default", new CapturePolicy(CapturePolicy.Bodies.NONE, 0));
            store.save("default", complete.originals(complete.request(), complete.response()));
            int filesBefore = store.bodyDirectory().list().length;
            store.save("default", exchange("disabled", bytes));
            assertEquals(
                    "Omitted bodies must not allocate body files",
                    filesBefore,
                    store.bodyDirectory().list().length);
            store.cleanupBodies();
            store.close();
            store = new HistoryStore(context, name);
            var restored = store.get("default", "limited");
            assertEquals(64 * 1024, restored.request().content().length());
            assertEquals(64 * 1024, restored.originalResponse().content().length());
            assertTrue(restored.response().content().omission().contains("Partial"));
            assertEquals(bytes.length, restored.responseBytes());
            assertFalse(DownloadController.completeCapture(restored));
            assertEquals(0, store.get("default", "disabled").response().content().length());
            assertEquals(
                    new CapturePolicy(CapturePolicy.Bodies.NONE, 0),
                    store.capturePolicy("default"));
            var clearing = store.clearRecords("default");
            assertEquals(2, clearing.requests());
            var plan = store.prepareCleanup("default");
            HistoryStore.CleanupBatch cleanup;
            do {
                cleanup = store.cleanupClearedHistory(plan, HistoryStore.CLEANUP_BATCH_SIZE);
            } while (cleanup.hasMore());
            assertTrue(store.pendingHistoryCleanup().isEmpty());
            assertEquals(
                    new CapturePolicy(CapturePolicy.Bodies.NONE, 0),
                    store.capturePolicy("default"));
        } finally {
            File folder = store.bodyDirectory();
            store.close();
            if (folder.isDirectory()) for (File file : folder.listFiles()) file.delete();
            folder.delete();
            context.deleteDatabase(name);
        }
    }

    @Test
    public void captureLimitDoesNotTruncateBytesDeliveredThroughProxy() throws Exception {
        session.saveCapturePolicy(
                        session.projectId(),
                        new CapturePolicy(CapturePolicy.Bodies.BOTH, 64 * 1024))
                .get();
        session.startProxy();
        session.engine.setIntercept(false);
        byte[] bytes = new byte[120 * 1024];
        Arrays.fill(bytes, (byte) 'b');
        ExecutorService io = Executors.newSingleThreadExecutor();
        try (ServerSocket origin = new ServerSocket(0, 4, InetAddress.getByName("127.0.0.1"))) {
            var serving =
                    io.submit(
                            () -> {
                                try (Socket socket = origin.accept()) {
                                    readHead(socket.getInputStream());
                                    writeResponse(
                                            socket.getOutputStream(),
                                            new Response(
                                                    200,
                                                    "OK",
                                                    List.of(
                                                            new Header(
                                                                    "Content-Type",
                                                                    "application/octet-stream")),
                                                    bytes),
                                            false);
                                } catch (IOException e) {
                                    throw new UncheckedIOException(e);
                                }
                            });
            String url = "http://127.0.0.1:" + origin.getLocalPort() + "/capture-test";
            try (Socket browser = new Socket("127.0.0.1", session.engine.port())) {
                browser.setSoTimeout(10000);
                browser.getOutputStream()
                        .write(
                                ("GET "
                                                + url
                                                + " HTTP/1.1\r\nHost: 127.0.0.1:"
                                                + origin.getLocalPort()
                                                + "\r\nConnection: close\r\n\r\n")
                                        .getBytes(StandardCharsets.US_ASCII));
                var head = readHead(browser.getInputStream());
                assertArrayEquals(bytes, readBody(browser.getInputStream(), head.headers(), true));
            }
            serving.get(5, TimeUnit.SECONDS);
            await(
                    () ->
                            session.history().stream()
                                    .anyMatch(
                                            e ->
                                                    e.request().uri().toString().equals(url)
                                                            && e.response() != null));
            session.flush().get();
            var preview =
                    session.history().stream()
                            .filter(
                                    e ->
                                            e.request().uri().toString().equals(url)
                                                    && e.response() != null)
                            .findFirst()
                            .orElseThrow();
            var saved = session.exchange(session.projectId(), preview.id()).get();
            assertEquals(64 * 1024, saved.response().content().length());
            assertEquals(bytes.length, saved.responseBytes());
            assertTrue(saved.response().content().omission().contains("Partial"));
        } finally {
            io.shutdownNow();
        }
    }

    @Test
    public void changingIndentRefreshesExistingPrettyWithoutChangingRawOrManualEdits()
            throws Exception {
        preferences.edit().putInt("editor_indent", 2).commit();
        scenario = ActivityScenario.launch(MainActivity.class);
        String body = "{\"items\":[1,2]}";
        scenario.onActivity(
                a -> {
                    ((BottomNavigationView) a.findViewById(R.id.navigation))
                            .setSelectedItemId(R.id.nav_tools);
                    ((com.google.android.material.tabs.TabLayout) a.findViewById(R.id.tool_tabs))
                            .getTabAt(2)
                            .select();
                    EditText field = a.findViewById(R.id.repeater_raw);
                    field.setText(
                            "POST / HTTP/1.1\nHost: example.com\nContent-Type: application/json\n\n"
                                    + body);
                    var workspace = RepeaterUi.workspace(a);
                    workspace.currentMode(HttpMessageDocument.Mode.RAW);
                    workspace.currentMode(HttpMessageDocument.Mode.PRETTY);
                    assertTrue(field.getText().toString().contains("\n  \"items\": ["));
                });
        changeIndent(1);
        String[] manual = new String[1];
        scenario.onActivity(
                a -> {
                    EditText field = a.findViewById(R.id.repeater_raw);
                    String pretty = field.getText().toString();
                    assertTrue(pretty, pretty.contains("\n    \"items\": [\n        1,"));
                    var workspace = RepeaterUi.workspace(a);
                    workspace.currentMode(HttpMessageDocument.Mode.RAW);
                    assertTrue(field.getText().toString().endsWith(body));
                    workspace.currentMode(HttpMessageDocument.Mode.PRETTY);
                    manual[0] = field.getText().toString().replace("        1,", "   42,");
                    field.setText(manual[0]);
                });
        changeIndent(0);
        scenario.onActivity(
                a ->
                        assertEquals(
                                manual[0],
                                ((EditText) a.findViewById(R.id.repeater_raw))
                                        .getText()
                                        .toString()));
    }

    @Test
    public void historyUsesCurrentIndentForBothSidesOfAnExistingExchange() throws Exception {
        preferences.edit().putInt("editor_indent", 2).commit();
        scenario = ActivityScenario.launch(MainActivity.class);
        byte[] bytes = "{\"items\":[1]}".getBytes(StandardCharsets.UTF_8);
        var headers = List.of(new Header("Content-Type", "application/json"));
        String id = UUID.randomUUID().toString();
        session.exchange(
                new Exchange(
                        id,
                        System.currentTimeMillis(),
                        "Browser",
                        new Request("POST", URI.create("https://example.test/"), headers, bytes),
                        new Response(200, "OK", headers, bytes),
                        "Completed",
                        1,
                        ""));
        session.flush().get(10, TimeUnit.SECONDS);
        changeIndent(1);
        var saved = session.exchange(session.projectId(), id).get(10, TimeUnit.SECONDS);
        assertArrayEquals(bytes, saved.request().body());
        assertArrayEquals(bytes, saved.response().body());
        ExchangeDetailsDialog[] details = new ExchangeDetailsDialog[1];
        scenario.onActivity(
                a -> {
                    details[0] = new ExchangeDetailsDialog(a, saved, Map.of());
                    details[0].show();
                });
        try {
            for (int list :
                    new int[] {R.id.exchange_message_list, R.id.exchange_response_message_list}) {
                await(
                        () -> {
                            boolean[] formatted = {false};
                            scenario.onActivity(
                                    a -> {
                                        var view =
                                                (HttpMessageView)
                                                        details[0].findViewById(list).getParent();
                                        formatted[0] =
                                                view.searchText()
                                                        .toString()
                                                        .contains("\n    \"items\": [\n        1");
                                    });
                            return formatted[0];
                        });
            }
        } finally {
            scenario.onActivity(a -> details[0].dismiss());
        }
    }

    private void changeIndent(int index) throws Exception {
        open(R.id.settings_editor);
        MainActivity[] old = new MainActivity[1];
        scenario.onActivity(
                a -> {
                    old[0] = a;
                    tag(a, "editor_indent:" + index).performClick();
                    ((BottomNavigationView) a.findViewById(R.id.navigation))
                            .setSelectedItemId(R.id.nav_tools);
                });
        await(
                () -> {
                    boolean[] ready = {false};
                    scenario.onActivity(a -> ready[0] = a != old[0] && a.hasWindowFocus());
                    return ready[0];
                });
    }
}
