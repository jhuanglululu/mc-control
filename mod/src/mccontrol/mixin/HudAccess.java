package mccontrol.mixin;

import net.minecraft.client.gui.Hud;
import net.minecraft.client.resources.WaypointStyleManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(Hud.class)
public interface HudAccess {
    @Accessor("waypointStyles")
    WaypointStyleManager mccontrol$waypointStyles();

    @Mutable
    @Accessor("waypointStyles")
    void mccontrol$setWaypointStyles(WaypointStyleManager styles);
}
