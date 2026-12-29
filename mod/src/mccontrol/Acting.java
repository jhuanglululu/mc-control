package mccontrol;

import com.google.gson.JsonObject;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

/** Moves that aim at a place: the game decides in each tick where to look and what to press. */
final class Acting {
    private static final int MOST_TICKS = 200;
    /** Walking ends within this distance. */
    private static final double CLOSE = 0.3;
    /** Without getting closer for this long, the way is blocked. */
    private static final int STUCK_TICKS = 25;
    /** What friction leaves of the speed in each tick, on common ground and in the air. */
    private static final double GROUND = 0.546, AIR = 0.91;

    private Acting() {}

    static void addTo(Operations operations) {
        operations.addForWorld("look_at", (session, arguments) -> {
            var player = session.mc.player;
            var at = point(arguments, "at");
            lookAt(player, at);
            return Map.of(
                "yaw",
                Round.of(player.getYRot()),
                "pitch",
                Round.of(player.getXRot()),
                "distance",
                Round.of(player.getEyePosition().distanceTo(at))
            );
        });
        operations.addForWorld("walk_to", Acting::walk);
        operations.addForWorld("use", (session, arguments) -> press(
            session,
            arguments,
            session.mc.options.keyUse
        ));
        operations.addForWorld("attack", (session, arguments) -> press(
            session,
            arguments,
            session.mc.options.keyAttack
        ));
    }

    static Vec3 point(JsonObject arguments, String name) {
        var at = arguments.getAsJsonArray(name);
        var point =
            new Vec3(at.get(0).getAsDouble(), at.get(1).getAsDouble(), at.get(2).getAsDouble());
        Problem.unless(Double.isFinite(point.lengthSqr()), "Give a place as three numbers x y z.");
        return point;
    }

    static void lookAt(LocalPlayer player, Vec3 at) {
        var way = at.subtract(player.getEyePosition());
        double across = way.horizontalDistance();
        // Straight up or down, any direction is right, so it stays.
        float yaw =
            across < 1e-4 ? player.getYRot() : (float) Math.toDegrees(Math.atan2(-way.x, way.z));
        Moving.turn(player, yaw, (float) -Math.toDegrees(Math.atan2(way.y, across)));
    }

    /** Presses the attack or use key, and holds it. With a place, aims at it first and keeps doing so. */
    private static Object press(Session session, JsonObject arguments, KeyMapping key) {
        int ticks = arguments.get("ticks").getAsInt();
        Problem.unless(
            ticks >= 1 && ticks <= MOST_TICKS,
            "Hold it for 1 to " + MOST_TICKS + " ticks at once."
        );
        var at = arguments.has("at") ? point(arguments, "at") : null;
        // The server learns at the end of a tick where the player looks, so the click comes one tick after the aim.
        int aiming = at == null ? 0 : 1;
        var motion = session.hold(Set.of(), aiming + ticks);
        return session.doings.start(new Doing() {
            private int tick;
            private Object target;

            @Override
            void before() {
                if (motion.isDone())
                    return;
                var player = session.mc.player;
                if (at != null)
                    lookAt(player, at);
                if (tick++ == aiming) {
                    target = Surroundings.target(player);
                    session.change(Set.of(key));
                    KeyMapping.click(InputConstants.getKey(key.saveString()));
                }
            }

            @Override
            void after() {
                if (!motion.isDone())
                    return;
                Problem.unless(
                    target != null,
                    session.name + " didn't click. " + session.situation()
                );
                var result = new LinkedHashMap<String, Object>();
                result.put("target", target);
                // Such as when a menu opened.
                result.put("finished", finished(motion));
                reply.complete(result);
            }

            @Override
            void ended() {
                if (!motion.isDone())
                    session.release(false);
            }
        });
    }

    /** Whether it went on for all its ticks. */
    private static boolean finished(CompletableFuture<Object> motion) {
        return motion.getNow(null) instanceof Map<?, ?> result
            && Boolean.TRUE.equals(result.get("finished"));
    }

    private static Object walk(Session session, JsonObject arguments) {
        double x = arguments.get("x").getAsDouble(), z = arguments.get("z").getAsDouble();
        Problem.unless(
            Double.isFinite(x) && Double.isFinite(z),
            "Give a place as two numbers x z."
        );
        boolean sprint = arguments.get("sprint").getAsBoolean();
        int seconds = arguments.get("seconds").getAsInt();
        var motion = session.hold(Set.of(), seconds * 20);
        return session.doings
            .start(
                new Doing() {
                    private double closest = Double.MAX_VALUE;
                    private int ticks, blocked;

                    private double left() {
                        var player = session.mc.player;
                        return Math.hypot(x - player.getX(), z - player.getZ());
                    }

                    @Override
                    void before() {
                        if (motion.isDone())
                            return;
                        var player = session.mc.player;
                        var options = session.mc.options;
                        double left = left();
                        // How far it still slides without a key.
                        double slide = player.getDeltaMovement().horizontalDistance()
                            / (1 - (player.onGround() ? GROUND : AIR));
                        var keys = new LinkedHashSet<KeyMapping>();
                        if (left > CLOSE) {
                            float yaw = (float) Math.toDegrees(Math.atan2(
                                player.getX() - x,
                                z - player.getZ()
                            ));
                            Moving.turn(player, yaw, player.getXRot());
                            if (left > slide) {
                                keys.add(options.keyUp);
                                if (sprint)
                                    keys.add(options.keySprint);
                                if (
                                    player.onGround()
                                    && player.horizontalCollision
                                    && !player.minorHorizontalCollision
                                )
                                    keys.add(options.keyJump);
                            }
                        }
                        session.change(keys);
                    }

                    @Override
                    void after() {
                        ticks++;
                        var player = session.mc.player;
                        if (motion.isDone())
                            throw new Problem(
                                session.name
                                    + (finished(motion)
                                        ? " didn't get to "
                                            + Round.of(x)
                                            + " "
                                            + Round.of(z)
                                            + " in "
                                            + seconds
                                            + " s. "
                                        : " was stopped on the way. ")
                                    + session.situation()
                            );
                        double left = left();
                        if (
                            left <= CLOSE && player.getDeltaMovement().horizontalDistance() < 0.02
                        ) {
                            session.release(true);
                            reply.complete(Map.of(
                                "position",
                                Round.of(player.position()),
                                "ticks",
                                ticks
                            ));
                            return;
                        }
                        if (left < closest - 0.05) {
                            closest = left;
                            blocked = 0;
                        } else if (++blocked > STUCK_TICKS) {
                            throw new Problem(
                                session.name
                                    + " is stuck "
                                    + Round.of(left)
                                    + " blocks from "
                                    + Round.of(x)
                                    + " "
                                    + Round.of(z)
                                    + ". "
                                    + obstacles(player, x, z)
                                    + session.situation()
                                    + " walk-to goes straight and only climbs single blocks: lead around it with several walk-to."
                            );
                        }
                    }

                    @Override
                    void ended() {
                        if (!motion.isDone())
                            session.release(false);
                    }
                }
            );
    }

    /** The blocks right before the player, at its feet and its head. */
    private static String obstacles(LocalPlayer player, double x, double z) {
        var way = new Vec3(x - player.getX(), 0, z - player.getZ()).normalize().scale(0.8);
        var names = new ArrayList<String>();
        for (var pos : List.of(
            BlockPos.containing(player.position().add(way).add(0, 0.1, 0)),
            BlockPos.containing(player.position().add(way).add(0, 1.1, 0))
        )) {
            var block = player.level().getBlockState(pos);
            if (!block.getCollisionShape(player.level(), pos).isEmpty())
                names.add(Surroundings.name(block) + " at " + pos.toShortString().replace(",", ""));
        }
        return names.isEmpty() ? "" : "Before it: " + String.join(", ", names) + ". ";
    }
}
