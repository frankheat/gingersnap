package io.frankheat.gingersnap;

import android.content.Context;
import android.widget.EditText;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.recyclerview.widget.*;
import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.google.android.material.tabs.TabLayout;
import org.junit.*;
import org.junit.runner.RunWith;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import static io.frankheat.gingersnap.HttpCodec.*;
import static io.frankheat.gingersnap.ProxyEngine.Exchange;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class HistoryUiPagingFlowTest {
    @Rule public final IsolatedProjectRule project = new IsolatedProjectRule();
    private Session session;
    private ActivityScenario<MainActivity> scenario;
    private AppSettings settings;
    private Set<HistoryCardLayout.Field> originalFields;

    @Before
    public void setup() throws Exception {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        session = Session.get(context);
        session.ready.get(20, TimeUnit.SECONDS);
        settings = new AppSettings(context);
        originalFields = settings.historyFields();
        for (int i = 0; i < 400; i++) session.exchange(row(i, 200));
        session.flush().get(15, TimeUnit.SECONDS);
        scenario = ActivityScenario.launch(MainActivity.class);
        scenario.onActivity(
                a -> {
                    ((BottomNavigationView) a.findViewById(R.id.navigation))
                            .setSelectedItemId(R.id.nav_tools);
                    ((TabLayout) a.findViewById(R.id.tool_tabs)).getTabAt(0).select();
                });
        awaitCount(100);
    }

    @After
    public void cleanup() {
        if (scenario != null) scenario.close();
        settings.setHistoryFields(originalFields);
    }

    private Exchange row(int i, int status) {
        return new Exchange(
                "ui-history-" + i,
                1000 + i,
                "Browser",
                new Request(
                        "GET",
                        java.net.URI.create(
                                "https://history-fixture.example/"
                                        + (i == 0 ? "needle/unique-first" : "item-" + i)),
                        List.of(),
                        new byte[0]),
                new Response(status, "OK", List.of(), new byte[0]),
                "Completed",
                10,
                "");
    }

    @SuppressWarnings("unchecked")
    private androidx.recyclerview.widget.ListAdapter<Exchange, ?> adapter(MainActivity a) {
        return (androidx.recyclerview.widget.ListAdapter<Exchange, ?>)
                ((RecyclerView) a.findViewById(R.id.history_list)).getAdapter();
    }

    private void awaitCount(int count) throws Exception {
        boolean[] ready = {false};
        long end = System.currentTimeMillis() + 8000;
        while (!ready[0] && System.currentTimeMillis() < end) {
            scenario.onActivity(
                    a ->
                            ready[0] =
                                    adapter(a).getItemCount() == count
                                            && !session.loadingHistory
                                            && !a.findViewById(R.id.history_list)
                                                    .isLayoutRequested());
            if (!ready[0]) Thread.sleep(25);
        }
        assertTrue("Expected " + count + " displayed history rows", ready[0]);
    }

    @Test
    public void scrollingLoadsNextPageAndSearchFindsRowsOutsideTheLoadedWindow() throws Exception {
        scenario.onActivity(
                a -> ((RecyclerView) a.findViewById(R.id.history_list)).scrollToPosition(99));
        awaitCount(200);
        assertEquals(400, session.historyCount);
        scenario.onActivity(
                a ->
                        ((EditText) a.findViewById(R.id.history_filter))
                                .setText("needle/unique-first"));
        awaitCount(1);
        scenario.onActivity(
                a -> assertEquals("ui-history-0", adapter(a).getCurrentList().get(0).id()));
        session.queryHistory(
                HistoryQuery.builder().text("needle/unique-first").status(400, 599).build());
        awaitCount(0);
        session.exchange(row(0, 500));
        session.flush().get(10, TimeUnit.SECONDS);
        awaitCount(1);
        scenario.onActivity(
                a -> assertEquals(500, adapter(a).getCurrentList().get(0).response().status()));
        session.clearHistory();
        session.flush().get(10, TimeUnit.SECONDS);
        awaitCount(0);
    }

    @Test
    public void changingTheQueryReturnsToTheFirstPageInsteadOfPrefetchingAtTheOldScrollPosition()
            throws Exception {
        scenario.onActivity(
                a -> ((RecyclerView) a.findViewById(R.id.history_list)).scrollToPosition(99));
        awaitCount(200);
        scenario.onActivity(a -> ((EditText) a.findViewById(R.id.history_filter)).setText("item-"));
        awaitCount(100);
        assertEquals(399, session.historyCount);
        scenario.onActivity(
                a ->
                        assertEquals(
                                0,
                                ((LinearLayoutManager)
                                                ((RecyclerView) a.findViewById(R.id.history_list))
                                                        .getLayoutManager())
                                        .findFirstVisibleItemPosition()));
    }

    @android.annotation.TargetApi(29)
    @androidx.test.filters.SdkSuppress(minSdkVersion = 29)
    @Test
    public void dateSharesTheFirstRowWithIdAndTheLastLayoutCheckboxCannotBeCleared()
            throws Exception {
        settings.setHistoryFields(
                EnumSet.of(HistoryCardLayout.Field.ID, HistoryCardLayout.Field.DATE));
        scenario.recreate();
        awaitCount(100);
        scenario.onActivity(
                a -> {
                    android.view.View card =
                            ((RecyclerView) a.findViewById(R.id.history_list)).getChildAt(0);
                    android.widget.TextView id = card.findViewById(R.id.history_card_id),
                            date = card.findViewById(R.id.history_card_date);
                    android.view.View first = card.findViewById(R.id.history_card_first_line);
                    assertEquals(android.view.View.VISIBLE, id.getVisibility());
                    assertEquals(android.view.View.VISIBLE, date.getVisibility());
                    assertFalse(date.getText().toString().isEmpty());
                    assertSame(id.getParent(), date.getParent());
                    assertSame(first, id.getParent());
                    assertEquals(
                            id.getTop() + id.getBaseline(), date.getTop() + date.getBaseline());
                    assertSame(first, ((android.view.ViewGroup) first.getParent()).getChildAt(0));
                    settings.setHistoryFields(EnumSet.of(HistoryCardLayout.Field.DATE));
                    a.findViewById(R.id.history_options).performClick();
                });
        RepeaterUi.click("Card layout");
        scenario.onActivity(
                a -> {
                    android.view.View root =
                            android.view.inspector.WindowInspector.getGlobalWindowViews().stream()
                                    .filter(v -> v.findViewWithTag("DATE") != null)
                                    .findFirst()
                                    .orElseThrow();
                    var dateCheck =
                            (com.google.android.material.checkbox.MaterialCheckBox)
                                    root.findViewWithTag("DATE");
                    var hostCheck =
                            (com.google.android.material.checkbox.MaterialCheckBox)
                                    root.findViewWithTag("HOST");
                    assertTrue(dateCheck.isChecked());
                    assertFalse(dateCheck.isEnabled());
                    assertTrue(hostCheck.isEnabled());
                    hostCheck.performClick();
                    assertTrue(dateCheck.isEnabled());
                    dateCheck.performClick();
                    assertFalse(dateCheck.isChecked());
                    assertFalse(hostCheck.isEnabled());
                    hostCheck.setChecked(false);
                    assertTrue(hostCheck.isChecked());
                    assertEquals(
                            EnumSet.of(HistoryCardLayout.Field.HOST), settings.historyFields());
                    root.findViewById(R.id.history_layout_reset).performClick();
                    assertEquals(HistoryCardLayout.defaults(), settings.historyFields());
                    assertTrue(dateCheck.isChecked());
                    assertTrue(dateCheck.isEnabled());
                });
        InstrumentationRegistry.getInstrumentation()
                .sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK);
        InstrumentationRegistry.getInstrumentation().waitForIdleSync();
    }

    @Test
    public void aChangedResponseUpdatesOneRowWithoutInvalidatingTheWholeAdapter() throws Exception {
        AtomicInteger resets = new AtomicInteger(), changedRows = new AtomicInteger();
        RecyclerView.AdapterDataObserver observer =
                new RecyclerView.AdapterDataObserver() {
                    @Override
                    public void onChanged() {
                        resets.incrementAndGet();
                    }

                    @Override
                    public void onItemRangeChanged(int position, int count, Object payload) {
                        changedRows.addAndGet(count);
                    }
                };
        scenario.onActivity(a -> adapter(a).registerAdapterDataObserver(observer));
        session.exchange(row(399, 500));
        session.flush().get(10, TimeUnit.SECONDS);
        boolean[] updated = {false};
        long end = System.currentTimeMillis() + 5000;
        while (!updated[0] && System.currentTimeMillis() < end) {
            scenario.onActivity(
                    a ->
                            updated[0] =
                                    adapter(a).getCurrentList().get(0).response().status() == 500);
            if (!updated[0]) Thread.sleep(25);
        }
        assertTrue(updated[0]);
        assertEquals(0, resets.get());
        assertEquals(1, changedRows.get());
        scenario.onActivity(a -> adapter(a).unregisterAdapterDataObserver(observer));
    }

    @Test
    public void historyMethodFollowsEditorThemeOnRebind() {
        var original = settings.messageTheme();
        try {
            scenario.onActivity(
                    a -> {
                        RecyclerView list = a.findViewById(R.id.history_list);
                        HistoryCardsAdapter cards = (HistoryCardsAdapter) list.getAdapter();
                        var holder = cards.onCreateViewHolder(list, cards.getItemViewType(0));
                        for (var theme : AppSettings.MessageTheme.values()) {
                            settings.setMessageTheme(theme);
                            cards.onBindViewHolder(holder, 0);
                            android.widget.TextView method =
                                    holder.itemView.findViewById(R.id.history_card_method);
                            int expected =
                                    theme == AppSettings.MessageTheme.PLAIN
                                            ? com.google.android.material.color.MaterialColors
                                                    .getColor(
                                                            method,
                                                            com.google.android.material.R.attr
                                                                    .colorOnSurface)
                                            : new HttpTheme(TrafficHighlighter.isDark(a), theme)
                                                    .color(HttpSyntax.Kind.METHOD);
                            assertEquals(theme.name(), expected, method.getCurrentTextColor());
                        }
                    });
        } finally {
            settings.setMessageTheme(original);
        }
    }

    private void expectJump(String text) throws Exception {
        UiWait.until(
                scenario,
                "History jump " + text,
                a -> {
                    android.widget.TextView jump = a.findViewById(R.id.history_top);
                    return text == null
                            ? !jump.isShown()
                            : jump.isShown() && text.contentEquals(jump.getText());
                });
    }

    private void scrollBack() throws Exception {
        scenario.onActivity(
                a -> ((RecyclerView) a.findViewById(R.id.history_list)).scrollToPosition(45));
        expectJump("");
    }

    @Test
    public void historyJumpCountsNewMatchesAndPreservesReadingPosition() throws Exception {
        session.exchange(row(399, 404));
        session.flush().get(10, TimeUnit.SECONDS);
        var previous = settings.historyQuery();
        settings.setHistoryQuery(HistoryQuery.builder().statusClasses(Set.of(2)).build());
        try {
            scenario.recreate();
        } finally {
            settings.setHistoryQuery(previous);
        }
        UiWait.until(
                scenario,
                "filtered",
                a ->
                        session.historyCount == 399
                                && !session.loadingHistory
                                && adapter(a).getItemCount() == 100
                                && adapter(a).getCurrentList().get(0).id().equals("ui-history-398")
                                && !a.findViewById(R.id.history_list).isLayoutRequested());
        scrollBack();
        session.exchange(row(398, 200));
        session.exchange(row(400, 404));
        for (int i = 401; i <= 412; i++) session.exchange(row(i, 200));
        session.flush().get(10, TimeUnit.SECONDS);
        expectJump("12 new");
        TestScreenshots.capture("history-jump.png", 250);
        scenario.onActivity(
                a -> {
                    RecyclerView list = a.findViewById(R.id.history_list);
                    assertNotNull(list.findViewHolderForAdapterPosition(57));
                    a.findViewById(R.id.history_top).performClick();
                });
        expectJump(null);
        scenario.onActivity(
                a -> assertFalse(a.findViewById(R.id.history_list).canScrollVertically(-1)));
        session.exchange(row(413, 200));
        session.flush().get(10, TimeUnit.SECONDS);
        UiWait.until(
                scenario,
                "following head",
                a ->
                        adapter(a).getCurrentList().get(0).id().equals("ui-history-413")
                                && !a.findViewById(R.id.history_list).isLayoutRequested());
        expectJump(null);
        scenario.onActivity(
                a -> assertFalse(a.findViewById(R.id.history_list).canScrollVertically(-1)));
    }

    @Test
    public void historyJumpSurvivesBrowserAndSelectionUntilReturningToTop() throws Exception {
        scrollBack();
        scenario.onActivity(
                a ->
                        ((BottomNavigationView) a.findViewById(R.id.navigation))
                                .setSelectedItemId(R.id.nav_browser));
        session.exchange(row(400, 200));
        session.flush().get(10, TimeUnit.SECONDS);
        scenario.onActivity(
                a ->
                        ((BottomNavigationView) a.findViewById(R.id.navigation))
                                .setSelectedItemId(R.id.nav_tools));
        expectJump("1 new");
        scenario.onActivity(
                a -> {
                    RecyclerView list = a.findViewById(R.id.history_list);
                    android.view.ViewGroup holder = (android.view.ViewGroup) list.getChildAt(1);
                    assertTrue(holder.getChildAt(1).performLongClick());
                });
        expectJump(null);
        session.exchange(row(401, 200));
        session.flush().get(10, TimeUnit.SECONDS);
        scenario.onActivity(a -> a.getOnBackPressedDispatcher().onBackPressed());
        expectJump("2 new");
        scenario.onActivity(
                a ->
                        ((BottomNavigationView) a.findViewById(R.id.navigation))
                                .setSelectedItemId(R.id.nav_tools));
        expectJump(null);
        scenario.onActivity(
                a -> assertFalse(a.findViewById(R.id.history_list).canScrollVertically(-1)));
    }

    @Test
    public void historyJumpAtTopAfterBrowser() throws Exception {
        scenario.onActivity(
                a ->
                        ((BottomNavigationView) a.findViewById(R.id.navigation))
                                .setSelectedItemId(R.id.nav_browser));
        session.exchange(row(400, 200));
        session.flush().get(10, TimeUnit.SECONDS);
        scenario.onActivity(
                a ->
                        ((BottomNavigationView) a.findViewById(R.id.navigation))
                                .setSelectedItemId(R.id.nav_tools));
        expectJump("1 new");
        scenario.onActivity(
                a -> ((RecyclerView) a.findViewById(R.id.history_list)).scrollToPosition(0));
        expectJump(null);
    }

    @Test
    public void historyJumpCapsTrafficAndClearsOnQueryChange() throws Exception {
        scenario.onActivity(
                a -> ((RecyclerView) a.findViewById(R.id.history_list)).scrollToPosition(99));
        awaitCount(200);
        scrollBack();
        for (int i = 400; i < 503; i++) session.exchange(row(i, 200));
        session.flush().get(10, TimeUnit.SECONDS);
        expectJump("99+ new");
        scenario.onActivity(a -> ((EditText) a.findViewById(R.id.history_filter)).setText("item-"));
        expectJump(null);
    }

    private void navigate(int destination) {
        scenario.onActivity(
                a ->
                        ((BottomNavigationView) a.findViewById(R.id.navigation))
                                .setSelectedItemId(destination));
    }

    private void reading(String id, int offset) throws Exception {
        UiWait.until(
                scenario,
                "reading " + id + " at " + offset,
                a -> {
                    RecyclerView list = a.findViewById(R.id.history_list);
                    var grid = (GridLayoutManager) list.getLayoutManager();
                    int first = grid.findFirstVisibleItemPosition();
                    return !list.isLayoutRequested()
                            && first >= 0
                            && first < adapter(a).getItemCount()
                            && id.equals(adapter(a).getCurrentList().get(first).id())
                            && grid.getDecoratedTop(grid.findViewByPosition(first))
                                            - list.getPaddingTop()
                                    == offset;
                });
    }

    private void browserBurst(int position, int arrivals, String expected) throws Exception {
        String id = "ui-history-" + (399 - position);
        scenario.onActivity(
                a -> {
                    RecyclerView list = a.findViewById(R.id.history_list);
                    ((GridLayoutManager) list.getLayoutManager())
                            .scrollToPositionWithOffset(position, -21);
                });
        reading(id, -21);
        navigate(R.id.nav_browser);
        for (int i = 400; i < 400 + arrivals; i++) session.exchange(row(i, 200));
        session.flush().get(10, TimeUnit.SECONDS);
        navigate(R.id.nav_tools);
        expectJump(expected);
        reading(id, -21);
    }

    @Test
    public void historyJumpKeepsAnchorAcrossBurstAndRecreation() throws Exception {
        browserBurst(40, 110, "99+ new");
        scenario.recreate();
        expectJump("99+ new");
        reading("ui-history-359", -21);
    }

    @Test
    public void historyJumpRestoresNearPageBoundary() throws Exception {
        browserBurst(78, 28, "28 new");
        navigate(R.id.nav_browser);
        scenario.recreate();
        navigate(R.id.nav_tools);
        expectJump("28 new");
        reading("ui-history-321", -21);
    }

    @Test
    public void historyJumpAcknowledgesOnlyVisibleArrivalsBeforeLeaving() throws Exception {
        scrollBack();
        session.exchange(row(400, 200));
        session.flush().get(10, TimeUnit.SECONDS);
        expectJump("1 new");
        scenario.onActivity(
                a -> {
                    a.findViewById(R.id.history_top).performClick();
                    ((BottomNavigationView) a.findViewById(R.id.navigation))
                            .setSelectedItemId(R.id.nav_browser);
                });
        for (int i = 401; i <= 408; i++) session.exchange(row(i, 200));
        session.flush().get(10, TimeUnit.SECONDS);
        navigate(R.id.nav_tools);
        expectJump("8 new");
        reading("ui-history-400", 0);
    }

    @Test
    public void historyJumpCountsLateArrivalsOnce() throws Exception {
        scrollBack();
        session.exchange(row(400, 200));
        var delayed = row(401, 200);
        session.exchange(
                new Exchange(
                        delayed.id(),
                        1388,
                        "Browser",
                        delayed.request(),
                        delayed.response(),
                        "Completed",
                        10,
                        ""));
        session.exchange(row(402, 200));
        session.flush().get(10, TimeUnit.SECONDS);
        expectJump("3 new");
        session.exchange(row(402, 404));
        session.flush().get(10, TimeUnit.SECONDS);
        UiWait.until(
                scenario,
                "updated response",
                a -> adapter(a).getCurrentList().get(0).response().status() == 404);
        expectJump("3 new");
        scenario.recreate();
        expectJump("3 new");
    }
}
