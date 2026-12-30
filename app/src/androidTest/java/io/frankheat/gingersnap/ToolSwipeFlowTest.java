package io.frankheat.gingersnap;

import android.graphics.Rect;
import android.os.SystemClock;
import android.view.*;
import android.widget.*;
import androidx.recyclerview.widget.RecyclerView;
import androidx.test.core.app.ActivityScenario;
import androidx.test.platform.app.InstrumentationRegistry;
import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.google.android.material.tabs.TabLayout;
import java.net.URI;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import org.junit.*;
import static io.frankheat.gingersnap.ToolLayout.Tool;
import static io.frankheat.gingersnap.ToolLayout.Tool.*;
import static org.junit.Assert.*;

public class ToolSwipeFlowTest {
    @Rule public final IsolatedProjectRule isolated = new IsolatedProjectRule();
    private ActivityScenario<MainActivity> scenario;
    private AppSettings prefs;
    private int width;

    @Before
    public void setup() throws Exception {
        var context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        prefs = new AppSettings(context);
        Session session = Session.get(context);
        var req =
                new HttpCodec.Request(
                        "GET", URI.create("https://orbit.test/sample"), List.of(), new byte[0]);
        session.exchange(
                new ProxyEngine.Exchange(
                        "swipe",
                        1,
                        "Browser",
                        req,
                        new HttpCodec.Response(200, "OK", List.of(), new byte[0]),
                        "Completed",
                        1,
                        ""));
        session.intruder
                .create(session.projectId(), IntruderSpec.from(req))
                .get(10, TimeUnit.SECONDS);
        session.flush().get(10, TimeUnit.SECONDS);
        scenario = ActivityScenario.launch(MainActivity.class);
        open(HISTORY);
        width = read(a -> a.getWindow().getDecorView().getWidth());
    }

    @After
    public void cleanup() {
        if (scenario != null) scenario.close();
    }

    private <T> T read(Function<MainActivity, T> fn) {
        AtomicReference<T> out = new AtomicReference<>();
        scenario.onActivity(a -> out.set(fn.apply(a)));
        return out.get();
    }

    private void open(Tool tool) throws Exception {
        scenario.onActivity(
                a -> {
                    ((BottomNavigationView) a.findViewById(R.id.navigation))
                            .setSelectedItemId(R.id.nav_tools);
                    TabLayout tabs = a.findViewById(R.id.tool_tabs);
                    for (int i = 0; i < tabs.getTabCount(); i++)
                        if (tabs.getTabAt(i).getTag() == tool && i != tabs.getSelectedTabPosition())
                            tabs.getTabAt(i).select();
                });
        expect(tool);
    }

    private void expect(Tool tool) throws Exception {
        Thread.sleep(370);
        scenario.onActivity(
                a -> {
                    TabLayout tabs = a.findViewById(R.id.tool_tabs);
                    assertEquals(tool, tabs.getTabAt(tabs.getSelectedTabPosition()).getTag());
                    assertEquals(
                            R.id.nav_tools,
                            ((BottomNavigationView) a.findViewById(R.id.navigation))
                                    .getSelectedItemId());
                    assertTrue("Window focus " + tool, a.hasWindowFocus());
                });
    }

    private Rect rect(int id) {
        return read(
                a -> {
                    View v = a.findViewById(id);
                    if (id == R.id.history_list) v = ((RecyclerView) v).getChildAt(0);
                    Rect r = new Rect();
                    assertNotNull(v);
                    assertTrue(
                            a.getResources().getResourceEntryName(id), v.getGlobalVisibleRect(r));
                    return r;
                });
    }

    private void input(long down, int action, float x, float y) {
        MotionEvent e = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x, y, 0);
        e.setSource(InputDevice.SOURCE_TOUCHSCREEN);
        try {
            assertTrue(
                    InstrumentationRegistry.getInstrumentation()
                            .getUiAutomation()
                            .injectInputEvent(e, true));
        } finally {
            e.recycle();
        }
    }

    private void move(int id, float change, Tool expected) throws Exception {
        Rect r = rect(id);
        drag(r.centerX(), r.centerY(), change, false);
        expect(expected);
    }

    private void drag(float x, float y, float change, boolean cancel) throws Exception {
        long start = SystemClock.uptimeMillis();
        input(start, MotionEvent.ACTION_DOWN, x, y);
        for (int i = 1; i <= 8; i++) {
            input(start, MotionEvent.ACTION_MOVE, x + width * change * i / 8, y);
            Thread.sleep(15);
        }
        input(
                start,
                cancel ? MotionEvent.ACTION_CANCEL : MotionEvent.ACTION_UP,
                x + width * change,
                y);
    }

    @Test
    public void visitsAllToolsUsingCardsButtonsAndHeaders() throws Exception {
        move(R.id.history_list, -.38f, INTERCEPT);
        move(R.id.intercept_settings, -.42f, REPEATER);
        move(R.id.repeater_session_picker, -.45f, INTRUDER);
        move(R.id.intruder_session_options, -.45f, SITEMAP);
        move(R.id.sitemap_tree, -.38f, RULES);
        move(R.id.rules_scope, -.38f, NOTES);
        move(R.id.notes_options, -.42f, NOTES);
        move(R.id.nav_tools, .33f, RULES);
    }

    private void previewEvent(MainActivity activity, long down, int action, float x, float y) {
        MotionEvent event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x, y, 0);
        event.setSource(InputDevice.SOURCE_TOUCHSCREEN);
        try {
            activity.dispatchTouchEvent(event);
        } finally {
            event.recycle();
        }
    }

    @Test
    public void previewTracksFingerAndReversalKeepsCurrentPage() throws Exception {
        open(RULES);
        Rect r = rect(R.id.rules_match_replace);
        // Dispatch exact window coordinates without InputDispatcher resampling the drag.
        // The other gesture tests use the full system input path.
        scenario.onActivity(
                a -> {
                    long down = SystemClock.uptimeMillis();
                    previewEvent(a, down, MotionEvent.ACTION_DOWN, r.centerX(), r.centerY());
                    boolean released = false;
                    try {
                        previewEvent(
                                a,
                                down,
                                MotionEvent.ACTION_MOVE,
                                r.centerX() - width * .36f,
                                r.centerY());
                        View current = a.findViewById(R.id.rules_screen);
                        View next = a.findViewById(R.id.notes_screen);
                        assertTrue(next.isShown());
                        assertEquals(-.36f * width, current.getTranslationX(), 2f);
                        assertEquals(
                                current.getWidth(),
                                next.getTranslationX() - current.getTranslationX(),
                                2f);
                        TabLayout tabs = a.findViewById(R.id.tool_tabs);
                        assertEquals(RULES, tabs.getTabAt(tabs.getSelectedTabPosition()).getTag());
                        previewEvent(a, down, MotionEvent.ACTION_MOVE, r.centerX(), r.centerY());
                        previewEvent(a, down, MotionEvent.ACTION_UP, r.centerX(), r.centerY());
                        released = true;
                    } finally {
                        if (!released)
                            previewEvent(
                                    a, down, MotionEvent.ACTION_CANCEL, r.centerX(), r.centerY());
                    }
                });
        expect(RULES);
        scenario.onActivity(a -> assertFalse(a.findViewById(R.id.notes_screen).isShown()));
    }

    @Test
    public void selectionAndLocalControlsKeepTheirGestures() throws Exception {
        scenario.onActivity(
                a ->
                        ((RecyclerView) a.findViewById(R.id.history_list))
                                .getChildAt(0)
                                .performLongClick());
        move(R.id.history_list, -.36f, HISTORY);
        scenario.onActivity(a -> a.getOnBackPressedDispatcher().onBackPressed());
        open(REPEATER);
        move(R.id.repeater_raw, -.38f, REPEATER);
        move(R.id.repeater_tabs, .38f, REPEATER);
        move(R.id.repeater_tab_options, -.4f, INTRUDER);
        move(R.id.intruder_steps, -.37f, INTRUDER);
        move(R.id.intruder_editor_options, -.4f, SITEMAP);
    }

    @Test
    public void cancelledDragAndEditorGesturesPreserveState() throws Exception {
        open(NOTES);
        scenario.onActivity(a -> ((EditText) a.findViewById(R.id.notes_editor)).setText("A draft"));
        Rect r = rect(R.id.notes_editor);
        drag(r.centerX(), r.centerY(), .39f, true);
        expect(NOTES);
        scenario.onActivity(
                a -> {
                    assertEquals(0f, a.findViewById(R.id.notes_screen).getTranslationX(), 0f);
                    assertFalse(a.findViewById(R.id.rules_screen).isShown());
                    assertEquals(
                            "A draft",
                            ((EditText) a.findViewById(R.id.notes_editor)).getText().toString());
                });
        move(R.id.notes_editor, .39f, RULES);
        move(R.id.nav_tools, -.32f, NOTES);
        scenario.onActivity(
                a -> {
                    EditText field = a.findViewById(R.id.notes_editor);
                    assertEquals("A draft", field.getText().toString());
                    field.requestFocus();
                    field.setSelection(2);
                });
        move(R.id.notes_editor, .39f, NOTES);
    }

    @Test
    public void bottomSwipeFollowsVisibleOrderAndSettingPersists() throws Exception {
        prefs.setToolLayout(
                new ToolLayout(
                        List.of(HISTORY, REPEATER, RULES, INTERCEPT),
                        Set.of(HISTORY, RULES, INTERCEPT)));
        scenario.recreate();
        open(HISTORY);
        move(R.id.nav_tools, -.32f, RULES);
        move(R.id.nav_tools, -.32f, INTERCEPT);
        move(R.id.nav_tools, -.32f, INTERCEPT);
        move(R.id.nav_tools, .32f, RULES);
        scenario.onActivity(
                a -> {
                    ((BottomNavigationView) a.findViewById(R.id.navigation))
                            .setSelectedItemId(R.id.nav_settings);
                    SettingsTestNavigation.click(a, R.id.settings_tool_tabs);
                    CompoundButton swipe = a.findViewById(R.id.settings_tool_swipe);
                    assertTrue(swipe.isChecked());
                    swipe.performClick();
                    assertFalse(new AppSettings(a).toolSwipe());
                });
        scenario.recreate();
        open(RULES);
        move(R.id.nav_tools, .32f, RULES);
    }
}
