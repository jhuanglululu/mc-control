package mccontrol;

import com.mojang.serialization.Codec;
import java.util.List;
import java.util.Map;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.protocol.game.ClientboundExplodePacket;
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;
import net.minecraft.network.protocol.game.ClientboundSoundEntityPacket;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;

/**
 * The sounds and particles that a server plays for an account, from its packets. The game itself stays silent, and
 * knows nothing of a sound that only a resource pack has.
 */
public final class Played {
    private Played() {}

    /** Null for what isn't known: the place of an entity that isn't here, and the pitch that the game chooses. */
    private record Sound(
        String id,
        String category,
        Vec3 position,
        Double distance,
        float volume,
        Float pitch
    ) implements Log.Thing {
        @Override
        public String kind() {
            return id;
        }

        /** The player may walk meanwhile, so the distance doesn't count. */
        @Override
        public boolean repeats(Log.Thing before) {
            return before instanceof Sound sound
                && equals(new Sound(
                    sound.id,
                    sound.category,
                    sound.position,
                    distance,
                    sound.volume,
                    sound.pitch
                ));
        }

        @Override
        public String text() {
            return id;
        }

        @Override
        public String brief() {
            return id;
        }

        @Override
        public void describe(Map<String, Object> result) {
            result.put("id", id);
            result.put("category", category);
            if (position != null) {
                result.put("position", Round.of(position));
                result.put("distance", Round.of(distance));
            }
            result.put("volume", Round.of(volume));
            if (pitch != null)
                result.put("pitch", Round.of(pitch));
        }
    }

    /** `spread` and `speed` have a number for each axis. */
    private record Particle(
        ParticleOptions options,
        HolderLookup.Provider registries,
        Vec3 position,
        List<Float> spread,
        List<Float> speed,
        int count
    ) implements Log.Thing {
        @Override
        public String kind() {
            return BuiltInRegistries.PARTICLE_TYPE.getKey(options.getType()).toShortString();
        }

        @Override
        public boolean repeats(Log.Thing before) {
            return before instanceof Particle particle
                && position.equals(particle.position)
                && spread.equals(particle.spread)
                && speed.equals(particle.speed)
                && count == particle.count
                // The game can't compare options, and to write them takes longer than all the rest.
                && (options == particle.options || text().equals(particle.text()));
        }

        /** As in a command, such as `dust{color:16711680,scale:1.0f}`. */
        @Override
        public String text() {
            // What has no options is its own type.
            return options instanceof ParticleType<?> ? kind() : kind() + write(options.getType());
        }

        @SuppressWarnings("unchecked")
        private <T extends ParticleOptions> String write(ParticleType<T> type) {
            Codec<T> codec = type.codec().codec();
            return codec
                .encodeStart(registries.createSerializationContext(NbtOps.INSTANCE), (T) options)
                .mapOrElse(Object::toString, _ -> "");
        }

        @Override
        public String brief() {
            return kind();
        }

        @Override
        public void describe(Map<String, Object> result) {
            result.put("id", text());
            result.put("position", Round.of(position));
            result.put("spread", spread);
            result.put("count", count);
            boolean same = speed.stream().distinct().count() == 1;
            result.put("speed", same ? speed.getFirst() : speed);
        }
    }

    static void addTo(Operations operations) {
        operations.add("sounds", (session, arguments) -> session.sounds.answer(
            arguments,
            "sounds",
            false
        ));
        operations.add("particles", (session, arguments) -> session.particles.answer(
            arguments,
            "particles",
            false
        ));
    }

    // From the mixins, on the game's thread

    public static void hear(ClientboundSoundPacket packet) {
        hear(
            packet.getSound().value(),
            packet.getSource(),
            new Vec3(packet.getX(), packet.getY(), packet.getZ()),
            packet.getVolume(),
            packet.getPitch()
        );
    }

    public static void hear(ClientboundSoundEntityPacket packet) {
        var session = Control.current();
        if (session == null)
            return;
        var entity = session.mc.level.getEntity(packet.getId());
        hear(
            packet.getSound().value(),
            packet.getSource(),
            entity == null ? null : entity.position(),
            packet.getVolume(),
            packet.getPitch()
        );
    }

    /** The game plays its sound with a volume of 4 and a pitch by chance, and shows one particle in its middle. */
    public static void explode(ClientboundExplodePacket packet) {
        packet
            .explosionSound()
            .ifPresent(sound -> hear(sound.value(), SoundSource.BLOCKS, packet.center(), 4, null));
        packet.explosionParticle().ifPresent(particle -> see(
            particle,
            packet.center(),
            List.of(0f, 0f, 0f),
            List.of(0f, 0f, 0f),
            1
        ));
    }

    public static void see(ClientboundLevelParticlesPacket packet) {
        see(
            packet.particle(),
            new Vec3(packet.x(), packet.y(), packet.z()),
            List.of(packet.xDist(), packet.yDist(), packet.zDist()),
            List.of(packet.xMaxSpeed(), packet.yMaxSpeed(), packet.zMaxSpeed()),
            packet.count()
        );
    }

    private static void hear(
        SoundEvent sound,
        SoundSource source,
        Vec3 position,
        float volume,
        Float pitch
    ) {
        var session = Control.current();
        if (session == null)
            return;
        var player = session.mc.player;
        session.sounds.add(new Sound(
            sound.location().toShortString(),
            source.getName(),
            position,
            position == null ? null : position.distanceTo(player.position()),
            volume,
            pitch
        ));
    }

    private static void see(
        ParticleOptions options,
        Vec3 position,
        List<Float> spread,
        List<Float> speed,
        int count
    ) {
        var session = Control.current();
        if (session != null)
            session.particles.add(new Particle(
                options,
                session.mc.level.registryAccess(),
                position,
                spread,
                speed,
                count
            ));
    }
}
