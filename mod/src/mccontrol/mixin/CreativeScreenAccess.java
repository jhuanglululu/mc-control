package mccontrol.mixin;

import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.CreativeModeTab;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(CreativeModeInventoryScreen.class)
public interface CreativeScreenAccess {
    @Accessor("selectedTab")
    static CreativeModeTab mccontrol$tab() {
        throw new AssertionError();
    }

    @Accessor("selectedTab")
    static void mccontrol$setTab(CreativeModeTab tab) {
        throw new AssertionError();
    }

    @Accessor("CONTAINER")
    static SimpleContainer mccontrol$slots() {
        throw new AssertionError();
    }
}
