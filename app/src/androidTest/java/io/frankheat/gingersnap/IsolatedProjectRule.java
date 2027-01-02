package io.frankheat.gingersnap;

import android.content.Context;
import android.content.SharedPreferences;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.rules.TestRule;
import org.junit.runner.Description;
import org.junit.runners.model.Statement;
import java.util.*;
import java.util.concurrent.*;

/** Restore each completed step even if setup, the test, or another cleanup step fails. */
public class IsolatedProjectRule implements TestRule {
    @Override
    public final Statement apply(Statement test, Description description) {
        return new Statement() {
            @Override
            public void evaluate() throws Throwable {
                Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
                SharedPreferences lock = context.getSharedPreferences("app_lock", 0);
                SharedPreferences settings = context.getSharedPreferences("settings", 0);
                SharedPreferences browser = context.getSharedPreferences("browser_settings", 0);
                try (var restoreLock = snapshot(lock, "enabled");
                        var restoreSettings =
                                snapshot(
                                        settings,
                                        "proxy_auto_start",
                                        "proxy_enabled",
                                        "history_query_options",
                                        "tool_swipe",
                                        "tools_order",
                                        "tools_visible");
                        var restoreBrowser = snapshot(browser, "save_history")) {
                    commit(lock.edit().putBoolean("enabled", false));
                    Session session = Session.get(context);
                    session.ready.get(20, TimeUnit.SECONDS);
                    commit(
                            settings.edit()
                                    .putBoolean("proxy_auto_start", true)
                                    .putBoolean("proxy_enabled", true)
                                    .remove("history_query_options")
                                    .remove("tool_swipe"));
                    new AppSettings(context).setToolLayout(ToolLayout.defaults());
                    new BrowserPreferences(context).setSaveHistory(false);
                    String original = session.projectId();
                    String fixture = createFixture(session);
                    if (fixture.isEmpty() || fixture.equals(original))
                        throw new AssertionError("Invalid fixture ID");
                    // Resources close in reverse order. Only the ID returned by createProject is
                    // disposable.
                    try (AutoCloseable delete =
                                    () -> session.deleteProject(fixture).get(10, TimeUnit.SECONDS);
                            AutoCloseable restore =
                                    () ->
                                            (original.isEmpty()
                                                            ? session.closeProject()
                                                            : session.openProject(original))
                                                    .get(10, TimeUnit.SECONDS)) {
                        open(session, fixture);
                        try (AutoCloseable flush = () -> flush(session)) {
                            test.evaluate();
                        }
                    }
                }
            }
        };
    }

    private static String createFixture(Session session) throws Exception {
        var pending = session.createProject("Automated test " + UUID.randomUUID());
        try {
            return pending.get(10, TimeUnit.SECONDS).id();
        } catch (InterruptedException | TimeoutException e) {
            // A timed-out persistence job may still create a project after this test exits.
            pending.thenCompose(created -> session.deleteProject(created.id()));
            throw e;
        }
    }

    void open(Session session, String id) throws Exception {
        session.openProject(id).get(10, TimeUnit.SECONDS);
    }

    void flush(Session session) throws Exception {
        session.flush().get(10, TimeUnit.SECONDS);
    }

    private static AutoCloseable snapshot(SharedPreferences prefs, String... keys) {
        Map<String, ?> saved = prefs.getAll();
        var edit = prefs.edit();
        for (String key : keys) {
            Object value = saved.get(key);
            if (value == null) edit.remove(key);
            else if (value instanceof Boolean b) edit.putBoolean(key, b);
            else if (value instanceof String s) edit.putString(key, s);
            else if (value instanceof Set<?>)
                edit.putStringSet(key, new HashSet<>(prefs.getStringSet(key, Set.of())));
            else throw new AssertionError("Unexpected preference type for " + key);
        }
        return () -> commit(edit);
    }

    private static void commit(SharedPreferences.Editor editor) {
        if (!editor.commit()) throw new AssertionError("Could not write test preferences");
    }
}
