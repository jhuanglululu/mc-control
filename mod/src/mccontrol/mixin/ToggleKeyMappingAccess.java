package mccontrol.mixin;

import net.minecraft.client.ToggleKeyMapping;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(ToggleKeyMapping.class)
public interface ToggleKeyMappingAccess {
    @Accessor("releasedByScreenWhenDown")
    boolean mccontrol$released();

    @Accessor("releasedByScreenWhenDown")
    void mccontrol$setReleased(boolean released);
}
