package mccontrol.mixin;

import mccontrol.Around;
import net.minecraft.client.Camera;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Camera.class)
abstract class CameraMixin {
    @Shadow
    private Entity entity;

    @Shadow
    private boolean detached;

    @Shadow
    protected abstract void setRotation(float yaw, float pitch);

    @Shadow
    protected abstract void setPosition(Vec3 position);

    // Turning the player would tell the server.
    @Inject(method = "alignWithEntity", at = @At("TAIL"))
    private void mccontrol$lookElsewhere(float partialTicks, CallbackInfo ci) {
        float[] view = Around.view();
        if (view == null)
            return;
        if (detached) {
            detached = false;
            setPosition(entity.getEyePosition(partialTicks));
        }
        setRotation(view[0], view[1]);
    }
}
