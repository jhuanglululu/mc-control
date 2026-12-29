package mccontrol;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import mccontrol.mixin.MinecraftAccess;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Util;

/** What one account was told: chat, titles, subtitles and the line over the hotbar. */
final class Messages {
    private static final int KEPT = 1000;
    /** Of each kind in one answer, so that a line that changes in every tick doesn't push out the others. */
    private static final int SHOWN = 20;
    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm:ss.SSS");

    private static final class Message {
        String kind, text;
        LocalTime time;
        long millis, tick, number;
        int times;
    }

    private final Deque<Message> messages = new ArrayDeque<>();
    /** The last one of each kind, as servers send some again and again to keep them on the screen. */
    private final Map<String, Message> last = new HashMap<>();
    private long number;
    /** What came by the time of the last action. */
    private long acted;

    static void addTo(Operations operations, Drawing drawing) {
        operations.add("chat", (session, arguments) -> {
            var result = new LinkedHashMap<String, Object>();
            result.put("now", LocalTime.now().format(CLOCK));
            result.put("tick", drawing.ticks());
            long since = arguments.has("since")
                ? Util.getMillis() - (long) (arguments.get("since").getAsDouble() * 1000)
                : 0;
            session.messages.put(
                result,
                session.messages.messages.stream().filter(m -> m.millis >= since).toList()
            );
            return result;
        });
    }

    void hear(String kind, String text) {
        if (text.isBlank())
            return;
        var message = last.get(kind);
        if (message == null || !message.text.equals(text)) {
            message = new Message();
            message.kind = kind;
            message.text = text;
            last.put(kind, message);
        } else {
            // It moves to its new time.
            messages.remove(message);
        }
        message.times++;
        message.time = LocalTime.now();
        message.millis = Util.getMillis();
        message.tick = ((MinecraftAccess) Minecraft.getInstance()).mccontrol$ticks();
        message.number = ++number;
        messages.add(message);
        if (messages.size() > KEPT)
            messages.remove();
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

    /** The first message after this number that has the text in it, whatever its case. */
    Map<String, Object> find(String text, long after) {
        for (var message : messages)
            if (
                message.number > after
                && message.text
                    .toLowerCase(java.util.Locale.ROOT)
                    .contains(text.toLowerCase(java.util.Locale.ROOT))
            )
                return describe(message);
        return null;
    }

    /** What was heard since the last action, in a line. */
    String recent() {
        var texts = messages.stream()
            .filter(message -> message.number > acted)
            .map(message -> message.kind + " \"" + message.text.strip() + "\"")
            .toList();
        return texts.isEmpty()
            ? "nothing"
            : String.join(", ", texts.subList(Math.max(0, texts.size() - 8), texts.size()));
    }

    private void put(Map<String, Object> result, List<Message> wanted) {
        var counts = new LinkedHashMap<String, Integer>();
        var shown = new ArrayList<Map<String, Object>>();
        for (var message : wanted.reversed())
            if (counts.merge(message.kind, 1, Integer::sum) <= SHOWN)
                shown.add(describe(message));
        counts.replaceAll((_, count) -> count - SHOWN);
        counts.values().removeIf(count -> count <= 0);
        if (!counts.isEmpty())
            result.put("earlier", counts);
        result.put("messages", shown.reversed());
    }

    private static Map<String, Object> describe(Message message) {
        var result = new LinkedHashMap<String, Object>();
        result.put("time", message.time.format(CLOCK));
        result.put("tick", message.tick);
        result.put("kind", message.kind);
        result.put("text", message.text);
        if (message.times > 1)
            result.put("times", message.times);
        return result;
    }
}
