package mccontrol;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** What an account can tell without a picture. */
final class State {
    private State() {}

    static void addTo(Operations operations, Drawing drawing) {
        operations.add("state", (session, _) -> of(session, drawing));
    }

    static Map<String, Object> of(Session session, Drawing drawing) {
        var mc = session.mc;
        var screen = mc.gui.screen();
        var window = mc.getWindow();
        Screens.layOut(mc);
        var state = new LinkedHashMap<String, Object>();
        state.put("account", session.name);
        state.put("port", session.port);
        if (session.lag > 0)
            state.put("lag", session.lag);
        state.put("playing", session.isPlaying());
        state.put("loading", !mc.isGameLoadFinished() || mc.gui.overlay() != null);
        state.put("screen", screen == null ? "" : screen.getClass().getSimpleName());
        state.put("title", screen == null ? "" : screen.getTitle().getString());
        if (screen != null)
            state.put(
                "widgets",
                Screens.widgets(screen).stream()
                    .map(widget -> Map.of(
                        "label",
                        widget.getMessage().getString(),
                        "enabled",
                        widget.isActive(),
                        "x",
                        widget.getX() + widget.getWidth() / 2,
                        "y",
                        widget.getY() + widget.getHeight() / 2
                    ))
                    .toList()
            );
        var player = mc.player;
        if (player != null) {
            state.put("position", List.of(player.getX(), player.getY(), player.getZ()));
            state.put("yaw", player.getYRot());
            state.put("pitch", player.getXRot());
            state.put("health", player.getHealth());
            state.put("slot", player.getInventory().getSelectedSlot() + 1);
            state.put("item", player.getMainHandItem().getHoverName().getString());
            state.put("offhand", player.getOffhandItem().getHoverName().getString());
            state.put("rides", player.isPassenger());
        }
        state.put("ticksLeft", session.ticksLeft());
        if (mc.level != null) {
            state.put("chunks", mc.level.getChunkSource().getLoadedChunksCount());
            state.put("viewDistance", mc.options.getEffectiveRenderDistance());
        }
        state.put("gui", List.of(window.getGuiScaledWidth(), window.getGuiScaledHeight()));
        state.put("pixels", List.of(window.getWidth(), window.getHeight()));
        state.put("hud", !mc.gui.hud.isHidden());
        state.put("fov", mc.options.fov().get());
        // Ticks count from when it joined, frames from the start of the game. Without --live, only pictures and loading add frames.
        state.put("ticks", drawing.ticks());
        state.put("frames", drawing.frames());
        return state;
    }
}
