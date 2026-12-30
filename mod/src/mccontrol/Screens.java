package mccontrol;

import com.google.gson.JsonObject;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import mccontrol.mixin.MinecraftAccess;
import mccontrol.mixin.MouseHandlerAccess;
import net.minecraft.client.InputType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.AbstractContainerWidget;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.MultiLineEditBox;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.components.inventory.SlotGroup;
import net.minecraft.client.gui.components.inventory.SlotWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AnvilScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.InputQuirks;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.world.item.CreativeModeTabs;

/** Menus, inventories and everything else that lies over the world. */
final class Screens {
    /** The keys of `key`, as the game's events have them: the place on the keyboard and the meaning. */
    private static final Map<String, Key> KEYS = new LinkedHashMap<>();
    private static final Key ENTER =
        new Key(InputConstants.KEY_RETURN, InputConstants.KEYCODE_RETURN);
    private static final Key BACKSPACE =
        new Key(InputConstants.KEY_BACKSPACE, InputConstants.KEYCODE_BACKSPACE);
    private static final Key END = new Key(InputConstants.KEY_END, InputConstants.KEYCODE_END);

    static {
        KEYS.put("enter", ENTER);
        KEYS.put("tab", new Key(InputConstants.KEY_TAB, InputConstants.KEYCODE_TAB));
        KEYS.put("backspace", BACKSPACE);
        KEYS.put("delete", new Key(InputConstants.KEY_DELETE, InputConstants.KEYCODE_DELETE));
        KEYS.put("up", new Key(InputConstants.KEY_UP, InputConstants.KEYCODE_UP));
        KEYS.put("down", new Key(InputConstants.KEY_DOWN, InputConstants.KEYCODE_DOWN));
        KEYS.put("left", new Key(InputConstants.KEY_LEFT, InputConstants.KEYCODE_LEFT));
        KEYS.put("right", new Key(InputConstants.KEY_RIGHT, InputConstants.KEYCODE_RIGHT));
        KEYS.put("home", new Key(InputConstants.KEY_HOME, InputConstants.KEYCODE_HOME));
        KEYS.put("end", END);
    }

    private record Key(int key, int code) {
        KeyEvent pressed(int modifiers) {
            return new KeyEvent(key, code, modifiers, false);
        }
    }

    private Screens() {}

    static void addTo(Operations operations) {
        operations.add("click", Screens::click);
        operations.add("escape", Screens::escape);
        operations.add("type", Screens::type);
        operations.add("key", Screens::key);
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
        collect(screen.children(), result);
        return result;
    }

    private static void collect(
        List<? extends GuiEventListener> entries,
        List<AbstractWidget> result
    ) {
        for (var entry : entries) {
            if (!(entry instanceof AbstractWidget widget) || !widget.isVisible())
                continue;
            // A dialog has its fields in an area that scrolls. The slots are told by `inventory`.
            if (
                widget instanceof AbstractContainerWidget area
                && !(widget instanceof SlotGroup)
                && area.children().stream().anyMatch(AbstractWidget.class::isInstance)
            )
                collect(area.children(), result);
            else
                result.add(widget);
        }
    }

    /** A widget as `state` lists it. */
    static Map<String, Object> describe(AbstractWidget widget) {
        var result = new LinkedHashMap<String, Object>();
        result.put("label", widget.getMessage().getString());
        if (isField(widget))
            result.put("value", value(widget));
        result.put("enabled", widget.isActive());
        if (widget.isFocused())
            result.put("focused", true);
        result.put("x", widget.getX() + widget.getWidth() / 2);
        result.put("y", widget.getY() + widget.getHeight() / 2);
        return result;
    }

    private static boolean isField(GuiEventListener entry) {
        return entry instanceof EditBox || entry instanceof MultiLineEditBox;
    }

    private static String value(AbstractWidget field) {
        return field instanceof EditBox box
            ? box.getValue()
            : ((MultiLineEditBox) field).getValue();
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
            scrollTo(screen.children(), widget);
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

    // The keyboard

    /** The open screen, for what goes to its keyboard. */
    private static Screen typable(Session session) {
        var gui = session.mc.gui;
        Problem
            .unless(
                gui.screen() != null,
                "No screen is open. Write to the chat with `mcc say`, or open a sign, an anvil, a book or a menu first."
            );
        Problem.unless(
            gui.overlay() == null,
            "The game is loading resources. Try again in a few seconds."
        );
        layOut(session.mc);
        return gui.screen();
    }

    /** Presses and lets go of a key, as the game does when it hears of one. */
    private static void press(Screen screen, Key key, int modifiers) {
        var mc = Minecraft.getInstance();
        var event = key.pressed(modifiers);
        InputType type = null;
        if (event.isCycleFocus())
            type = InputType.KEYBOARD_TAB;
        else if (!screen.isInputCaptured() && event.isSelection())
            type = InputType.KEYBOARD_SELECTION;
        else if (
            !screen.isInputCaptured()
            && (event.isLeft() || event.isRight() || event.isUp() || event.isDown())
        )
            type = InputType.KEYBOARD_ARROW;
        // Without what the game does to the mouse, which is a person's.
        if (type != null)
            ((MinecraftAccess) mc).mccontrol$setLastInputType(type);
        screen.keyPressed(event);
        if (mc.gui.screen() == screen)
            screen.keyReleased(event);
    }

    private static Object key(Session session, JsonObject arguments) {
        String name = arguments.get("key").getAsString();
        var key = KEYS.get(name);
        Problem.unless(
            key != null,
            "There is no key " + name + ". Use " + String.join(", ", KEYS.keySet()) + "."
        );
        var screen = typable(session);
        session.begin();
        press(screen, key, 0);
        var now = session.mc.gui.screen();
        if (now != screen)
            return Map.of("screen", describe(now));
        var path = screen.getCurrentFocusPath();
        if (path != null && path.leafComponent() instanceof SlotWidget slot)
            return Map.of(
                "focus",
                Map.of("slot", slot.slot().index, "item", Surroundings.name(slot.slot().getItem()))
            );
        return path != null && path.leafComponent() instanceof AbstractWidget widget
            ? Map.of("focus", describe(widget))
            : null;
    }

    private static Object type(Session session, JsonObject arguments) {
        String text = arguments.get("text").getAsString().replace("\r\n", "\n");
        boolean clear = arguments.get("clear").getAsBoolean();
        Problem.unless(
            clear || !text.isEmpty(),
            "Give a text to type, or --clear to empty the field."
        );
        var screen = typable(session);
        var field = focusedField(screen);
        if (field == null)
            field = onlyField(screen);
        session.begin();
        if (focusedField(screen) != field)
            focus(screen, field);
        // Else it only chooses between widgets, after an arrow key has led to it.
        if (field instanceof EditBox box)
            box.setCanChangeValue(true);
        Problem.unless(
            focusedField(screen) == field && takesText(field),
            "The text field takes no text now."
                + (screen instanceof AnvilScreen
                    ? " Put an item into the first slot of the anvil before you name it."
                    : "")
        );
        if (clear)
            empty(screen);

        // Enter goes on to the next line of a sign, which is a field of its own.
        var fields = new LinkedHashSet<AbstractWidget>(List.of(field));
        var refused = new StringBuilder();
        int typed = 0;
        for (int letter : text.codePoints().toArray()) {
            Problem.unless(
                session.mc.gui.screen() == screen,
                "The screen closed before this was typed: "
                    + text.substring(typed)
                    + ". A line break is Enter, which ends some screens."
            );
            typed += Character.charCount(letter);
            var before = focusedField(screen);
            String value = before == null ? "" : value(before);
            boolean replaces = before instanceof EditBox box && !box.getHighlighted().isEmpty();
            if (letter == '\n')
                press(screen, ENTER, 0);
            else
                screen.charTyped(new CharacterEvent(letter));
            var now = focusedField(screen);
            if (now != null && now != before && fields.add(now) && clear)
                empty(screen);
            if (
                session.mc.gui.screen() == screen
                && now == before
                && (now == null || value(now).equals(value) && !replaces)
            )
                refused.appendCodePoint(letter);
        }
        var result = new LinkedHashMap<String, Object>();
        result.put("value", fields.stream().map(Screens::value).collect(Collectors.joining("\n")));
        // What doesn't fit, or isn't allowed there.
        if (!refused.isEmpty())
            result.put("refused", refused.toString());
        if (session.mc.gui.screen() != screen)
            result.put("screen", describe(session.mc.gui.screen()));
        return result;
    }

    private static AbstractWidget focusedField(Screen screen) {
        var path = screen.getCurrentFocusPath();
        return path != null
                && path.leafComponent() instanceof AbstractWidget widget
                && isField(widget)
                && widget.isActive()
            ? widget
            : null;
    }

    /** A field that has the focus may still be locked. */
    private static boolean takesText(AbstractWidget field) {
        return !(field instanceof EditBox box) || box.canConsumeInput();
    }

    private static AbstractWidget onlyField(Screen screen) {
        var fields = widgets(screen).stream()
            .filter(widget -> isField(widget) && widget.isActive())
            .toList();
        Problem.unless(
            !fields.isEmpty(),
            "This screen has no text field ("
                + describe(screen)
                + "). "
                + (screen instanceof CreativeModeInventoryScreen
                    ? "Open the tab with the search first: `mcc click \""
                        + CreativeModeTabs.searchTab().getDisplayName().getString()
                        + "\"`."
                    : "Close it with `mcc escape` if you want to write to the chat with `mcc say`.")
        );
        Problem
            .unless(
                fields.size() == 1,
                "No text field has the focus, and there are several. Choose one with `mcc click LABEL`, `mcc click X Y`"
                    + " or `mcc key tab`: "
                    + fields.stream()
                        .map(Screens::describe)
                        .map(
                            field -> "\""
                                + field.get("label")
                                + "\" at "
                                + field.get("x")
                                + " "
                                + field.get("y")
                                + (field.get("value").equals("")
                                    ? ""
                                    : " with \"" + field.get("value") + "\"")
                        )
                        .collect(Collectors.joining(", "))
                    + "."
            );
        return fields.getFirst();
    }

    /** Clicks a field, and goes to the end of its text. */
    private static void focus(Screen screen, AbstractWidget field) {
        scrollTo(screen.children(), field);
        press(field);
        field.keyPressed(END.pressed(InputQuirks.EDIT_SHORTCUT_KEY_MODIFIER));
    }

    /** Selects all in the field that has the focus, and deletes it. */
    private static void empty(Screen screen) {
        press(
            screen,
            new Key(InputConstants.KEY_A, InputConstants.KEYCODE_A),
            InputQuirks.EDIT_SHORTCUT_KEY_MODIFIER
        );
        press(screen, BACKSPACE, 0);
    }

    /** Areas that scroll don't pass on a click on what is out of their sight. */
    private static void scrollTo(List<? extends GuiEventListener> entries, AbstractWidget widget) {
        for (var entry : entries) {
            if (!(entry instanceof AbstractContainerWidget area))
                continue;
            if (!area.children().contains(widget)) {
                scrollTo(area.children(), widget);
                continue;
            }
            int middle = widget.getY() + widget.getHeight() / 2;
            if (middle < area.getY() || middle >= area.getY() + area.getHeight())
                area.setScrollAmount(
                    area.scrollAmount() + middle - area.getY() - area.getHeight() / 2.0
                );
        }
    }
}
