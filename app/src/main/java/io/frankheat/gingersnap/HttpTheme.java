package io.frankheat.gingersnap;

/** Native editor colors. See docs/third-party.md#syntax-colors for the GitHub palette. */
public final class HttpTheme {
    public final int foreground, background;
    private final boolean dark, petrol;

    public HttpTheme(boolean dark, AppSettings.MessageTheme theme) {
        this.dark = dark;
        petrol = theme == AppSettings.MessageTheme.PETROL;
        if (petrol) {
            foreground = dark ? 0xfff5f5ef : 0xff182c30;
            background = dark ? 0xff102023 : 0xfff5fbfa;
        } else {
            foreground = dark ? 0xffc9d1d9 : 0xff24292e;
            background = dark ? 0xff0d1117 : 0xffffffff;
        }
    }

    public int color(HttpSyntax.Kind kind) {
        if (!petrol) return github(kind);
        return switch (kind) {
            case METHOD -> dark ? 0xffff9a66 : 0xffa53e05;
            case TARGET -> dark ? 0xfffff6e7 : 0xff28221c;
            case VERSION -> dark ? 0xff9dbdc5 : 0xff46646d;
            case INFORMATIONAL -> dark ? 0xff97cbee : 0xff295f86;
            case SUCCESS -> dark ? 0xff90f2ab : 0xff126835;
            case REDIRECT -> dark ? 0xffffd379 : 0xff855300;
            case CLIENT_ERROR -> dark ? 0xffff887d : 0xffb52f20;
            case SERVER_ERROR -> dark ? 0xffff7587 : 0xffac163b;
            case HEADER -> dark ? 0xff5fe3c2 : 0xff006857;
            case HEADER_VALUE -> dark ? 0xffe1eaea : 0xff22383b;
            case KEY, TAG, KEYWORD -> dark ? 0xffffa3bc : 0xffa22853;
            case STRING -> dark ? 0xfffff8ed : 0xff352e24;
            case NUMBER -> dark ? 0xffffc55c : 0xff885100;
            case LITERAL -> dark ? 0xff85d9ff : 0xff00628d;
            case NULL -> dark ? 0xffc3aedb : 0xff714b8e;
            case ATTRIBUTE -> dark ? 0xff86ddff : 0xff006483;
            case COMMENT -> dark ? 0xff95acaa : 0xff536967;
            case PUNCTUATION -> dark ? 0xff90a6a7 : 0xff586c6d;
        };
    }

    private int github(HttpSyntax.Kind kind) {
        return switch (kind) {
            // HTTP grammar: method=keyword, target=string, version=meta,
            // status=number, header name=attribute. Values have no sub-scopes.
            case METHOD, KEYWORD -> dark ? 0xffff7b72 : 0xffd73a49;
            case TARGET, STRING -> dark ? 0xffa5d6ff : 0xff032f62;
            case HEADER,
                    KEY,
                    ATTRIBUTE,
                    VERSION,
                    NUMBER,
                    LITERAL,
                    NULL,
                    INFORMATIONAL,
                    SUCCESS,
                    REDIRECT,
                    CLIENT_ERROR,
                    SERVER_ERROR ->
                    dark ? 0xff79c0ff : 0xff005cc5;
            case COMMENT -> dark ? 0xff8b949e : 0xff6a737d;
            case TAG -> dark ? 0xff7ee787 : 0xff22863a;
            case HEADER_VALUE, PUNCTUATION -> foreground;
        };
    }
}
