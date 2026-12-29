package mccontrol.mixin;

import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(CreativeModeTabs.class)
public interface CreativeTabsAccess {
    @Accessor("CACHED_PARAMETERS")
    static CreativeModeTab.ItemDisplayParameters mccontrol$parameters() {
        throw new AssertionError();
    }

    @Accessor("CACHED_PARAMETERS")
    static void mccontrol$setParameters(CreativeModeTab.ItemDisplayParameters parameters) {
        throw new AssertionError();
    }
}
