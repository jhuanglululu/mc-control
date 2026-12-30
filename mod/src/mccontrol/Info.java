package mccontrol;

import com.mojang.blaze3d.platform.NativeImage;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.util.Mth;

/**
 * What a picture says about itself, in two lines. It has to be asked for on the game's thread right after the frame, as
 * the picture is written later, when the account has moved on and another one may have the game.
 */
record Info(Labels.Line player, Labels.Line target) {
    private static final int DAY = 24_000;

    /** What it adds to the height of a picture. */
    static int height(int width) {
        return Labels.heightOver(width, 2);
    }

    /** The picture with this over it. Closes the one that it gets. */
    NativeImage over(NativeImage picture) {
        return Labels.over(picture, player, target);
    }

    /** Of the account that is there. */
    static Info of(Session session, Drawing drawing) {
        var player = session.mc.player;
        return new Info(
            player == null
                ? player(session, drawing)
                : new Labels.Line(
                    player(session, drawing).text()
                        + String.format(
                            Locale.ROOT,
                            "  yaw %.1f pitch %.1f",
                            tenth(Mth.wrapDegrees(player.getYRot())),
                            tenth(player.getXRot())
                        )
                ),
            target(session)
        );
    }

    /** Account, tick, time and position, without where it looks. */
    static Labels.Line player(Session session, Drawing drawing) {
        var text = new StringBuilder(session.name).append("  tick ").append(drawing.ticks());
        var level = session.mc.level;
        // Some dimensions have no time.
        if (level != null && level.dimensionType().defaultClock().isPresent()) {
            long time = level.getDefaultClockTime();
            // Days count from 0, as on the game's debug screen.
            text.append("  time ").append(Math.floorMod(time, DAY));
            text.append(" (day ").append(Math.floorDiv(time, DAY)).append(')');
        }
        if (session.mc.player != null)
            text.append("  ").append(position(session).text());
        return new Labels.Line(text.toString());
    }

    static Labels.Line position(Session session) {
        var player = session.mc.player;
        if (player == null)
            return new Labels.Line("no world");
        var at = Round.of(player.position());
        return new Labels.Line(String.format(
            Locale.ROOT,
            "xyz %.2f %.2f %.2f",
            at.get(0),
            at.get(1),
            at.get(2)
        ));
    }

    private static Labels.Line target(Session session) {
        var mc = session.mc;
        if (mc.player == null || mc.level == null)
            return new Labels.Line(
                mc.gui.screen() == null
                    ? "no world, and no screen open"
                    : "no world, screen " + Screens.describe(mc.gui.screen())
            );
        var target = Surroundings.target(mc.player);
        if (target.containsKey("nothing"))
            return new Labels.Line("looking at nothing " + target.get("nothing"));
        String end = ", "
            + target.get("distance")
            + " away, "
            + (Boolean.TRUE.equals(target.get("reachable")) ? "reachable" : "out of reach");
        // Long block states and names are cut, not what comes after them.
        return target.containsKey("block")
            ? new Labels.Line(
                "looking at " + target.get("block"),
                " at " + joined(target.get("position"), " ") + end
            )
            : entity(target, end);
    }

    private static Labels.Line entity(Map<String, Object> target, String end) {
        String text = "looking at " + target.get("kind") + " " + target.get("id");
        if ("interaction".equals(target.get("kind")))
            end = ", size " + joined(target.get("size"), " x ") + end;
        return target.get("name") instanceof String name && Labels.canWrite(name)
            ? new Labels.Line(text + " \"" + name, "\"" + end)
            : new Labels.Line(text, end);
    }

    private static String joined(Object numbers, String between) {
        return String.join(between, ((List<?>) numbers).stream().map(String::valueOf).toList());
    }

    /** Never "-0.0". */
    private static double tenth(float degrees) {
        return Math.round(degrees * 10) / 10.0;
    }
}
