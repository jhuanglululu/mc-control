package mccontrol;

import com.google.gson.JsonObject;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import mccontrol.mixin.MinecraftAccess;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Util;

/** What came to one account from its server, the last at the end. One each for messages, sounds and particles. */
final class Log {
    private static final int KEPT = 1000;
    /** In one answer. */
    private static final int SHOWN = 20;
    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm:ss.SSS");

    /** Something that came. */
    interface Thing {
        /** Servers send some things again and again. Each is compared with the last one of its kind. */
        String kind();

        default boolean repeats(Thing before) {
            return equals(before);
        }

        /** What a search looks in. */
        String text();

        /** For a line about what came. */
        String brief();

        void describe(Map<String, Object> result);
    }

    private static final class Entry {
        Thing thing;
        LocalTime time;
        long millis, tick, number;
        int times;
    }

    /** Repeats move to the end, which has to be quick with hundreds of particles in a tick. */
    private final LinkedHashSet<Entry> entries = new LinkedHashSet<>();
    private final Map<String, Entry> last = new HashMap<>();
    private long number;
    /** What came by the time of the last action. */
    private long acted;

    void add(Thing thing) {
        var entry = last.get(thing.kind());
        if (entry == null || !thing.repeats(entry.thing)) {
            entry = new Entry();
            entry.thing = thing;
            last.put(thing.kind(), entry);
        } else {
            entries.remove(entry);
        }
        entry.times++;
        entry.time = LocalTime.now();
        entry.millis = Util.getMillis();
        entry.tick = ((MinecraftAccess) Minecraft.getInstance()).mccontrol$ticks();
        entry.number = ++number;
        entries.add(entry);
        if (entries.size() > KEPT) {
            var oldest = entries.removeFirst();
            last.remove(oldest.thing.kind(), oldest);
        }
    }

    /** An action begins, and what comes from now on may be its answer. */
    void mark() {
        acted = number;
    }

    long sinceAction() {
        return acted;
    }

    long sinceNow() {
        return number;
    }

    /** The first after this number that has the text in it, whatever its case. */
    Map<String, Object> find(String text, long after) {
        String wanted = text.toLowerCase(Locale.ROOT);
        for (var entry : entries)
            if (
                entry.number > after && entry.thing.text().toLowerCase(Locale.ROOT).contains(wanted)
            )
                return describe(entry);
        return null;
    }

    /** What came since the last action, in a line. */
    String recent() {
        var texts = entries.stream()
            .filter(entry -> entry.number > acted)
            .map(entry -> entry.thing.brief())
            .toList();
        return texts.isEmpty()
            ? "nothing"
            : String.join(", ", texts.subList(Math.max(0, texts.size() - 8), texts.size()));
    }

    /**
     * The answer to who asks for what came in the last seconds, or for all. `ofEachKind` shows the last ones of each
     * kind, so that one that changes in every tick doesn't push out the others.
     */
    Map<String, Object> answer(JsonObject arguments, String name, boolean ofEachKind) {
        long since = arguments.has("since")
            ? Util.getMillis() - (long) (arguments.get("since").getAsDouble() * 1000)
            : 0;
        var counts = new HashMap<String, Integer>();
        var earlier = new LinkedHashMap<String, Integer>();
        var shown = new ArrayList<Map<String, Object>>();
        for (var entry : entries.reversed()) {
            if (entry.millis < since)
                break;
            String kind = entry.thing.kind();
            if (counts.merge(ofEachKind ? kind : "", 1, Integer::sum) <= SHOWN)
                shown.add(describe(entry));
            else
                earlier.merge(kind, 1, Integer::sum);
        }
        var result = new LinkedHashMap<String, Object>();
        result.put("now", LocalTime.now().format(CLOCK));
        result.put("tick", ((MinecraftAccess) Minecraft.getInstance()).mccontrol$ticks());
        if (!earlier.isEmpty())
            result.put("earlier", earlier);
        result.put(name, shown.reversed());
        return result;
    }

    private static Map<String, Object> describe(Entry entry) {
        var result = new LinkedHashMap<String, Object>();
        result.put("time", entry.time.format(CLOCK));
        result.put("tick", entry.tick);
        entry.thing.describe(result);
        if (entry.times > 1)
            result.put("times", entry.times);
        return result;
    }
}
