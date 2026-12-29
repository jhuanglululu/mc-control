package mccontrol;

import java.util.List;
import net.minecraft.world.phys.Vec3;

/** Numbers as short as an agent needs them. */
final class Round {
    private Round() {}

    static double of(double number) {
        return Math.round(number * 100) / 100.0;
    }

    static List<Double> of(Vec3 point) {
        return List.of(of(point.x), of(point.y), of(point.z));
    }
}
