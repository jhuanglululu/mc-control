package mccontrol;

import io.netty.channel.ChannelDuplexHandler;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelOption;
import io.netty.channel.ChannelPipeline;
import io.netty.channel.ChannelPromise;
import io.netty.channel.socket.ChannelInputShutdownEvent;
import io.netty.util.ReferenceCountUtil;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.TimeUnit;

/**
 * Makes the server of an account feel far away, to try how it plays for somebody there. It holds the bytes of its
 * connection for a while, next to the socket: so all packets are late in the same way and in their order, whatever they
 * are, and the rest of the game knows nothing of it. All here runs on the thread of the connection.
 */
public final class Lag extends ChannelDuplexHandler {
    private static final int MOST_MILLIS = 5000;

    private record Held(long due, Runnable step) {}

    /** One direction. What comes later waits for what came before, also after the delay was changed. */
    private final class Line {
        private final Deque<Held> held = new ArrayDeque<>();
        private boolean waits;

        void pass(ChannelHandlerContext context, Runnable step) {
            long delay = TimeUnit.MILLISECONDS.toNanos(session.lag) / 2;
            if (delay == 0 && held.isEmpty()) {
                step.run();
                return;
            }
            held.add(new Held(System.nanoTime() + delay, step));
            await(context);
        }

        private void await(ChannelHandlerContext context) {
            if (waits || held.isEmpty())
                return;
            waits = true;
            context.executor().schedule(
                () -> {
                    waits = false;
                    while (!held.isEmpty() && held.peek().due - System.nanoTime() <= 0)
                        held.poll().step.run();
                    await(context);
                },
                held.peek().due - System.nanoTime(),
                TimeUnit.NANOSECONDS
            );
        }

        void passAll() {
            while (!held.isEmpty())
                held.poll().step.run();
        }
    }

    private final Session session;
    private final Line in = new Line();
    private final Line out = new Line();
    /** Whether the server has closed the connection. */
    private boolean ended;

    private Lag(Session session) {
        this.session = session;
    }

    static void addTo(Operations operations) {
        operations.add("lag", (session, arguments) -> {
            int millis = arguments.get("ms").getAsInt();
            Problem.unless(
                millis >= 0 && millis <= MOST_MILLIS,
                "Use 0 to " + MOST_MILLIS + " ms. 0 ends the delay."
            );
            session.setLag(millis);
            return null;
        });
    }

    /** Every connection of an account has one, as the delay may begin at any time and goes with it to other servers. */
    public static void addTo(ChannelPipeline pipeline, Seat seat) {
        // Before the part that finds packets in the bytes.
        if (seat != null && seat.session != null && pipeline.get("splitter") != null)
            pipeline.addBefore("splitter", "mccontrol_lag", new Lag(seat.session));
    }

    @Override
    public void handlerAdded(ChannelHandlerContext context) {
        // Else the socket closes with the server's, and what it said last, such as why, would come too late.
        context.channel().config().setOption(ChannelOption.ALLOW_HALF_CLOSURE, true);
    }

    @Override
    public void channelRead(ChannelHandlerContext context, Object bytes) {
        in.pass(context, () -> {
            if (context.channel().isOpen())
                context.fireChannelRead(bytes);
            else
                ReferenceCountUtil.release(bytes);
        });
    }

    @Override
    public void channelReadComplete(ChannelHandlerContext context) {
        in.pass(context, context::fireChannelReadComplete);
    }

    @Override
    public void write(ChannelHandlerContext context, Object bytes, ChannelPromise promise) {
        out
            .pass(
                context,
                () -> {
                    if (ended) {
                        // To write to a closed socket would end the connection before the last packets are read.
                        ReferenceCountUtil.release(bytes);
                        promise.trySuccess();
                    } else {
                        context.write(bytes, promise);
                    }
                }
            );
    }

    @Override
    public void flush(ChannelHandlerContext context) {
        out.pass(context, context::flush);
    }

    /** The server has closed the connection, which the game hears after all that came before. */
    @Override
    public void userEventTriggered(ChannelHandlerContext context, Object event) {
        if (event instanceof ChannelInputShutdownEvent) {
            ended = true;
            in.pass(context, context::close);
        } else {
            context.fireUserEventTriggered(event);
        }
    }

    /** The game leaves, and its thread waits for this. What it did before still goes to the server. */
    @Override
    public void close(ChannelHandlerContext context, ChannelPromise promise) {
        out.passAll();
        context.close(promise);
    }

    /** After an error the connection closes at once. What came before it may say why. */
    @Override
    public void exceptionCaught(ChannelHandlerContext context, Throwable cause) {
        in.passAll();
        context.fireExceptionCaught(cause);
    }

    @Override
    public void channelInactive(ChannelHandlerContext context) {
        in.passAll();
        out.passAll();
        context.fireChannelInactive();
    }
}
