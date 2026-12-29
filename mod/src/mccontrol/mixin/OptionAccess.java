package mccontrol.mixin;

import net.minecraft.client.OptionInstance;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(OptionInstance.class)
public interface OptionAccess<T> {
    @Accessor("value")
    void mccontrol$setValue(T value);
}
