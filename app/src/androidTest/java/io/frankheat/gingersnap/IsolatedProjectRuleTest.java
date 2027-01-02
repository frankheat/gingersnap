package io.frankheat.gingersnap;

import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.*;
import org.junit.runner.Description;
import org.junit.runners.model.Statement;
import java.util.*;
import static org.junit.Assert.*;

public class IsolatedProjectRuleTest {
    @Rule public final IsolatedProjectRule outer = new IsolatedProjectRule();

    @Test
    public void failedSetupRestoresOriginalProjectAndAbsentPreferences() throws Throwable {
        var context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        var browser = context.getSharedPreferences("browser_settings", 0);
        var settings = context.getSharedPreferences("settings", 0);
        browser.edit().remove("save_history").commit();
        settings.edit()
                .putBoolean("tool_swipe", false)
                .putStringSet("tools_visible", Set.of("notes"))
                .commit();
        var failure = new Exception("injected open failure");
        var inner =
                new IsolatedProjectRule() {
                    @Override
                    void open(Session session, String id) throws Exception {
                        super.open(session, id);
                        throw failure;
                    }
                };
        verify(
                inner,
                failure,
                new Statement() {
                    @Override
                    public void evaluate() {
                        fail("Body must not run");
                    }
                });
        assertFalse(browser.contains("save_history"));
        assertFalse(settings.getBoolean("tool_swipe", true));
        assertEquals(Set.of("notes"), settings.getStringSet("tools_visible", null));
    }

    @Test
    public void flushFailureCannotMaskTestFailureOrPreventCleanup() throws Throwable {
        var failure = new AssertionError("injected test failure");
        var cleanup = new Exception("injected flush failure");
        var inner =
                new IsolatedProjectRule() {
                    @Override
                    void flush(Session session) throws Exception {
                        throw cleanup;
                    }
                };
        verify(
                inner,
                failure,
                new Statement() {
                    @Override
                    public void evaluate() {
                        throw failure;
                    }
                });
        assertArrayEquals(new Throwable[] {cleanup}, failure.getSuppressed());
    }

    private void verify(IsolatedProjectRule rule, Throwable expected, Statement body)
            throws Throwable {
        var session = Session.get(InstrumentationRegistry.getInstrumentation().getTargetContext());
        String original = session.projectId();
        var projects = ids(session);
        try {
            rule.apply(body, Description.EMPTY).evaluate();
            fail("Expected injected failure");
        } catch (Throwable failure) {
            assertSame(expected, failure);
        }
        assertEquals(original, session.projectId());
        assertEquals(projects, ids(session));
    }

    private Set<String> ids(Session session) {
        Set<String> ids = new HashSet<>();
        for (var project : session.projects()) ids.add(project.id());
        return ids;
    }
}
