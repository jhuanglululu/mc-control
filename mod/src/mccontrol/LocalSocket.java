package mccontrol;

import com.google.gson.Gson;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.net.StandardProtocolFamily;
import java.net.UnixDomainSocketAddress;
import java.nio.channels.Channels;
import java.nio.channels.FileChannel;
import java.nio.channels.ServerSocketChannel;
import java.nio.channels.SocketChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.slf4j.LoggerFactory;

/** Takes requests from programs of the same user, through a socket in a folder that only this user can open. */
final class LocalSocket {
    private static final Gson JSON = new Gson();
    private static final int MOST_BYTES = 65536;
    private static final int MOST_SECONDS = 600;
    private final Path path;
    private final Operations operations;
    private volatile ServerSocketChannel listener;

    LocalSocket(Path path, Operations operations) {
        this.path = path;
        this.operations = operations;
    }

    void listen() {
        var log = LoggerFactory.getLogger("mc-control");
        try {
            var folder = path.getParent();
            var privateMode = PosixFilePermissions.fromString("rwx------");
            Files.createDirectories(folder, PosixFilePermissions.asFileAttribute(privateMode));
            // The home of the game is a folder of its own, which the starting user made.
            var user = Files.getOwner(Path.of(System.getProperty("user.home")));
            if (
                Files.isSymbolicLink(folder)
                || !Files.getPosixFilePermissions(folder).equals(privateMode)
                || !Files.getOwner(folder).equals(user)
            ) {
                throw new IOException("Expected private directory (0700): " + folder);
            }
            try (
                var lockFile = FileChannel.open(
                    path.resolveSibling(path.getFileName() + ".lock"),
                    StandardOpenOption.CREATE,
                    StandardOpenOption.WRITE
                );
                var lock = lockFile.tryLock();
                var server = ServerSocketChannel.open(StandardProtocolFamily.UNIX)
            ) {
                if (lock == null)
                    throw new IOException("Another game has the socket " + path);
                Files.deleteIfExists(path);
                server.bind(UnixDomainSocketAddress.of(path));
                listener = server;
                log.info("Listening on {}", path);
                try {
                    while (server.isOpen()) {
                        var socket = server.accept();
                        Thread.startVirtualThread(() -> serve(socket));
                    }
                } finally {
                    Files.deleteIfExists(path);
                }
            }
        } catch (IOException e) {
            if (listener == null || listener.isOpen())
                log.warn("mc-control can't be reached", e);
        }
    }

    void stop() {
        try {
            if (listener != null)
                listener.close();
        } catch (IOException ignored) {}
    }

    // A request is one bounded JSON document followed by EOF, and so is the reply. Only the game's thread touches
    // the game.
    private void serve(SocketChannel socket) {
        var reply = new CompletableFuture<Object>();
        // A caller that sends nothing doesn't keep its thread.
        var timer = Thread.startVirtualThread(() -> {
            try {
                Thread.sleep((MOST_SECONDS + 5) * 1000L);
                socket.close();
            } catch (InterruptedException | IOException ignored) {}
        });
        try (socket) {
            Object result;
            try {
                byte[] bytes = Channels.newInputStream(socket).readNBytes(MOST_BYTES + 1);
                Problem.unless(
                    bytes.length <= MOST_BYTES,
                    "A request has at most " + MOST_BYTES + " bytes."
                );
                var request = JsonParser.parseString(new String(bytes, StandardCharsets.UTF_8))
                    .getAsJsonObject();
                int seconds = Math.clamp(request.get("timeout").getAsInt(), 1, MOST_SECONDS);
                operations.request(request, reply);
                try {
                    result = reply.get(seconds, TimeUnit.SECONDS);
                } catch (TimeoutException e) {
                    // Asked first, as this ends the waiting.
                    String delay = operations.delay(request);
                    reply.completeExceptionally(e);
                    throw new Problem(explain(e) + delay);
                }
                if (result == null)
                    result = Map.of("ok", true);
            } catch (Exception e) {
                result = Map.of("error", explain(e));
            }
            Channels.newOutputStream(socket)
                .write(JSON.toJson(result).getBytes(StandardCharsets.UTF_8));
        } catch (IOException ignored) {
            // The caller may have gone away. What it began has an end of its own.
        } finally {
            timer.interrupt();
        }
    }

    static String explain(Throwable error) {
        while (
            (error instanceof CompletionException || error instanceof ExecutionException)
            && error.getCause() != null
        )
            error = error.getCause();
        return switch (error) {
            case Problem problem -> problem.getMessage();
            case TimeoutException _ ->
                "The game didn't finish this in time. See `mcc state` for where it is.";
            default -> error.toString();
        };
    }
}
