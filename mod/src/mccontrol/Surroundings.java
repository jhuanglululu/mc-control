package mccontrol;

import com.google.gson.JsonObject;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.StreamSupport;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Interaction;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignTextSlot;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** What is around an account, in words. */
final class Surroundings {
    /** How far the crosshair is followed. */
    private static final double FAR = 64;

    private Surroundings() {}

    static void addTo(Operations operations) {
        operations.add("target", (session, _) -> {
            checkWorld(session);
            return target(session.mc.player);
        });
        operations.add("entities", Surroundings::entities);
        operations.add("block", Surroundings::block);
    }

    private static void checkWorld(Session session) {
        Problem.unless(
            session.mc.player != null && session.mc.level != null,
            session.name + " isn't in a world. See `mcc state`."
        );
    }

    /** What is under the crosshair right now, also beyond the reach of the hand. */
    static Map<String, Object> target(LocalPlayer player) {
        // What the game would click on.
        var hit = player.raycastHitResult(1, player);
        boolean reachable = hit.getType() != HitResult.Type.MISS;
        var eyes = player.getEyePosition();
        if (!reachable) {
            hit = player.pick(FAR, 1, false);
            double distance = hit.getType() == HitResult.Type.MISS
                ? FAR * FAR
                : hit.getLocation().distanceToSqr(eyes);
            var way = player.getViewVector(1).scale(Math.sqrt(distance));
            var entity = ProjectileUtil.getEntityHitResult(
                player,
                eyes,
                eyes.add(way),
                player.getBoundingBox().expandTowards(way).inflate(1),
                EntitySelector.CAN_BE_PICKED,
                distance
            );
            if (entity != null)
                hit = entity;
        }
        if (hit.getType() == HitResult.Type.MISS)
            return Map.of("nothing", "within " + (int) FAR + " blocks");
        var result = new LinkedHashMap<String, Object>();
        if (hit instanceof EntityHitResult entity) {
            result.putAll(describe(entity.getEntity(), player));
        } else if (hit instanceof BlockHitResult block) {
            var pos = block.getBlockPos();
            result.put("block", name(player.level().getBlockState(pos)));
            result.put("position", java.util.List.of(pos.getX(), pos.getY(), pos.getZ()));
            result.put("side", block.getDirection().getName());
        }
        result.put("distance", Round.of(hit.getLocation().distanceTo(eyes)));
        result.put("reachable", reachable);
        return result;
    }

    private static Object block(Session session, JsonObject arguments) {
        checkWorld(session);
        var level = session.mc.level;
        var pos = new BlockPos(
            arguments.get("x").getAsInt(),
            arguments.get("y").getAsInt(),
            arguments.get("z").getAsInt()
        );
        Problem.unless(
            !level.isOutsideBuildHeight(pos),
            "The world has blocks from y " + level.getMinY() + " to " + level.getMaxY() + "."
        );
        Problem.unless(
            level.getChunkSource().hasChunk(
                SectionPos.blockToSectionCoord(pos.getX()),
                SectionPos.blockToSectionCoord(pos.getZ())
            ),
            "The server hasn't sent the blocks at "
                + pos.getX()
                + " "
                + pos.getZ()
                + ". Go closer, or wait with `mcc wait drawn` after a teleport. "
                + session.situation()
        );
        var result = new LinkedHashMap<String, Object>();
        result.put("block", name(level.getBlockState(pos)));
        // As F3 has it: the sky's or that of blocks, whichever is more, at any time of the day.
        result.put("light", level.getRawBrightness(pos, 0));
        if (level.getBlockEntity(pos) instanceof SignBlockEntity sign) {
            lines("text", sign, SignTextSlot.FRONT, result);
            lines("back", sign, SignTextSlot.BACK, result);
        }
        return result;
    }

    /** The lines of a side, up to the last one with text. */
    private static void lines(
        String key,
        SignBlockEntity sign,
        SignTextSlot side,
        Map<String, Object> result
    ) {
        var lines =
            sign.getText(side).getMessages(false).stream().map(Component::getString).toList();
        int count = lines.size();
        while (count > 0 && lines.get(count - 1).isEmpty())
            count--;
        if (count > 0)
            result.put(key, lines.subList(0, count));
    }

    private static Object entities(Session session, JsonObject arguments) {
        checkWorld(session);
        var player = session.mc.player;
        double within = arguments.get("within").getAsDouble();
        int limit = arguments.get("limit").getAsInt();
        String kind = arguments.has("kind") ? arguments.get("kind").getAsString() : null;
        var all = StreamSupport.stream(session.mc.level.entitiesForRendering().spliterator(), false)
            .filter(entity -> entity != player && entity.distanceTo(player) <= within)
            .toList();
        var wanted = all.stream()
            .filter(entity -> kind == null || kind(entity).equals(kind))
            .sorted(Comparator.comparingDouble(entity -> entity.distanceTo(player)))
            .toList();
        Problem.unless(
            kind == null || !wanted.isEmpty() || all.isEmpty(),
            "There is no "
                + kind
                + " within "
                + within
                + " blocks, but "
                + all.stream()
                    .map(Surroundings::kind)
                    .distinct()
                    .sorted()
                    .collect(Collectors.joining(", "))
                + "."
        );
        var result = new LinkedHashMap<String, Object>();
        result.put(
            "entities",
            wanted.stream().limit(limit).map(entity -> describe(entity, player)).toList()
        );
        if (wanted.size() > limit)
            result.put("fartherAway", wanted.size() - limit);
        return result;
    }

    private static String kind(Entity entity) {
        return BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).toShortString();
    }

    private static Map<String, Object> describe(Entity entity, LocalPlayer player) {
        var result = new LinkedHashMap<String, Object>();
        result.put("kind", kind(entity));
        result.put("id", entity.getId());
        if (entity instanceof Player || entity.hasCustomName())
            result.put("name", entity.getName().getString());
        result.put("position", Round.of(entity.position()));
        result.put("distance", Round.of(entity.distanceTo(player)));
        switch (entity) {
            case LivingEntity living -> result.put("health", Round.of(living.getHealth()));
            case ItemEntity item -> result.put("item", name(item.getItem()));
            case ItemFrame frame -> result.put("item", name(frame.getItem()));
            case Display display -> describe(display, result);
            default -> {}
        }
        describeMore(entity, result);
        return result;
    }

    /** What only some entities have. */
    private static void describeMore(Entity entity, Map<String, Object> result) {
        // What a click has to hit. Not all have the width and height of their kind: frames are flat.
        var box = entity.getBoundingBox();
        double width = Math.max(box.getXsize(), box.getZsize());
        if (width > 0 && box.getYsize() > 0 || entity instanceof Interaction)
            result.put("size", List.of(Round.of(width), Round.of(box.getYsize())));
        if (entity instanceof LivingEntity living) {
            var equipment = new LinkedHashMap<String, Object>();
            for (var slot : EquipmentSlot.VALUES)
                if (!living.getItemBySlot(slot).isEmpty())
                    equipment.put(slot.getSerializedName(), name(living.getItemBySlot(slot)));
            if (!equipment.isEmpty())
                result.put("equipment", equipment);
            if (living.isBaby())
                result.put("baby", true);
        }
        if (entity.isCurrentlyGlowing())
            result.put("glowing", true);
        if (entity.isInvisible())
            result.put("invisible", true);
        if (entity.getTeam() != null)
            result.put("team", entity.getTeam().getName());
        if (entity.getVehicle() != null)
            result.put("riding", entity.getVehicle().getId());
        if (!entity.getPassengers().isEmpty())
            result.put("passengers", entity.getPassengers().stream().map(Entity::getId).toList());
    }

    private static void describe(Display display, Map<String, Object> result) {
        var middle = new Vector3f();
        switch (display) {
            case Display.TextDisplay text when text.textRenderState() != null -> result.put(
                "text",
                text.textRenderState().text().getString()
            );
            case Display.ItemDisplay item when item.itemRenderState() != null -> result.put(
                "item",
                name(item.itemRenderState().itemStack())
            );
            case Display.BlockDisplay block when block.blockRenderState() != null -> {
                result.put("block", name(block.blockRenderState().blockState()));
                middle.set(0.5f);
            }
            default -> {}
        }
        var state = display.renderState();
        if (state == null)
            return;
        // Servers often keep a display at one place and move only its picture. One that turns to the viewer has no
        // place of its own to tell.
        state.transformation().get(1).getMatrix().transformPosition(middle);
        if (
            state.billboardConstraints() != Display.BillboardConstraints.FIXED
            || middle.length() < 0.05
        )
            return;
        middle.rotate(new Quaternionf().rotationYXZ(
            (float) -Math.toRadians(display.getYRot()),
            (float) Math.toRadians(display.getXRot()),
            0
        ));
        result.put("shownAt", Round.of(display.position().add(new Vec3(middle))));
    }

    /** As in commands: `chest[facing=north,type=single]`. */
    static String name(BlockState state) {
        String name = BuiltInRegistries.BLOCK.getKey(state.getBlock()).toShortString();
        String all = state.toString();
        int properties = all.indexOf('[');
        return properties < 0 ? name : name + all.substring(properties);
    }

    static String name(ItemStack stack) {
        if (stack.isEmpty())
            return "nothing";
        String model = model(stack);
        return BuiltInRegistries.ITEM.getKey(stack.getItem()).toShortString()
            + (model == null ? "" : " with model " + model)
            + (stack.getCount() > 1 ? " x" + stack.getCount() : "")
            + (stack.getCustomName() == null
                ? ""
                : " \"" + stack.getHoverName().getString() + "\"");
    }

    /** The model that a server gave an item instead of its own, or null. */
    static String model(ItemStack stack) {
        var model = stack.get(DataComponents.ITEM_MODEL);
        return model == null || model.equals(BuiltInRegistries.ITEM.getKey(stack.getItem()))
            ? null
            : model.toString();
    }
}
