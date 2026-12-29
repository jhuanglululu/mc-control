package mccontrol.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import mccontrol.Seat;
import net.minecraft.client.Options;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(Options.class)
abstract class OptionsMixin {
    // The first option that it asks for is the view distance.
    @ModifyExpressionValue(
        method = "buildPlayerInformation",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/OptionInstance;get()Ljava/lang/Object;",
            ordinal = 0
        )
    )
    private Object mccontrol$ofWhoLogsIn(Object distance) {
        return Seat.distance(distance);
    }
}
