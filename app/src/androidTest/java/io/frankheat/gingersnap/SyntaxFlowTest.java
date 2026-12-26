package io.frankheat.gingersnap;

import android.content.Context;
import android.text.Spanned;
import android.text.style.BackgroundColorSpan;
import android.widget.EditText;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.core.graphics.ColorUtils;
import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.tabs.TabLayout;
import org.junit.*;
import org.junit.runner.RunWith;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class SyntaxFlowTest {
    @Rule public final IsolatedProjectRule isolatedProject = new IsolatedProjectRule();
    private ActivityScenario<MainActivity> scenario;
    private AppSettings preferences;
    private String originalTheme;
    private static final String MESSAGE =
            "POST /api/items?limit=10 HTTP/1.1\nHost: example.com\nContent-Type: application/json\n\n{\"emoji\":\"🚀\",\"active\":true,\"count\":42}";

    @Before
    public void setup() throws Exception {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        context.getSharedPreferences("MainActivity", Context.MODE_PRIVATE)
                .edit()
                .putBoolean("introduced", true)
                .commit();
        preferences = new AppSettings(context);
        originalTheme =
                context.getSharedPreferences("settings", Context.MODE_PRIVATE)
                        .getString("message_theme", null);
        preferences.setMessageTheme(AppSettings.MessageTheme.GITHUB);
        scenario = ActivityScenario.launch(MainActivity.class);
        Thread.sleep(500);
        scenario.onActivity(
                a -> {
                    ((BottomNavigationView) a.findViewById(R.id.navigation))
                            .setSelectedItemId(R.id.nav_tools);
                    ((TabLayout) a.findViewById(R.id.tool_tabs)).getTabAt(2).select();
                });
    }

    @After
    public void cleanup() {
        if (scenario != null) scenario.close();
        InstrumentationRegistry.getInstrumentation()
                .getTargetContext()
                .getSharedPreferences("settings", Context.MODE_PRIVATE)
                .edit()
                .putString("message_theme", originalTheme)
                .commit();
    }

    private void awaitColors(boolean expected) throws Exception {
        for (int i = 0; i < 60; i++) {
            AtomicInteger count = new AtomicInteger();
            scenario.onActivity(
                    a -> {
                        Spanned s = ((EditText) a.findViewById(R.id.repeater_raw)).getText();
                        count.set(
                                s.getSpans(
                                                0,
                                                s.length(),
                                                android.text.style.ForegroundColorSpan.class)
                                        .length);
                    });
            if (expected ? count.get() > 5 : count.get() == 0) return;
            Thread.sleep(50);
        }
        fail("Unexpected syntax span count");
    }

    @Test
    public void petrolIsDefaultAndHighlightsQueryWithoutEditingIt() throws Exception {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        context.getSharedPreferences("settings", Context.MODE_PRIVATE)
                .edit()
                .remove("message_theme")
                .apply();
        assertEquals(AppSettings.MessageTheme.PETROL, preferences.messageTheme());
        preferences.setMessageTheme(AppSettings.MessageTheme.GITHUB);
        scenario.onActivity(
                a -> {
                    ((EditText) a.findViewById(R.id.repeater_raw)).setText(MESSAGE);
                    ((BottomNavigationView) a.findViewById(R.id.navigation))
                            .setSelectedItemId(R.id.nav_settings);
                    SettingsTestNavigation.click(a, R.id.settings_editor);
                    a.findViewById(R.id.syntax_petrol).performClick();
                });
        Thread.sleep(800);
        awaitColors(true);
        assertEquals(AppSettings.MessageTheme.PETROL, preferences.messageTheme());
        scenario.onActivity(
                a -> {
                    Spanned text = ((EditText) a.findViewById(R.id.repeater_raw)).getText();
                    assertEquals(MESSAGE, text.toString());
                    for (String part : List.of("limit", "=", "10")) {
                        int start = MESSAGE.indexOf(part);
                        int end = start + part.length();
                        var spans = text.getSpans(start, end, TrafficHighlighter.SyntaxColor.class);
                        assertEquals(1, spans.length);
                        assertEquals(start, text.getSpanStart(spans[0]));
                        assertEquals(end, text.getSpanEnd(spans[0]));
                    }
                });
    }

    @Test
    public void petrolColorsRemainReadableInBothModes() {
        for (boolean dark : List.of(false, true)) {
            var palette = new HttpTheme(dark, AppSettings.MessageTheme.PETROL);
            for (var kind : HttpSyntax.Kind.values())
                assertTrue(
                        kind.name(),
                        ColorUtils.calculateContrast(palette.color(kind), palette.background)
                                >= (dark ? 4.5 : 7.0));
        }
    }

    @Test
    public void methodIsColoredBeforeTheFirstFrameInEditableAndReadOnlyMessages() {
        scenario.onActivity(
                a -> {
                    for (android.widget.TextView view :
                            List.of(
                                    (android.widget.TextView) a.findViewById(R.id.repeater_raw),
                                    new NumberedMessageTextView(a))) {
                        TrafficHighlighter.attach(view);
                        for (String body : List.of("", "x".repeat(20000))) {
                            view.setText("GET / HTTP/1.1\nHost: example.test\n\n" + body);
                            Spanned text = (Spanned) view.getText();
                            assertEquals(
                                    "GET must already have its syntax color before returning to the UI loop",
                                    1,
                                    text.getSpans(0, 3, TrafficHighlighter.SyntaxColor.class)
                                            .length);
                            assertEquals("GET", text.subSequence(0, 3).toString());
                        }
                    }
                });
    }

    @Test
    public void editingPreservesExactTextSelectionAndOtherSpans() throws Exception {
        BackgroundColorSpan other = new BackgroundColorSpan(0xff777777);
        scenario.onActivity(
                a -> {
                    EditText editor = a.findViewById(R.id.repeater_raw);
                    editor.setText(MESSAGE);
                    editor.setSelection(8, 12);
                    editor.getText().setSpan(other, 0, 4, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                });
        awaitColors(true);
        scenario.onActivity(
                a -> {
                    EditText editor = a.findViewById(R.id.repeater_raw);
                    assertEquals(MESSAGE, editor.getText().toString());
                    assertEquals(8, editor.getSelectionStart());
                    assertEquals(12, editor.getSelectionEnd());
                    assertEquals(0, editor.getText().getSpanStart(other));
                    int background =
                            new HttpTheme(
                                            TrafficHighlighter.isDark(a),
                                            AppSettings.MessageTheme.GITHUB)
                                    .background;
                    Set<Integer> colors = new HashSet<>();
                    for (TrafficHighlighter.SyntaxColor color :
                            editor.getText()
                                    .getSpans(
                                            0,
                                            editor.length(),
                                            TrafficHighlighter.SyntaxColor.class)) {
                        colors.add(color.getForegroundColor());
                        assertTrue(
                                ColorUtils.calculateContrast(color.getForegroundColor(), background)
                                        >= 4.5);
                    }
                    assertEquals(3, colors.size());
                    assertEquals(
                            0,
                            editor.getText()
                                    .getSpans(
                                            0,
                                            editor.length(),
                                            android.text.style.MetricAffectingSpan.class)
                                    .length);
                    editor.getText().append("\n");
                    editor.setSelection(editor.length());
                });
        Thread.sleep(300);
        scenario.onActivity(
                a -> {
                    EditText editor = a.findViewById(R.id.repeater_raw);
                    assertEquals(MESSAGE + "\n", editor.getText().toString());
                    assertEquals(editor.length(), editor.getSelectionStart());
                });
    }

    @Test
    public void headerValuesHaveSameForegroundAndBodyKeepsItsOwnSyntax() throws Exception {
        String message =
                "POST /?limit=10 HTTP/1.1\r\nHost: example.com\r\nContent-Type: application/json\r\nContent-Length: 11\r\nCookie: sid=abc; n=2\r\nX-Boolean: true\r\n\r\n{\"ok\":true}";
        scenario.onActivity(a -> ((EditText) a.findViewById(R.id.repeater_raw)).setText(message));
        awaitColors(true);
        scenario.onActivity(
                a -> {
                    EditText editor = a.findViewById(R.id.repeater_raw);
                    Spanned text = editor.getText();
                    for (String value :
                            List.of(
                                    "example.com",
                                    "application/json",
                                    "11",
                                    "sid=abc; n=2",
                                    "true")) {
                        int start = message.indexOf(value);
                        assertEquals(
                                "Header value must use base foreground: " + value,
                                0,
                                text.getSpans(
                                                start,
                                                start + value.length(),
                                                TrafficHighlighter.SyntaxColor.class)
                                        .length);
                    }
                    assertEquals(message, editor.getText().toString());
                    int body = message.lastIndexOf('{');
                    assertTrue(
                            text.getSpans(body, text.length(), TrafficHighlighter.SyntaxColor.class)
                                            .length
                                    >= 2);
                });
    }

    @Test
    public void syntaxThemeChangesKeepRequestAndAppPalette() throws Exception {
        AtomicInteger primary = new AtomicInteger();
        scenario.onActivity(
                a -> {
                    ((EditText) a.findViewById(R.id.repeater_raw)).setText(MESSAGE);
                    primary.set(
                            MaterialColors.getColor(
                                    a, androidx.appcompat.R.attr.colorPrimary, "test"));
                });
        awaitColors(true);
        scenario.onActivity(
                a -> {
                    ((BottomNavigationView) a.findViewById(R.id.navigation))
                            .setSelectedItemId(R.id.nav_settings);
                    SettingsTestNavigation.click(a, R.id.settings_editor);
                    a.findViewById(R.id.syntax_plain).performClick();
                });
        Thread.sleep(800);
        awaitColors(false);
        scenario.onActivity(
                a -> {
                    assertEquals(
                            MESSAGE,
                            ((EditText) a.findViewById(R.id.repeater_raw)).getText().toString());
                    a.findViewById(R.id.syntax_github).performClick();
                });
        Thread.sleep(800);
        awaitColors(true);
        scenario.onActivity(
                a -> {
                    assertEquals(
                            MESSAGE,
                            ((EditText) a.findViewById(R.id.repeater_raw)).getText().toString());
                    assertEquals(
                            primary.get(),
                            MaterialColors.getColor(
                                    a, androidx.appcompat.R.attr.colorPrimary, "test"));
                    Spanned preview =
                            (Spanned)
                                    ((android.widget.TextView) a.findViewById(R.id.syntax_preview))
                                            .getText();
                    assertTrue(
                            preview.getSpans(
                                                    0,
                                                    preview.length(),
                                                    TrafficHighlighter.SyntaxColor.class)
                                            .length
                                    > 5);
                });
        assertEquals(
                AppSettings.MessageTheme.GITHUB,
                new AppSettings(InstrumentationRegistry.getInstrumentation().getTargetContext())
                        .messageTheme());
    }

    @Test
    public void historyHighlightsPlainTextJsonInHttp2Request() throws Exception {
        preferences.setMessageTheme(AppSettings.MessageTheme.PETROL);
        String body = "{\"stats\":[{\"count\":42,\"active\":false}]}";
        var request =
                new HttpCodec.Request(
                        "POST",
                        java.net.URI.create("https://example.com/stats"),
                        List.of(new HttpCodec.Header("content-type", "text/plain;charset=UTF-8")),
                        body.getBytes(java.nio.charset.StandardCharsets.UTF_8),
                        HttpCodec.Protocol.HTTP_2);
        HttpMessageView[] view = new HttpMessageView[1];
        scenario.onActivity(
                a -> {
                    view[0] = new HttpMessageView(a, R.id.exchange_raw);
                    a.addContentView(view[0], new android.view.ViewGroup.LayoutParams(-1, -1));
                    view[0].request(request);
                });
        try {
            boolean[] ready = {false};
            for (int i = 0; i < 60; i++) {
                scenario.onActivity(
                        a -> {
                            android.widget.TextView t = view[0].findViewById(R.id.exchange_raw);
                            if (t == null || !t.getText().toString().endsWith(body)) return;
                            Spanned text = (Spanned) t.getText();
                            var theme =
                                    new HttpTheme(
                                            TrafficHighlighter.isDark(a),
                                            AppSettings.MessageTheme.PETROL);
                            for (var entry :
                                    Map.of(
                                                    "\"stats\"",
                                                    HttpSyntax.Kind.KEY,
                                                    "42",
                                                    HttpSyntax.Kind.NUMBER,
                                                    "false",
                                                    HttpSyntax.Kind.LITERAL)
                                            .entrySet()) {
                                int start = text.toString().lastIndexOf(entry.getKey());
                                var colors =
                                        text.getSpans(
                                                start,
                                                start + 1,
                                                TrafficHighlighter.SyntaxColor.class);
                                assertEquals(1, colors.length);
                                assertEquals(
                                        theme.color(entry.getValue()),
                                        colors[0].getForegroundColor());
                            }
                            ready[0] = true;
                        });
                if (ready[0]) return;
                Thread.sleep(50);
            }
            fail("HTTP/2 request was not displayed");
        } finally {
            scenario.onActivity(
                    a -> {
                        view[0].dispose();
                        ((android.view.ViewGroup) view[0].getParent()).removeView(view[0]);
                    });
        }
    }
}
