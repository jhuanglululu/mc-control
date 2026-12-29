package mccontrol;

import com.google.gson.JsonObject;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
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
    /** Whether a script asks, and no caller. */
    private boolean inScript;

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
        addForGame(
            name,
            arguments -> {
                var session = accounts.find(arguments);
                // Two scripts at once would have a window that shows the game alternate between their worlds.
                if (!inScript)
                    session.seat.show();
                var before = Seat.current();
                session.seat.enter();
                try {
                    session.checkLocal();
                    return operation.run(session, arguments);
                } finally {
                    before.enter();
                }
            }
        );
    }

    /** Adds one that needs the account to be in a world, with no screen open. */
    void addForWorld(String name, Operation operation) {
        add(name, (session, arguments) -> {
            session.checkPlaying();
            return operation.run(session, arguments);
        });
    }

    /** Fails if there is no such operation. */
    GameOperation check(JsonObject request) {
        String name = request.get("op").getAsString();
        var operation = operations.get(name);
        Problem.unless(
            operation != null,
            "This game doesn't know the operation "
                + name
                + ". It may be of another version than the command: quit it and start it again."
        );
        return operation;
    }

    /** Does a step of a script, on the game's thread. */
    Object runStep(JsonObject request) throws Exception {
        inScript = true;
        try {
            return check(request).run(request);
        } finally {
            inScript = false;
        }
    }

    /** What the pictures of this account wait for, as a sentence after others, or nothing. */
    String delay(Session session) {
        return accounts.delay(session);
    }

    /** The same for whom a request is about, asked from another thread. */
    String delay(JsonObject request) {
        try {
            return mc.submit(() -> delay(accounts.find(request))).get(2, TimeUnit.SECONDS);
        } catch (Exception e) {
            // It is about no account, or the game is too busy to say.
            return "";
        }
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
                        var answer = check(request).run(request);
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
