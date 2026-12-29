package mccontrol.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import mccontrol.Seat;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The thread that logs in. It asks the game for the user, and for where its packs go. */
@Mixin(targets = "net.minecraft.client.gui.screens.ConnectScreen$1")
abstract class ConnectThreadMixin {
    @Unique
    private Seat mccontrol$seat;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void mccontrol$begin(CallbackInfo ci) {
        mccontrol$seat = Seat.ownerOrNull();
    }

    @WrapMethod(method = "run")
    private void mccontrol$connectFor(Operation<Void> original) {
        Seat.own(mccontrol$seat, () -> original.call());
    }
}
