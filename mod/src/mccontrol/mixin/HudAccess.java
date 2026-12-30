package mccontrol.mixin;

import java.util.Comparator;
import net.minecraft.client.gui.Hud;
import net.minecraft.client.resources.WaypointStyleManager;
import net.minecraft.world.scores.PlayerScoreEntry;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(Hud.class)
public interface HudAccess {
    @Accessor("SCORE_DISPLAY_ORDER")
    static Comparator<PlayerScoreEntry> mccontrol$scoreOrder() {
        throw new AssertionError();
    }

    @Accessor("waypointStyles")
    WaypointStyleManager mccontrol$waypointStyles();

    @Mutable
    @Accessor("waypointStyles")
    void mccontrol$setWaypointStyles(WaypointStyleManager styles);
}
