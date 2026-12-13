
package ui;

import gameplay.InvalidGameplayActionException;
import gameplay.QuizControl;
import gameplay.QuizState;

import java.util.Scanner;
import java.util.concurrent.BlockingQueue; //Queues the answers to send to the main thread 
import java.util.concurrent.LinkedBlockingQueue; 
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

public class TimeService {

    // Public so QuizEngine can create a QuizControl with the same limit
    public static final int TIME_LIMIT = 10;

    // Thread names (used for debugging and by the thread-cleanup tests)
    public static final String INPUT_THREAD_NAME = "quiz-input-reader";
    public static final String COUNTDOWN_THREAD_NAME = "quiz-countdown";

    private static final BlockingQueue<String> inputQueue =
            new LinkedBlockingQueue<>();

    private static boolean readerStarted = false;

    private static synchronized void startInputReader(Scanner sc) {

        if (readerStarted) {
            return;
        }

        readerStarted = true;

        Thread inputThread = new Thread(() -> {
            while (sc.hasNextLine()) {
                try {
                    inputQueue.put(sc.nextLine());
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
        }, INPUT_THREAD_NAME);

        inputThread.setDaemon(true);
        inputThread.start();
    }

    public static String getAnswerWithTimer(Scanner sc) {

        startInputReader(sc);

        inputQueue.clear();

        AtomicBoolean answered = new AtomicBoolean(false); //we used atomic boolean because two threads are accessing this variable, the main and the timer thread

        Thread timerThread = new Thread(() -> {

            for (int i = TIME_LIMIT; i >= 1; i--) {

                if (answered.get()) {
                    return;
                }

                System.out.println("Time left: " + i + " seconds");

                try {
                    Thread.sleep(1000);
                } catch (InterruptedException e) {
                    return;
                }
            }
        });

        timerThread.start();

        try {

            String answer = inputQueue.poll(
                    TIME_LIMIT, TimeUnit.SECONDS);

            answered.set(true);
            timerThread.interrupt();

            if (answer == null) {
                System.out.println("Time's up!");
                return null;
            }

            return answer;

        } catch (InterruptedException e) {

            answered.set(true);
            timerThread.interrupt();
            Thread.currentThread().interrupt();

            return null;
        }
    }

    // =====================================================================
    // Gameplay controls (pause / resume) - added in Step 3.
    // The old getAnswerWithTimer(Scanner) above is unchanged and still works.
    // =====================================================================

    /** What happened during one call of getTurnInput(). */
    public static class TurnResult {

        public enum Kind { ANSWER, TIMEOUT, HINT, QUIT }

        private final Kind kind;
        private final String text;   // only used for ANSWER

        private TurnResult(Kind kind, String text) {
            this.kind = kind;
            this.text = text;
        }

        public Kind getKind() { return kind; }

        public String getText() { return text; }

        static TurnResult answer(String text) {
            return new TurnResult(Kind.ANSWER, text);
        }

        static TurnResult timeout() { return new TurnResult(Kind.TIMEOUT, null); }

        static TurnResult hint() { return new TurnResult(Kind.HINT, null); }

        static TurnResult quit() { return new TurnResult(Kind.QUIT, null); }
    }

    /**
     * Call ONCE at the start of a player's turn: makes sure the shared
     * input reader is running and throws away any stale typed input.
     */
    public static void startTurn(Scanner sc) {

        startInputReader(sc);

        inputQueue.clear();
    }

    /**
     * Waits for the player's input using the time limit and state kept in
     * 'control'. Handles P (pause) and R (resume) by itself. Returns when:
     *   ANSWER  - the player typed something that is not a command
     *   HINT    - the player typed H (the turn is NOT over; call again)
     *   QUIT    - the player typed Q (control is moved to QUIT)
     *   TIMEOUT - the remaining time reached zero
     * After HINT the caller may call this method again with the SAME control
     * object: the countdown continues from the remaining time.
     * The countdown display thread is always stopped before this returns.
     */
    public static TurnResult getTurnInput(Scanner sc, QuizControl control) {

        startInputReader(sc);

        Thread countdown = new Thread(
                () -> runCountdownDisplay(control), COUNTDOWN_THREAD_NAME);

        countdown.setDaemon(true);
        countdown.start();

        try {

            while (true) {

                // Already quit (e.g. a repeated call): nothing left to wait for
                if (control.getState() == QuizState.QUIT) {
                    return TurnResult.quit();
                }

                String line;

                if (control.getState() == QuizState.PAUSED) {

                    // Timer is stopped: wait as long as needed for a command
                    line = inputQueue.take();

                } else {

                    long remaining = control.getRemainingMillis();

                    if (remaining <= 0) {
                        System.out.println("Time's up!");
                        return TurnResult.timeout();
                    }

                    line = inputQueue.poll(remaining, TimeUnit.MILLISECONDS);

                    if (line == null) {
                        continue;   // loop re-checks the remaining time
                    }
                }

                TurnResult result = handleLine(line, control);

                if (result != null) {
                    return result;
                }
            }

        } catch (InterruptedException e) {

            Thread.currentThread().interrupt();

            return TurnResult.timeout();

        } finally {

            stopCountdown(countdown);
        }
    }

    // Interprets one typed line. Returns null if the turn continues.
    private static TurnResult handleLine(String line, QuizControl control) {

        String text = (line == null) ? "" : line.trim().toUpperCase();

        try {

            switch (text) {

                case "P":
                    control.pause();
                    System.out.println("Quiz paused. Timer stopped at "
                            + control.getRemainingSeconds()
                            + " seconds. Type R to resume.");
                    return null;

                case "R":
                    control.resume();
                    System.out.println("Quiz resumed. "
                            + control.getRemainingSeconds()
                            + " seconds left.");
                    return null;

                case "Q":
                    control.quit();              // state becomes QUIT
                    return TurnResult.quit();

                case "H":
                    if (control.getState() == QuizState.PAUSED) {
                        System.out.println("Cannot use a hint while the "
                                + "quiz is paused. Type R to resume.");
                        return null;
                    }
                    return TurnResult.hint();

                default:
                    control.checkCanAnswer();   // blocked while paused
                    return TurnResult.answer(line);
            }

        } catch (InvalidGameplayActionException e) {

            System.out.println(e.getMessage());

            return null;
        }
    }

    // Prints "Time left: N seconds" once per second while RUNNING.
    // While PAUSED it sleeps until resume. Ends when time is up.
    private static void runCountdownDisplay(QuizControl control) {

        long lastShown = -1;

        try {

            while (!Thread.currentThread().isInterrupted()) {

                QuizState state = control.getState();

                if (state == QuizState.PAUSED) {
                    control.awaitStateChange(QuizState.PAUSED, 0);
                    continue;
                }

                if (state != QuizState.RUNNING || control.isTimeUp()) {
                    return;
                }

                long seconds = control.getRemainingSeconds();

                if (seconds <= 0) {
                    return;
                }

                if (seconds != lastShown) {
                    System.out.println("Time left: " + seconds + " seconds");
                    lastShown = seconds;
                }

                // Sleep until the displayed second changes (or pause happens)
                long untilNextSecond =
                        control.getRemainingMillis() - (seconds - 1) * 1000L;

                control.awaitStateChange(
                        QuizState.RUNNING, Math.max(1, untilNextSecond));
            }

        } catch (InterruptedException e) {
            // We were told to stop: just end the thread
        }
    }

    // Stops the countdown thread and waits until it has really ended
    private static void stopCountdown(Thread countdown) {

        // If the caller was interrupted, its flag is set and join() would
        // throw at once without waiting. Clear it, wait, then restore it.
        boolean callerWasInterrupted = Thread.interrupted();

        countdown.interrupt();

        try {
            countdown.join(2000);
        } catch (InterruptedException e) {
            callerWasInterrupted = true;
        }

        if (callerWasInterrupted) {
            Thread.currentThread().interrupt();
        }
    }
}
