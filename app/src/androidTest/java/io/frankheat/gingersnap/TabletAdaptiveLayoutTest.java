package io.frankheat.gingersnap;

import android.content.Context;
import android.graphics.Rect;
import android.view.*;
import android.widget.*;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.recyclerview.widget.*;
import com.google.android.material.navigationrail.NavigationRailView;
import com.google.android.material.tabs.TabLayout;
import org.junit.*;
import org.junit.runner.RunWith;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import java.util.function.*;
import static org.junit.Assert.*;
import static io.frankheat.gingersnap.HttpCodec.*;

@RunWith(AndroidJUnit4.class)
public class TabletAdaptiveLayoutTest {
    @Rule public final IsolatedProjectRule project = new IsolatedProjectRule();
    private ActivityScenario<MainActivity> scenario;
    private Context context;
    private Session session;
    private int landscape, portrait;
    private boolean rotationChanged;

    private void rotate(int rotation) throws Exception {
        var automation = InstrumentationRegistry.getInstrumentation().getUiAutomation();
        assertTrue(automation.setRotation(rotation));
        rotationChanged = true;
        UiWait.until(
                scenario,
                "tablet window rotation " + rotation,
                a -> {
                    var c = a.getResources().getConfiguration();
                    return a.getWindowManager().getDefaultDisplay().getRotation() == rotation
                            && (rotation == landscape
                                    ? c.screenWidthDp >= c.screenHeightDp
                                    : c.screenWidthDp <= c.screenHeightDp)
                            && a.getWindow().getDecorView().isLaidOut()
                            && !a.getWindow().getDecorView().isLayoutRequested();
                });
    }

    @Before
    public void setup() throws Exception {
        context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        var config = context.getResources().getConfiguration();
        Assume.assumeTrue(
                "Tablet with an expanded orientation required",
                config.smallestScreenWidthDp >= 600
                        && Math.max(config.screenWidthDp, config.screenHeightDp) >= 840);
        session = Session.get(context);

        Request request =
                new Request(
                        "POST",
                        java.net.URI.create("https://api.example.test/v1/items"),
                        List.of(new Header("Content-Type", "application/json")),
                        "{\"name\":\"Tablet sample\",\"enabled\":true}"
                                .getBytes(StandardCharsets.UTF_8));
        Response response =
                new Response(
                        200,
                        "OK",
                        List.of(new Header("Content-Type", "application/json")),
                        "{\"id\":42,\"status\":\"ready\",\"items\":[\"first\",\"second\"]}"
                                .getBytes(StandardCharsets.UTF_8));
        session.exchange(
                new ProxyEngine.Exchange(
                        "tablet-response", 1, "Repeater", request, response, "Completed", 12, ""));
        var model = session.repeaterTabs();
        var tab = model.selected();
        tab.url = request.uri().toString();
        tab.raw = RequestDraft.display(request, HttpMessageDocument.Mode.PRETTY);
        tab.original = request;
        tab.response = response.preview();
        tab.responseId = "tablet-response";
        session.saveRepeaterResult(session.projectId(), model, tab, response);
        for (int i = 0; i < 20; i++)
            session.exchange(
                    new ProxyEngine.Exchange(
                            "tablet-history-" + i,
                            10 + i,
                            "Browser",
                            new Request(
                                    "GET",
                                    java.net.URI.create("https://api.example.test/items/" + i),
                                    List.of(),
                                    new byte[0]),
                            response,
                            "Completed",
                            i + 10,
                            ""));
        session.flush().get(15, TimeUnit.SECONDS);
        scenario = ActivityScenario.launch(MainActivity.class);
        scenario.onActivity(
                a -> {
                    var c = a.getResources().getConfiguration();
                    int current = a.getWindowManager().getDefaultDisplay().getRotation();
                    boolean naturalLandscape =
                            (c.screenWidthDp >= c.screenHeightDp) == (current % 2 == 0);
                    landscape = naturalLandscape ? Surface.ROTATION_0 : Surface.ROTATION_90;
                    portrait = naturalLandscape ? Surface.ROTATION_90 : Surface.ROTATION_0;
                });
        rotate(landscape);
        UiWait.until(
                scenario,
                "expanded navigation rail",
                a -> AdaptiveLayout.expanded(a) && a.findViewById(R.id.navigation_rail).isShown());
    }

    @After
    public void cleanup() {
        try {
            if (scenario != null) scenario.close();
        } finally {
            if (rotationChanged)
                InstrumentationRegistry.getInstrumentation()
                        .getUiAutomation()
                        .setRotation(android.app.UiAutomation.ROTATION_UNFREEZE);
        }
    }

    private <T> T read(Function<MainActivity, T> f) {
        return UiWait.read(scenario, f);
    }

    private void await(BooleanSupplier condition) throws Exception {
        UiWait.until("TabletAdaptiveLayoutTest condition", condition);
    }

    private void tool(ToolLayout.Tool tool) {
        scenario.onActivity(
                a -> {
                    ((NavigationRailView) a.findViewById(R.id.navigation_rail))
                            .setSelectedItemId(R.id.rail_tools);
                    TabLayout tabs = a.findViewById(R.id.tool_tabs);
                    for (int i = 0; i < tabs.getTabCount(); i++)
                        if (tabs.getTabAt(i).getTag() == tool) tabs.getTabAt(i).select();
                });
    }

    // The navigation rail and dialog insets consume different amounts of the window.
    private boolean fitsBoth(View request) {
        View container = (View) request.getParent();
        return AdaptiveLayout.expanded(request.getContext())
                && container.getWidth()
                        >= Math.round(900 * request.getResources().getDisplayMetrics().density);
    }

    private Rect bounds(View view) {
        Rect r = new Rect();
        view.getGlobalVisibleRect(r);
        return r;
    }

    @Test
    public void landscapeUsesRailAndHistoryCardsHaveTwoColumns() throws Exception {
        tool(ToolLayout.Tool.HISTORY);
        UiWait.until(
                scenario,
                "first two history cards",
                a -> {
                    RecyclerView list = a.findViewById(R.id.history_list);
                    return list.isShown()
                            && !list.hasPendingAdapterUpdates()
                            && list.findViewHolderForAdapterPosition(1) != null;
                });
        scenario.onActivity(
                a -> {
                    TabLayout tabs = a.findViewById(R.id.tool_tabs);
                    assertEquals(
                            Math.round(64 * a.getResources().getDisplayMetrics().density),
                            tabs.getHeight());
                    for (int i = 0; i < tabs.getTabCount(); i++)
                        assertTrue(
                                "Tool tabs should fill the bar",
                                tabs.getTabAt(i).view.getWidth()
                                        >= tabs.getWidth() / tabs.getTabCount() - 2);
                });
        scenario.onActivity(
                a -> {
                    assertTrue(a.findViewById(R.id.navigation_rail).isShown());
                    assertEquals(View.GONE, a.findViewById(R.id.navigation).getVisibility());
                    RecyclerView list = a.findViewById(R.id.history_list);
                    assertNotNull(list.findViewHolderForAdapterPosition(1));
                    Rect first = bounds(list.findViewHolderForAdapterPosition(0).itemView),
                            second = bounds(list.findViewHolderForAdapterPosition(1).itemView);
                    boolean twoColumns =
                            list.getWidth()
                                    >= Math.round(
                                            1000 * a.getResources().getDisplayMetrics().density);
                    assertEquals(
                            twoColumns ? 2 : 1,
                            ((GridLayoutManager) list.getLayoutManager()).getSpanCount());
                    if (twoColumns) {
                        assertEquals(first.top, second.top);
                        assertTrue(first.right < second.left);
                    } else assertTrue(first.bottom <= second.top);
                });
        TestScreenshots.capture("tablet-history-adaptive.png", 500);
    }

    @Test
    public void repeaterShowsBothMessagesAndKeepsDraftWhenRotated() throws Exception {
        tool(ToolLayout.Tool.REPEATER);
        UiWait.until(
                scenario,
                "measured repeater",
                a -> a.findViewById(R.id.tool_request_pane).getWidth() > 0);
        Assume.assumeTrue(
                "Repeater needs 900 dp after rail",
                read(a -> fitsBoth(a.findViewById(R.id.tool_request_pane))));
        await(
                () ->
                        read(
                                a ->
                                        a.findViewById(R.id.tool_request_pane).isShown()
                                                && a.findViewById(R.id.tool_response_pane)
                                                        .isShown()));
        scenario.onActivity(
                a -> {
                    Rect request = bounds(a.findViewById(R.id.tool_request_pane)),
                            response = bounds(a.findViewById(R.id.tool_response_pane));
                    assertTrue(request.right < response.left);
                    assertEquals(request.top, response.top);
                    assertFalse(a.findViewById(R.id.repeater_tabs).isShown());
                    ((EditText) a.findViewById(R.id.repeater_raw)).append(" ");
                });
        String draft =
                read(a -> ((EditText) a.findViewById(R.id.repeater_raw)).getText().toString());
        TestScreenshots.capture("tablet-repeater-adaptive.png", 500);
        rotate(portrait);
        if (read(a -> fitsBoth(a.findViewById(R.id.tool_request_pane)))) {
            scenario.onActivity(
                    a -> {
                        assertTrue(a.findViewById(R.id.tool_request_pane).isShown());
                        assertTrue(a.findViewById(R.id.tool_response_pane).isShown());
                        assertFalse(a.findViewById(R.id.repeater_tabs).isShown());
                        assertTrue(a.findViewById(R.id.navigation_rail).isShown());
                        assertEquals(
                                draft,
                                ((EditText) a.findViewById(R.id.repeater_raw))
                                        .getText()
                                        .toString());
                    });
        } else {
            await(() -> read(a -> a.findViewById(R.id.repeater_tabs).isShown()));
            scenario.onActivity(
                    a -> {
                        assertEquals(
                                draft,
                                ((EditText) a.findViewById(R.id.repeater_raw))
                                        .getText()
                                        .toString());
                        assertEquals(
                                AdaptiveLayout.expanded(a),
                                a.findViewById(R.id.navigation_rail).isShown());
                        assertEquals(
                                !AdaptiveLayout.expanded(a),
                                a.findViewById(R.id.navigation).isShown());
                        ((TabLayout) a.findViewById(R.id.repeater_tabs)).getTabAt(1).select();
                        assertFalse(a.findViewById(R.id.tool_request_pane).isShown());
                        assertTrue(a.findViewById(R.id.tool_response_pane).isShown());
                    });
        }
        rotate(landscape);
        await(
                () ->
                        read(
                                a ->
                                        a.findViewById(R.id.tool_request_pane).isShown()
                                                && a.findViewById(R.id.tool_response_pane)
                                                        .isShown()));
        assertEquals(
                draft,
                read(a -> ((EditText) a.findViewById(R.id.repeater_raw)).getText().toString()));
    }

    @Test
    public void settingsAreCenteredAndDoNotStretchAcrossTheTablet() throws Exception {
        scenario.onActivity(
                a ->
                        ((NavigationRailView) a.findViewById(R.id.navigation_rail))
                                .setSelectedItemId(R.id.rail_settings));
        UiWait.until(
                scenario,
                "measured settings",
                a ->
                        a.findViewById(R.id.settings_screen).isShown()
                                && a.findViewById(R.id.settings_screen).getWidth() > 0);
        scenario.onActivity(
                a -> {
                    View settings = a.findViewById(R.id.settings_screen);
                    assertTrue(
                            settings.getWidth()
                                    <= 840 * a.getResources().getDisplayMetrics().density + 1);
                    Rect area = bounds((View) settings.getParent());
                    assertEquals(area.centerX(), bounds(settings).centerX(), 1);
                    assertTrue(
                            bounds(settings).left
                                    >= bounds(a.findViewById(R.id.navigation_rail)).right);
                });
        TestScreenshots.capture("tablet-settings-adaptive.png", 500);
    }

    @Test
    public void historyUsesTheSamePanesAndRetainsModesWhenRotated() throws Exception {
        AtomicReference<ExchangeDetailsDialog> details = new AtomicReference<>();
        var exchange =
                session.exchange(session.projectId(), "tablet-response").get(10, TimeUnit.SECONDS);
        scenario.onActivity(
                a -> {
                    var dialog = new ExchangeDetailsDialog(a, exchange, Map.of());
                    details.set(dialog);
                    dialog.show();
                });
        try {
            UiWait.until(
                    scenario,
                    "measured history dialog",
                    a -> details.get().findViewById(R.id.exchange_request_pane).getWidth() > 0);
            Assume.assumeTrue(
                    "History dialog needs 900 dp",
                    read(a -> fitsBoth(details.get().findViewById(R.id.exchange_request_pane))));
            await(() -> read(a -> !details.get().findViewById(R.id.exchange_tabs).isShown()));
            scenario.onActivity(
                    a -> {
                        var dialog = details.get();
                        Rect request = bounds(dialog.findViewById(R.id.exchange_request_pane)),
                                response = bounds(dialog.findViewById(R.id.exchange_response_pane));
                        assertTrue(request.right < response.left);
                        assertEquals(request.top, response.top);
                        assertFalse(dialog.findViewById(R.id.exchange_display_options).isShown());
                        assertFalse(
                                dialog.findViewById(R.id.exchange_response_display_options)
                                        .isShown());
                        assertTrue(dialog.findViewById(R.id.exchange_send_to).isShown());
                        ((HttpMessageView)
                                        dialog.findViewById(R.id.exchange_response_message_list)
                                                .getParent())
                                .restoreMode(HttpMessageDocument.Mode.HEX, null);
                    });
            TestScreenshots.capture("tablet-history-message-panes.png", 500);
            rotate(portrait);
            if (read(a -> fitsBoth(details.get().findViewById(R.id.exchange_request_pane)))) {
                scenario.onActivity(
                        a -> {
                            var dialog = details.get();
                            assertFalse(dialog.findViewById(R.id.exchange_tabs).isShown());
                            assertTrue(dialog.findViewById(R.id.exchange_request_pane).isShown());
                            assertTrue(dialog.findViewById(R.id.exchange_response_pane).isShown());
                            assertEquals(
                                    HttpMessageDocument.Mode.HEX,
                                    ((HttpMessageView)
                                                    dialog.findViewById(
                                                                    R.id
                                                                            .exchange_response_message_list)
                                                            .getParent())
                                            .mode());
                        });
            } else {
                await(() -> read(a -> details.get().findViewById(R.id.exchange_tabs).isShown()));
                scenario.onActivity(
                        a -> {
                            var dialog = details.get();
                            assertFalse(dialog.findViewById(R.id.exchange_response_pane).isShown());
                            ((TabLayout) dialog.findViewById(R.id.exchange_tabs))
                                    .getTabAt(1)
                                    .select();
                            assertTrue(dialog.findViewById(R.id.exchange_response_pane).isShown());
                            assertFalse(dialog.findViewById(R.id.exchange_request_pane).isShown());
                            assertEquals(
                                    HttpMessageDocument.Mode.HEX,
                                    ((HttpMessageView)
                                                    dialog.findViewById(
                                                                    R.id
                                                                            .exchange_response_message_list)
                                                            .getParent())
                                            .mode());
                        });
            }
            TestScreenshots.capture("tablet-portrait-history-message.png", 500);
            rotate(landscape);
            await(
                    () ->
                            read(
                                    a ->
                                            details.get()
                                                            .findViewById(
                                                                    R.id.exchange_request_pane)
                                                            .isShown()
                                                    && details.get()
                                                            .findViewById(
                                                                    R.id.exchange_response_pane)
                                                            .isShown()));
            scenario.onActivity(
                    a ->
                            assertEquals(
                                    HttpMessageDocument.Mode.HEX,
                                    ((HttpMessageView)
                                                    details.get()
                                                            .findViewById(
                                                                    R.id
                                                                            .exchange_response_message_list)
                                                            .getParent())
                                            .mode()));
        } finally {
            scenario.onActivity(a -> details.get().dismiss());
        }
    }
}
