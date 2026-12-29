package mccontrol.mixin;

import mccontrol.Control;
import net.minecraft.client.gui.Hud;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Hud.class)
abstract class HudMixin {
    @Inject(method = "setTitle", at = @At("HEAD"))
    private void mccontrol$title(Component title, CallbackInfo ci) {
        Control.heard("title", title);
    }

    @Inject(method = "setSubtitle", at = @At("HEAD"))
    private void mccontrol$subtitle(Component subtitle, CallbackInfo ci) {
        Control.heard("subtitle", subtitle);
    }

    @Inject(method = "setOverlayMessage", at = @At("HEAD"))
    private void mccontrol$actionbar(Component text, boolean animate, CallbackInfo ci) {
        Control.heard("actionbar", text);
    }
}
