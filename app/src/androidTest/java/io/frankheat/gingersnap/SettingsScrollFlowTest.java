package io.frankheat.gingersnap;

import android.view.View;
import android.widget.ScrollView;
import androidx.test.core.app.ActivityScenario;
import androidx.test.platform.app.InstrumentationRegistry;
import com.google.android.material.bottomnavigation.BottomNavigationView;
import org.junit.*;
import static org.junit.Assert.*;

public class SettingsScrollFlowTest {
    @Rule public final IsolatedProjectRule project = new IsolatedProjectRule();
    private ActivityScenario<MainActivity> scenario;

    @Before
    public void setup() {
        scenario = ActivityScenario.launch(MainActivity.class);
        scenario.onActivity(
                a ->
                        ((BottomNavigationView) a.findViewById(R.id.navigation))
                                .setSelectedItemId(R.id.nav_settings));
    }

    @After
    public void cleanup() {
        if (scenario != null) scenario.close();
    }

    private int enter(int id) throws Exception {
        scenario.onActivity(
                a -> {
                    SettingsView settings = a.findViewById(R.id.settings_screen);
                    while (settings.goBack()) {}
                });
        UiWait.until(
                scenario,
                "settings overview layout",
                a -> a.findViewById(id) != null && a.findViewById(id).isLaidOut());
        var position = new java.util.concurrent.atomic.AtomicInteger();
        View overview =
                UiWait.read(
                        scenario,
                        a -> {
                            SettingsView settings = a.findViewById(R.id.settings_screen);
                            View previous = settings.getChildAt(0);
                            settings.scrollTo(0, 100000);
                            position.set(settings.getScrollY());
                            assertTrue(settings.findViewById(id).performClick());
                            return previous;
                        });
        UiWait.until(
                scenario,
                "new page for " + id,
                a -> {
                    View page = ((SettingsView) a.findViewById(R.id.settings_screen)).getChildAt(0);
                    return page != null && page != overview && page.isLaidOut();
                });
        InstrumentationRegistry.getInstrumentation().waitForIdleSync();
        return position.get();
    }

    private void atTop(String page) {
        scenario.onActivity(
                a -> {
                    ScrollView settings = a.findViewById(R.id.settings_screen);
                    View focus = settings.findFocus();
                    assertEquals(
                            page
                                    + " scrolled to "
                                    + settings.getScrollY()
                                    + "; focus="
                                    + (focus == null
                                            ? "none"
                                            : focus.getClass().getSimpleName()
                                                    + " #"
                                                    + focus.getId()),
                            0,
                            settings.getScrollY());
                });
    }

    @Test
    public void enteringEditorFromScrolledOverviewStartsAtTheTop() throws Exception {
        enter(R.id.settings_editor);
        atTop("Editor");
    }

    @Test
    public void otherSettingsPagesAlsoOpenAtTheTop() throws Exception {
        for (int id :
                new int[] {
                    R.id.settings_capture,
                    R.id.settings_network,
                    R.id.settings_appearance_entry,
                    R.id.settings_tool_tabs,
                    R.id.settings_app_lock_entry,
                    R.id.settings_category_proxy,
                    R.id.settings_about,
                    R.id.settings_project_info
                }) {
            enter(id);
            atTop(Integer.toString(id));
        }
    }

    private void backToOverview(int position) throws Exception {
        scenario.onActivity(a -> a.getOnBackPressedDispatcher().onBackPressed());
        UiWait.until(
                scenario,
                "overview after back",
                a ->
                        a.findViewById(R.id.settings_editor) != null
                                && a.findViewById(R.id.settings_editor).isLaidOut());
        InstrumentationRegistry.getInstrumentation().waitForIdleSync();
        scenario.onActivity(
                a -> assertEquals(position, a.findViewById(R.id.settings_screen).getScrollY()));
    }

    @Test
    public void returningFromEditorRestoresOverviewScroll() throws Exception {
        int position = enter(R.id.settings_editor);
        scenario.onActivity(a -> a.findViewById(R.id.settings_screen).scrollTo(0, 150));
        backToOverview(position);
    }

    @Test
    public void reopeningSettingsStartsAtTheTop() throws Exception {
        int position = enter(R.id.settings_editor);
        backToOverview(position);
        scenario.onActivity(
                a -> {
                    BottomNavigationView navigation = a.findViewById(R.id.navigation);
                    navigation.setSelectedItemId(R.id.nav_tools);
                    navigation.setSelectedItemId(R.id.nav_settings);
                });
        UiWait.until(
                scenario,
                "new overview",
                a ->
                        a.findViewById(R.id.settings_editor) != null
                                && a.findViewById(R.id.settings_editor).isLaidOut());
        atTop("Reopened settings");
    }

    @Test
    public void switchingWhileOverviewIsStillScrollingDoesNotMoveTheNewPage() throws Exception {
        scenario.onActivity(
                a -> {
                    SettingsView settings = a.findViewById(R.id.settings_screen);
                    settings.smoothScrollTo(0, 100000);
                });
        Thread.sleep(60);
        scenario.onActivity(a -> a.findViewById(R.id.settings_editor).performClick());
        Thread.sleep(500);
        atTop("Editor after smooth scroll");
    }

    @Test
    public void overviewDoesNotRepeatTheProjectName() {
        scenario.onActivity(
                a -> {
                    String name = Session.get(a).project().name();
                    assertFalse(contains(a.findViewById(R.id.settings_screen), name));
                });
    }

    private boolean contains(View view, String text) {
        if (view instanceof android.widget.TextView label && text.contentEquals(label.getText()))
            return true;
        if (view instanceof android.view.ViewGroup group)
            for (int i = 0; i < group.getChildCount(); i++)
                if (contains(group.getChildAt(i), text)) return true;
        return false;
    }

    @Test
    public void recreationPreservesEditorAndOverviewScrollPositions() throws Exception {
        int overview = enter(R.id.settings_editor);
        scenario.onActivity(
                a -> ((ScrollView) a.findViewById(R.id.settings_screen)).scrollTo(0, 500));
        InstrumentationRegistry.getInstrumentation().waitForIdleSync();
        var saved = new java.util.concurrent.atomic.AtomicInteger();
        scenario.onActivity(
                a -> saved.set(((ScrollView) a.findViewById(R.id.settings_screen)).getScrollY()));
        assertTrue(saved.get() > 0);
        scenario.recreate();
        UiWait.until(
                scenario,
                "recreated editor scroll",
                a ->
                        ((ScrollView) a.findViewById(R.id.settings_screen)).getScrollY()
                                == saved.get());
        scenario.onActivity(
                a ->
                        assertEquals(
                                "Recreation lost the current position",
                                saved.get(),
                                ((ScrollView) a.findViewById(R.id.settings_screen)).getScrollY()));
        backToOverview(overview);
    }

    @Test
    public void securityRefreshPreservesBothPositions() throws Exception {
        int overview = enter(R.id.settings_app_lock_entry);
        int position =
                UiWait.read(
                        scenario,
                        a -> {
                            SettingsView page = a.findViewById(R.id.settings_screen);
                            page.scrollTo(0, 200);
                            int offset = page.getScrollY();
                            page.refreshAppLock();
                            return offset;
                        });
        UiWait.until(
                scenario,
                "security refreshed",
                a -> a.findViewById(R.id.settings_app_lock_timeout).isLaidOut());
        scenario.onActivity(
                a -> assertEquals(position, a.findViewById(R.id.settings_screen).getScrollY()));
        backToOverview(overview);
    }
}
