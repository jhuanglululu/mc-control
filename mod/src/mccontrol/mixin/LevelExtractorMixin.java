package mccontrol.mixin;

import mccontrol.Seat;
import net.minecraft.client.renderer.extract.LevelExtractor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Applied after Sodium's, which replaces some of these. */
@Mixin(value = LevelExtractor.class, priority = 2000)
abstract class LevelExtractorMixin {
    // Changes of a world that isn't drawn. All of it is built anew before a picture of it.
    @Inject(
        method = {
            "blockChanged",
            "setBlocksDirty",
            "setBlockDirty(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/block/state/BlockState;)V",
            "setSectionDirtyWithNeighbors",
            "setSectionRangeDirty",
            "setSectionDirty(III)V",
            "queueTransientBlock",
        },
        at = @At("HEAD"),
        cancellable = true
    )
    private void mccontrol$onlyOfTheDrawnWorld(CallbackInfo ci) {
        if (!Seat.isDrawn())
            ci.cancel();
    }
}
