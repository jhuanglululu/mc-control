package mccontrol;

/** A request that can't be done. The message goes to an agent, so it says what to do instead. */
final class Problem extends RuntimeException {
    Problem(String message) {
        super(message);
    }

    static void unless(boolean ok, String message) {
        if (!ok)
            throw new Problem(message);
    }
}
