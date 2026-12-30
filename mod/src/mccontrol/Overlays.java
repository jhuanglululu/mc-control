package mccontrol;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import mccontrol.mixin.BossBarAccess;
import mccontrol.mixin.BossBarsAccess;
import mccontrol.mixin.HudAccess;
import mccontrol.mixin.PlayerListAccess;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.numbers.StyledFormat;
import net.minecraft.util.StringDecomposer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.scores.DisplaySlot;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.PlayerScoreEntry;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.ScoreHolder;
import net.minecraft.world.scores.criteria.ObjectiveCriteria.RenderType;

/** What a server writes over the world: the sidebar, the boss bars and the player list, as the game draws them. */
final class Overlays {
    /** The sidebar has room for no more. */
    private static final int MOST_LINES = 15;

    private Overlays() {}

    static void addTo(Operations operations) {
        operations.add("hud", (session, _) -> {
            Problem.unless(isThere(session), session.name + " isn't in a world. See `mcc state`.");
            var player = session.mc.player;
            var result = new LinkedHashMap<String, Object>();
            var sidebar = sidebar(session);
            if (sidebar != null)
                result.put("sidebar", sidebar);
            var bossBars = bossBars(session);
            if (!bossBars.isEmpty())
                result.put("bossbars", bossBars);
            result.put("players", players(session));
            var experience = new LinkedHashMap<String, Object>();
            experience.put("level", player.experienceLevel);
            experience.put("progress", Round.of(player.experienceProgress));
            result.put("experience", experience);
            return result;
        });
    }

    private static boolean isThere(Session session) {
        return session.mc.player != null && session.mc.level != null;
    }

    /** The first text of these that has this one in it, whatever its case, and where it is. Null if there is none. */
    static Map<String, Object> find(Session session, String text) {
        if (!isThere(session))
            return null;
        var texts = new ArrayList<Map<String, Object>>();
        var sidebar = sidebar(session);
        if (sidebar != null) {
            add(texts, "sidebar", sidebar.get("title"));
            for (var line : (List<?>) sidebar.get("lines"))
                add(texts, "sidebar", withScore((Map<?, ?>) line, "text"));
        }
        for (var bar : bossBars(session))
            add(texts, "bossbar", bar.get("name"));
        var players = players(session);
        add(texts, "header", players.get("header"));
        for (var player : (List<?>) players.get("list"))
            add(texts, "players", withScore((Map<?, ?>) player, "name"));
        add(texts, "footer", players.get("footer"));
        String wanted = text.toLowerCase(Locale.ROOT);
        return texts.stream()
            .filter(one -> ((String) one.get("text")).toLowerCase(Locale.ROOT).contains(wanted))
            .findFirst()
            .orElse(null);
    }

    private static void add(List<Map<String, Object>> texts, String where, Object text) {
        if (text != null)
            texts.add(Map.of("where", where, "text", text));
    }

    /** One line to whoever looks at it. */
    private static String withScore(Map<?, ?> line, String key) {
        return line.get(key) + (line.containsKey("score") ? " " + line.get("score") : "");
    }

    /** As drawn: some servers still write colors as codes into the text, which nobody sees. */
    private static String plain(Component text) {
        return StringDecomposer.getPlainText(text);
    }

    private static void putText(Map<String, Object> result, String key, Component text) {
        String plain = text == null ? "" : plain(text);
        if (!plain.isEmpty())
            result.put(key, plain);
    }

    /** Null if there is none. */
    private static Map<String, Object> sidebar(Session session) {
        var scoreboard = session.mc.level.getScoreboard();
        var ownTeam = scoreboard.getPlayersTeam(session.mc.player.getScoreboardName());
        // That of the color of its team goes before the one for all.
        var objective = ownTeam == null
            ? null
            : ownTeam
                .getColor()
                .map(color -> scoreboard.getDisplayObjective(color.displaySlot()))
                .orElse(null);
        if (objective == null)
            objective = scoreboard.getDisplayObjective(DisplaySlot.SIDEBAR);
        if (objective == null)
            return null;
        var format = objective.numberFormatOrDefault(StyledFormat.SIDEBAR_DEFAULT);
        var lines = new ArrayList<Map<String, Object>>();
        scoreboard
            .listPlayerScores(objective)
            .stream()
            .filter(score -> !score.isHidden())
            .sorted(HudAccess.mccontrol$scoreOrder())
            .limit(MOST_LINES)
            .forEach((PlayerScoreEntry score) -> {
                var line = new LinkedHashMap<String, Object>();
                var team = scoreboard.getPlayersTeam(score.owner());
                line.put("text", plain(PlayerTeam.formatNameForTeam(team, score.ownerName())));
                putText(line, "score", score.formatValue(format));
                lines.add(line);
            });
        var result = new LinkedHashMap<String, Object>();
        result.put("title", plain(objective.getDisplayName()));
        result.put("lines", lines);
        return result;
    }

    /** All that the server shows, also if a small window has no room for the last ones. */
    private static List<Map<String, Object>> bossBars(Session session) {
        var result = new ArrayList<Map<String, Object>>();
        for (var bar : ((BossBarsAccess) session.mc.gui.hud.getBossOverlay())
            .mccontrol$bars()
            .values()) {
            var entry = new LinkedHashMap<String, Object>();
            entry.put("name", plain(bar.getName()));
            // The one drawn is still on its way there for a moment.
            entry.put("progress", Round.of(((BossBarAccess) bar).mccontrol$progress()));
            entry.put("color", bar.getColor().getSerializedName());
            entry.put("style", bar.getOverlay().getSerializedName());
            result.add(entry);
        }
        return result;
    }

    /** What is there while Tab is held. */
    private static Map<String, Object> players(Session session) {
        var scoreboard = session.mc.level.getScoreboard();
        var objective = scoreboard.getDisplayObjective(DisplaySlot.LIST);
        var overlay = session.mc.gui.hud.getTabList();
        var access = (PlayerListAccess) overlay;
        var result = new LinkedHashMap<String, Object>();
        putText(result, "header", access.mccontrol$header());
        putText(result, "footer", access.mccontrol$footer());
        var list = new ArrayList<Map<String, Object>>();
        for (var player : access.mccontrol$players()) {
            var entry = new LinkedHashMap<String, Object>();
            entry.put("name", plain(overlay.getNameForDisplay(player)));
            entry.put("ping", player.getLatency());
            entry.put("gamemode", player.getGameMode().getName());
            // The game leaves out those of spectators.
            if (objective != null && player.getGameMode() != GameType.SPECTATOR)
                putText(entry, "score", score(player, objective));
            list.add(entry);
        }
        result.put("list", list);
        return result;
    }

    /** Null if there is none. */
    private static Component score(PlayerInfo player, Objective objective) {
        var score = objective
            .getScoreboard()
            .getPlayerScoreInfo(ScoreHolder.fromGameProfile(player.getProfile()), objective);
        // Drawn as hearts, none is an empty row of them. The number is in halves, as health is.
        if (objective.getRenderType() == RenderType.HEARTS)
            return Component.literal(String.valueOf(score == null ? 0 : score.value()));
        return score == null
            ? null
            : score.formatValue(objective.numberFormatOrDefault(StyledFormat.PLAYER_LIST_DEFAULT));
    }
}
