package mccontrol;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/** Operations one after another in the game: a step begins in the tick in which the one before it has ended. */
final class Script extends Doing {
    private final Session session;
    private final Operations operations;
    private final JsonArray steps;
    private final int seconds;
    private final List<Map<String, Object>> done = new ArrayList<>();
    private CompletableFuture<?> current;
    private int next, tick, began;

    static void addTo(Operations operations) {
        operations.add("run", (session, arguments) -> {
            var script = new Script(session, operations, arguments);
            script.start();
            return script.reply;
        });
    }

    Script(Session session, Operations operations, JsonObject arguments) {
        this.session = session;
        this.operations = operations;
        steps = arguments.getAsJsonArray("steps");
        seconds = arguments.get("seconds").getAsInt();
        for (var step : steps)
            operations.check(step.getAsJsonObject().getAsJsonObject("request"));
    }

    /** Begins with the first step now. */
    void start() {
        session.doings.start(this);
        advance();
    }

    @Override
    void after() {
        tick++;
        advance();
        if (!reply.isDone() && tick >= seconds * 20)
            fail(
                "It still went on after "
                    + seconds
                    + " s. Give a longer --timeout. "
                    + session.situation()
                    + operations.delay(session)
            );
    }

    @Override
    void end(String why) {
        fail(why);
    }

    @Override
    void ended() {
        // The step that goes on, if somebody stops the script.
        if (current != null)
            current.cancel(false);
    }

    private void advance() {
        try {
            while (true) {
                if (current != null) {
                    if (!current.isDone())
                        return;
                    var answer = current.join();
                    current = null;
                    finish(answer);
                }
                if (next == steps.size()) {
                    reply.complete(result());
                    return;
                }
                began = tick;
                var request = step().getAsJsonObject("request");
                request.addProperty("as", session.name);
                var answer = operations.runStep(request);
                if (answer instanceof CompletableFuture<?> later)
                    current = later;
                else
                    finish(answer);
            }
        } catch (Exception e) {
            current = null;
            fail(LocalSocket.explain(e));
        }
    }

    private JsonObject step() {
        return steps.get(next).getAsJsonObject();
    }

    private Map<String, Object> describeStep() {
        var result = new LinkedHashMap<String, Object>();
        result.put("line", step().get("line").getAsInt());
        // Ticks since the script began.
        result.put("tick", began);
        result.put("step", step().get("text").getAsString());
        return result;
    }

    private void finish(Object answer) {
        var step = describeStep();
        // Most have nothing to say but that they are done.
        if (answer != null && !answer.equals(Map.of()) && !answer.equals(Map.of("finished", true)))
            step.put("answer", answer);
        done.add(step);
        next++;
    }

    private Map<String, Object> result() {
        var result = new LinkedHashMap<String, Object>();
        result.put("ticks", tick);
        result.put("steps", done);
        return result;
    }

    /** An answer too, as what the steps before it found is still worth something. */
    private void fail(String why) {
        var failed = describeStep();
        failed.put("error", why);
        var result = result();
        result.put("failed", failed);
        reply.complete(result);
    }
}
