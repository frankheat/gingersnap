package io.frankheat.gingersnap;

import java.util.List;
import java.util.Set;
import static org.junit.Assert.*;

/** Uses only APIs shared with 1.0.0 so the old APK can populate its own database. */
final class UpgradeWorkspaceFixture {
    private static NotesStore.Note note(String id) {
        return new NotesStore.Note(id, "Saved note", "Before upgrade", 2, 5, 37, 1234);
    }

    private static MatchReplace.Rule rule() {
        return new MatchReplace.Rule(
                "upgrade-rule",
                "Saved rule",
                true,
                Set.of(MatchReplace.Tool.REPEATER),
                MatchReplace.Direction.BOTH,
                MatchReplace.Location.BODY,
                MatchReplace.Field.VALUE,
                MatchReplace.Operation.REPLACE,
                "",
                "before",
                "after",
                true,
                false);
    }

    static void seed(HistoryStore history, String owner) throws Exception {
        var notes = new NotesStore(history);
        notes.open(owner, null);
        // Select the second note so falling back to the first cannot mask a lost selection.
        var second = notes.add(owner);
        notes.save(owner, note(second.id()));
        history.saveMatchReplace(owner, List.of(rule()));

        var sessions = new IntruderStore(history);
        for (String name : List.of("First", "Second")) {
            var draft =
                    IntruderSpec.empty()
                            .draft(
                                    "https://example.test/" + name,
                                    "GET /" + name + " HTTP/1.1\r\nHost: example.test\r\n\r\n");
            var tab = sessions.create(owner, draft);
            sessions.rename(owner, tab.id(), name);
        }
    }

    static void verify(HistoryStore history, String owner) throws Exception {
        var notes = new NotesStore(history);
        var entries = notes.list(owner);
        assertEquals(2, entries.size());
        assertEquals(note(entries.get(1).id()), notes.open(owner, null));
        assertEquals(List.of(rule()), history.matchReplace(owner));

        var sessions = new IntruderStore(history);
        var workspace = sessions.workspace(owner);
        assertEquals(2, workspace.tabs().size());
        assertEquals(workspace.tabs().get(1).id(), workspace.selected());
        int index = 0;
        for (String name : List.of("First", "Second")) {
            var tab = workspace.tabs().get(index++);
            assertEquals(name, tab.name());
            assertEquals(index, tab.number());
            var draft = sessions.draft(owner, tab.id());
            assertEquals("https://example.test/" + name, draft.url());
            assertEquals(
                    "GET /" + name + " HTTP/1.1\r\nHost: example.test\r\n\r\n", draft.template());
        }
    }
}
