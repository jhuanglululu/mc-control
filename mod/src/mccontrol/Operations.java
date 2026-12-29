package mccontrol;

import com.google.gson.JsonObject;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;

/**
 * What programs can ask of the game, by name. Each topic adds its own operations: see Moving for an example, and
 * Control for the list of topics.
 */
final class Operations {
    /**
     * Runs on the game's thread. Returns what to answer: a map, null if there is nothing to say, or a future of either
     * for an operation that takes several ticks.
     */
    interface Operation {
        Object run(Session session, JsonObject arguments) throws Exception;
    }

    /** One that is about the game and not about an account. */
    interface GameOperation {
        Object run(JsonObject arguments) throws Exception;
    }

    private final Map<String, GameOperation> operations = new HashMap<>();
    private final Minecraft mc;
    private final Accounts accounts;

    Operations(Minecraft mc, Accounts accounts) {
        this.mc = mc;
        this.accounts = accounts;
    }

    void addForGame(String name, GameOperation operation) {
        if (operations.put(name, operation) != null)
            throw new IllegalStateException("Two operations are called " + name);
    }

    /** Adds one that works whatever the account has on its screen. The game has this account's things while it runs. */
    void add(String name, Operation operation) {
        addForGame(name, arguments -> {
            var session = accounts.find(arguments);
            session.seat.show();
            var before = Seat.current();
            session.seat.enter();
            try {
                session.checkLocal();
                return operation.run(session, arguments);
            } finally {
                before.enter();
            }
        });
    }

    /** Adds one that needs the account to be in a world, with no screen open. */
    void addForWorld(String name, Operation operation) {
        add(name, (session, arguments) -> {
            session.checkPlaying();
            return operation.run(session, arguments);
        });
    }

    /** Has the game's thread do what a request asks. */
    void request(JsonObject request, CompletableFuture<Object> reply) {
        mc
            .execute(
                () -> {
                    // The caller may have given up while the game was busy.
                    if (reply.isDone())
                        return;
                    try {
                        String name = request.get("op").getAsString();
                        var operation = operations.get(name);
                        Problem
                            .unless(
                                operation != null,
                                "This game doesn't know the operation "
                                    + name
                                    + ". It may be of another version than the command: quit it and start it again."
                            );
                        var answer = operation.run(request);
                        if (answer instanceof CompletableFuture<?> later) {
                            later.whenComplete((result, error) -> {
                                if (error != null)
                                    reply.completeExceptionally(error);
                                else
                                    reply.complete(result);
                            });
                            // Whoever waits for the operation sees that nobody waits for the reply any more.
                            reply.whenComplete((_, _) -> later.cancel(false));
                        } else {
                            reply.complete(answer);
                        }
                    } catch (Exception e) {
                        reply.completeExceptionally(e);
                    }
                }
            );
    }
}
