package mccontrol.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import mccontrol.Seat;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A packet that waits for the game's thread, queued by the thread that reads its connection. */
@Mixin(targets = "net.minecraft.network.PacketProcessor$ListenerAndPacket")
abstract class QueuedPacketMixin {
    @Unique
    private Seat mccontrol$seat;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void mccontrol$queue(CallbackInfo ci) {
        mccontrol$seat = Seat.ownerOrNull();
    }

    @WrapMethod(method = "handle")
    private void mccontrol$handleFor(Operation<Void> original) {
        Seat.handle(mccontrol$seat, () -> original.call());
    }
}
