package mccontrol.mixin;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.util.ArrayListDeque;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(RenderSystem.class)
public interface RenderSystemAccess {
    @Accessor("PENDING_FENCES")
    static ArrayListDeque<?> mccontrol$waitingForGpu() {
        throw new AssertionError();
    }
}
