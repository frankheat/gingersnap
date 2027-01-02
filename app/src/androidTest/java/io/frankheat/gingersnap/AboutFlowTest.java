package io.frankheat.gingersnap;

import android.view.View;
import android.content.ClipboardManager;
import androidx.test.core.app.ActivityScenario;
import com.google.android.material.bottomnavigation.BottomNavigationView;
import java.util.ArrayList;
import org.junit.*;
import static org.junit.Assert.*;

public class AboutFlowTest {
    @Rule public final IsolatedProjectRule isolated = new IsolatedProjectRule();

    private View find(View page, String text) {
        var matches = new ArrayList<View>();
        page.findViewsWithText(matches, text, View.FIND_VIEWS_WITH_TEXT);
        assertFalse(text, matches.isEmpty());
        return matches.get(0);
    }

    private void open(View page, int title) {
        View view = find(page, page.getResources().getString(title));
        while (!view.isClickable() && view.getParent() instanceof View parent) view = parent;
        assertTrue(view.performClick());
    }

    @Test
    public void backRestoresEachParentAfterLicenseRecreation() throws Exception {
        try (var scenario = ActivityScenario.launch(MainActivity.class)) {
            scenario.onActivity(
                    a ->
                            ((BottomNavigationView) a.findViewById(R.id.navigation))
                                    .setSelectedItemId(R.id.nav_settings));
            int home =
                    openFromScroll(
                            scenario,
                            R.id.settings_about,
                            320,
                            page -> page.findViewById(R.id.settings_about).performClick());
            int about =
                    openFromScroll(
                            scenario,
                            R.id.about_details,
                            125,
                            page -> open(page, R.string.about_license));
            scenario.recreate();
            UiWait.until(
                    scenario,
                    "license restored",
                    a ->
                            ((SettingsView) a.findViewById(R.id.settings_screen))
                                            .categoryName()
                                            .equals("LICENSE")
                                    && a.hasWindowFocus());
            backTo(scenario, R.id.about_details, about);
            backTo(scenario, R.id.settings_about, home);
        }
    }

    private int openFromScroll(
            ActivityScenario<MainActivity> scenario,
            int id,
            int offset,
            java.util.function.Consumer<SettingsView> open)
            throws Exception {
        UiWait.until(
                scenario,
                "parent page",
                a -> a.findViewById(id) != null && a.findViewById(id).isLaidOut());
        return UiWait.read(
                scenario,
                a -> {
                    SettingsView page = a.findViewById(R.id.settings_screen);
                    page.scrollTo(0, offset);
                    int position = page.getScrollY();
                    open.accept(page);
                    return position;
                });
    }

    private void backTo(ActivityScenario<MainActivity> scenario, int id, int position)
            throws Exception {
        scenario.onActivity(a -> a.getOnBackPressedDispatcher().onBackPressed());
        UiWait.until(
                scenario,
                "restored parent page",
                a -> a.findViewById(id) != null && a.findViewById(id).isLaidOut());
        scenario.onActivity(
                a -> assertEquals(position, a.findViewById(R.id.settings_screen).getScrollY()));
    }

    @Test
    public void detailsAndOfflineLicensesSurviveNavigation() throws Exception {
        try (var scenario = ActivityScenario.launch(MainActivity.class)) {
            scenario.onActivity(
                    a ->
                            ((BottomNavigationView) a.findViewById(R.id.navigation))
                                    .setSelectedItemId(R.id.nav_settings));
            UiWait.until(scenario, "About entry", a -> a.findViewById(R.id.settings_about) != null);
            scenario.onActivity(a -> a.findViewById(R.id.settings_about).performClick());
            scenario.recreate();
            UiWait.until(
                    scenario,
                    "About details",
                    a -> a.findViewById(R.id.about_details) != null && a.hasWindowFocus());
            scenario.onActivity(
                    a -> {
                        SettingsView page = a.findViewById(R.id.settings_screen);
                        assertTrue(page.findViewById(R.id.about_details).performLongClick());
                        String info =
                                a.getSystemService(ClipboardManager.class)
                                        .getPrimaryClip()
                                        .getItemAt(0)
                                        .getText()
                                        .toString();
                        assertTrue(info.contains(BuildConfig.VERSION_NAME));
                        assertTrue(info.contains("API " + android.os.Build.VERSION.SDK_INT));
                        if (!BuildConfig.GIT_COMMIT.isEmpty())
                            assertTrue(info.contains(BuildConfig.GIT_COMMIT));
                        open(page, R.string.about_license);
                        find(page, "GPL-3.0-only");
                        assertTrue(page.goBack());
                        open(page, R.string.about_third_party);
                        find(page, "Bouncy Castle");
                        find(page, "DejaVu Sans Mono");
                        assertTrue(page.goBack());
                        assertNotNull(page.findViewById(R.id.about_details));
                        assertTrue(page.goBack());
                        assertNotNull(page.findViewById(R.id.settings_about));
                    });
        }
    }
}
