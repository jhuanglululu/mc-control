package mccontrol.mixin;

import java.util.List;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.InputType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.User;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.gizmos.SimpleGizmoCollector.GizmoInstance;
import net.minecraft.network.Connection;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(Minecraft.class)
public interface MinecraftAccess {
    @Mutable
    @Accessor("user")
    void mccontrol$setUser(User user);

    @Mutable
    @Accessor("gui")
    void mccontrol$setGui(Gui gui);

    @Mutable
    @Accessor("particleEngine")
    void mccontrol$setParticleEngine(ParticleEngine engine);

    @Accessor("clientTickCount")
    long mccontrol$ticks();

    @Accessor("clientTickCount")
    void mccontrol$setTicks(long ticks);

    @Accessor("deltaTracker")
    DeltaTracker.Timer mccontrol$timer();

    @Mutable
    @Accessor("deltaTracker")
    void mccontrol$setTimer(DeltaTracker.Timer timer);

    @Accessor("pendingConnection")
    Connection mccontrol$pendingConnection();

    @Accessor("pendingConnection")
    void mccontrol$setPendingConnection(Connection connection);

    @Accessor("rightClickDelay")
    int mccontrol$rightClickDelay();

    @Accessor("rightClickDelay")
    void mccontrol$setRightClickDelay(int ticks);

    @Accessor("lastInputType")
    void mccontrol$setLastInputType(InputType type);

    @Accessor("missTime")
    int mccontrol$missTime();

    @Accessor("missTime")
    void mccontrol$setMissTime(int ticks);

    @Accessor("drainedLatestTickGizmos")
    List<GizmoInstance> mccontrol$gizmos();

    @Accessor("drainedLatestTickGizmos")
    void mccontrol$setGizmos(List<GizmoInstance> gizmos);

    @Invoker("getTickTargetMillis")
    float mccontrol$tickMillis(float usual);
}
