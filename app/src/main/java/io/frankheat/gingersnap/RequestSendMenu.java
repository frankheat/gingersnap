package io.frankheat.gingersnap;

import java.util.Map;
import java.util.function.Consumer;
import static io.frankheat.gingersnap.HttpCodec.Request;

/** Shared destination picker; a destination becomes usable when its handler is registered. */
final class RequestSendMenu {
    enum Target {
        REPEATER(R.id.request_send_repeater, R.string.request_target_repeater),
        INTRUDER(R.id.request_send_intruder, R.string.request_target_intruder);
        final int id, title;

        Target(int id, int title) {
            this.id = id;
            this.title = title;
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
}
