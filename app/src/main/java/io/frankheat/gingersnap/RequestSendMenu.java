package io.frankheat.gingersnap;

import android.view.View;
import androidx.appcompat.widget.PopupMenu;
import com.google.android.material.color.MaterialColors;
import java.util.Map;
import java.util.function.Consumer;
import static io.frankheat.gingersnap.HttpCodec.Request;

/** Shared destination picker; a destination becomes usable when its handler is registered. */
final class RequestSendMenu {
    enum Target {
        REPEATER(R.id.request_send_repeater, R.string.request_target_repeater, R.drawable.ic_send),
        INTRUDER(
                R.id.request_send_intruder, R.string.request_target_intruder, R.drawable.ic_target);
        final int id, title, icon;

        Target(int id, int title, int icon) {
            this.id = id;
            this.title = title;
            this.icon = icon;
        }
    }

    private RequestSendMenu() {}

    static void add(
            android.view.Menu menu,
            Request request,
            Map<Target, Consumer<Request>> handlers,
            Runnable beforeSend,
            Target primary) {
        for (Target target : Target.values()) {
            var handler = handlers.get(target);
            if (target == primary || handler == null) continue;
            menu.add(1, target.id, 10 + target.ordinal(), target.title)
                    .setOnMenuItemClickListener(
                            item -> {
                                beforeSend.run();
                                handler.accept(request);
                                return true;
                            });
        }
    }

    static void show(
            View anchor,
            Request request,
            Map<Target, Consumer<Request>> handlers,
            Runnable beforeSend,
            Target primary) {
        var context = anchor.getContext();
        PopupMenu menu = EditorMenu.popup(anchor);
        menu.setForceShowIcon(true);
        for (Target target : Target.values()) {
            if (target == primary || handlers.get(target) == null) continue;
            var item = menu.getMenu().add(0, target.id, target.ordinal(), target.title);
            item.setIcon(target.icon);
            var icon = item.getIcon().mutate();
            icon.setTint(
                    MaterialColors.getColor(
                            context,
                            com.google.android.material.R.attr.colorOnSurface,
                            "Material theme required"));
        }
        menu.setOnMenuItemClickListener(
                item -> {
                    for (Target target : Target.values())
                        if (target.id == item.getItemId()) {
                            var handler = handlers.get(target);
                            if (handler == null) return false;
                            beforeSend.run();
                            handler.accept(request);
                            return true;
                        }
                    return false;
                });
        if (menu.getMenu().hasVisibleItems()) menu.show();
    }
}
