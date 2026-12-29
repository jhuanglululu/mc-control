package mccontrol.mixin;

import mccontrol.Tags;
import net.minecraft.client.multiplayer.RegistryDataCollector;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(RegistryDataCollector.class)
abstract class RegistryDataCollectorMixin {
    /**
     * A game that runs its own server shares blocks and items with it, and leaves their tags and components to it. In
     * the same way a second account leaves them to the first, whose items would otherwise differ from new ones.
     */
    @ModifyVariable(method = "collectGameRegistries", at = @At("HEAD"), argsOnly = true)
    private boolean mccontrol$share(boolean sharesBlocksAndItems) {
        return sharesBlocksAndItems || Tags.isBoundByOthers();
    }
}
