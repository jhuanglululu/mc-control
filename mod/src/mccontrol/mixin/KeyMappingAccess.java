package mccontrol.mixin;

import java.util.Map;
import net.minecraft.client.KeyMapping;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(KeyMapping.class)
public interface KeyMappingAccess {
    @Accessor("ALL")
    static Map<String, KeyMapping> mccontrol$all() {
        throw new AssertionError();
    }

    @Accessor("isDown")
    boolean mccontrol$down();

    @Accessor("isDown")
    void mccontrol$setDown(boolean down);

    @Accessor("clickCount")
    int mccontrol$clicks();

    @Accessor("clickCount")
    void mccontrol$setClicks(int clicks);
}
