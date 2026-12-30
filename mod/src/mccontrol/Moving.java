package mccontrol;

import com.google.gson.JsonObject;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Options;
import net.minecraft.client.player.LocalPlayer;

/** What the player does with keys, mouse and commands. */
final class Moving {
    private static final int MOST_TICKS = 200;

    private Moving() {}

    static void addTo(Operations operations) {
        operations.addForWorld("look", Moving::look);
        operations.addForWorld("move", Moving::move);
        operations.addForWorld("slot", Moving::slot);
        operations.addForWorld("command", Moving::command);
        operations.add("stop", (session, _) -> {
            session.release(false);
            session.stopScripts();
            return null;
        });
    }

    private static Object look(Session session, JsonObject arguments) {
        float yaw = arguments.get("yaw").getAsFloat() % 360;
        float pitch = arguments.get("pitch").getAsFloat();
        Problem.unless(
            Float.isFinite(yaw) && Math.abs(pitch) <= 90,
            "Use a yaw in degrees (0 south, -90 east) and a pitch from -90 (up) to 90 (down)."
        );
        turn(session.mc.player, yaw, pitch);
        return null;
    }

    static void turn(LocalPlayer player, float yaw, float pitch) {
        player.setYRot(yaw);
        player.setXRot(pitch);
        // Else a picture before the next ticks shows a view and a hand that are still turning.
        player.yRotO = player.yBob = player.yBobO = yaw;
        player.xRotO = player.xBob = player.xBobO = pitch;
    }

    private static Map<String, KeyMapping> keys(Options options) {
        var keys = new LinkedHashMap<String, KeyMapping>();
        keys.put("forward", options.keyUp);
        keys.put("back", options.keyDown);
        keys.put("left", options.keyLeft);
        keys.put("right", options.keyRight);
        keys.put("jump", options.keyJump);
        keys.put("sneak", options.keyShift);
        keys.put("sprint", options.keySprint);
        keys.put("attack", options.keyAttack);
        keys.put("use", options.keyUse);
        keys.put("pick", options.keyPickItem);
        keys.put("swap", options.keySwapOffhand);
        keys.put("inventory", options.keyInventory);
        keys.put("drop", options.keyDrop);
        keys.put("players", options.keyPlayerList);
        return keys;
    }

    private static Object move(Session session, JsonObject arguments) {
        var options = session.mc.options;
        int ticks = arguments.get("ticks").getAsInt();
        Problem.unless(
            ticks >= 1 && ticks <= MOST_TICKS,
            "Move for 1 to " + MOST_TICKS + " ticks at once."
        );
        var known = keys(options);
        var keys = new LinkedHashSet<KeyMapping>();
        for (var element : arguments.getAsJsonArray("keys")) {
            var key = known.get(element.getAsString());
            Problem.unless(
                key != null,
                "There is no input "
                    + element.getAsString()
                    + ". Use "
                    + String.join(", ", known.keySet())
                    + "."
            );
            Problem.unless(
                !key.isDown() && !key.isUnbound(),
                element.getAsString() + " is already held, or has no key in the game's options."
            );
            keys.add(key);
        }
        Problem.unless(
            !keys.isEmpty(),
            "Say which inputs to hold: " + String.join(", ", known.keySet()) + "."
        );
        var done = session.hold(keys, ticks);
        // The game counts presses of these. It only asks whether the others are down.
        var pressed = Set.of(
            options.keyAttack,
            options.keyUse,
            options.keyPickItem,
            options.keySwapOffhand,
            options.keyInventory,
            options.keyDrop
        );
        for (var key : keys)
            if (pressed.contains(key))
                KeyMapping.click(InputConstants.getKey(key.saveString()));
        return done;
    }

    private static Object slot(Session session, JsonObject arguments) {
        int slot = arguments.get("slot").getAsInt();
        Problem.unless(slot >= 1 && slot <= 9, "The hotbar has the slots 1 to 9.");
        session.mc.player.getInventory().setSelectedSlot(slot - 1);
        session.begin();
        return null;
    }

    private static Object command(Session session, JsonObject arguments) {
        String command = arguments.get("command").getAsString().strip();
        Problem.unless(
            command.startsWith("/")
                && command.length() > 1
                && command.length() <= 256
                && command.chars().noneMatch(Character::isISOControl),
            "Give one command of at most 256 letters that begins with a slash, such as \"/spawn\"."
        );
        session.begin();
        session.mc.getConnection().sendCommand(command.substring(1));
        return null;
    }
}
