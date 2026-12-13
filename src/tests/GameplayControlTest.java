package tests;

import gameplay.InvalidGameplayActionException;
import gameplay.QuizControl;
import gameplay.QuizState;

import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Console tests for the gameplay-controls module.
 * Run from the project root (see README of this step).
 * This file grows with each implementation step.
 */
public class GameplayControlTest {

    private static int passed = 0;
    private static int failed = 0;

    private static void check(String name, boolean condition) {
        if (condition) {
            passed++;
            System.out.println("PASS: " + name);
        } else {
            failed++;
            System.out.println("FAIL: " + name);
        }
    }

    public static void main(String[] args) {

        testStateTransitions();
        testHelperMethods();
        testException();

        // Step 2: pause / resume / remaining time
        testControlInitialState();
        testPauseFreezesTime();
        testResumeKeepsRemainingTime();
        testMultiplePauseResumeCycles();
        testInvalidPauseAndResume();
        testAnswerBlocking();
        testTimeUpEdgeCases();
        testSecondsRounding();
        testConstructorValidation();
        testRealClockSmoke();
        testConcurrentAccess();
        testAwaitStateChange();

        // Step 4: quit
        testQuit();

        System.out.println("\nPassed: " + passed + "  Failed: " + failed);

        if (failed > 0) {
            System.exit(1);
        }
    }

    private static void testStateTransitions() {

        // Legal transitions
        check("RUNNING -> PAUSED",
              QuizState.RUNNING.canMoveTo(QuizState.PAUSED));
        check("RUNNING -> COMPLETED",
              QuizState.RUNNING.canMoveTo(QuizState.COMPLETED));
        check("RUNNING -> QUIT",
              QuizState.RUNNING.canMoveTo(QuizState.QUIT));
        check("PAUSED -> RUNNING",
              QuizState.PAUSED.canMoveTo(QuizState.RUNNING));
        check("PAUSED -> QUIT",
              QuizState.PAUSED.canMoveTo(QuizState.QUIT));

        // Illegal transitions
        check("RUNNING -> RUNNING is illegal",
              !QuizState.RUNNING.canMoveTo(QuizState.RUNNING));
        check("PAUSED -> PAUSED is illegal (already paused)",
              !QuizState.PAUSED.canMoveTo(QuizState.PAUSED));
        check("PAUSED -> COMPLETED is illegal",
              !QuizState.PAUSED.canMoveTo(QuizState.COMPLETED));
        check("COMPLETED -> RUNNING is illegal (cannot resume)",
              !QuizState.COMPLETED.canMoveTo(QuizState.RUNNING));
        check("COMPLETED -> QUIT is illegal",
              !QuizState.COMPLETED.canMoveTo(QuizState.QUIT));
        check("QUIT -> RUNNING is illegal",
              !QuizState.QUIT.canMoveTo(QuizState.RUNNING));
        check("QUIT -> PAUSED is illegal",
              !QuizState.QUIT.canMoveTo(QuizState.PAUSED));
        check("null target is illegal",
              !QuizState.RUNNING.canMoveTo(null));

        // Every state: nothing leaves a finished state
        boolean finishedStatesAreFinal = true;
        for (QuizState from : QuizState.values()) {
            if (from.isFinished()) {
                for (QuizState to : QuizState.values()) {
                    if (from.canMoveTo(to)) {
                        finishedStatesAreFinal = false;
                    }
                }
            }
        }
        check("no transition leaves COMPLETED or QUIT",
              finishedStatesAreFinal);
    }

    private static void testHelperMethods() {

        check("only RUNNING can answer",
              QuizState.RUNNING.canAnswer()
              && !QuizState.PAUSED.canAnswer()
              && !QuizState.COMPLETED.canAnswer()
              && !QuizState.QUIT.canAnswer());

        check("COMPLETED and QUIT are finished",
              QuizState.COMPLETED.isFinished()
              && QuizState.QUIT.isFinished());

        check("RUNNING and PAUSED are not finished",
              !QuizState.RUNNING.isFinished()
              && !QuizState.PAUSED.isFinished());
    }

    private static void testException() {

        try {
            throw new InvalidGameplayActionException(
                "Cannot pause: quiz is already paused.");
        } catch (InvalidGameplayActionException e) {
            check("exception carries its message",
                  "Cannot pause: quiz is already paused."
                      .equals(e.getMessage()));
        }

        check("exception is a checked exception",
              Exception.class.isAssignableFrom(
                  InvalidGameplayActionException.class)
              && !RuntimeException.class.isAssignableFrom(
                  InvalidGameplayActionException.class));
    }

    // ================= Step 2 tests: QuizControl =================

    // Fake clock: time only moves when the test says so
    private static class FakeClock implements java.util.function.LongSupplier {
        private final AtomicLong nanos = new AtomicLong(1_000_000_000L);

        public long getAsLong() {
            return nanos.get();
        }

        void advanceMillis(long ms) {
            nanos.addAndGet(TimeUnit.MILLISECONDS.toNanos(ms));
        }
    }

    // Runs an action that must throw InvalidGameplayActionException
    private interface Action {
        void run() throws InvalidGameplayActionException;
    }

    private static String messageOfFailure(Action action) {
        try {
            action.run();
            return null;                       // did not throw
        } catch (InvalidGameplayActionException e) {
            return e.getMessage();
        }
    }

    private static void testControlInitialState() {
        FakeClock clock = new FakeClock();
        QuizControl control = new QuizControl(10_000, clock);

        check("new control starts RUNNING",
              control.getState() == QuizState.RUNNING);
        check("new control has full time (10000 ms)",
              control.getRemainingMillis() == 10_000);

        clock.advanceMillis(4_000);
        check("after 4 s running, 6000 ms remain",
              control.getRemainingMillis() == 6_000);
    }

    private static void testPauseFreezesTime() {
        FakeClock clock = new FakeClock();
        QuizControl control = new QuizControl(10_000, clock);

        clock.advanceMillis(4_000);
        String error = messageOfFailure(control::pause);

        check("pause during running quiz succeeds", error == null);
        check("state is PAUSED after pause",
              control.getState() == QuizState.PAUSED);
        check("remaining time is 6000 ms right after pause",
              control.getRemainingMillis() == 6_000);

        clock.advanceMillis(60_000);           // a whole minute passes
        check("timer does NOT run while paused (still 6000 ms)",
              control.getRemainingMillis() == 6_000);
        check("paused quiz is never 'time up'", !control.isTimeUp());
    }

    private static void testResumeKeepsRemainingTime() {
        FakeClock clock = new FakeClock();
        QuizControl control = new QuizControl(10_000, clock);

        clock.advanceMillis(4_000);
        messageOfFailure(control::pause);
        clock.advanceMillis(30_000);
        String error = messageOfFailure(control::resume);

        check("resume after pause succeeds", error == null);
        check("state is RUNNING after resume",
              control.getState() == QuizState.RUNNING);
        check("after resume, 6000 ms remain (NOT 10000)",
              control.getRemainingMillis() == 6_000);

        clock.advanceMillis(2_000);
        check("2 s after resume, 4000 ms remain",
              control.getRemainingMillis() == 4_000);
    }

    private static void testMultiplePauseResumeCycles() {
        FakeClock clock = new FakeClock();
        QuizControl control = new QuizControl(10_000, clock);

        clock.advanceMillis(3_000);                  // used 3 s
        messageOfFailure(control::pause);
        clock.advanceMillis(50_000);
        messageOfFailure(control::resume);

        clock.advanceMillis(3_000);                  // used 6 s
        messageOfFailure(control::pause);
        messageOfFailure(control::resume);           // instant resume

        check("after two cycles and 6 s of running, 4000 ms remain",
              control.getRemainingMillis() == 4_000);

        clock.advanceMillis(4_000);                  // used 10 s
        check("total running time of 10 s means time is up",
              control.isTimeUp() && control.getRemainingMillis() == 0);

        // Pause immediately after resume must not lose or gain time
        FakeClock clock2 = new FakeClock();
        QuizControl control2 = new QuizControl(10_000, clock2);
        for (int i = 0; i < 100; i++) {
            messageOfFailure(control2::pause);
            messageOfFailure(control2::resume);
        }
        check("100 instant pause/resume cycles change nothing",
              control2.getRemainingMillis() == 10_000);
    }

    private static void testInvalidPauseAndResume() {
        FakeClock clock = new FakeClock();
        QuizControl control = new QuizControl(10_000, clock);

        String resumeWhileRunning = messageOfFailure(control::resume);
        check("resume while running is rejected",
              "Cannot resume: the quiz is not paused."
                  .equals(resumeWhileRunning));
        check("failed resume leaves state RUNNING",
              control.getState() == QuizState.RUNNING);

        messageOfFailure(control::pause);
        clock.advanceMillis(1_000);
        String pauseTwice = messageOfFailure(control::pause);

        check("pause while already paused is rejected",
              "Cannot pause: the quiz is already paused."
                  .equals(pauseTwice));
        check("failed double pause leaves state PAUSED",
              control.getState() == QuizState.PAUSED);
        check("failed double pause does not change remaining time",
              control.getRemainingMillis() == 10_000);
    }

    private static void testAnswerBlocking() {
        FakeClock clock = new FakeClock();
        QuizControl control = new QuizControl(10_000, clock);

        check("answer allowed while running",
              messageOfFailure(control::checkCanAnswer) == null);

        messageOfFailure(control::pause);
        String blocked = messageOfFailure(control::checkCanAnswer);
        check("answer blocked while paused",
              blocked != null && blocked.contains("paused"));

        messageOfFailure(control::resume);
        check("answer allowed again after resume",
              messageOfFailure(control::checkCanAnswer) == null);
    }

    private static void testTimeUpEdgeCases() {
        FakeClock clock = new FakeClock();
        QuizControl control = new QuizControl(10_000, clock);

        clock.advanceMillis(9_999);
        check("1 ms before the deadline is not time up", !control.isTimeUp());

        clock.advanceMillis(1);
        check("exactly at the deadline is time up", control.isTimeUp());

        clock.advanceMillis(5_000);
        check("remaining time never goes negative",
              control.getRemainingMillis() == 0);

        String error = messageOfFailure(control::pause);
        check("cannot pause after time is up",
              "Cannot pause: time is already up.".equals(error));
        check("state still RUNNING after rejected pause",
              control.getState() == QuizState.RUNNING);
    }

    private static void testSecondsRounding() {
        FakeClock clock = new FakeClock();
        QuizControl control = new QuizControl(10_000, clock);

        check("start shows 10 seconds", control.getRemainingSeconds() == 10);

        clock.advanceMillis(4_200);                  // 5800 ms left
        check("5800 ms rounds UP to 6 seconds",
              control.getRemainingSeconds() == 6);

        clock.advanceMillis(5_799);                  // 1 ms left
        check("1 ms left still shows 1 second",
              control.getRemainingSeconds() == 1);

        clock.advanceMillis(1);
        check("0 ms left shows 0 seconds",
              control.getRemainingSeconds() == 0);
    }

    private static void testConstructorValidation() {
        boolean zeroRejected = false;
        boolean negativeRejected = false;
        boolean nullClockRejected = false;

        try { new QuizControl(0, new FakeClock()); }
        catch (IllegalArgumentException e) { zeroRejected = true; }

        try { new QuizControl(-5, new FakeClock()); }
        catch (IllegalArgumentException e) { negativeRejected = true; }

        try { new QuizControl(1000, null); }
        catch (IllegalArgumentException e) { nullClockRejected = true; }

        check("zero time limit rejected", zeroRejected);
        check("negative time limit rejected", negativeRejected);
        check("null clock rejected", nullClockRejected);
    }

    // Uses the real clock to prove the production constructor works
    private static void testRealClockSmoke() {
        QuizControl control = new QuizControl(2);   // 2 seconds

        check("real-clock control starts with about 2 s",
              control.getRemainingMillis() > 1_800
              && control.getRemainingMillis() <= 2_000);

        messageOfFailure(control::pause);
        long frozen = control.getRemainingMillis();

        try { Thread.sleep(300); } catch (InterruptedException e) { }

        check("real clock: time frozen during a 300 ms pause",
              control.getRemainingMillis() == frozen);

        messageOfFailure(control::resume);

        try { Thread.sleep(300); } catch (InterruptedException e) { }

        check("real clock: time runs again after resume",
              control.getRemainingMillis() < frozen);
    }

    // One thread reads the time while another pauses/resumes
    private static void testConcurrentAccess() {
        QuizControl control = new QuizControl(60);
        AtomicReference<Throwable> problem = new AtomicReference<>();
        AtomicLong lastSeen = new AtomicLong(Long.MAX_VALUE);

        Thread reader = new Thread(() -> {
            try {
                for (int i = 0; i < 200_000; i++) {
                    long now = control.getRemainingMillis();
                    if (now > lastSeen.get()) {
                        problem.set(new IllegalStateException(
                            "time went UP: " + lastSeen.get() + " -> " + now));
                        return;
                    }
                    lastSeen.set(now);
                }
            } catch (Throwable t) {
                problem.set(t);
            }
        });

        reader.start();

        try {
            for (int i = 0; i < 20_000; i++) {
                control.pause();
                control.resume();
            }
            reader.join();
        } catch (Exception e) {
            problem.set(e);
        }

        check("concurrent pause/resume + reads: no errors, time never "
              + "increases", problem.get() == null);
    }

    // awaitStateChange: the helper the countdown thread sleeps on
    private static void testAwaitStateChange() {
        QuizControl control = new QuizControl(60);

        // 1. Returns at once if the state is not the expected one
        long t0 = System.nanoTime();
        try {
            control.awaitStateChange(QuizState.PAUSED, 0);   // 0 = forever!
        } catch (InterruptedException e) { }
        check("await: returns immediately when state already differs",
              TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - t0) < 200);

        // 2. A timed wait ends by itself when nothing changes
        t0 = System.nanoTime();
        try {
            control.awaitStateChange(QuizState.RUNNING, 300);
        } catch (InterruptedException e) { }
        long waited = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - t0);
        check("await: timed wait lasts about 300 ms (" + waited + ")",
              waited >= 250 && waited < 1_000);

        // 3. pause() wakes a thread that waits "forever"
        AtomicLong wokeAfter = new AtomicLong(-1);
        long start = System.nanoTime();
        Thread waiter = new Thread(() -> {
            try {
                control.awaitStateChange(QuizState.RUNNING, 0);
                wokeAfter.set(TimeUnit.NANOSECONDS.toMillis(
                    System.nanoTime() - start));
            } catch (InterruptedException e) { }
        });
        waiter.start();

        try {
            Thread.sleep(300);
            control.pause();
            waiter.join(2_000);
        } catch (Exception e) { }

        check("await: pause() wakes a waiting thread (" + wokeAfter.get()
              + " ms)", wokeAfter.get() >= 250 && wokeAfter.get() < 1_500);

        // 4. resume() wakes a thread waiting for PAUSED to end
        AtomicLong wokeAfter2 = new AtomicLong(-1);
        long start2 = System.nanoTime();
        Thread waiter2 = new Thread(() -> {
            try {
                control.awaitStateChange(QuizState.PAUSED, 0);
                wokeAfter2.set(TimeUnit.NANOSECONDS.toMillis(
                    System.nanoTime() - start2));
            } catch (InterruptedException e) { }
        });
        waiter2.start();

        try {
            Thread.sleep(300);
            control.resume();
            waiter2.join(2_000);
        } catch (Exception e) { }

        check("await: resume() wakes a waiting thread (" + wokeAfter2.get()
              + " ms)", wokeAfter2.get() >= 250 && wokeAfter2.get() < 1_500);

        // 5. interrupt ends a waiting thread
        AtomicReference<Boolean> interrupted = new AtomicReference<>(false);
        Thread waiter3 = new Thread(() -> {
            try {
                control.awaitStateChange(QuizState.RUNNING, 0);
            } catch (InterruptedException e) {
                interrupted.set(true);
            }
        });
        waiter3.start();
        try {
            Thread.sleep(200);
            waiter3.interrupt();
            waiter3.join(2_000);
        } catch (InterruptedException e) { }

        check("await: interrupt ends a waiting thread",
              interrupted.get() && !waiter3.isAlive());
    }

    // ================= Step 4 tests: quit =================

    private static void testQuit() {

        // Quit while running: state QUIT, remaining time frozen
        FakeClock clock = new FakeClock();
        QuizControl control = new QuizControl(10_000, clock);
        clock.advanceMillis(4_000);

        check("quit while running succeeds",
              messageOfFailure(control::quit) == null);
        check("state is QUIT after quit",
              control.getState() == QuizState.QUIT);
        check("remaining time frozen at 6000 ms when quitting",
              control.getRemainingMillis() == 6_000);

        clock.advanceMillis(60_000);
        check("timer does not run after quit",
              control.getRemainingMillis() == 6_000);
        check("quit quiz is never 'time up'", !control.isTimeUp());

        // Nothing is allowed after quit
        String answerMsg = messageOfFailure(control::checkCanAnswer);
        check("cannot answer after quit",
              answerMsg != null && answerMsg.contains("ended"));
        check("cannot pause after quit",
              "Cannot pause: the quiz has already ended."
                  .equals(messageOfFailure(control::pause)));
        check("cannot resume after quit",
              "Cannot resume: the quiz has already ended."
                  .equals(messageOfFailure(control::resume)));
        check("cannot quit twice",
              "Cannot quit: the quiz has already ended."
                  .equals(messageOfFailure(control::quit)));
        check("state stays QUIT after rejected actions",
              control.getState() == QuizState.QUIT);

        // Quit while paused
        FakeClock clock2 = new FakeClock();
        QuizControl paused = new QuizControl(10_000, clock2);
        clock2.advanceMillis(2_500);
        messageOfFailure(paused::pause);
        clock2.advanceMillis(30_000);

        check("quit while paused succeeds",
              messageOfFailure(paused::quit) == null);
        check("state is QUIT after quitting from PAUSED",
              paused.getState() == QuizState.QUIT);
        check("remaining time kept (7500 ms) when quitting from PAUSED",
              paused.getRemainingMillis() == 7_500);

        // Quit after time is up is still allowed (turn is simply over)
        FakeClock clock3 = new FakeClock();
        QuizControl late = new QuizControl(1_000, clock3);
        clock3.advanceMillis(5_000);
        check("quit after time is up succeeds",
              messageOfFailure(late::quit) == null
              && late.getState() == QuizState.QUIT
              && late.getRemainingMillis() == 0);

        // quit() wakes a thread that is waiting for the state to change
        QuizControl waitControl = new QuizControl(60);
        AtomicLong wokeAfter = new AtomicLong(-1);
        long start = System.nanoTime();
        Thread waiter = new Thread(() -> {
            try {
                waitControl.awaitStateChange(QuizState.RUNNING, 0);
                wokeAfter.set(TimeUnit.NANOSECONDS.toMillis(
                    System.nanoTime() - start));
            } catch (InterruptedException e) { }
        });
        waiter.start();
        try {
            Thread.sleep(300);
            waitControl.quit();
            waiter.join(2_000);
        } catch (Exception e) { }

        check("quit() wakes a waiting thread (" + wokeAfter.get() + " ms)",
              wokeAfter.get() >= 250 && wokeAfter.get() < 1_500);
    }
}