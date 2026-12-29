package mccontrol.mixin;

import mccontrol.Control;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(Minecraft.class)
abstract class HeldAttackMixin {
    // The game only digs while its window has the mouse, which is the user's.
    @Redirect(
        method = "handleKeybinds",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/MouseHandler;isMouseGrabbed()Z")
    )
    private boolean mccontrol$digWithoutMouse(MouseHandler mouse) {
        return Control.on() || mouse.isMouseGrabbed();
    }
}
