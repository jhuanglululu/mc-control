package mccontrol;

import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import it.unimi.dsi.fastutil.ints.IntSet;
import java.util.HashMap;
import java.util.Map;
import java.util.stream.Collectors;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistrySynchronization;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.TagNetworkSerialization.NetworkPayload;

/**
 * The tags that a server gives to blocks, items and what else is the same in every world. The game binds them to its
 * blocks and items themselves, for all accounts at once: what a pickaxe digs, where water is, what burns. So accounts
 * share a game only while their servers agree on these.
 */
public final class Tags {
    private final Map<ResourceKey<?>, Map<Identifier, IntSet>> tags = new HashMap<>();
    /** Whether the game has bound them. */
    private boolean bound;

    private Tags with(Map<ResourceKey<? extends Registry<?>>, NetworkPayload> more) {
        var result = new Tags();
        result.tags.putAll(tags);
        more
            .forEach(
                (registry, payload) -> {
                    // Each connection has the others, such as biomes and enchantments, for itself.
                    if (RegistrySynchronization.isNetworkable(registry))
                        return;
                    // An empty tag and none are the same to whoever asks. The order depends on the server's program.
                    result.tags.put(
                        registry,
                        payload
                            .tags()
                            .entrySet()
                            .stream()
                            .filter(tag -> !tag.getValue().isEmpty())
                            .collect(Collectors.toMap(Map.Entry::getKey, tag -> new IntOpenHashSet(
                                tag.getValue()
                            )))
                    );
                }
            );
        return result;
    }

    /** During a login: they hold once that ends. */
    public static void receive(Map<ResourceKey<? extends Registry<?>>, NetworkPayload> more) {
        var seat = Seat.current();
        if (seat != null)
            seat.tags = seat.tags.with(more);
    }

    /** Whether another account has the game bound to the very same ones. Then binding would only disturb it. */
    public static boolean isBoundByOthers() {
        return Seat.isAccount()
            && Seat.others().anyMatch(
                seat -> seat.tags.bound && seat.tags.tags.equals(Seat.current().tags.tags)
            );
    }

    /** At the end of a login, or with new ones in a world. Returns whether the account stays. */
    public static boolean bind(Map<ResourceKey<? extends Registry<?>>, NetworkPayload> more) {
        if (!Seat.isAccount())
            return true;
        var seat = Seat.current();
        var tags = seat.tags.with(more);
        // It may be on its way to another server.
        seat.session.updatePort();
        // A server that reloads its tags tells all of its players, one after another.
        var other = Seat.others()
            .filter(
                one -> one.tags.bound
                    && one.session.port != seat.session.port
                    && !one.tags.tags.equals(tags.tags)
            )
            .findFirst();
        if (other.isPresent()) {
            var with = other.get().session;
            seat.refuse(
                "The server on port "
                    + seat.session.port
                    + " gives blocks or items other tags than that of "
                    + with.name
                    + " on port "
                    + with.port
                    + ", and a game holds them once. Use another game for "
                    + seat.session.name
                    + ": `mcc start --game NAME`, and join there."
            );
            return false;
        }
        tags.bound = true;
        seat.tags = tags;
        return true;
    }
}
