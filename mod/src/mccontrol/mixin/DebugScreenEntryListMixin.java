package mccontrol.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import mccontrol.Seat;
import net.minecraft.client.gui.components.debug.DebugScreenEntry;
import net.minecraft.client.gui.components.debug.DebugScreenEntryList;
import net.minecraft.resources.ResourceKey;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(DebugScreenEntryList.class)
abstract class DebugScreenEntryListMixin {
    // The list is one for the game and is saved to a file, so what an account wants to see stays out of it.
    @ModifyReturnValue(method = "isCurrentlyEnabled", at = @At("RETURN"))
    private boolean mccontrol$ofTheAccount(boolean usual, ResourceKey<DebugScreenEntry> entry) {
        return Seat.shows(entry, usual);
    }
}
