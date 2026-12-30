package mccontrol;

import com.google.gson.JsonObject;
import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.Suggestion;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.tree.LiteralCommandNode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Stream;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SuggestionBox;
import net.minecraft.util.StringUtil;

/** What a player writes to the server: chat, and commands that aren't finished yet. */
final class Talking {
    /** The most letters that the game lets a player send. */
    private static final int MOST_LETTERS = 256;
    private static final int MOST_SUGGESTIONS = 50;
    private static final int MOST_SECONDS = 10;

    private Talking() {}

    static void addTo(Operations operations) {
        operations.addForWorld("say", Talking::say);
        operations.add("complete", Talking::complete);
    }

    private static Object say(Session session, JsonObject arguments) {
        // The game joins spaces too, before it sends a message.
        String message = arguments.get("message").getAsString().strip().replaceAll("\\s+", " ");
        Problem.unless(
            !message.startsWith("/"),
            "That is a command. Send it with `mcc command \"" + message + "\"`."
        );
        Problem.unless(
            !message.isEmpty() && message.length() <= MOST_LETTERS,
            "A message has 1 to "
                + MOST_LETTERS
                + " letters. This one has "
                + message.length()
                + "."
        );
        // The server ends the connection for these.
        Problem.unless(
            message.codePoints().allMatch(StringUtil::isAllowedChatCharacter),
            "A message can't have control characters or the sign \u00a7."
        );
        session.begin();
        session.mc.getConnection().sendChat(message);
        return null;
    }

    private static Object complete(Session session, JsonObject arguments) {
        Problem.unless(
            session.mc.player != null && session.mc.level != null,
            session.name + " isn't in a world. See `mcc state`."
        );
        String command = arguments.get("command").getAsString();
        Problem
            .unless(
                command.startsWith("/")
                    && command.length() <= MOST_LETTERS
                    && command.chars().noneMatch(Character::isISOControl),
                "Give the beginning of a command, of at most "
                    + MOST_LETTERS
                    + " letters, with its slash: \"/give @s dia\". A space at the end asks for the next word."
            );
        // The game asks the server one thing at a time, and drops the older one without a word.
        session.doings.end(
            Completing.class,
            "Another `mcc complete` of " + session.name + " began before this one had its answer."
        );
        var connection = session.mc.getConnection();
        var reader = new StringReader(command);
        reader.skip();
        var parsed =
            connection.commandSuggestions().parse(reader, connection.getSuggestionsProvider());
        var suggestions = parsed.computeSuggestions(command.length());
        return suggestions.isDone()
            ? describe(session, command, parsed, suggestions.join())
            : session.doings.start(new Completing(session, command, parsed, suggestions));
    }

    /** Waits for the server, which knows more about some arguments than the game. */
    private static final class Completing extends Doing {
        private final Session session;
        private final String command;
        private final SuggestionBox.Result parsed;
        private final CompletableFuture<Suggestions> suggestions;
        private int tick;

        Completing(
            Session session,
            String command,
            SuggestionBox.Result parsed,
            CompletableFuture<Suggestions> suggestions
        ) {
            this.session = session;
            this.command = command;
            this.parsed = parsed;
            this.suggestions = suggestions;
        }

        @Override
        void after() {
            if (suggestions.isDone())
                reply.complete(describe(session, command, parsed, suggestions.join()));
            else if (++tick >= MOST_SECONDS * 20)
                throw new Problem(
                    "The server didn't answer within "
                        + MOST_SECONDS
                        + " s what can follow \""
                        + command
                        + "\". Some servers never do. "
                        + session.situation()
                );
        }
    }

    private static Map<String, Object> describe(
        Session session,
        String command,
        SuggestionBox.Result parsed,
        Suggestions suggestions
    ) {
        var result = new LinkedHashMap<String, Object>();
        var all = suggestions.getList();
        if (all.isEmpty()) {
            explain(session, command, parsed, result);
            return result;
        }
        // The part of the command in whose place a suggestion goes.
        String begun = suggestions.getRange().get(command);
        if (!begun.isEmpty())
            result.put("replaces", begun);
        // Those that begin with it come first, as in the game.
        String start = begun.toLowerCase(Locale.ROOT);
        var sorted = Stream
            .concat(
                all.stream().filter(suggestion -> begins(suggestion, start)),
                all.stream().filter(suggestion -> !begins(suggestion, start))
            )
            .limit(MOST_SUGGESTIONS)
            .toList();
        result.put("suggestions", sorted.stream().map(Suggestion::getText).toList());
        var tooltips = new LinkedHashMap<String, String>();
        for (var suggestion : sorted)
            if (suggestion.getTooltip() != null)
                tooltips.put(suggestion.getText(), suggestion.getTooltip().getString());
        if (!tooltips.isEmpty())
            result.put("tooltips", tooltips);
        if (all.size() > sorted.size())
            result.put("more", all.size() - sorted.size());
        return result;
    }

    private static boolean begins(Suggestion suggestion, String start) {
        return suggestion.getText().startsWith(start)
            || suggestion.getText().startsWith("minecraft:" + start);
    }

    /** Without a suggestion: what the command may go on with, or where it stops being one. As in the game's chat. */
    private static void explain(
        Session session,
        String command,
        SuggestionBox.Result parsed,
        Map<String, Object> result
    ) {
        result.put("suggestions", List.of());
        var parse = parsed.parseResults();
        var wrong = new ArrayList<String>();
        boolean unknownWord = false;
        for (var error : parse.getExceptions().values()) {
            if (error.getType() == CommandSyntaxException.BUILT_IN_EXCEPTIONS.literalIncorrect())
                unknownWord = true;
            else
                wrong.add(error.getMessage());
        }
        if (unknownWord)
            wrong.add(
                CommandSyntaxException.BUILT_IN_EXCEPTIONS.dispatcherUnknownArgument()
                    .createWithContext(parse.getReader())
                    .getMessage()
            );
        if (wrong.isEmpty()) {
            var connection = session.mc.getConnection();
            var usage = connection
                .commandSuggestions()
                .getSmartUsage(
                    parse.getContext().findSuggestionContext(command.length()).parent,
                    connection.getSuggestionsProvider()
                )
                .entrySet()
                .stream()
                .filter(entry -> !(entry.getKey() instanceof LiteralCommandNode))
                .map(Map.Entry::getValue)
                .toList();
            if (!usage.isEmpty())
                result.put("usage", usage);
            else if (parse.getReader().canRead())
                wrong.add(Commands.getParseException(parse).getMessage());
        }
        if (!wrong.isEmpty())
            result.put("wrong", wrong);
        else if (
            !parse.getReader().canRead() && parse.getContext().getLastChild().getCommand() != null
        )
            result.put("runs", true);
    }
}
