package io.frankheat.gingersnap;

import android.content.Context;
import android.view.*;
import android.widget.*;
import androidx.recyclerview.widget.RecyclerView;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.google.android.material.tabs.TabLayout;
import org.junit.*;
import org.junit.runner.RunWith;
import java.net.URI;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.*;
import static org.junit.Assert.*;
import static io.frankheat.gingersnap.HttpCodec.*;
import static io.frankheat.gingersnap.ProxyEngine.Exchange;

@RunWith(AndroidJUnit4.class)
public class SitemapFlowTest {
    @Rule public final IsolatedProjectRule isolated = new IsolatedProjectRule();
    private ActivityScenario<MainActivity> scenario;
    private Session session;
    private static final String ORIGIN = "https://fixture.example";

    private Context context() {
        return InstrumentationRegistry.getInstrumentation().getTargetContext();
    }

    @Before
    public void setup() throws Exception {
        session = Session.get(context());
        capture("fixture-one", "/api/items?a=1", "Browser");
        capture("fixture-two", "/api/items?a=2", "Intruder");
        capture("fixture-root", "/", "Repeater");
        session.flush().get(10, TimeUnit.SECONDS);
        scenario = ActivityScenario.launch(MainActivity.class);
        scenario.onActivity(
                a -> {
                    ((BottomNavigationView) a.findViewById(R.id.navigation))
                            .setSelectedItemId(R.id.nav_tools);
                    TabLayout tabs = a.findViewById(R.id.tool_tabs);
                    for (int i = 0; i < tabs.getTabCount(); i++)
                        if (tabs.getTabAt(i).getTag() == ToolLayout.Tool.SITEMAP)
                            tabs.getTabAt(i).select();
                    ((EditText) a.findViewById(R.id.sitemap_search)).setText("fixture.example");
                });
    }

    @After
    public void cleanup() {
        if (scenario != null) scenario.close();
    }

    private void capture(String id, String path, String source) {
        session.exchange(
                new Exchange(
                        id,
                        System.currentTimeMillis(),
                        source,
                        new Request("GET", URI.create(ORIGIN + path), List.of(), new byte[0]),
                        new Response(
                                200,
                                "OK",
                                List.of(new Header("Content-Type", "application/json")),
                                "{\"fixture\":true}"
                                        .getBytes(java.nio.charset.StandardCharsets.UTF_8)),
                        "Completed",
                        10,
                        ""));
    }

    private <T> T read(Function<MainActivity, T> action) {
        AtomicReference<T> result = new AtomicReference<>();
        scenario.onActivity(a -> result.set(action.apply(a)));
        return result.get();
    }

    private void await(BooleanSupplier condition) throws Exception {
        long end = System.currentTimeMillis() + 10000;
        while (System.currentTimeMillis() < end) {
            if (condition.getAsBoolean()) return;
            Thread.sleep(40);
        }
        fail("Sitemap did not settle");
    }

    private View node(MainActivity activity, String path) {
        return activity.findViewById(R.id.sitemap_tree).findViewWithTag(ORIGIN + "\n" + path);
    }

    private void expand(String path) throws Exception {
        await(() -> read(a -> node(a, path) != null));
        scenario.onActivity(
                a ->
                        a.findViewById(R.id.sitemap_tree)
                                .findViewWithTag("expand:" + ORIGIN + "\n" + path)
                                .performClick());
    }

    private int count() {
        return read(
                a ->
                        ((RecyclerView) a.findViewById(R.id.sitemap_requests))
                                .getAdapter()
                                .getItemCount());
    }

    private void leaf() throws Exception {
        expand("");
        expand("/api/");
        await(() -> read(a -> node(a, "/api/items") != null));
        scenario.onActivity(a -> node(a, "/api/items").performClick());
        await(() -> count() == 2);
    }

    @androidx.test.filters.SdkSuppress(minSdkVersion = 29)
    @Test
    public void selectedHtmlLeafRendersInExchangeDetails() throws Exception {
        session.exchange(
                new Exchange(
                        "render-leaf",
                        System.currentTimeMillis(),
                        "Browser",
                        new Request("GET", URI.create(ORIGIN + "/preview"), List.of(), new byte[0]),
                        new Response(
                                200,
                                "OK",
                                List.of(new Header("Content-Type", "text/html")),
                                "<title>Sitemap item</title><p>Item</p>"
                                        .getBytes(java.nio.charset.StandardCharsets.UTF_8)),
                        "Completed",
                        10,
                        ""));
        session.flush().get(10, TimeUnit.SECONDS);
        expand("");
        await(() -> read(a -> node(a, "/preview") != null));
        scenario.onActivity(a -> node(a, "/preview").performClick());
        await(
                () ->
                        count() == 1
                                && read(
                                        a ->
                                                ((RecyclerView)
                                                                        a.findViewById(
                                                                                R.id
                                                                                        .sitemap_requests))
                                                                .getChildCount()
                                                        == 1));
        scenario.onActivity(
                a ->
                        ((RecyclerView) a.findViewById(R.id.sitemap_requests))
                                .getChildAt(0)
                                .performClick());
        RepeaterUi.renderDetails(scenario, "Sitemap item");
        if (read(a -> !a.exchangeDetails().findViewById(R.id.exchange_tabs).isShown())) {
            scenario.onActivity(
                    a -> {
                        var dialog = a.exchangeDetails();
                        ((ViewGroup) dialog.findViewById(R.id.exchange_request_pane))
                                .getChildAt(0)
                                .performClick();
                        View preview = dialog.findViewById(R.id.response_preview);
                        long now = android.os.SystemClock.uptimeMillis();
                        for (int action :
                                new int[] {MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP}) {
                            var tap = MotionEvent.obtain(now, now, action, 24f, 24f, 0);
                            try {
                                preview.dispatchTouchEvent(tap);
                            } finally {
                                tap.recycle();
                            }
                        }
                    });
            RepeaterUi.options(scenario, R.id.exchange_send_to);
            RepeaterUi.clickPrefix("View mode: Render");
            RepeaterUi.click("Render");
            await(
                    () ->
                            read(
                                    a -> {
                                        ResponsePreview preview =
                                                a.exchangeDetails()
                                                        .findViewById(R.id.response_preview);
                                        return preview != null
                                                && preview.getChildAt(0)
                                                        instanceof android.webkit.WebView web
                                                && web.getAlpha() == 1
                                                && "Sitemap item".equals(web.getTitle());
                                    }));
        }
        var device = InstrumentationRegistry.getInstrumentation().getUiAutomation();
        int orientation = read(a -> a.getResources().getConfiguration().orientation);
        try {
            assertTrue(
                    device.setRotation(
                            read(a -> a.getWindow().getDecorView().getDisplay().getRotation()) % 2
                                            == 0
                                    ? android.app.UiAutomation.ROTATION_FREEZE_90
                                    : android.app.UiAutomation.ROTATION_FREEZE_0));
            await(() -> read(a -> a.getResources().getConfiguration().orientation != orientation));
            await(
                    () ->
                            read(
                                    a -> {
                                        var dialog = a.exchangeDetails();
                                        if (dialog == null) return false;
                                        ResponsePreview p =
                                                dialog.findViewById(R.id.response_preview);
                                        return p != null
                                                && p.isShown()
                                                && p.getWidth() > 0
                                                && p.getHeight() > 0
                                                && p.getChildAt(0)
                                                        instanceof android.webkit.WebView web
                                                && "Sitemap item".equals(web.getTitle());
                                    }));
            RepeaterUi.mode(scenario, R.id.exchange_send_to, "Raw");
        } finally {
            device.setRotation(android.app.UiAutomation.ROTATION_UNFREEZE);
        }
        scenario.onActivity(
                a -> assertNull(a.exchangeDetails().findViewById(R.id.response_preview)));
    }

    private void resizeSitemap(int widthDp) throws Exception {
        scenario.onActivity(
                a -> {
                    SitemapView sitemap = a.findViewById(R.id.sitemap_screen);
                    var params = sitemap.getLayoutParams();
                    params.width =
                            Math.round(widthDp * a.getResources().getDisplayMetrics().density);
                    sitemap.setLayoutParams(params);
                });
        await(
                () ->
                        read(
                                a ->
                                        a.findViewById(R.id.sitemap_screen).getWidth()
                                                == Math.round(
                                                        widthDp
                                                                * a.getResources()
                                                                        .getDisplayMetrics()
                                                                        .density)));
    }

    private void backToTree() throws Exception {
        resizeSitemap(360);
        scenario.onActivity(a -> a.getOnBackPressedDispatcher().onBackPressed());
        await(() -> read(a -> a.findViewById(R.id.sitemap_tree).isShown()));
    }

    @androidx.test.filters.SdkSuppress(minSdkVersion = 29)
    @Test
    public void collapseActionTracksVisibleBranches() throws Exception {
        await(() -> read(a -> node(a, "") != null));
        RepeaterUi.options(scenario, R.id.sitemap_options);
        assertEquals(java.util.Set.of("Refresh"), RepeaterUi.menuLabels(scenario));
        RepeaterUi.click("Refresh");
        expand("");
        await(() -> read(a -> node(a, "/api/") != null));
        RepeaterUi.options(scenario, R.id.sitemap_options);
        assertEquals(java.util.Set.of("Refresh", "Collapse all"), RepeaterUi.menuLabels(scenario));
        RepeaterUi.click("Collapse all");
        await(() -> read(a -> node(a, "/api/") == null));
        RepeaterUi.options(scenario, R.id.sitemap_options);
        assertEquals(java.util.Set.of("Refresh"), RepeaterUi.menuLabels(scenario));
        RepeaterUi.click("Refresh");
    }

    @Test
    public void treeSelectionUsesSharedMessageViewerAndRestoresAfterRecreation() throws Exception {
        expand("");
        expand("/api/");
        await(() -> read(a -> node(a, "/api/items") != null));
        scenario.onActivity(
                a -> {
                    TabLayout tabs = a.findViewById(R.id.tool_tabs);
                    ViewGroup strip = (ViewGroup) tabs.getChildAt(0);
                    View selected = strip.getChildAt(tabs.getSelectedTabPosition());
                    android.graphics.Rect visible = new android.graphics.Rect();
                    selected.getGlobalVisibleRect(visible);
                    assertEquals(
                            "Selected tab clipped: stripLeft="
                                    + strip.getLeft()
                                    + ", stripMeasured="
                                    + strip.getMeasuredWidth()
                                    + ", scroll="
                                    + tabs.getScrollX()
                                    + ", bounds="
                                    + visible,
                            selected.getWidth(),
                            visible.width());
                });
        screenshot("sitemap-tree.png");
        scenario.onActivity(a -> node(a, "/api/items").performClick());
        await(() -> count() == 2);
        screenshot("sitemap-requests.png");
        scenario.recreate();
        await(() -> read(a -> a.findViewById(R.id.sitemap_requests).isShown()) && count() == 2);
        scenario.onActivity(
                a ->
                        ((RecyclerView) a.findViewById(R.id.sitemap_requests))
                                .getChildAt(0)
                                .performClick());
        await(
                () ->
                        read(
                                a ->
                                        android
                                                .view
                                                .inspector
                                                .WindowInspector
                                                .getGlobalWindowViews()
                                                .stream()
                                                .anyMatch(
                                                        v ->
                                                                v.findViewById(
                                                                                R.id
                                                                                        .exchange_details)
                                                                        != null)));
        scenario.onActivity(
                a -> {
                    View root =
                            android.view.inspector.WindowInspector.getGlobalWindowViews().stream()
                                    .filter(v -> v.findViewById(R.id.exchange_details) != null)
                                    .findFirst()
                                    .orElseThrow();
                    assertNotNull(root.findViewById(R.id.exchange_message_list));
                    assertNotNull(root.findViewById(R.id.exchange_response_message_list));
                    root.findViewById(R.id.exchange_send_repeater).performClick();
                    assertTrue(
                            session.repeaterTabs().entries().stream()
                                    .anyMatch(t -> t.raw.contains("/api/items")));
                });
    }

    @Test
    public void nodeWindowReceivesCapturesAndClearWithoutTouchingHistoryFilters() throws Exception {
        var original = new AppSettings(context()).historyQuery();
        leaf();
        capture("fixture-three", "/api/items?a=3", "Repeater");
        session.flush().get(10, TimeUnit.SECONDS);
        await(() -> count() == 3);
        assertEquals(original, new AppSettings(context()).historyQuery());
        backToTree();
        session.clearHistory();
        session.flush().get(10, TimeUnit.SECONDS);
        await(
                () ->
                        read(
                                a ->
                                        ((RecyclerView) a.findViewById(R.id.sitemap_tree))
                                                        .getAdapter()
                                                        .getItemCount()
                                                == 0));
    }

    @Test
    public void compactAndWidePanesUseAvailableSpaceWithoutLosingSelection() throws Exception {
        leaf();
        scenario.onActivity(
                a -> {
                    SitemapView sitemap = a.findViewById(R.id.sitemap_screen);
                    int width = Math.round(1100 * a.getResources().getDisplayMetrics().density);
                    int height = Math.round(600 * a.getResources().getDisplayMetrics().density);
                    sitemap.measure(
                            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
                    sitemap.layout(0, 0, width, height);
                    assertTrue(a.findViewById(R.id.sitemap_tree).isShown());
                    assertTrue(a.findViewById(R.id.sitemap_requests).isShown());
                    assertTrue(
                            a.findViewById(R.id.sitemap_tree).getWidth() < sitemap.getWidth() / 2);
                    assertEquals(
                            2,
                            ((RecyclerView) a.findViewById(R.id.sitemap_requests))
                                    .getAdapter()
                                    .getItemCount());
                    node(a, "").performLongClick();
                    assertTrue(a.findViewById(R.id.sitemap_remove).isShown());
                    assertTrue(a.findViewById(R.id.sitemap_requests).isShown());
                    assertTrue(sitemap.back());
                    assertFalse(a.findViewById(R.id.sitemap_remove).isShown());
                });
    }

    @Test
    public void originSelectionPagesBeyondTheInitialHistoryWindow() throws Exception {
        for (int i = 0; i < 105; i++) capture("paged-" + i, "/pages/item-" + i, "Intruder");
        session.flush().get(15, TimeUnit.SECONDS);
        await(() -> read(a -> node(a, "") != null));
        scenario.onActivity(a -> node(a, "").performClick());
        await(() -> count() >= 100);
        scenario.onActivity(
                a -> ((RecyclerView) a.findViewById(R.id.sitemap_requests)).scrollToPosition(99));
        await(() -> count() == 108);
    }

    private androidx.appcompat.app.AlertDialog removal(MainActivity activity) {
        try {
            var field = SitemapView.class.getDeclaredField("removalDialog");
            field.setAccessible(true);
            return (androidx.appcompat.app.AlertDialog)
                    field.get(activity.findViewById(R.id.sitemap_screen));
        } catch (Exception e) {
            throw new AssertionError(e);
        }
    }

    @androidx.test.filters.SdkSuppress(minSdkVersion = 29)
    @Test
    public void removeBranchAndDomainPreservesHistoryAndOnlyNewTrafficReturns() throws Exception {
        leaf();
        backToTree();
        scenario.onActivity(
                a -> {
                    node(a, "/api/").performLongClick();
                    assertTrue(a.findViewById(R.id.sitemap_remove).isShown());
                    a.findViewById(R.id.sitemap_remove).performClick();
                });
        scenario.onActivity(
                a -> {
                    assertNotNull(removal(a));
                    removal(a).getButton(-2).performClick();
                    assertNotNull(node(a, "/api/"));
                });
        scenario.onActivity(a -> a.findViewById(R.id.sitemap_remove).performClick());
        scenario.onActivity(a -> removal(a).getButton(-1).performClick());
        await(() -> read(a -> node(a, "/api/") == null));
        assertEquals(3, session.historySnapshot().total());
        capture("fixture-one", "/api/items?a=1", "Browser");
        session.flush().get(10, TimeUnit.SECONDS);
        Thread.sleep(350);
        assertTrue(read(a -> node(a, "/api/") == null));
        capture("returned-new", "/api/items?fresh=1", "Repeater");
        session.flush().get(10, TimeUnit.SECONDS);
        await(() -> read(a -> node(a, "/api/items") != null));
        scenario.onActivity(a -> node(a, "/api/items").performClick());
        await(() -> count() == 1);
        assertEquals(4, session.historySnapshot().total());
        scenario.recreate();
        await(() -> count() == 1);
        backToTree();
        await(() -> read(a -> node(a, "") != null));
        scenario.onActivity(
                a -> {
                    node(a, "").performLongClick();
                    a.findViewById(R.id.sitemap_remove).performClick();
                });
        scenario.onActivity(a -> removal(a).getButton(-1).performClick());
        await(() -> read(a -> node(a, "") == null));
        assertEquals(4, session.historySnapshot().total());
        scenario.recreate();
        Thread.sleep(400);
        assertTrue(read(a -> node(a, "") == null));
    }

    @Test
    public void selectAllCoversChildrenWithoutCountingThemTwice() throws Exception {
        expand("");
        await(() -> read(a -> node(a, "/api/") != null));
        scenario.onActivity(
                a -> {
                    node(a, "/api/").performLongClick();
                    ((View) a.findViewById(R.id.sitemap_selection_count).getParent())
                            .findViewById(R.id.sitemap_select_all)
                            .performClick();
                });
        await(() -> read(a -> node(a, "").isSelected() && !node(a, "/api/").isSelected()));
        scenario.onActivity(
                a -> {
                    var all = a.findViewById(R.id.sitemap_select_all);
                    assertEquals(a.getString(R.string.selection_none), all.getContentDescription());
                    all.performClick();
                    assertTrue(a.findViewById(R.id.sitemap_search).isShown());
                });
        await(() -> read(a -> !node(a, "").isSelected()));
    }

    @Test
    public void multipleEntriesToggleSurviveRotationAndRemoveTogether() throws Exception {
        capture("fixture-keep", "/keep", "Browser");
        session.flush().get(10, TimeUnit.SECONDS);
        expand("");
        await(() -> read(a -> node(a, "/keep") != null));
        scenario.onActivity(
                a -> {
                    node(a, "/api/").performLongClick();
                    node(a, "/").performClick();
                    node(a, "/keep").performClick();
                    node(a, "/keep").performClick();
                    TextView counter = a.findViewById(R.id.sitemap_selection_count);
                    assertEquals(
                            a.getResources()
                                    .getQuantityString(R.plurals.history_selected_count, 2, 2),
                            counter.getText().toString());
                    a.findViewById(R.id.sitemap_selection_cancel).performClick();
                    assertTrue(a.findViewById(R.id.sitemap_search).isShown());
                    node(a, "/api/").performLongClick();
                    node(a, "/").performClick();
                });
        scenario.recreate();
        await(
                () ->
                        read(
                                a ->
                                        node(a, "/") != null
                                                && node(a, "/").isSelected()
                                                && node(a, "/api/") != null
                                                && node(a, "/api/").isSelected()));
        screenshot("sitemap-multi-selection.png");
        scenario.onActivity(
                a -> {
                    assertFalse(node(a, "/keep").isSelected());
                    a.findViewById(R.id.sitemap_remove).performClick();
                    removal(a).getButton(-2).performClick();
                    assertTrue(node(a, "/api/").isSelected());
                    a.findViewById(R.id.sitemap_remove).performClick();
                    removal(a).getButton(-1).performClick();
                });
        await(
                () ->
                        read(
                                a ->
                                        node(a, "/keep") != null
                                                && node(a, "/api/") == null
                                                && node(a, "/") == null
                                                && a.findViewById(R.id.sitemap_search).isShown()));
        assertEquals(4, session.historySnapshot().total());
    }

    @Test
    public void contextualSelectionCanChangeCancelAndSurviveRecreation() throws Exception {
        expand("");
        expand("/api/");
        await(() -> read(a -> node(a, "/api/items") != null));
        scenario.onActivity(
                a -> {
                    assertFalse(a.findViewById(R.id.sitemap_remove).isShown());
                    node(a, "/api/").performLongClick();
                    assertTrue(a.findViewById(R.id.sitemap_remove).isShown());
                    node(a, "").performClick();
                    assertTrue(a.findViewById(R.id.sitemap_remove).isShown());
                    assertTrue(a.findViewById(R.id.sitemap_tree).isShown());
                });
        scenario.onActivity(a -> node(a, "/api/").performClick());
        scenario.recreate();
        await(() -> read(a -> a.findViewById(R.id.sitemap_remove).isShown()));
        await(() -> read(a -> node(a, "/api/") != null));
        screenshot("sitemap-selection.png");
        scenario.onActivity(a -> a.getOnBackPressedDispatcher().onBackPressed());
        await(() -> read(a -> !a.findViewById(R.id.sitemap_remove).isShown()));
        scenario.onActivity(
                a -> {
                    node(a, "/api/").performLongClick();
                    node(a, "/api/").performClick();
                    assertFalse(a.findViewById(R.id.sitemap_remove).isShown());
                    node(a, "").performLongClick();
                    ((EditText) a.findViewById(R.id.sitemap_search)).setText("fixture");
                    assertFalse(a.findViewById(R.id.sitemap_remove).isShown());
                });
        await(() -> read(a -> node(a, "") != null));
        scenario.onActivity(a -> node(a, "").performClick());
        await(() -> count() == 3);
        assertTrue(read(a -> a.findViewById(R.id.sitemap_requests).isShown()));
    }

    @Test
    public void activeNodeUsesBlueSelectionAndBackClearsItsHighlight() throws Exception {
        resizeSitemap(1100);
        await(() -> read(a -> node(a, "") != null));
        scenario.onActivity(a -> node(a, "").performClick());
        await(() -> count() == 3);
        await(
                () ->
                        read(
                                a -> {
                                    var card =
                                            (com.google.android.material.card.MaterialCardView)
                                                    node(a, "");
                                    return card != null
                                            && card.getCardBackgroundColor().getDefaultColor()
                                                    == com.google.android.material.color
                                                            .MaterialColors.getColor(
                                                            card,
                                                            com.google.android.material.R.attr
                                                                    .colorPrimaryContainer);
                                }));
        backToTree();
        await(
                () ->
                        read(
                                a -> {
                                    var card =
                                            (com.google.android.material.card.MaterialCardView)
                                                    node(a, "");
                                    return card != null
                                            && card.getCardBackgroundColor().getDefaultColor()
                                                    == com.google.android.material.color
                                                            .MaterialColors.getColor(
                                                            card,
                                                            com.google.android.material.R.attr
                                                                    .colorSurfaceContainerLow);
                                }));
    }

    private void screenshot(String name) throws Exception {
        InstrumentationRegistry.getInstrumentation().waitForIdleSync();
        Thread.sleep(200);
        var bitmap =
                InstrumentationRegistry.getInstrumentation().getUiAutomation().takeScreenshot();
        try (var output =
                new java.io.FileOutputStream(new java.io.File(context().getCacheDir(), name))) {
            bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, output);
        } finally {
            bitmap.recycle();
        }
    }
}
