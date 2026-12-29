package mccontrol;

import com.google.gson.JsonObject;
import dev.tr7zw.entityculling.versionless.EntityCullingVersionlessBase;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.client.gui.screens.GenericMessageScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.network.chat.Component;

/** Who is online in this game, and whose turn it is. */
final class Accounts {
    private final Minecraft mc;
    private final Drawing drawing;
    private final Packs packs;
    private final Map<String, Session> sessions = new LinkedHashMap<>();

    Accounts(Minecraft mc, Drawing drawing) {
        this.mc = mc;
        this.drawing = drawing;
        packs = new Packs(mc.getDownloadedPackSource());
    }

    void addTo(Operations operations) {
        operations.addForGame("join", this::join);
        operations.addForGame("leave", arguments -> {
            var session = find(arguments);
            session.seat.run(() -> leave(session));
            return null;
        });
        operations.addForGame("list", _ -> list());
        operations.addForGame("quit", _ -> {
            var ended = new ArrayList<CompletableFuture<Object>>();
            for (var session : sessions.values())
                session.seat.run(() -> ended.addAll(end(
                    session,
                    "The game was ended with `mcc quit`."
                )));
            // Films still get their last pictures.
            return CompletableFuture.allOf(ended.toArray(CompletableFuture[]::new))
                .handle((_, _) -> null)
                .completeOnTimeout(null, 5, TimeUnit.SECONDS)
                .whenComplete((_, _) -> mc.execute(mc::stop));
        });
    }

    /**
     * The one whose world, screen and HUD the game has right now, to whom its events belong. Null while nobody is
     * online. Operations run with theirs, and so do the ticks and packets of each.
     */
    static Session current() {
        return Seat.current().session;
    }

    /** The account that a request names with "as", or the only one. */
    Session find(JsonObject arguments) {
        if (arguments.has("as")) {
            var session = sessions.get(arguments.get("as").getAsString());
            Problem.unless(
                session != null,
                "There is no "
                    + arguments.get("as").getAsString()
                    + " in this game, which has "
                    + (sessions.isEmpty() ? "nobody" : names())
                    + ". Join with `mcc join PORT --as NAME`."
            );
            return session;
        }
        Problem.unless(
            !sessions.isEmpty(),
            "Nobody is online. Join with `mcc join PORT --as NAME`."
        );
        Problem.unless(sessions.size() == 1, "Say who with --as: " + names() + ".");
        return sessions.values().iterator().next();
    }

    /** What the pictures of this account wait for, as a sentence after others, or nothing. */
    String delay(Session session) {
        return drawing.delay(session);
    }

    private String names() {
        return sessions.values().stream()
            .map(session -> session.name)
            .collect(Collectors.joining(", "));
    }

    // Turns

    /** One round of the game's loop. Each account takes a turn, in which the game does all that it does in a round. */
    void round(Runnable turn) {
        packs.settle(sessions.values());
        if (sessions.isEmpty()) {
            Seat.own().enter();
            turn.run();
        }
        for (var session : List.copyOf(sessions.values())) {
            // It may have left in the turn of another.
            if (session.seat.gone)
                continue;
            session.seat.enter();
            turn.run();
        }
        Seat.enterShown();
        drawing.endRound();
    }

    void startTick() {
        if (current() != null)
            current().startTick();
    }

    void endTick() {
        var session = current();
        if (session == null || session.seat.gone)
            return;
        session.endTick();
        boolean cut = mc.gui.screen() instanceof DisconnectedScreen;
        if (cut && !session.cut)
            end(
                session,
                "The connection of "
                    + session.name
                    + " ended: "
                    + Screens.describe(mc.gui.screen())
                    + "."
            );
        session.cut = cut;
        if (session.joining != null)
            followLogin(session);
    }

    void chunkArrived() {
        if (current() != null)
            current().expectChunks();
    }

    private boolean isLoading() {
        return !mc.isGameLoadFinished() || mc.gui.overlay() != null;
    }

    // Joining and leaving

    private CompletableFuture<Object> join(JsonObject arguments) {
        String name = arguments.get("as").getAsString();
        Problem.unless(
            name.matches("[A-Za-z0-9_]{1,16}"),
            name + " can't be a player's name. Use 1 to 16 letters, digits or underscores."
        );
        int port = arguments.get("port").getAsInt();
        Problem.unless(port > 0 && port <= 65535, "A port is between 1 and 65535.");
        // One whose server ended the connection only stays to say why.
        for (var old : List.copyOf(sessions.values()))
            old.seat.run(() -> {
                if (mc.gui.screen() instanceof DisconnectedScreen && old.joining == null)
                    remove(old);
            });
        Problem.unless(
            sessions.keySet().stream().noneMatch(name::equalsIgnoreCase),
            name + " is already in this game. Use `mcc leave --as " + name + "` first."
        );
        var session = new Session(mc, name, port);
        session.joining = new CompletableFuture<>();
        boolean pack = arguments.get("pack").getAsBoolean();
        sessions.put(name, session);
        session.seat.show();
        // Without a screen the game takes its player to be in a world.
        session.seat.run(() -> mc.gui.setScreen(new GenericMessageScreen(Component.literal(
            "Not connected yet"
        ))));
        cullEntities();
        session.connectLater = () -> connect(session, pack);
        return session.joining;
    }

    private void connect(Session session, boolean pack) {
        String address = "127.0.0.1:" + session.port;
        var server = new ServerData("mc-control", address, ServerData.Type.OTHER);
        if (pack)
            server.setResourcePackStatus(ServerData.ServerPackStatus.ENABLED);
        ConnectScreen.startConnecting(
            new TitleScreen(),
            mc,
            ServerAddress.parseString(address),
            server,
            false,
            null
        );
    }

    private void followLogin(Session session) {
        if (session.connectLater != null) {
            // The game may still start, or load another pack.
            if (!isLoading()) {
                var connect = session.connectLater;
                session.connectLater = null;
                connect.run();
            }
            return;
        }
        var screen = mc.gui.screen();
        if (session.isPlaying() && packs.suit(session)) {
            session.act();
            session.joining.complete(State.of(session, drawing));
        } else if (screen instanceof DisconnectedScreen) {
            remove(session);
            session.joining.completeExceptionally(new Problem(
                session.name
                    + " couldn't join port "
                    + session.port
                    + ": "
                    + Screens.describe(screen)
            ));
        } else if (screen instanceof ConfirmScreen && mc.gui.overlay() == null) {
            session.joining
                .completeExceptionally(
                    new Problem(
                        "The server asks something: "
                            + Screens.describe(screen)
                            + ". Answer with `mcc click`, or for a resource pack leave and join again with --pack."
                    )
                );
        } else if (!session.joining.isDone()) {
            return;
        }
        session.joining = null;
    }

    /** Ends what this one hasn't finished. Returns the answers to its pictures, as films take a moment to end. */
    private List<CompletableFuture<Object>> end(Session session, String why) {
        // Scripts first, as a film tells how its script went.
        session.doings.end(why);
        session.release(false);
        return drawing.end(session, why);
    }

    private void leave(Session session) {
        end(session, session.name + " left.");
        if (session.joining != null)
            session.joining.completeExceptionally(new Problem(
                session.name + " left before it had joined."
            ));
        if (mc.gui.screen() instanceof ConnectScreen connecting)
            // Its one button cancels.
            Screens.press(Screens.widgets(connecting).getFirst());
        if (mc.level != null)
            mc.level.disconnect(Component.literal("Left"));
        if (mc.level != null || mc.getConnection() != null)
            mc.disconnectWithProgressScreen();
        remove(session);
    }

    /** Forgets one that is no longer on a server. */
    private void remove(Session session) {
        sessions.remove(session.name);
        end(session, session.name + " left.");
        session.seat.close(
            sessions.isEmpty() ? Seat.own() : sessions.values().iterator().next().seat
        );
        cullEntities();
    }

    /** It looks for hidden entities on a thread of its own, in whatever world the game has at that moment. */
    private void cullEntities() {
        EntityCullingVersionlessBase.enabled = sessions.size() < 2;
    }

    private Map<String, Object> list() {
        var result = new LinkedHashMap<String, Object>();
        result.put("pid", ProcessHandle.current().pid());
        result.put("loading", isLoading());
        result.put("live", drawing.live);
        result.put(
            "accounts",
            sessions.values().stream()
                .map(session -> session.seat.with(() -> Map.of(
                    "name",
                    session.name,
                    "port",
                    session.port,
                    "playing",
                    session.isPlaying(),
                    "screen",
                    Screens.describe(mc.gui.screen())
                )))
                .toList()
        );
        return result;
    }
}
