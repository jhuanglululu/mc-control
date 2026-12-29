package mccontrol.mixin;

import mccontrol.Seat;
import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MouseHandler.class)
abstract class MouseHandlerMixin {
    // Screens that others open and close leave the mouse, and the keys that a person holds, to the one who is shown.
    @Inject(
        method = {"grabMouse", "releaseMouse", "handleAccumulatedMovement"},
        at = @At("HEAD"),
        cancellable = true
    )
    private void mccontrol$onlyOfWhoIsShown(CallbackInfo ci) {
        if (!Seat.isShown())
            ci.cancel();
    }
}
