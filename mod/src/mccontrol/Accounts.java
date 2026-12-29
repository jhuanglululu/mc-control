package mccontrol;

import com.google.gson.JsonObject;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Collectors;
import mccontrol.mixin.MinecraftAccess;
import net.minecraft.client.Minecraft;
import net.minecraft.client.User;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.chat.Component;

/** Who is online in this game. For now that is one account at a time. */
final class Accounts {
    private final Minecraft mc;
    private final Drawing drawing;
    private final Map<String, Session> sessions = new LinkedHashMap<>();

    Accounts(Minecraft mc, Drawing drawing) {
        this.mc = mc;
        this.drawing = drawing;
    }

    void addTo(Operations operations) {
        operations.addForGame("join", this::join);
        operations.addForGame("leave", arguments -> {
            leave(find(arguments));
            return null;
        });
        operations.addForGame("list", _ -> list());
        operations.addForGame("quit", _ -> {
            sessions.values().forEach(session -> session.release(false));
            mc.stop();
            return null;
        });
    }

    /** The one whose world, screen and HUD the game holds right now, or null. */
    Session current() {
        return sessions.isEmpty() ? null : sessions.values().iterator().next();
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

    private String names() {
        return sessions.values().stream()
            .map(session -> session.name)
            .collect(Collectors.joining(", "));
    }

    void startTick() {
        sessions.values().forEach(Session::startTick);
    }

    void endTick() {
        for (var session : List.copyOf(sessions.values())) {
            session.endTick();
            if (session.joining != null)
                followLogin(session);
        }
    }

    void chunkArrived(ClientLevel level) {
        for (var session : sessions.values())
            if (session.mc.level == level)
                session.expectChunks();
    }

    private boolean isLoading() {
        return !mc.isGameLoadFinished() || mc.gui.overlay() != null;
    }

    private CompletableFuture<Object> join(JsonObject arguments) {
        String name = arguments.get("as").getAsString();
        Problem.unless(
            name.matches("[A-Za-z0-9_]{1,16}"),
            name + " can't be a player's name. Use 1 to 16 letters, digits or underscores."
        );
        int port = arguments.get("port").getAsInt();
        Problem.unless(port > 0 && port <= 65535, "A port is between 1 and 65535.");
        // One whose server ended the connection only stays to say why.
        sessions.values().removeIf(old -> old.mc.gui.screen() instanceof DisconnectedScreen);
        Problem
            .unless(
                sessions.isEmpty(),
                names()
                    + " is already in this game, which holds one account for now. Use `mcc leave` first, or"
                    + " start another game with `mcc start --game NAME`."
            );
        var session = new Session(mc, name, port);
        session.joining = new CompletableFuture<>();
        boolean pack = arguments.get("pack").getAsBoolean();
        sessions.put(name, session);
        // What it left with the last server may still unload.
        if (isLoading())
            connectLater = () -> connect(session, pack);
        else
            connect(session, pack);
        return session.joining;
    }

    private Runnable connectLater;

    private void connect(Session session, boolean pack) {
        var user = new User(
            session.name,
            UUIDUtil.createOfflinePlayerUUID(session.name),
            "0",
            Optional.empty(),
            Optional.empty()
        );
        ((MinecraftAccess) mc).mccontrol$setUser(user);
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
        if (connectLater != null) {
            if (!isLoading()) {
                var connect = connectLater;
                connectLater = null;
                connect.run();
            }
            return;
        }
        var screen = mc.gui.screen();
        if (session.isPlaying()) {
            session.act();
            session.joining.complete(State.of(session, drawing));
        } else if (screen instanceof DisconnectedScreen) {
            sessions.remove(session.name);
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

    private void leave(Session session) {
        session.doings.end(session.name + " left.");
        session.release(false);
        sessions.remove(session.name);
        connectLater = null;
        if (session.joining != null)
            session.joining.completeExceptionally(new Problem(
                session.name + " left before it had joined."
            ));
        drawing.drop(session);
        if (mc.level != null)
            mc.disconnectFromWorld(Component.literal("Left"));
        else if (mc.gui.screen() instanceof ConnectScreen connecting)
            // Its one button cancels.
            Screens.press(Screens.widgets(connecting).getFirst());
        else if (mc.getConnection() != null)
            mc.disconnectWithProgressScreen();
        mc.gui.setScreen(new TitleScreen());
    }

    private Map<String, Object> list() {
        var result = new LinkedHashMap<String, Object>();
        result.put("pid", ProcessHandle.current().pid());
        result.put("loading", isLoading());
        result.put("live", drawing.live);
        result.put(
            "accounts",
            sessions.values().stream()
                .map(session -> Map.of(
                    "name",
                    session.name,
                    "port",
                    session.port,
                    "playing",
                    session.isPlaying(),
                    "screen",
                    Screens.describe(session.mc.gui.screen())
                ))
                .toList()
        );
        return result;
    }
}
