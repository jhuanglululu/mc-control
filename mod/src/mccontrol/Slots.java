package mccontrol;

import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemLore;

/** The items of the open container, or of the player if none is open. */
final class Slots {
    private Slots() {}

    static void addTo(Operations operations) {
        operations.add("inventory", (session, _) -> inventory(session));
        operations.add("click_slot", Slots::click);
    }

    private static AbstractContainerMenu menu(Session session) {
        Problem.unless(
            session.mc.player != null,
            session.name + " isn't in a world. See `mcc state`."
        );
        Problem
            .unless(
                !(session.mc.gui.screen() instanceof CreativeModeInventoryScreen),
                "The creative inventory has no slots that the server knows. Close it with `mcc escape`, which leaves"
                    + " the player's own slots, or click in it with `mcc click X Y`."
            );
        return session.mc.player.containerMenu;
    }

    private static Map<String, Object> inventory(Session session) {
        var menu = menu(session);
        var result = new LinkedHashMap<String, Object>();
        var slots = new ArrayList<Map<String, Object>>();
        var own = new ArrayList<Map<String, Object>>();
        boolean container = menu != session.mc.player.inventoryMenu;
        int count = 0;
        for (int i = 0; i < menu.slots.size(); i++) {
            var slot = menu.slots.get(i);
            boolean players = slot.container instanceof Inventory;
            if (!players || !container)
                count++;
            if (!slot.hasItem())
                continue;
            var item = new LinkedHashMap<String, Object>();
            item.put("slot", i);
            if (players && Inventory.isHotbarSlot(slot.getContainerSlot()))
                item.put("hotbar", slot.getContainerSlot() + 1);
            item.putAll(describe(slot.getItem()));
            (container && players ? own : slots).add(item);
        }
        if (container)
            result.put(
                "container",
                session.mc.gui.screen() instanceof AbstractContainerScreen<?> screen
                    ? screen.getTitle().getString()
                    : ""
            );
        result.put("size", count);
        result.put("slots", slots);
        if (container)
            result.put("own", own);
        result.put("cursor", describe(menu.getCarried()));
        return result;
    }

    private static Map<String, Object> describe(ItemStack stack) {
        if (stack.isEmpty())
            return Map.of();
        var result = new LinkedHashMap<String, Object>();
        result.put("item", BuiltInRegistries.ITEM.getKey(stack.getItem()).toShortString());
        result.put("name", stack.getHoverName().getString());
        result.put("count", stack.getCount());
        if (Surroundings.model(stack) != null)
            result.put("model", Surroundings.model(stack));
        var lore = stack.getOrDefault(DataComponents.LORE, ItemLore.EMPTY).lines();
        if (!lore.isEmpty())
            result.put("lore", lore.stream().map(Component::getString).toList());
        return result;
    }

    private static Object click(Session session, JsonObject arguments) {
        var menu = menu(session);
        int slot = arguments.get("slot").getAsInt();
        int button = arguments.get("button").getAsInt();
        boolean shift = arguments.get("shift").getAsBoolean();
        Problem.unless(
            slot >= 0 && slot < menu.slots.size(),
            "There are the slots 0 to " + (menu.slots.size() - 1) + ". See `mcc inventory`."
        );
        Problem.unless(
            button >= 0 && button <= 2 && !(shift && button == 2),
            "The buttons are 0 (left), 1 (right) and 2 (middle, without --shift)."
        );
        session.begin();
        session.mc.gameMode.handleContainerInput(
            menu.containerId,
            slot,
            button,
            shift
                ? ContainerInput.QUICK_MOVE
                : button == 2 ? ContainerInput.CLONE : ContainerInput.PICKUP,
            session.mc.player
        );
        // As the game expects it. The server may decide otherwise a moment later.
        return Map.of(
            "slot",
            describe(menu.slots.get(slot).getItem()),
            "cursor",
            describe(menu.getCarried())
        );
    }
}
