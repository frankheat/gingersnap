package io.frankheat.gingersnap;

import java.net.URI;
import java.util.*;

/** Display preferences only; never alters stored exchanges. */
final class HistoryCardLayout {
    enum Field {
        ID(R.string.history_field_id, true),
        DATE(R.string.history_field_date, true),
        HOST(R.string.history_field_host, true),
        METHOD(R.string.history_field_method, true),
        PATH(R.string.history_field_path, true),
        QUERY(R.string.history_field_query, true),
        STATUS(R.string.history_field_status, true),
        EXTENSION(R.string.history_field_extension, false),
        RESPONSE_LENGTH(R.string.history_field_response_length, true),
        RESPONSE_TIME(R.string.history_field_response_time, true),
        SOURCE(R.string.history_field_source, true);
        final int label;
        final boolean enabled;

        Field(int label, boolean enabled) {
            this.label = label;
            this.enabled = enabled;
        }
    }

    static EnumSet<Field> defaults() {
        EnumSet<Field> fields = EnumSet.noneOf(Field.class);
        for (Field field : Field.values()) if (field.enabled) fields.add(field);
        return fields;
    }

    static String path(URI uri, Set<Field> fields) {
        String path =
                fields.contains(Field.PATH)
                        ? (uri.getRawPath() == null || uri.getRawPath().isEmpty()
                                ? "/"
                                : uri.getRawPath())
                        : "";
        return path
                + (fields.contains(Field.QUERY)
                                && uri.getRawQuery() != null
                                && !uri.getRawQuery().isEmpty()
                        ? "?" + uri.getRawQuery()
                        : "");
    }

    static String extension(URI uri) {
        String path = uri.getPath();
        if (path == null) return "";
        String file = path.substring(path.lastIndexOf('/') + 1);
        int dot = file.lastIndexOf('.');
        return dot > 0 && dot < file.length() - 1
                ? file.substring(dot + 1).toLowerCase(Locale.ROOT)
                : "";
    }
}
