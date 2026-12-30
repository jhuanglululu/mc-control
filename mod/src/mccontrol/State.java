package mccontrol;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.ai.attributes.Attributes;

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
            // How far the last tick moved it. What the game calls its movement has gravity in it, also on the ground.
            var velocity = player.position().subtract(player.oldPosition());
            state.put("velocity", List.of(fine(velocity.x), fine(velocity.y), fine(velocity.z)));
            state.put("speed", fine(player.getAttributeValue(Attributes.MOVEMENT_SPEED)));
            state.put("gamemode", mc.gameMode.getPlayerMode().getName());
            state.put("mayFly", player.getAbilities().mayfly);
            state.put("flying", player.getAbilities().flying);
            state.put("health", player.getHealth());
            state.put("food", player.getFoodData().getFoodLevel());
            state.put("saturation", Round.of(player.getFoodData().getSaturationLevel()));
            state.put("armor", player.getArmorValue());
            state.put("level", player.experienceLevel);
            if (player.getAirSupply() < player.getMaxAirSupply())
                state.put("air", player.getAirSupply());
            if (!player.getActiveEffects().isEmpty())
                state.put("effects", effects(player));
            state.put("slot", player.getInventory().getSelectedSlot() + 1);
            state.put("item", player.getMainHandItem().getHoverName().getString());
            state.put("offhand", player.getOffhandItem().getHoverName().getString());
            state.put("rides", player.isPassenger());
        }
        state.put("ticksLeft", session.ticksLeft());
        if (mc.level != null) {
            state.put("dimension", mc.level.dimension().identifier().toShortString());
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

    private static List<Map<String, Object>> effects(LocalPlayer player) {
        float ticksPerSecond = player.level().tickRateManager().tickrate();
        return player
            .getActiveEffects()
            .stream()
            .sorted()
            .map(effect -> {
                var result = new LinkedHashMap<String, Object>();
                result.put(
                    "id",
                    BuiltInRegistries.MOB_EFFECT.getKey(effect.getEffect().value()).toShortString()
                );
                // Players see the second level of an effect as II, commands count from 0.
                result.put("level", effect.getAmplifier() + 1);
                result.put(
                    "seconds",
                    effect.isInfiniteDuration()
                        ? "infinite"
                        : (Object) (int) (effect.getDuration() / ticksPerSecond)
                );
                return (Map<String, Object>) result;
            })
            .toList();
    }

    /** Speeds are small numbers. */
    private static double fine(double number) {
        return Math.round(number * 10000) / 10000.0;
    }
}
