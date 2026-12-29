package mccontrol;

import java.util.Collection;
import java.util.List;
import java.util.stream.Collectors;
import mccontrol.mixin.DownloadedPackSourceAccess;
import net.minecraft.client.resources.server.DownloadedPackSource;
import net.minecraft.client.resources.server.PackReloadConfig;
import net.minecraft.util.Util;

/**
 * The resource packs of servers. The game shows one set of them to all, so accounts whose servers want different ones
 * can't share a game. Each account has its own downloads and answers its own server, and this loads what they agree on.
 */
public final class Packs {
    /** How long accounts may differ. A server that changes its pack tells its players one after another. */
    private static final int GRACE_MILLIS = 3000;

    /** What the server of one account wants. */
    static final class Wish {
        private List<PackReloadConfig.IdAndPath> packs = List.of();
        /** The part of the game that waits for the packs to load, and tells the server. */
        private PackReloadConfig.Callbacks waiting;
        /** Whether the account's server has said which packs it wants, or that it wants none. */
        private boolean known;
        private long differsSince;
        /** Why the game can't show how this account's world looks, or null. */
        String refused;

        /** Names of the files, which are hashes of what they hold. */
        private List<String> files() {
            return packs.stream().map(pack -> pack.path().getFileName().toString()).toList();
        }
    }

    /** Counts what is laid out with new fonts afterwards. */
    static int reloads;

    /** The game's own source, which loads. */
    private static DownloadedPackSource game;
    private List<String> loaded = List.of();
    private boolean loading;

    Packs(DownloadedPackSource source) {
        game = source;
    }

    public static boolean isOfAccount(DownloadedPackSource source) {
        return game != null && source != game;
    }

    /** An account's own source has what its server wants, and would load it. Returns whether it is one of those. */
    public static boolean wish(DownloadedPackSource source, PackReloadConfig.Callbacks callbacks) {
        if (!isOfAccount(source))
            return false;
        var seat = Seat.of(source);
        // One that has just left gives its packs back.
        if (seat == null)
            return true;
        seat.wish.packs = callbacks.packsToLoad();
        seat.wish.waiting = callbacks;
        seat.wish.known = true;
        seat.wish.refused = null;
        seat.wish.differsSince = 0;
        return true;
    }

    /** Whether what this account's server wants is there. */
    boolean suit(Session session) {
        return !loading
            && session.seat.wish.refused == null
            && session.seat.wish.files().equals(loaded);
    }

    /** Loads or refuses what accounts ask for. */
    void settle(Collection<Session> all) {
        if (loading)
            return;
        var sessions = all.stream().filter(session -> session.seat.isConnected()).toList();
        // One that has just logged in may not have heard of its server's pack yet.
        var wishes = sessions.stream()
            .map(session -> {
                var wish = session.seat.wish;
                wish.known |= session.isInWorld();
                return wish;
            })
            .filter(wish -> wish.known)
            .toList();
        if (wishes.isEmpty())
            return;
        var files = wishes.getFirst().files();
        if (wishes.stream().allMatch(wish -> wish.files().equals(files))) {
            // Also when the one that was in the way has left.
            for (var wish : wishes)
                wish.refused = null;
            if (!files.equals(loaded)) {
                load(wishes);
                return;
            }
        }
        for (var session : sessions) {
            var wish = session.seat.wish;
            if (!wishes.contains(wish) || wish.refused != null)
                continue;
            if (wish.files().equals(loaded)) {
                wish.differsSince = 0;
                if (wish.waiting != null) {
                    var waiting = wish.waiting;
                    wish.waiting = null;
                    waiting.onSuccess();
                }
            } else if (wish.differsSince == 0) {
                wish.differsSince = Util.getMillis();
            } else if (Util.getMillis() - wish.differsSince > GRACE_MILLIS) {
                // With nobody whose packs are there, the first gets its own.
                if (wishes.stream().noneMatch(other -> other.files().equals(loaded))) {
                    load(List.of(wish));
                    return;
                }
                refuse(session, sessions);
            }
        }
    }

    private void refuse(Session session, Collection<Session> sessions) {
        var wish = session.seat.wish;
        var others = sessions.stream()
            .filter(other -> other.seat.wish.files().equals(loaded))
            .map(other -> other.name + " on port " + other.port)
            .collect(Collectors.joining(" and "));
        wish.refused = "A game shows one set of resource packs, and "
            + session.name
            + " on port "
            + session.port
            + " gets another than "
            + others
            + ". For the same server, join all with --pack or all without. Else use another game for "
            + session.name
            + ": `mcc start --game NAME`, and join there.";
        if (wish.waiting != null) {
            var waiting = wish.waiting;
            wish.waiting = null;
            waiting.onFailure(false);
        }
        // One that already plays goes on without pictures.
        if (session.joining != null)
            session.seat.refuse(wish.refused);
    }

    /** Loads what these agree on. */
    private void load(List<Wish> wishes) {
        loading = true;
        ((DownloadedPackSourceAccess) game).mccontrol$startReload(new PackReloadConfig.Callbacks() {
            private List<PackReloadConfig.IdAndPath> packs = wishes.getFirst().packs;

            @Override
            public List<PackReloadConfig.IdAndPath> packsToLoad() {
                return packs;
            }

            @Override
            public void onSuccess() {
                end();
                for (var wish : wishes) {
                    var waiting = wish.waiting;
                    wish.waiting = null;
                    if (waiting != null)
                        waiting.onSuccess();
                }
            }

            /** The game then loads what is left, or nothing if that failed too. */
            @Override
            public void onFailure(boolean ofTheRest) {
                packs = List.of();
                for (var wish : wishes) {
                    if (wish.waiting == null)
                        continue;
                    wish.waiting.onFailure(ofTheRest);
                    if (!ofTheRest)
                        packs = wish.waiting.packsToLoad();
                }
                if (ofTheRest) {
                    end();
                    for (var wish : wishes)
                        wish.waiting = null;
                }
            }

            private void end() {
                for (var wish : wishes)
                    wish.packs = packs;
                loaded = wishes.getFirst().files();
                loading = false;
                reloads++;
            }
        });
    }
}
