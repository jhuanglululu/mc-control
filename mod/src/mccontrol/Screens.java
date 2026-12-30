package mccontrol;

import com.google.gson.JsonObject;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import mccontrol.mixin.MouseHandlerAccess;
import net.minecraft.client.InputType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;

/** Menus, inventories and everything else that lies over the world. */
final class Screens {
    private Screens() {}

    static void addTo(Operations operations) {
        operations.add("click", Screens::click);
        operations.add("escape", Screens::escape);
    }

    /** What a screen is and says, in a line. */
    static String describe(Screen screen) {
        if (screen == null)
            return "";
        var texts = widgets(screen).stream()
            .filter(widget -> !(widget instanceof AbstractButton))
            .map(widget -> widget.getMessage().getString().strip());
        return java.util.stream.Stream
            .concat(
                java.util.stream.Stream.of(
                    screen.getClass().getSimpleName(),
                    screen.getTitle().getString()
                ),
                texts
            )
            .filter(text -> !text.isEmpty())
            .distinct()
            .collect(Collectors.joining(": "));
    }

    static List<AbstractWidget> widgets(Screen screen) {
        var result = new ArrayList<AbstractWidget>();
        for (var entry : screen.children())
            if (entry instanceof AbstractWidget widget && widget.isVisible())
                result.add(widget);
        return result;
    }

    /**
     * Some screens place their widgets only while they are drawn, and the game may not have drawn this one. This does
     * what drawing does to them, without the drawing.
     */
    static void layOut(Minecraft mc) {
        if (mc.gui.screen() != null && mc.gui.overlay() == null)
            mc.gui.extractRenderState(mc.getDeltaTracker(), false, true);
    }

    private static Object click(Session session, JsonObject arguments) {
        var mc = session.mc;
        var screen = mc.gui.screen();
        Problem
            .unless(
                screen != null,
                "No screen is open. Press a button of the mouse in the world with `mcc move use`, attack or pick."
            );
        layOut(mc);
        double x, y;
        if (arguments.has("label")) {
            String label = arguments.get("label").getAsString();
            var enabled = widgets(screen).stream().filter(AbstractWidget::isActive).toList();
            var matches = enabled.stream()
                .filter(widget -> widget.getMessage().getString().equalsIgnoreCase(label))
                .toList();
            Problem.unless(
                matches.size() == 1,
                (matches.isEmpty() ? "Nothing" : "More than one thing")
                    + " to click is called "
                    + label
                    + ". There is: "
                    + enabled.stream()
                        .map(widget -> widget.getMessage().getString())
                        .collect(Collectors.joining(", "))
                    + ". You can also click at x y, which `mcc state` gives for each."
            );
            var widget = matches.getFirst();
            x = widget.getX() + widget.getWidth() / 2.0;
            y = widget.getY() + widget.getHeight() / 2.0;
        } else {
            x = arguments.get("x").getAsDouble();
            y = arguments.get("y").getAsDouble();
        }
        int button = arguments.get("button").getAsInt();
        Problem.unless(
            button >= 0 && button <= 2 && x >= 0 && x < screen.width && y >= 0 && y < screen.height,
            "The screen is "
                + screen.width
                + " by "
                + screen.height
                + " units, and the buttons are 0 (left), 1 (right) and 2 (middle)."
        );
        session.begin();
        return Map.of("handled", press(screen, x, y, button));
    }

    /** Clicks the middle of a widget of the open screen. */
    static void press(AbstractWidget widget) {
        press(
            Minecraft.getInstance().gui.screen(),
            widget.getX() + widget.getWidth() / 2.0,
            widget.getY() + widget.getHeight() / 2.0,
            0
        );
    }

    private static boolean press(Screen screen, double x, double y, int button) {
        var mc = Minecraft.getInstance();
        int mouse = switch (button) {
            case 0 -> InputConstants.MOUSE_BUTTON_LEFT;
            case 1 -> InputConstants.MOUSE_BUTTON_RIGHT;
            default -> InputConstants.MOUSE_BUTTON_MIDDLE;
        };
        mc.setLastInputType(InputType.MOUSE);
        var event = new MouseButtonEvent(x, y, new MouseButtonInfo(mouse, 0));
        // Inventories ask the mouse itself for the slot under it, so it is there for this moment.
        var pointer = (MouseHandlerAccess) mc.mouseHandler;
        var window = mc.getWindow();
        double pointerX = pointer.mccontrol$x(), pointerY = pointer.mccontrol$y();
        pointer.mccontrol$setX(x * window.getScreenWidth() / window.getGuiScaledWidth());
        pointer.mccontrol$setY(y * window.getScreenHeight() / window.getGuiScaledHeight());
        try {
            screen.mouseMoved(x, y);
            boolean handled = screen.mouseClicked(event, false);
            if (mc.gui.screen() == screen)
                screen.mouseReleased(event);
            return handled;
        } finally {
            pointer.mccontrol$setX(pointerX);
            pointer.mccontrol$setY(pointerY);
        }
    }

    /** Closes the open screen, or opens the pause menu, as the key does. */
    private static Object escape(Session session, JsonObject arguments) {
        var screen = session.mc.gui.screen();
        session.begin();
        if (screen == null) {
            session.checkPlaying();
            session.mc.pauseGame(false);
        } else {
            screen.keyPressed(new KeyEvent(InputConstants.KEY_ESCAPE, 27, 0, false));
        }
        return null;
    }
}
