package mccontrol.mixin;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.User;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(Minecraft.class)
public interface MinecraftAccess {
    /** Who the next login is as. */
    @Mutable
    @Accessor("user")
    void mccontrol$setUser(User user);

    @Accessor("clientTickCount")
    long mccontrol$ticks();

    @Accessor("deltaTracker")
    DeltaTracker.Timer mccontrol$timer();

    @Invoker("getTickTargetMillis")
    float mccontrol$tickMillis(float usual);
}
