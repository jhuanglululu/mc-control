package mccontrol;

import java.net.InetSocketAddress;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.User;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.Connection;
import net.minecraft.server.level.ChunkTrackingView;
import net.minecraft.world.phys.Vec3;

/** One account in the game, and all that this mod remembers about it. */
final class Session {
    /** Ticks in which a server on this computer has answered what the player did, and entity culling has seen it. */
    private static final int ANSWER_TICKS = 7;
    /** Without a chunk for this long, no more are taken to come. */
    private static final int QUIET_TICKS = 20;
    /** Nobody moves this many blocks in a tick by themselves. */
    private static final double JUMP = 8;

    final Minecraft mc;
    final String name;
    /** What it has of its own in the game. All that asks the game about it does so while it is there. */
    final Seat seat;
    /** Changes when the server sends it to another one on this computer. */
    int port;
    /** Connects as soon as the game has loaded, or null. */
    Runnable connectLater;
    /** What `join` waits for, until the account plays. */
    CompletableFuture<Object> joining;

    final Doing.All doings = new Doing.All();
    final Log messages = new Log();
    final Log sounds = new Log();
    final Log particles = new Log();

    /** Milliseconds on top of each round trip to the server. The threads of connections read it. */
    volatile int lag;

    /** Whether its server has ended the connection, and its screen says why. */
    boolean cut;

    private Set<KeyMapping> held = Set.of();
    private CompletableFuture<Object> motion;
    private int ticksLeft;

    private long tick;
    private long acted;
    private long chunkCame;
    private Vec3 position = Vec3.ZERO;

    Session(Minecraft mc, String name, int port) {
        this.mc = mc;
        this.name = name;
        this.port = port;
        var user = new User(
            name,
            UUIDUtil.createOfflinePlayerUUID(name),
            "0",
            Optional.empty(),
            Optional.empty()
        );
        seat = new Seat(this, user);
    }

    boolean isLocal() {
        var connection = mc.getConnection();
        return connection != null && isLocal(connection.getConnection());
    }

    private static boolean isLocal(Connection connection) {
        return connection.getRemoteAddress() instanceof InetSocketAddress address
            && address.getAddress() != null
            && address.getAddress().isLoopbackAddress();
    }

    /** Asks its connection, which changes before it is in the world of the next server. */
    void updatePort() {
        var connection = seat.connection();
        if (
            connection != null
            && isLocal(connection)
            && connection.getRemoteAddress() instanceof InetSocketAddress address
        )
            port = address.getPort();
    }

    /** Whatever lies over the world. */
    boolean isInWorld() {
        return seat.with(() -> mc.player != null && mc.level != null);
    }

    boolean isPlaying() {
        return mc.player != null
            && mc.level != null
            && mc.gui.screen() == null
            && mc.gui.overlay() == null;
    }

    /** A server may send its players on to another one. */
    void checkLocal() {
        Problem
            .unless(
                mc.getConnection() == null || isLocal(),
                name
                    + " is on a server outside this computer, where mc-control does nothing. Use `mcc leave`."
            );
    }

    void checkPlaying() {
        if (isPlaying() && isLocal())
            return;
        var screen = mc.gui.screen();
        throw new Problem(
            mc.gui.overlay() != null
                ? "The game is loading resources. Try again in a few seconds."
                : mc.level == null
                    ? name
                        + " isn't in a world ("
                        + Screens.describe(screen)
                        + "). Use `mcc click` if that asks something, or `mcc leave` and join again."
                    : "A screen is open ("
                        + Screens.describe(screen)
                        + "). Close it with `mcc escape`, or use it with `mcc click`."
        );
    }

    // Held keys

    boolean holdsKeys() {
        return !held.isEmpty();
    }

    int ticksLeft() {
        return motion == null ? 0 : ticksLeft;
    }

    /** An action begins. What the server says from now on may be its answer. */
    void begin() {
        messages.mark();
        sounds.mark();
        act();
    }

    /** Where it is and what is open, for the errors that need it. */
    String situation() {
        return name
            + (mc.player == null ? " isn't in a world" : " is at " + Round.of(mc.player.position()))
            + (mc.gui.screen() == null
                ? ", with no screen open."
                : ", with a screen open (" + Screens.describe(mc.gui.screen()) + ").");
    }

    /** Holds the keys for this many ticks. The future says whether nothing ended it early. */
    CompletableFuture<Object> hold(Set<KeyMapping> keys, int ticks) {
        Problem.unless(
            motion == null,
            name
                + " still moves for "
                + ticksLeft
                + " ticks. Wait for that, or end it with `mcc stop`."
        );
        begin();
        held = keys;
        ticksLeft = ticks;
        motion = new CompletableFuture<>();
        return motion;
    }

    /** Holds other keys from now on, for as long as was said. */
    void change(Set<KeyMapping> keys) {
        for (var key : held)
            if (!keys.contains(key))
                key.setDown(false);
        held = keys;
    }

    /** Ends the scripts that go on, whose next step would act again. */
    void stopScripts() {
        doings.end(Script.class, name + " was stopped with `mcc stop`.");
    }

    void release(boolean finished) {
        for (var key : held) {
            key.setDown(false);
            // Toggle mappings ignore key-up. Toggle them back only when still active.
            if (key.isDown())
                key.setDown(true);
        }
        held = Set.of();
        if (motion != null) {
            motion.complete(Map.of("finished", finished));
            act();
        }
        motion = null;
    }

    // Ticks

    void startTick() {
        doings.before();
        if (motion == null)
            return;
        if (motion.isDone() || !isPlaying() || !isLocal()) {
            release(false);
            return;
        }
        for (var key : held)
            if (!key.isDown())
                key.setDown(true);
    }

    void endTick() {
        tick++;
        updatePort();
        if (motion != null && --ticksLeft == 0)
            release(true);
        if (mc.player != null) {
            var now = mc.player.position();
            if (now.distanceToSqr(position) > JUMP * JUMP) {
                act();
                expectChunks();
            }
            position = now;
        }
        doings.after();
    }

    // What a picture waits for

    void setLag(int millis) {
        // What is on its way still takes the time that it had before.
        acted = Math.max(acted, tick + lagTicks());
        lag = millis;
    }

    private int lagTicks() {
        return Math.ceilDiv(lag, 50);
    }

    /** The server may answer what was just done, so a picture waits a moment for that. */
    void act() {
        acted = tick;
    }

    /** Chunks may come from now on, as after a jump to another place. */
    void expectChunks() {
        chunkCame = tick;
    }

    /** Whether the server has sent what there is to see, as far as one can tell. */
    boolean hasArrived() {
        if (
            mc.gui.screen() instanceof LevelLoadingScreen
            || tick - acted < ANSWER_TICKS + lagTicks()
        )
            return false;
        return mc.level == null
            || tick - chunkCame >= QUIET_TICKS + lagTicks()
            || missingChunks() == 0;
    }

    /** How many chunks within the view distance aren't here. Some servers never send all. */
    int missingChunks() {
        int distance = mc.options.getEffectiveRenderDistance();
        var center = mc.player.chunkPosition();
        var chunks = mc.level.getChunkSource();
        int missing = 0;
        // Those in view, and one more on each side, without which Sodium doesn't draw a chunk.
        for (int x = center.x() - distance - 1; x <= center.x() + distance + 1; x++)
            for (int z = center.z() - distance - 1; z <= center.z() + distance + 1; z++)
                if (
                    ChunkTrackingView.isWithinDistance(center.x(), center.z(), distance, x, z, true)
                    && !chunks.hasChunk(x, z)
                )
                    missing++;
        return missing;
    }
}
