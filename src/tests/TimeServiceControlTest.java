package tests;

import gameplay.QuizControl;
import gameplay.QuizState;
import ui.TimeService;
import ui.TimeService.TurnResult;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.PipedInputStream;
import java.io.PipedOutputStream;
import java.io.PrintStream;
import java.util.Scanner;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/**
 * Tests TimeService pause / resume / timeout / thread cleanup using REAL
 * time (so this test takes about 25 seconds).
 *
 * TimeService starts its shared input-reader thread only once, bound to the
 * first Scanner, so every scenario here uses the same piped Scanner.
 * The main thread plays the role of the player and "types" into the pipe.
 *
 * Run separately from GameplayControlTest:  java -cp out tests.TimeServiceControlTest
 */
public class TimeServiceControlTest {

    private static int passed = 0;
    private static int failed = 0;

    private static PipedOutputStream typed;
    private static Scanner scanner;

    // Everything TimeService prints is copied here so tests can inspect it
    private static final ByteArrayOutputStream captured =
            new ByteArrayOutputStream();

    private static void check(String name, boolean condition) {
        if (condition) {
            passed++;
            System.out.println("PASS: " + name);
        } else {
            failed++;
            System.out.println("FAIL: " + name);
        }
    }

    // ---------- helpers ----------

    // Player types a line and presses Enter
    private static void type(String line) throws IOException {
        typed.write((line + "\n").getBytes());
        typed.flush();   // flush is required, otherwise the reader keeps waiting
    }

    private static void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static QuizControl newControl(long limitMillis) {
        return new QuizControl(limitMillis, System::nanoTime);
    }

    // Runs getTurnInput on a worker thread and returns its future result
    private static CompletableFuture<TurnResult> startTurn(
            QuizControl control, Thread[] workerHolder) {

        CompletableFuture<TurnResult> future = new CompletableFuture<>();

        Thread worker = new Thread(() ->
                future.complete(TimeService.getTurnInput(scanner, control)),
                "test-worker");

        worker.setDaemon(true);
        workerHolder[0] = worker;
        worker.start();

        return future;
    }

    private static CompletableFuture<TurnResult> startTurn(
            QuizControl control) {
        return startTurn(control, new Thread[1]);
    }

    private static TurnResult await(CompletableFuture<TurnResult> f) {
        try {
            return f.get(15, TimeUnit.SECONDS);
        } catch (Exception e) {
            return null;
        }
    }

    private static int aliveThreads(String name) {
        int count = 0;
        for (Thread t : Thread.getAllStackTraces().keySet()) {
            if (t.isAlive() && name.equals(t.getName())) {
                count++;
            }
        }
        return count;
    }

    private static int countdownThreads() {
        return aliveThreads(TimeService.COUNTDOWN_THREAD_NAME);
    }

    private static int outputMark() {
        return captured.size();
    }

    private static String outputSince(int mark) {
        return captured.toString().substring(mark);
    }

    // ---------- main ----------

    public static void main(String[] args) throws Exception {

        // Copy console output so tests can read it
        final PrintStream realOut = System.out;
        System.setOut(new PrintStream(new OutputStream() {
            public void write(int b) {
                realOut.write(b);
                captured.write(b);
            }
        }, true));

        PipedInputStream in = new PipedInputStream(8192);
        typed = new PipedOutputStream(in);
        scanner = new Scanner(in);

        testAnswer();
        testTimeout();
        testPauseResume();
        testPauseLongerThanTimeLimit();
        testInvalidCommands();
        testQuitWhileRunning();
        testNextTurnIsCleanAfterQuit();
        testHintContinuesSameTurn();
        testInputKeptBetweenCalls();
        testNoDuplicateThreadsAfterRapidPauseResume();
        testBackToBackTurns();
        testInterrupt();
        testOldMethodStillWorks();

        realOut.println("\nPassed: " + passed + "  Failed: " + failed);

        System.exit(failed > 0 ? 1 : 0);
    }

    // ---------- scenarios ----------

    private static void testAnswer() throws IOException {
        System.out.println("\n--- answer ---");
        QuizControl control = newControl(5_000);
        TimeService.startTurn(scanner);

        long start = System.currentTimeMillis();
        CompletableFuture<TurnResult> f = startTurn(control);

        sleep(200);
        type("  b ");

        TurnResult r = await(f);
        long elapsed = System.currentTimeMillis() - start;

        check("answer: result is ANSWER",
              r != null && r.getKind() == TurnResult.Kind.ANSWER);
        check("answer: raw text returned (engine trims it)",
              r != null && "  b ".equals(r.getText()));
        check("answer: returned quickly, did not wait for the limit",
              elapsed < 1_500);
        check("answer: control still RUNNING", control.getState() == QuizState.RUNNING);
        check("answer: countdown thread has ended", countdownThreads() == 0);
    }

    private static void testTimeout() {
        System.out.println("\n--- timeout ---");
        QuizControl control = newControl(1_000);
        TimeService.startTurn(scanner);
        int mark = outputMark();

        long start = System.currentTimeMillis();
        TurnResult r = await(startTurn(control));
        long elapsed = System.currentTimeMillis() - start;

        check("timeout: result is TIMEOUT",
              r != null && r.getKind() == TurnResult.Kind.TIMEOUT);
        check("timeout: happened after about 1 s (" + elapsed + " ms)",
              elapsed >= 900 && elapsed <= 1_600);
        check("timeout: prints Time's up!",
              outputSince(mark).contains("Time's up!"));
        check("timeout: countdown printed time left",
              outputSince(mark).contains("Time left: 1 seconds"));
        check("timeout: countdown thread has ended", countdownThreads() == 0);
    }

    private static void testPauseResume() throws IOException {
        System.out.println("\n--- pause and resume (3 s limit) ---");
        QuizControl control = newControl(3_000);
        TimeService.startTurn(scanner);
        int mark = outputMark();

        CompletableFuture<TurnResult> f = startTurn(control);

        sleep(500);
        check("pause: one countdown thread while running",
              countdownThreads() == 1);

        type("P");
        sleep(300);

        long frozen1 = control.getRemainingMillis();
        check("pause: state is PAUSED", control.getState() == QuizState.PAUSED);
        check("pause: about 2.5 s were left (" + frozen1 + " ms)",
              frozen1 >= 2_000 && frozen1 <= 2_600);
        check("pause: still exactly ONE countdown thread (no duplicate)",
              countdownThreads() == 1);

        sleep(1_500);                      // time passes in the real world
        long frozen2 = control.getRemainingMillis();
        check("pause: remaining time frozen while paused",
              frozen1 == frozen2);
        check("pause: turn has not ended", !f.isDone());

        type("A");                         // answer attempt while paused
        sleep(300);
        check("pause: answer is blocked (turn still open)", !f.isDone());
        check("pause: player is told answers are blocked",
              outputSince(mark).contains(
                  "Cannot answer while the quiz is paused"));

        long resumedAt = System.currentTimeMillis();
        type("R");
        sleep(150);

        check("resume: state is RUNNING", control.getState() == QuizState.RUNNING);
        check("resume: still exactly ONE countdown thread",
              countdownThreads() == 1);
        long afterResume = control.getRemainingMillis();
        check("resume: continues from where it stopped, not from 3000 ("
              + afterResume + " ms)",
              afterResume <= frozen1 && afterResume >= frozen1 - 400);

        TurnResult r = await(f);
        long sinceResume = System.currentTimeMillis() - resumedAt;

        check("resume: ends with TIMEOUT (the blocked 'A' was not accepted)",
              r != null && r.getKind() == TurnResult.Kind.TIMEOUT);
        check("resume: timeout came after about the saved " + frozen1
              + " ms (" + sinceResume + " ms), not a fresh 3 s",
              sinceResume >= frozen1 - 300 && sinceResume <= frozen1 + 300);
        check("resume: countdown thread ended after timeout",
              countdownThreads() == 0);
    }

    private static void testPauseLongerThanTimeLimit() throws IOException {
        System.out.println("\n--- pause longer than the whole limit (1 s limit) ---");
        QuizControl control = newControl(1_000);
        TimeService.startTurn(scanner);

        CompletableFuture<TurnResult> f = startTurn(control);

        sleep(300);
        type("P");
        sleep(1_800);                      // far beyond the 1 s limit

        check("long pause: no timeout while paused", !f.isDone());
        check("long pause: state still PAUSED",
              control.getState() == QuizState.PAUSED);

        long resumedAt = System.currentTimeMillis();
        type("R");

        TurnResult r = await(f);
        long sinceResume = System.currentTimeMillis() - resumedAt;

        check("long pause: after resume, times out",
              r != null && r.getKind() == TurnResult.Kind.TIMEOUT);
        check("long pause: remaining ~700 ms were used (" + sinceResume + " ms)",
              sinceResume >= 400 && sinceResume <= 1_000);
        check("long pause: countdown thread ended", countdownThreads() == 0);
    }

    private static void testInvalidCommands() throws IOException {
        System.out.println("\n--- invalid commands and quit ---");
        QuizControl control = newControl(8_000);
        TimeService.startTurn(scanner);
        int mark = outputMark();

        CompletableFuture<TurnResult> f = startTurn(control);
        sleep(200);

        type("r");                         // resume while running
        sleep(200);
        check("invalid: resume while running is rejected with a message",
              outputSince(mark).contains("Cannot resume: the quiz is not paused."));
        check("invalid: state still RUNNING", control.getState() == QuizState.RUNNING);
        check("invalid: turn still open", !f.isDone());

        type("p");
        type("P");                         // second pause
        sleep(300);
        check("invalid: double pause is rejected with a message",
              outputSince(mark).contains("Cannot pause: the quiz is already paused."));
        check("invalid: state is PAUSED", control.getState() == QuizState.PAUSED);

        type("H");                         // hint while paused
        sleep(200);
        check("invalid: hint while paused is rejected",
              outputSince(mark).contains("Cannot use a hint while the quiz is paused"));
        check("invalid: turn still open", !f.isDone());

        type("q");                         // quit works even while paused
        TurnResult r = await(f);

        check("quit: result is QUIT (also while paused)",
              r != null && r.getKind() == TurnResult.Kind.QUIT);
        check("quit: control state is QUIT", control.getState() == QuizState.QUIT);
        check("quit: countdown thread ended", countdownThreads() == 0);
    }

    private static void testQuitWhileRunning() throws IOException {
        System.out.println("\n--- quit while running (8 s limit) ---");
        QuizControl control = newControl(8_000);
        TimeService.startTurn(scanner);

        long start = System.currentTimeMillis();
        CompletableFuture<TurnResult> f = startTurn(control);

        sleep(400);
        long remainingBefore = control.getRemainingMillis();
        type("Q");

        TurnResult r = await(f);
        long elapsed = System.currentTimeMillis() - start;

        check("quit running: result is QUIT",
              r != null && r.getKind() == TurnResult.Kind.QUIT);
        check("quit running: returned immediately, not after the limit ("
              + elapsed + " ms)", elapsed < 1_500);
        check("quit running: control state is QUIT",
              control.getState() == QuizState.QUIT);
        check("quit running: remaining time frozen after quit",
              control.getRemainingMillis() <= remainingBefore
              && control.getRemainingMillis() >= remainingBefore - 300);
        check("quit running: countdown thread ended", countdownThreads() == 0);

        sleep(300);
        long frozen = control.getRemainingMillis();
        sleep(500);
        check("quit running: timer does not keep running in background",
              control.getRemainingMillis() == frozen);

        // Calling again with the already-quit control must not hang
        long t0 = System.currentTimeMillis();
        TurnResult again = await(startTurn(control));
        check("quit running: second call on a quit control returns QUIT at once",
              again != null && again.getKind() == TurnResult.Kind.QUIT
              && System.currentTimeMillis() - t0 < 1_000);
        check("quit running: no thread left after repeated call",
              countdownThreads() == 0);
    }

    private static void testNextTurnIsCleanAfterQuit() throws IOException {
        System.out.println("\n--- next turn after a quit is clean ---");
        QuizControl first = newControl(5_000);
        TimeService.startTurn(scanner);
        CompletableFuture<TurnResult> f1 = startTurn(first);

        sleep(200);
        type("Q");
        type("leftover");                  // typed after Q, must not leak
        TurnResult r1 = await(f1);
        sleep(300);                        // let the reader thread queue it

        check("clean: first turn quit",
              r1 != null && r1.getKind() == TurnResult.Kind.QUIT);

        QuizControl second = newControl(5_000);
        TimeService.startTurn(scanner);    // clears the leftover line
        CompletableFuture<TurnResult> f2 = startTurn(second);

        sleep(200);
        type("D");
        TurnResult r2 = await(f2);

        check("clean: next player's answer is not polluted by leftover input",
              r2 != null && r2.getKind() == TurnResult.Kind.ANSWER
              && "D".equals(r2.getText()));
        check("clean: next player's control is RUNNING",
              second.getState() == QuizState.RUNNING);
        check("clean: no countdown threads left", countdownThreads() == 0);
    }

    private static void testHintContinuesSameTurn() throws IOException {
        System.out.println("\n--- hint does not end the turn (2 s limit) ---");
        QuizControl control = newControl(2_000);
        TimeService.startTurn(scanner);

        long start = System.currentTimeMillis();
        CompletableFuture<TurnResult> f1 = startTurn(control);

        sleep(500);
        type("h");
        TurnResult first = await(f1);

        check("hint: first call returns HINT",
              first != null && first.getKind() == TurnResult.Kind.HINT);
        check("hint: countdown thread ended between calls",
              countdownThreads() == 0);

        TurnResult second = await(startTurn(control));   // same control
        long total = System.currentTimeMillis() - start;

        check("hint: second call times out",
              second != null && second.getKind() == TurnResult.Kind.TIMEOUT);
        check("hint: time kept running across calls; total about 2 s ("
              + total + " ms), not 2.5 s",
              total >= 1_800 && total <= 2_350);
        check("hint: countdown thread ended", countdownThreads() == 0);
    }

    private static void testInputKeptBetweenCalls() throws IOException {
        System.out.println("\n--- input typed between two calls is kept ---");
        QuizControl control = newControl(5_000);
        TimeService.startTurn(scanner);

        type("H");
        TurnResult first = await(startTurn(control));
        check("kept input: HINT returned",
              first != null && first.getKind() == TurnResult.Kind.HINT);

        type("C");                         // typed while no call is waiting
        sleep(200);                        // let the reader thread queue it

        TurnResult second = await(startTurn(control));   // no startTurn() clear
        check("kept input: the answer typed in between is not lost",
              second != null && second.getKind() == TurnResult.Kind.ANSWER
              && "C".equals(second.getText()));
    }

    private static void testNoDuplicateThreadsAfterRapidPauseResume()
            throws IOException {
        System.out.println("\n--- rapid pause/resume ---");
        QuizControl control = newControl(6_000);
        TimeService.startTurn(scanner);

        CompletableFuture<TurnResult> f = startTurn(control);
        sleep(200);

        for (int i = 0; i < 10; i++) {
            type("P");
            type("R");
        }
        sleep(500);

        check("rapid: state RUNNING after 10 pause/resume pairs",
              control.getState() == QuizState.RUNNING);
        check("rapid: still exactly one countdown thread",
              countdownThreads() == 1);
        check("rapid: time was not reset (<= 5800 ms left; " +
              control.getRemainingMillis() + ")",
              control.getRemainingMillis() <= 5_800);

        type("D");
        TurnResult r = await(f);

        check("rapid: answer still accepted",
              r != null && r.getKind() == TurnResult.Kind.ANSWER);
        check("rapid: countdown thread ended", countdownThreads() == 0);
    }

    private static void testBackToBackTurns() throws IOException {
        System.out.println("\n--- three turns in a row ---");

        for (int i = 1; i <= 3; i++) {
            QuizControl control = newControl(5_000);
            TimeService.startTurn(scanner);
            CompletableFuture<TurnResult> f = startTurn(control);
            sleep(100);
            type("A");
            await(f);
        }

        check("back-to-back: no countdown threads left", countdownThreads() == 0);
        check("back-to-back: exactly ONE shared input-reader thread",
              aliveThreads(TimeService.INPUT_THREAD_NAME) == 1);
    }

    private static void testInterrupt() {
        System.out.println("\n--- interrupted waiting thread ---");
        QuizControl control = newControl(8_000);
        TimeService.startTurn(scanner);

        java.util.concurrent.atomic.AtomicBoolean flagKept =
                new java.util.concurrent.atomic.AtomicBoolean(false);
        CompletableFuture<TurnResult> f = new CompletableFuture<>();
        Thread worker = new Thread(() -> {
            TurnResult result = TimeService.getTurnInput(scanner, control);
            flagKept.set(Thread.currentThread().isInterrupted());
            f.complete(result);
        }, "test-worker");
        worker.setDaemon(true);
        worker.start();

        sleep(300);
        worker.interrupt();

        TurnResult r = await(f);

        check("interrupt: returns TIMEOUT instead of hanging",
              r != null && r.getKind() == TurnResult.Kind.TIMEOUT);
        check("interrupt: countdown thread ended (join really waited)",
              countdownThreads() == 0);
        check("interrupt: caller's interrupt flag is preserved", flagKept.get());
    }

    private static void testOldMethodStillWorks() throws IOException {
        System.out.println("\n--- old getAnswerWithTimer(Scanner) still works ---");

        CompletableFuture<String> f = new CompletableFuture<>();
        Thread t = new Thread(() ->
                f.complete(TimeService.getAnswerWithTimer(scanner)));
        t.setDaemon(true);
        t.start();

        sleep(300);                        // old method clears input first
        type("B");

        String answer = null;
        try {
            answer = f.get(5, TimeUnit.SECONDS);
        } catch (Exception e) { /* answer stays null */ }

        check("old method: returns the typed answer", "B".equals(answer));
        check("old method: shares the same single input reader",
              aliveThreads(TimeService.INPUT_THREAD_NAME) == 1);
    }
}
