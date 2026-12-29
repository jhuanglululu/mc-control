package mccontrol.mixin;

import mccontrol.Control;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(Minecraft.class)
abstract class MinecraftMixin {
    // Only the call of the game's loop. Those that show a progress screen while the game blocks still draw.
    @Redirect(
        method = "runTick",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;renderFrame(Z)V")
    )
    private void mccontrol$drawOnDemand(Minecraft mc, boolean advanceGameTime) {
        Control.turn(mc, advanceGameTime);
    }
}
