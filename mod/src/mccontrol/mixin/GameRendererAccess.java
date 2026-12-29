package mccontrol.mixin;

import net.minecraft.client.Camera;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(GameRenderer.class)
public interface GameRendererAccess {
    @Mutable
    @Accessor("mainCamera")
    void mccontrol$setCamera(Camera camera);

    @Accessor("bossOverlayWorldDarkening")
    float mccontrol$darkening();

    @Accessor("bossOverlayWorldDarkening")
    void mccontrol$setDarkening(float darkening);

    @Accessor("bossOverlayWorldDarkeningO")
    float mccontrol$darkeningBefore();

    @Accessor("bossOverlayWorldDarkeningO")
    void mccontrol$setDarkeningBefore(float darkening);

    @Accessor("spectatedEntityPostEffect")
    void mccontrol$setPostEffect(Identifier effect);

    @Accessor("spectatedEntityEffectActive")
    boolean mccontrol$postEffectActive();

    @Accessor("spectatedEntityEffectActive")
    void mccontrol$setPostEffectActive(boolean active);
}
