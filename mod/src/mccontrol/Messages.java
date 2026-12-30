package mccontrol;

import java.util.Map;

/** What one account was told: chat, titles, subtitles and the line over the hotbar. */
final class Messages {
    private Messages() {}

    private record Message(String kind, String text) implements Log.Thing {
        @Override
        public String brief() {
            return kind + " \"" + text.strip() + "\"";
        }

        @Override
        public void describe(Map<String, Object> result) {
            result.put("kind", kind);
            result.put("text", text);
        }
    }

    static void addTo(Operations operations) {
        operations.add("chat", (session, arguments) -> session.messages.answer(
            arguments,
            "messages",
            true
        ));
    }

    static void hear(Session session, String kind, String text) {
        if (!text.isBlank())
            session.messages.add(new Message(kind, text));
    }
}
