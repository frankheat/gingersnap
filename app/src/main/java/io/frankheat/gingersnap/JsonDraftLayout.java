package io.frankheat.gingersnap;

import java.io.IOException;

/** Translate only an unchanged generated body, independently of edits to its headers. */
record JsonDraftLayout(String stored, String visible, int bodyStart) {
    static JsonDraftLayout create(String stored, String visible) {
        if (stored.equals(visible)) return null;
        try {
            // Both views are generated from the same message and have identical headers.
            return new JsonDraftLayout(stored, visible, RequestDraft.bodyStart(stored));
        } catch (IOException incomplete) {
            return null;
        }
    }

    String show(String text) {
        return replaceBody(text, stored, visible);
    }

    String store(String text) {
        return replaceBody(text, visible, stored);
    }

    private String replaceBody(String text, String before, String after) {
        if (text.equals(before)) return after;
        int length = before.length() - bodyStart;
        int start = text.length() - length;
        if (start < 0 || !text.regionMatches(start, before, bodyStart, length)) return text;
        try {
            if (RequestDraft.bodyStart(text) == start)
                return text.substring(0, start) + after.substring(bodyStart);
        } catch (IOException incomplete) {
            // The separator can be temporarily missing while editing headers.
        }
        return text;
    }
}
