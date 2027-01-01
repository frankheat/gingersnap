package io.frankheat.gingersnap;

import android.graphics.Rect;
import android.view.*;
import android.widget.*;
import androidx.test.core.app.ActivityScenario;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.filters.SdkSuppress;
import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.google.android.material.tabs.TabLayout;
import com.google.android.material.chip.Chip;
import org.junit.*;
import java.util.*;
import java.util.concurrent.*;
import static org.junit.Assert.*;
import static io.frankheat.gingersnap.HttpCodec.*;

@SdkSuppress(minSdkVersion = 29)
@android.annotation.TargetApi(29)
public class HistoryControlsFlowTest {
    @Rule public final IsolatedProjectRule isolated = new IsolatedProjectRule();
    private ActivityScenario<MainActivity> scenario;
    private Session session;

    @Before
    public void setup() throws Exception {
        session = Session.get(InstrumentationRegistry.getInstrumentation().getTargetContext());
        for (int i = 0; i < 3; i++)
            session.exchange(
                    new ProxyEngine.Exchange(
                            "filter-ui-" + i,
                            i,
                            "Browser",
                            new Request(
                                    "GET",
                                    java.net.URI.create("https://example.test/item-" + i + ".json"),
                                    List.of(),
                                    new byte[0]),
                            new Response(
                                    i == 0 ? 404 : 200,
                                    "OK",
                                    List.of(),
                                    ("Body-Needle-" + i)
                                            .getBytes(java.nio.charset.StandardCharsets.UTF_8)),
                            "Completed",
                            1,
                            ""));
        session.flush().get(10, TimeUnit.SECONDS);
        scenario = ActivityScenario.launch(MainActivity.class);
        scenario.onActivity(
                a -> {
                    ((BottomNavigationView) a.findViewById(R.id.navigation))
                            .setSelectedItemId(R.id.nav_tools);
                    ((TabLayout) a.findViewById(R.id.tool_tabs)).getTabAt(0).select();
                });
        settled();
    }

    @After
    public void cleanup() {
        if (scenario != null) scenario.close();
    }

    private void settled() throws Exception {
        long end = System.currentTimeMillis() + 10000;
        do {
            Thread.sleep(50);
            if (!session.historySnapshot().loading()) return;
        } while (System.currentTimeMillis() < end);
        fail("History did not settle");
    }

    private View dialog(int button) {
        return android.view.inspector.WindowInspector.getGlobalWindowViews().stream()
                .filter(v -> v.findViewById(button) != null)
                .findFirst()
                .orElseThrow();
    }

    private android.widget.TextView findText(View view, String text) {
        if (view instanceof TextView t && t.getText().toString().equals(text)) return t;
        if (view instanceof ViewGroup group)
            for (int i = 0; i < group.getChildCount(); i++) {
                var found = findText(group.getChildAt(i), text);
                if (found != null) return found;
            }
        return null;
    }

    private void menu(String label) throws Exception {
        scenario.onActivity(a -> a.findViewById(R.id.history_options).performClick());
        tapText(label);
    }

    private void tapText(String label) throws Exception {
        InstrumentationRegistry.getInstrumentation().waitForIdleSync();
        Thread.sleep(350);
        Rect rect = new Rect();
        scenario.onActivity(
                a -> {
                    for (View root :
                            android.view.inspector.WindowInspector.getGlobalWindowViews()) {
                        var item = findText(root, label);
                        if (item != null && item.isShown()) {
                            int[] point = new int[2];
                            item.getLocationOnScreen(point);
                            rect.set(
                                    point[0],
                                    point[1],
                                    point[0] + item.getWidth(),
                                    point[1] + item.getHeight());
                            return;
                        }
                    }
                    throw new AssertionError("Missing option " + label);
                });
        var automation = InstrumentationRegistry.getInstrumentation().getUiAutomation();
        long now = android.os.SystemClock.uptimeMillis();
        for (int action : new int[] {MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP}) {
            MotionEvent event =
                    MotionEvent.obtain(
                            now,
                            android.os.SystemClock.uptimeMillis(),
                            action,
                            rect.exactCenterX(),
                            rect.exactCenterY(),
                            0);
            event.setSource(InputDevice.SOURCE_TOUCHSCREEN);
            automation.injectInputEvent(event, true);
            event.recycle();
        }
        Thread.sleep(300);
    }

    private void backFromFilters(View root) {
        var matches = new java.util.ArrayList<View>();
        root.findViewsWithText(matches, "Back", View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION);
        matches.get(0).performClick();
    }

    @Test
    public void sortMenuAppliesNumericIdAscendingAndSurvivesRecreation() throws Exception {
        menu("Sort by: Date");
        tapText("ID");
        settled();
        assertEquals(HistoryQuery.Sort.ID, session.historySnapshot().query().sort);
        assertFalse(session.historySnapshot().query().ascending);
        assertEquals("filter-ui-2", session.historySnapshot().items().get(0).id());
        scenario.onActivity(
                a -> {
                    var bar =
                            (ViewGroup)
                                    ((ViewGroup) a.findViewById(R.id.history_query_bar))
                                            .getChildAt(0);
                    assertTrue(bar.getChildAt(0).performClick());
                });
        tapText("Order: Descending");
        settled();
        assertEquals(HistoryQuery.Sort.ID, session.historySnapshot().query().sort);
        assertTrue(session.historySnapshot().query().ascending);
        assertEquals("filter-ui-0", session.historySnapshot().items().get(0).id());
        scenario.recreate();
        settled();
        assertEquals(HistoryQuery.Sort.ID, session.historySnapshot().query().sort);
        assertTrue(session.historySnapshot().query().ascending);
    }

    @Test
    public void extensionInputIsCommittedWhenLeavingFilters() throws Exception {
        scenario.onActivity(a -> a.findViewById(R.id.history_filters).performClick());
        InstrumentationRegistry.getInstrumentation().waitForIdleSync();
        scenario.onActivity(
                a -> {
                    var page = dialog(R.id.history_filter_clear);
                    ((EditText) page.findViewWithTag("filter:show")).setText(".json, .css");
                    backFromFilters(page);
                    assertEquals(
                            Set.of("json", "css"),
                            new AppSettings(a).historyQuery().showExtensions);
                });
    }

    private void awaitHistoryRows(int count) throws Exception {
        long end = android.os.SystemClock.uptimeMillis() + 5000;
        var ready = new java.util.concurrent.atomic.AtomicBoolean();
        do {
            scenario.onActivity(
                    a -> {
                        androidx.recyclerview.widget.RecyclerView list =
                                a.findViewById(R.id.history_list);
                        ready.set(
                                list.isShown()
                                        && list.isEnabled()
                                        && list.getAdapter().getItemCount() == count
                                        && !list.hasPendingAdapterUpdates()
                                        && list.getChildCount() > 0);
                    });
            if (ready.get()) return;
            Thread.sleep(25);
        } while (android.os.SystemClock.uptimeMillis() < end);
        fail("History did not display " + count + " rows");
    }

    @Test
    public void pendingSearchKeepsOldRowsVisibleButBlocksSelection() throws Exception {
        awaitHistoryRows(3);
        scenario.onActivity(
                a -> {
                    androidx.recyclerview.widget.RecyclerView list =
                            a.findViewById(R.id.history_list);
                    EditText field = a.findViewById(R.id.history_filter);
                    field.setText("absent.test");
                    assertTrue(session.historySnapshot().loading());
                    assertFalse(list.isEnabled());
                    assertEquals(3, list.getAdapter().getItemCount());
                    assertTrue(list.isShown());
                    list.getChildAt(0).performLongClick();
                    assertFalse(a.findViewById(R.id.history_selection_bar).isShown());
                    field.setText("item-1");
                });
        awaitHistoryRows(1);
        Thread.sleep(600);
        scenario.onActivity(
                a -> {
                    androidx.recyclerview.widget.RecyclerView list =
                            a.findViewById(R.id.history_list);
                    assertTrue(list.isShown());
                    list.getChildAt(0).performLongClick();
                    assertTrue(a.findViewById(R.id.history_selection_bar).isShown());
                });
    }

    @Test
    public void filtersAndBodySearchComposeAndPersist() throws Exception {
        scenario.onActivity(a -> a.findViewById(R.id.history_filters).performClick());
        InstrumentationRegistry.getInstrumentation().waitForIdleSync();
        scenario.onActivity(
                a -> {
                    View root = dialog(R.id.history_filter_clear);
                    ((Chip) root.findViewWithTag("status:2")).setChecked(true);
                    ((Chip) root.findViewWithTag("location:request")).setChecked(false);
                    ((Chip) root.findViewWithTag("location:headers")).setChecked(false);
                    ((Chip) root.findViewWithTag("filter:case")).setChecked(true);
                    backFromFilters(root);
                    ((EditText) a.findViewById(R.id.history_filter)).setText("Body*?");
                });
        settled();
        assertEquals(2, session.historySnapshot().total());
        assertEquals(Set.of(3), session.historySnapshot().query().parts);
        awaitHistoryRows(2);
        InstrumentationRegistry.getInstrumentation().waitForIdleSync();
        scenario.onActivity(
                a -> {
                    androidx.recyclerview.widget.RecyclerView list =
                            a.findViewById(R.id.history_list);
                    var card = ((ViewGroup) list.getChildAt(0)).getChildAt(1);
                    assertTrue(card.performLongClick());
                    ViewGroup bar =
                            (ViewGroup)
                                    ((ViewGroup) a.findViewById(R.id.history_query_bar))
                                            .getChildAt(0);
                    Chip chip = (Chip) bar.getChildAt(0);
                    assertTrue(chip.isShown());
                    assertFalse(chip.isEnabled());
                    assertFalse(chip.isCloseIconVisible());
                    assertFalse(a.findViewById(R.id.history_filter).isShown());
                    a.findViewById(R.id.history_selection_cancel).performClick();
                    assertTrue(chip.isEnabled());
                    assertTrue(chip.isCloseIconVisible());
                    assertEquals(
                            "Body*?",
                            ((EditText) a.findViewById(R.id.history_filter)).getText().toString());
                });
        assertTrue(session.historySnapshot().query().caseSensitive);
        scenario.recreate();
        settled();
        assertEquals(Set.of(2), session.historySnapshot().query().statusClasses);
        assertTrue(session.historySnapshot().query().caseSensitive);
    }

    @Test
    public void clearingFiltersKeepsTheScreenOpenAndDoesNotRestoreOldCriteriaOnBack()
            throws Exception {
        HistoryQuery initial =
                new HistoryQuery.Builder()
                        .host("absent.test")
                        .statusClasses(Set.of(2))
                        .sources(Set.of("Repeater"))
                        .extensions(Set.of("js"), Set.of("css"))
                        .inScope(true)
                        .searchOptions(true, true, Set.of(3))
                        .order(HistoryQuery.Sort.ID, true)
                        .build();
        session.queryHistory(initial);
        settled();
        assertEquals("absent.test", session.historySnapshot().query().host);
        scenario.onActivity(
                a -> new HistoryControls(a, initial, session::queryHistory, () -> {}).show());
        InstrumentationRegistry.getInstrumentation().waitForIdleSync();
        scenario.onActivity(
                a -> {
                    View root = dialog(R.id.history_filter_clear);
                    findText(root, a.getString(R.string.ux_clear_filters)).performClick();
                    assertTrue("Clear filters closed the filter screen", root.isShown());
                    assertFalse(((Chip) root.findViewWithTag("status:2")).isChecked());
                    assertFalse(((Chip) root.findViewWithTag("source:Repeater")).isChecked());
                    assertFalse(((Chip) root.findViewWithTag("filter:case")).isChecked());
                    assertFalse(((Chip) root.findViewWithTag("filter:negative")).isChecked());
                    assertFalse(
                            ((com.google.android.material.materialswitch.MaterialSwitch)
                                            root.findViewWithTag("filter:scope"))
                                    .isChecked());
                    assertEquals(
                            "",
                            ((EditText) root.findViewWithTag("filter:show")).getText().toString());
                    assertEquals(
                            "",
                            ((EditText) root.findViewWithTag("filter:hide")).getText().toString());
                    for (String part : List.of("request", "response", "headers", "body"))
                        assertTrue(((Chip) root.findViewWithTag("location:" + part)).isChecked());
                });
        settled();
        assertEquals(3, session.historySnapshot().total());
        assertEquals(HistoryQuery.Sort.ID, session.historySnapshot().query().sort);
        assertTrue(session.historySnapshot().query().ascending);
        scenario.onActivity(
                a -> {
                    View root = dialog(R.id.history_filter_clear);
                    assertTrue(root.isShown());
                    root.findViewById(com.google.android.material.R.id.snackbar_action)
                            .performClick();
                    assertTrue(((Chip) root.findViewWithTag("status:2")).isChecked());
                    assertTrue(((Chip) root.findViewWithTag("location:body")).isChecked());
                    assertFalse(((Chip) root.findViewWithTag("location:headers")).isChecked());
                    root.findViewById(R.id.history_filter_clear).performClick();
                    ((Chip) root.findViewWithTag("status:4")).setChecked(true);
                    backFromFilters(root);
                });
        settled();
        assertEquals(1, session.historySnapshot().total());
        assertEquals("", session.historySnapshot().query().host);
        assertEquals(Set.of(4), session.historySnapshot().query().statusClasses);
    }

    @Test
    public void filterCloseHandlesVerticalInsetsWithoutStealingLabelTaps() {
        for (boolean extension : new boolean[] {false, true}) {
            int[] clicks = new int[2];
            scenario.onActivity(
                    a -> {
                        var chip = new RemovableFilterChip(a, extension);
                        chip.setTag("test-chip");
                        chip.setText(extension ? "css" : "Browser");
                        chip.setCheckable(false);
                        chip.setCloseIconResource(R.drawable.ic_close);
                        chip.setCloseIconVisible(true);
                        chip.setOnClickListener(v -> clicks[0]++);
                        chip.setOnCloseIconClickListener(v -> clicks[1]++);
                        a.addContentView(chip, new FrameLayout.LayoutParams(-2, -2));
                    });
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            scenario.onActivity(
                    a -> {
                        View chip = a.getWindow().getDecorView().findViewWithTag("test-chip");
                        float dp = a.getResources().getDisplayMetrics().density;
                        assertTrue(chip.getHeight() >= Math.round(48 * dp));
                        float boundary = chip.getWidth() - (extension ? 40 : 32) * dp;
                        tapChip(chip, boundary + dp, 1);
                        tapChip(chip, boundary + dp, chip.getHeight() - 1);
                        tapChip(chip, boundary - dp, 1);
                    });
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            scenario.onActivity(
                    a -> {
                        View chip = a.getWindow().getDecorView().findViewWithTag("test-chip");
                        ((ViewGroup) chip.getParent()).removeView(chip);
                        assertEquals(2, clicks[1]);
                        assertEquals(1, clicks[0]);
                    });
        }
    }

    private static void tapChip(View view, float x, float y) {
        long now = android.os.SystemClock.uptimeMillis();
        for (int action : new int[] {MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP}) {
            MotionEvent event = MotionEvent.obtain(now, now, action, x, y, 0);
            view.dispatchTouchEvent(event);
            event.recycle();
        }
    }
}
