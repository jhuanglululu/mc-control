package mccontrol;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientChunkEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/** Puts the parts together and passes them the game's events. */
public final class Control implements ClientModInitializer {
    private static Drawing drawing;
    private static Accounts accounts;

    @Override
    public void onInitializeClient() {
        // Only a game that mcc starts has one. In any other, this mod does nothing.
        String path = System.getProperty("mccontrol.socket");
        if (path == null)
            return;
        ClientLifecycleEvents.CLIENT_STARTED.register(mc -> {
            Seat.start(mc);
            var frames = new Drawing(mc);
            var players = new Accounts(mc, frames);
            var operations = new Operations(mc, players);
            players.addTo(operations);
            Moving.addTo(operations);
            Pictures.addTo(operations, frames);
            Screens.addTo(operations);
            State.addTo(operations, frames);
            Acting.addTo(operations);
            Messages.addTo(operations);
            Played.addTo(operations);
            Lag.addTo(operations);
            Surroundings.addTo(operations);
            Overlays.addTo(operations);
            Talking.addTo(operations);
            Slots.addTo(operations);
            Waiting.addTo(operations, frames);
            Script.addTo(operations);
            Around.addTo(operations, frames);
            Filming.addTo(operations, frames);

            ClientTickEvents.START_CLIENT_TICK.register(_ -> players.startTick());
            ClientTickEvents.END_CLIENT_TICK.register(_ -> players.endTick());
            ClientChunkEvents.CHUNK_LOAD.register((_, _) -> players.chunkArrived());

            var socket = new LocalSocket(java.nio.file.Path.of(path), operations);
            Thread.ofPlatform().daemon().name("mc-control").start(socket::listen);
            ClientLifecycleEvents.CLIENT_STOPPING.register(_ -> socket.stop());
            drawing = frames;
            accounts = players;
        });
    }

    /** The account that is there, or null, also in a game that mcc didn't start. */
    static Session current() {
        return accounts == null ? null : Accounts.current();
    }

    /** The account that is there is told something: "chat", "title", "subtitle" or "actionbar". */
    public static void heard(String kind, Component text) {
        var session = current();
        if (session != null && text != null)
            Messages.hear(session, kind, text.getString());
    }

    /** A round of the game's loop, which is a turn for each account. */
    public static void round(Runnable turn) {
        if (accounts == null)
            turn.run();
        else
            accounts.round(turn);
    }

    /** After the ticks of a turn, where the game would draw a frame. */
    public static void frame(Minecraft mc, boolean advanceGameTime) {
        if (drawing == null)
            mc.renderFrame(advanceGameTime);
        else
            drawing.turn(advanceGameTime);
    }
}
