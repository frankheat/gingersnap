package io.frankheat.gingersnap;

import java.util.*;

/** Ephemeral, bounded console data. Contains strings only, never WebViews or JavaScript objects. */
final class BrowserConsoleStore {
    static final int MAX_PER_TAB = 500,
            MAX_TOTAL = 2000,
            MAX_BUFFERS = 32,
            MAX_TEXT = 8000,
            MAX_COMMAND = 8192,
            MAX_HISTORY = 50;

    enum Level {
        LOG,
        WARNING,
        ERROR,
        DEBUG,
        INPUT,
        RESULT,
        NOTICE
    }

    record Key(String project, String tab) {}

    record Entry(
            long id,
            long time,
            Level level,
            String text,
            String source,
            int line,
            boolean evaluation) {}

    private static final class Buffer {
        final ArrayDeque<Entry> entries = new ArrayDeque<>();
        final ArrayList<String> history = new ArrayList<>();
        String draft = "";
        long clearVersion;
    }

    private final LinkedHashMap<Key, Buffer> buffers = new LinkedHashMap<>(16, .75f, true);
    private final Set<Runnable> observers = new java.util.concurrent.CopyOnWriteArraySet<>();
    private long next;
    private int total;

    synchronized List<Entry> entries(Key key) {
        Buffer buffer = buffers.get(key);
        return buffer == null ? List.of() : List.copyOf(buffer.entries);
    }

    synchronized List<String> history(Key key) {
        Buffer buffer = buffers.get(key);
        return buffer == null ? List.of() : List.copyOf(buffer.history);
    }

    synchronized String draft(Key key) {
        Buffer buffer = buffers.get(key);
        return buffer == null ? "" : buffer.draft;
    }

    synchronized void draft(Key key, String text) {
        buffer(key).draft = clip(text, MAX_COMMAND);
    }

    void add(Key key, Level level, String text, String source, int line, boolean evaluation) {
        synchronized (this) {
            Buffer buffer = buffer(key);
            buffer.entries.addLast(
                    new Entry(
                            ++next,
                            System.currentTimeMillis(),
                            level,
                            clip(text, MAX_TEXT),
                            clip(source, 1024),
                            Math.max(0, line),
                            evaluation));
            total++;
            while (buffer.entries.size() > MAX_PER_TAB) {
                buffer.entries.removeFirst();
                total--;
            }
            while (total > MAX_TOTAL) {
                Buffer oldest = null;
                long first = Long.MAX_VALUE;
                for (Buffer candidate : buffers.values())
                    if (!candidate.entries.isEmpty() && candidate.entries.getFirst().id() < first) {
                        first = candidate.entries.getFirst().id();
                        oldest = candidate;
                    }
                if (oldest == null) break;
                oldest.entries.removeFirst();
                total--;
            }
        }
        changed();
    }

    void command(Key key, String command) {
        synchronized (this) {
            Buffer buffer = buffer(key);
            buffer.history.remove(command);
            buffer.history.add(clip(command, MAX_COMMAND));
            while (buffer.history.size() > MAX_HISTORY) buffer.history.remove(0);
        }
        add(key, Level.INPUT, command, "", 0, true);
    }

    void clear(Key key) {
        synchronized (this) {
            Buffer buffer = buffers.get(key);
            if (buffer != null) {
                total -= buffer.entries.size();
                buffer.entries.clear();
                buffer.clearVersion++;
            }
        }
        changed();
    }

    // Keep the snapshot only for the lifetime of the action. Page navigation can clear
    // the same tab again, and project changes can evict the entire buffer.
    Runnable clearForUndo(Key key, boolean commands) {
        Buffer buffer;
        long version;
        List<Entry> messages;
        List<String> history;
        synchronized (this) {
            buffer = buffers.get(key);
            if (buffer == null || (commands ? buffer.history.isEmpty() : buffer.entries.isEmpty()))
                return null;
            version = ++buffer.clearVersion;
            history = commands ? List.copyOf(buffer.history) : List.of();
            messages = commands ? List.of() : List.copyOf(buffer.entries);
            if (commands) buffer.history.clear();
            else {
                total -= messages.size();
                buffer.entries.clear();
            }
        }
        changed();
        return () -> {
            synchronized (this) {
                if (buffers.get(key) != buffer || buffer.clearVersion != version) return;
                buffer.clearVersion++;
                if (commands) {
                    for (int i = history.size() - 1;
                            i >= 0 && buffer.history.size() < MAX_HISTORY;
                            i--) {
                        String old = history.get(i);
                        if (!buffer.history.contains(old)) buffer.history.add(0, old);
                    }
                } else {
                    // Prefer new output. Restoring one tab must not evict other tabs' logs.
                    for (int i = messages.size() - 1;
                            i >= 0 && total < MAX_TOTAL && buffer.entries.size() < MAX_PER_TAB;
                            i--) {
                        buffer.entries.addFirst(messages.get(i));
                        total++;
                    }
                }
            }
            changed();
        };
    }

    void clearProject(String project) {
        synchronized (this) {
            var iterator = buffers.entrySet().iterator();
            while (iterator.hasNext()) {
                var entry = iterator.next();
                if (entry.getKey().project().equals(project)) {
                    total -= entry.getValue().entries.size();
                    iterator.remove();
                }
            }
        }
        changed();
    }

    void observe(Runnable observer) {
        observers.add(observer);
    }

    void remove(Runnable observer) {
        observers.remove(observer);
    }

    void changed() {
        observers.forEach(Runnable::run);
    }

    private Buffer buffer(Key key) {
        Buffer buffer = buffers.computeIfAbsent(key, ignored -> new Buffer());
        while (buffers.size() > MAX_BUFFERS) {
            var first = buffers.entrySet().iterator();
            var old = first.next();
            total -= old.getValue().entries.size();
            first.remove();
        }
        return buffer;
    }

    static String clip(String text, int max) {
        if (text == null) return "";
        if (text.length() <= max) return text;
        int end = max - 1;
        if (end > 0 && Character.isHighSurrogate(text.charAt(end - 1))) end--;
        return text.substring(0, end) + "…";
    }

    static boolean matches(Entry entry, String text, Set<Level> levels) {
        String needle = text == null ? "" : text.toLowerCase(Locale.ROOT);
        return (entry.evaluation()
                        || levels.contains(entry.level())
                        || (entry.level() == Level.NOTICE || entry.level() == Level.DEBUG)
                                && levels.contains(Level.LOG))
                && (needle.isEmpty()
                        || entry.text().toLowerCase(Locale.ROOT).contains(needle)
                        || entry.source().toLowerCase(Locale.ROOT).contains(needle));
    }
}
