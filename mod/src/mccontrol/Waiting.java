package mccontrol;

import com.google.gson.JsonObject;
import java.util.Locale;
import java.util.Map;
import java.util.function.Supplier;
import net.minecraft.client.gui.screens.DisconnectedScreen;

/** Waiting until something is so, looked at in every tick. */
final class Waiting {
    private Waiting() {}

    static void addTo(Operations operations, Drawing drawing) {
        operations.add("wait", (session, arguments) -> start(session, arguments, drawing));
    }

    private static Object start(Session session, JsonObject arguments, Drawing drawing) {
        int seconds = arguments.get("seconds").getAsInt();
        String what = arguments.get("what").getAsString();
        String text = arguments.has("text") ? arguments.get("text").getAsString() : "";
        return switch (what) {
            case "chat" -> {
                // What came between the last action and now counts, as that is its answer more often than not.
                long after = arguments.get("new").getAsBoolean()
                    ? session.messages.sinceNow()
                    : session.messages.sinceAction();
                yield until(
                    session,
                    seconds,
                    "No message with \"" + text + "\" came",
                    () -> session.messages.find(text, after)
                );
            }
            case "sound" -> {
                long after = arguments.get("new").getAsBoolean()
                    ? session.sounds.sinceNow()
                    : session.sounds.sinceAction();
                // Ids of the game's own are kept without it.
                String id = text.startsWith("minecraft:") ? text.substring(10) : text;
                yield until(
                    session,
                    seconds,
                    "No sound with \"" + id + "\" in its id came",
                    () -> session.sounds.find(id, after),
                    session.sounds
                );
            }
            case "screen" -> until(session, seconds, "No screen \"" + text + "\" opened", () -> {
                var screen = session.mc.gui.screen();
                if (screen == null)
                    return null;
                String title = screen.getTitle().getString();
                return title.toLowerCase(Locale.ROOT).contains(text.toLowerCase(Locale.ROOT))
                    ? Map.of("screen", screen.getClass().getSimpleName(), "title", title)
                    : null;
            });
            case "no-screen" -> until(
                session,
                seconds,
                "The screen didn't close",
                () -> session.isPlaying() ? Map.of() : null
            );
            case "near" -> {
                var at = Acting.point(arguments, "at");
                double within = arguments.get("within").getAsDouble();
                yield until(
                    session,
                    seconds,
                    session.name + " didn't come within " + within + " blocks of " + Round.of(at),
                    () -> {
                        var player = session.mc.player;
                        return player != null && player.position().closerThan(at, within)
                            ? Map.of("position", Round.of(player.position()))
                            : null;
                    }
                );
            }
            case "hud" -> until(
                session,
                seconds,
                "The HUD didn't show \"" + text + "\" (see `mcc hud`)",
                () -> Overlays.find(session, text)
            );
            case "ticks" -> {
                int ticks = arguments.get("ticks").getAsInt();
                Problem.unless(ticks >= 1, "Wait for 1 tick or more.");
                yield session.doings.start(new Doing() {
                    private int tick;

                    @Override
                    void after() {
                        if (++tick == ticks)
                            reply.complete(null);
                    }
                });
            }
            case "drawn" -> drawing.add(new Drawing.Job(session, seconds) {
                @Override
                boolean drawn() {
                    return reply.complete(null);
                }
            });
            default -> throw new Problem(
                "Wait for chat TEXT, sound ID, screen TITLE, no-screen, near X Y Z, hud TEXT, ticks N or drawn."
            );
        };
    }

    private static Object until(
        Session session,
        int seconds,
        String failure,
        Supplier<Map<String, Object>> answer
    ) {
        return until(session, seconds, failure, answer, session.messages);
    }

    /** `answer` gives null as long as it isn't so. The failure tells what `heard` has. */
    private static Object until(
        Session session,
        int seconds,
        String failure,
        Supplier<Map<String, Object>> answer,
        Log heard
    ) {
        var now = answer.get();
        if (now != null)
            return now;
        return session.doings.start(new Doing() {
            private int tick;

            @Override
            void after() {
                var result = answer.get();
                if (result != null) {
                    reply.complete(result);
                    return;
                }
                boolean gone = session.mc.gui.screen() instanceof DisconnectedScreen;
                if (gone || ++tick >= seconds * 20)
                    throw new Problem(
                        failure
                            + (gone
                                ? " before the server ended the connection. "
                                : " within " + seconds + " s. ")
                            + session.situation()
                            + " Heard since the last action: "
                            + heard.recent()
                            + "."
                    );
            }
        });
    }
}
