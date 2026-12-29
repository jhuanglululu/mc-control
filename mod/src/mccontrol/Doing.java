package mccontrol;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/** Something that goes on for several ticks for one account. It ends when its reply is there, whoever gives that. */
abstract class Doing {
    final CompletableFuture<Object> reply = new CompletableFuture<>();

    /** Before each tick of the game, which goes by the keys and the view of that moment. */
    void before() {}

    /** After each tick. */
    void after() {}

    /** Somebody else ends it. */
    void end(String why) {
        reply.completeExceptionally(new Problem(why));
    }

    /** Called once when it has ended, on the game's thread. */
    void ended() {}

    /** All that one account does at the moment. */
    static final class All {
        private final List<Doing> doings = new ArrayList<>();

        CompletableFuture<Object> start(Doing doing) {
            doings.add(doing);
            return doing.reply;
        }

        void before() {
            forEach(Doing::before);
        }

        void after() {
            forEach(Doing::after);
        }

        /** Ends all, as when the account leaves. */
        void end(String why) {
            end(Doing.class, why);
        }

        void end(Class<? extends Doing> kind, String why) {
            forEach(doing -> {
                if (kind.isInstance(doing))
                    doing.end(why);
            });
        }

        // The newest first, so that a script goes on in the same tick in which its step has ended.
        private void forEach(java.util.function.Consumer<Doing> action) {
            for (var doing : List.copyOf(doings).reversed()) {
                try {
                    if (!doing.reply.isDone())
                        action.accept(doing);
                } catch (Exception e) {
                    doing.reply.completeExceptionally(e);
                }
                if (doing.reply.isDone() && doings.remove(doing))
                    doing.ended();
            }
        }
    }
}
