package gameplay;

import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;

/**
 * Controls ONE player's turn on ONE question: it knows the current
 * QuizState and how much answer time is left.
 *
 * It does no printing and no input reading, so it can be tested on its own.
 * The countdown starts the moment the object is created.
 *
 * Methods are synchronized because the countdown thread and the main
 * thread will both use the same QuizControl object.
 */
public class QuizControl {

    private final LongSupplier clock;      // returns a time in nanoseconds
    private final long timeLimitNanos;

    private QuizState state;
    private long deadlineNanos;            // meaningful only while RUNNING
    private long frozenRemainingNanos;     // meaningful only while not RUNNING

    // Normal constructor: used by the game, real clock, limit in seconds
    public QuizControl(int timeLimitSeconds) {
        this(TimeUnit.SECONDS.toMillis(timeLimitSeconds), System::nanoTime);
    }

    // Test constructor: lets tests supply a fake clock
    public QuizControl(long timeLimitMillis, LongSupplier clock) {

        if (timeLimitMillis <= 0) {
            throw new IllegalArgumentException(
                "Time limit must be greater than zero.");
        }

        if (clock == null) {
            throw new IllegalArgumentException("Clock cannot be null.");
        }

        this.clock = clock;
        this.timeLimitNanos = TimeUnit.MILLISECONDS.toNanos(timeLimitMillis);
        this.state = QuizState.RUNNING;
        this.deadlineNanos = clock.getAsLong() + timeLimitNanos;
        this.frozenRemainingNanos = timeLimitNanos;
    }

    // ---------- state queries ----------

    public synchronized QuizState getState() {
        return state;
    }

    // Time left in milliseconds. Never negative. Frozen while paused.
    public synchronized long getRemainingMillis() {
        return TimeUnit.NANOSECONDS.toMillis(remainingNanos());
    }

    // Time left in whole seconds, rounded UP (10 at the start, 0 only at the end)
    public synchronized long getRemainingSeconds() {
        return (getRemainingMillis() + 999) / 1000;
    }

    // True only if the countdown is running and has reached zero
    public synchronized boolean isTimeUp() {
        return state == QuizState.RUNNING && remainingNanos() == 0;
    }

    // ---------- actions ----------

    public synchronized void pause() throws InvalidGameplayActionException {

        if (!state.canMoveTo(QuizState.PAUSED)) {
            throw new InvalidGameplayActionException(
                state == QuizState.PAUSED
                    ? "Cannot pause: the quiz is already paused."
                    : "Cannot pause: the quiz has already ended.");
        }

        long left = remainingNanos();

        if (left == 0) {
            throw new InvalidGameplayActionException(
                "Cannot pause: time is already up.");
        }

        frozenRemainingNanos = left;   // remember the time left
        state = QuizState.PAUSED;
        notifyAll();                   // wake threads waiting for a change
    }

    public synchronized void resume() throws InvalidGameplayActionException {

        if (!state.canMoveTo(QuizState.RUNNING)) {
            throw new InvalidGameplayActionException(
                state == QuizState.RUNNING
                    ? "Cannot resume: the quiz is not paused."
                    : "Cannot resume: the quiz has already ended.");
        }

        // Continue from the saved remaining time, NOT from the full limit
        deadlineNanos = clock.getAsLong() + frozenRemainingNanos;
        state = QuizState.RUNNING;
        notifyAll();                   // wake threads waiting for a change
    }

    // Ends this player's quiz for good. Allowed from RUNNING and PAUSED.
    public synchronized void quit() throws InvalidGameplayActionException {

        if (!state.canMoveTo(QuizState.QUIT)) {
            throw new InvalidGameplayActionException(
                "Cannot quit: the quiz has already ended.");
        }

        frozenRemainingNanos = remainingNanos();   // read BEFORE changing state
        state = QuizState.QUIT;
        notifyAll();                   // wake threads waiting for a change
    }

    // Call before accepting an answer; throws if answers are not allowed now
    public synchronized void checkCanAnswer()
            throws InvalidGameplayActionException {

        if (state.canAnswer()) {
            return;
        }

        throw new InvalidGameplayActionException(
            state == QuizState.PAUSED
                ? "Cannot answer while the quiz is paused. Type R to resume."
                : "Cannot answer: the quiz has already ended.");
    }

    // ---------- waiting (used by the countdown display thread) ----------

    /**
     * Blocks the calling thread while the state is still 'expected'.
     * Returns when the state changes, when maxMillis have passed
     * (0 means wait without a time limit), or on a spurious wake-up,
     * so callers must re-check the state in a loop.
     * Returns immediately if the state is already different.
     * Throws InterruptedException if the thread is interrupted.
     */
    public synchronized void awaitStateChange(QuizState expected,
                                              long maxMillis)
            throws InterruptedException {

        if (state != expected) {
            return;               // already changed: nothing to wait for
        }

        wait(maxMillis);          // releases the lock while waiting
    }

    // ---------- helper ----------

    // Remaining time in nanoseconds (call only from synchronized methods)
    private long remainingNanos() {

        if (state != QuizState.RUNNING) {
            return frozenRemainingNanos;
        }

        long left = deadlineNanos - clock.getAsLong();

        return left < 0 ? 0 : left;
    }
}
