package mccontrol.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.platform.Window;
import mccontrol.Seat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import org.lwjgl.sdl.SDLMouse;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MouseHandler.class)
abstract class MouseHandlerMixin {
    /** Whether a person has clicked into the world, and has stayed at the window since. */
    @Unique
    private boolean mccontrol$played;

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

    // The game moves the pointer to the middle of its window whenever a screen opens or closes. The pointer belongs to
    // the person at the computer, so the game takes it only from one who plays, and not for what a program does.

    @WrapOperation(
        method = "onButton",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/MouseHandler;grabMouse()V")
    )
    private void mccontrol$playByHand(MouseHandler mouse, Operation<Void> original) {
        mccontrol$played = true;
        original.call(mouse);
    }

    @Inject(method = "grabMouse", at = @At("HEAD"), cancellable = true)
    private void mccontrol$grabOnlyForPerson(CallbackInfo ci) {
        if (!Minecraft.getInstance().isWindowActive())
            mccontrol$played = false;
        if (!mccontrol$played)
            ci.cancel();
    }

    @WrapOperation(
        method = "releaseMouse",
        at = @At(
            value = "INVOKE",
            target = "Lcom/mojang/blaze3d/platform/InputConstants;releaseMouse(Lcom/mojang/blaze3d/platform/Window;DD)V"
        )
    )
    private void mccontrol$releaseInPlace(
        Window window,
        double x,
        double y,
        Operation<Void> original
    ) {
        if (window.isFocused()) {
            original.call(window, x, y);
        } else {
            // The person is in another window, and the pointer with them.
            mccontrol$played = false;
            SDLMouse.SDL_SetWindowRelativeMouseMode(window.handle(), false);
        }
    }
}
