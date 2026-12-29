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
    private static Accounts players;

    @Override
    public void onInitializeClient() {
        // Only a game that mcc starts has one. In any other, this mod does nothing.
        String path = System.getProperty("mccontrol.socket");
        if (path == null)
            return;
        ClientLifecycleEvents.CLIENT_STARTED.register(mc -> {
            var frames = new Drawing(mc);
            var accounts = new Accounts(mc, frames);
            var operations = new Operations(mc, accounts);
            accounts.addTo(operations);
            Moving.addTo(operations);
            Pictures.addTo(operations, frames);
            Screens.addTo(operations);
            State.addTo(operations, frames);
            Acting.addTo(operations);
            Messages.addTo(operations, frames);
            Surroundings.addTo(operations);
            Slots.addTo(operations);
            Waiting.addTo(operations, frames);
            Script.addTo(operations);
            Around.addTo(operations, frames);
            Filming.addTo(operations, frames);

            ClientTickEvents.START_CLIENT_TICK.register(_ -> accounts.startTick());
            ClientTickEvents.END_CLIENT_TICK.register(_ -> accounts.endTick());
            ClientChunkEvents.CHUNK_LOAD.register((level, _) -> accounts.chunkArrived(level));

            var socket = new LocalSocket(java.nio.file.Path.of(path), operations);
            Thread.ofPlatform().daemon().name("mc-control").start(socket::listen);
            ClientLifecycleEvents.CLIENT_STOPPING.register(_ -> socket.stop());
            drawing = frames;
            players = accounts;
        });
    }

    /** Whether mcc started this game. */
    public static boolean on() {
        return drawing != null;
    }

    /** The account that the game holds right now is told something: "chat", "title", "subtitle" or "actionbar". */
    public static void heard(String kind, Component text) {
        var session = players == null ? null : players.current();
        if (session != null && text != null)
            session.messages.hear(kind, text.getString());
    }

    /** A turn of the game's loop, after its ticks, where the game would draw a frame. */
    public static void turn(Minecraft mc, boolean advanceGameTime) {
        if (drawing == null)
            mc.renderFrame(advanceGameTime);
        else
            drawing.turn(advanceGameTime);
    }
}
