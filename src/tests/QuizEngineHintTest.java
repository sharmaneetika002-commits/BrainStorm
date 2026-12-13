
package tests;

import app.QuizEngine;
import models.MCQQuestion;
import models.Player;
import models.Question;
import ui.TimeService;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.PipedInputStream;
import java.io.PipedOutputStream;
import java.io.PrintStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Scanner;

/**
 * Plays whole games through the real QuizEngine and uses hints.
 * Every question has B as the correct answer. No database needed.
 * Uses real time (about 30 seconds: one test waits for a real 10 s timeout).
 *
 * Run: java -cp out tests.QuizEngineHintTest
 */
public class QuizEngineHintTest {

    private static int passed = 0;
    private static int failed = 0;

    private static PipedOutputStream typed;
    private static Scanner scanner;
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

    private static void sleep(long ms) {
        try { Thread.sleep(ms); } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static void type(String line) throws IOException {
        typed.write((line + "\n").getBytes());
        typed.flush();
    }

    private static int count(String text, String part) {
        int n = 0;
        for (int i = text.indexOf(part); i >= 0; i = text.indexOf(part, i + 1)) {
            n++;
        }
        return n;
    }

    private static String output() { return captured.toString(); }

    private static void waitForPrompt(int startMark, int n) {
        long end = System.currentTimeMillis() + 8_000;
        while (System.currentTimeMillis() < end) {
            if (count(output().substring(startMark), "Enter your answer") >= n) {
                sleep(200);
                return;
            }
            sleep(20);
        }
    }

    private static List<Question> questions(int n) {
        List<Question> list = new ArrayList<>();
        for (int i = 1; i <= n; i++) {
            list.add(new MCQQuestion("Question " + i + "?", 10,
                    new String[]{"wrong-A", "right-B", "wrong-C", "wrong-D"}, 1));
        }
        return list;
    }

    private static int countdownThreads() {
        int c = 0;
        for (Thread t : Thread.getAllStackTraces().keySet()) {
            if (t.isAlive()
                && TimeService.COUNTDOWN_THREAD_NAME.equals(t.getName())) {
                c++;
            }
        }
        return c;
    }

    private interface Script { void run() throws Exception; }

    private static boolean playGame(QuizEngine engine, Script script,
                                    long maxJoinMillis) throws Exception {
        Thread game = new Thread(engine::startQuiz, "test-game");
        game.setDaemon(true);
        game.start();
        script.run();
        game.join(maxJoinMillis);
        return !game.isAlive();
    }

    private static boolean playGame(QuizEngine engine, Script script)
            throws Exception {
        return playGame(engine, script, 8_000);
    }

    // The option lines printed right after the n-th hint header
    private static List<String> hintOptions(String out, int n) {
        String header = "50/50 hint: two wrong options removed. Remaining options:";

        int pos = -1;
        for (int i = 0; i < n; i++) {
            pos = out.indexOf(header, pos + 1);
        }

        List<String> lines = new ArrayList<>();

        if (pos < 0) return lines;

        String[] after = out.substring(pos + header.length()).split("\\R");

        for (String line : after) {
            line = line.trim();

            if (line.matches("^[A-D]\\. .*")) {
                lines.add(line);
            } else if (!line.isEmpty() && !line.startsWith("Time left")) {
                break;
            }

            if (lines.size() == 2) break;
        }

        return lines;
    }

    public static void main(String[] args) throws Exception {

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

        testHintThenCorrectGivesHalfPoints();
        testNoHintStillGivesFullPoints();
        testHintThenWrongAnswer();
        testRepeatedHintScoresOnlyOnce();
        testHintWithPauseResume();
        testHintIsPerPlayerPerQuestion();
        testHintThenQuit();
        testHintDoesNotExtendTimeout();

        realOut.println("\nPassed: " + passed + "  Failed: " + failed);
        System.exit(failed > 0 ? 1 : 0);
    }

    private static void testHintThenCorrectGivesHalfPoints() throws Exception {
        System.out.println("\n--- hint then correct answer ---");
        Player asha = new Player("Asha");
        QuizEngine engine = new QuizEngine(
                new ArrayList<>(List.of(asha)), questions(1), scanner);
        int mark = captured.size();

        boolean ended = playGame(engine, () -> {
            waitForPrompt(mark, 1);
            type("h"); sleep(300);
            type("B");
        });

        String out = output().substring(mark);
        List<String> shown = hintOptions(out, 1);

        check("game ended", ended);
        check("hint printed exactly two remaining options: " + shown,
              shown.size() == 2);
        check("remaining options include the correct one (B)",
              shown.contains("B. right-B"));
        check("remaining options include exactly one wrong option",
              shown.stream().filter(s -> s.contains("wrong")).count() == 1);
        check("hint text itself does not announce the answer",
              !out.toLowerCase().contains("correct option")
              && !out.contains("answer is"));
        check("correct after hint = 5 points", asha.getScore() == 5);
        check("message says 5 points and half points",
              out.contains("You earned 5 points!")
              && out.contains("half points: hint used"));
        check("no countdown threads left", countdownThreads() == 0);
    }

    private static void testNoHintStillGivesFullPoints() throws Exception {
        System.out.println("\n--- no hint: unchanged behaviour ---");
        Player asha = new Player("Asha");
        QuizEngine engine = new QuizEngine(
                new ArrayList<>(List.of(asha)), questions(1), scanner);
        int mark = captured.size();

        boolean ended = playGame(engine, () -> {
            waitForPrompt(mark, 1);
            type("B");
        });

        String out = output().substring(mark);

        check("game ended", ended);
        check("correct without hint = 10 points", asha.getScore() == 10);
        check("original message unchanged: 'You earned 10 points!'",
              out.contains("Correct answer! You earned 10 points!")
              && !out.contains("half points"));
    }

    private static void testHintThenWrongAnswer() throws Exception {
        System.out.println("\n--- hint then wrong answer ---");
        Player asha = new Player("Asha", 0);
        QuizEngine engine = new QuizEngine(
                new ArrayList<>(List.of(asha)), questions(1), scanner);
        int mark = captured.size();

        boolean ended = playGame(engine, () -> {
            waitForPrompt(mark, 1);
            type("H"); sleep(300);
            type("A");
        });

        String out = output().substring(mark);

        check("game ended", ended);
        check("wrong after hint = 0 points, existing 'Wrong answer!' message",
              asha.getScore() == 0 && out.contains("Wrong answer!"));
    }

    private static void testRepeatedHintScoresOnlyOnce() throws Exception {
        System.out.println("\n--- repeated hint requests ---");
        Player asha = new Player("Asha");
        QuizEngine engine = new QuizEngine(
                new ArrayList<>(List.of(asha)), questions(1), scanner);
        int mark = captured.size();

        boolean ended = playGame(engine, () -> {
            waitForPrompt(mark, 1);
            type("H"); sleep(300);
            type("H"); sleep(300);
            type("h"); sleep(300);
            type("B");
        });

        String out = output().substring(mark);

        check("game ended", ended);
        check("only one hint was shown",
              count(out, "50/50 hint: two wrong options removed") == 1);
        check("later requests get the 'already used' message twice",
              count(out, "You have already used the hint for this question.") == 2);
        check("score reduction happens once: 5 points (not 2 or 2.5)",
              asha.getScore() == 5);
    }

    private static void testHintWithPauseResume() throws Exception {
        System.out.println("\n--- hint together with pause and resume ---");
        Player asha = new Player("Asha");
        QuizEngine engine = new QuizEngine(
                new ArrayList<>(List.of(asha)), questions(1), scanner);
        int mark = captured.size();

        boolean ended = playGame(engine, () -> {
            waitForPrompt(mark, 1);
            type("P"); sleep(300);
            type("H"); sleep(300);            // blocked while paused
            type("R"); sleep(300);
            type("H"); sleep(300);            // allowed now, and not consumed before
            type("B");
        });

        String out = output().substring(mark);

        check("game ended", ended);
        check("hint request while paused was refused",
              out.contains("Cannot use a hint while the quiz is paused"));
        check("hint after resume worked (shown once)",
              count(out, "50/50 hint: two wrong options removed") == 1);
        check("score is 5 (hint used once, pause/resume unaffected)",
              asha.getScore() == 5);
        check("no countdown threads left", countdownThreads() == 0);
    }

    private static void testHintIsPerPlayerPerQuestion() throws Exception {
        System.out.println("\n--- hint allowance is per player and per question ---");
        Player asha = new Player("Asha");
        Player ravi = new Player("Ravi");
        QuizEngine engine = new QuizEngine(
                new ArrayList<>(List.of(asha, ravi)), questions(2), scanner);
        int mark = captured.size();

        boolean ended = playGame(engine, () -> {
            waitForPrompt(mark, 1); type("H"); sleep(300); type("B"); // Asha Q1: 5
            waitForPrompt(mark, 2); type("B");                        // Ravi Q1: 10 (no hint)
            waitForPrompt(mark, 3); type("B");                        // Asha Q2: 10 (no hint)
            waitForPrompt(mark, 4); type("H"); sleep(300); type("B"); // Ravi Q2: 5
        });

        String out = output().substring(mark);

        check("game ended", ended);
        check("Asha: 5 (hint) + 10 (no hint) = 15", asha.getScore() == 15);
        check("Ravi: 10 (no hint) + 5 (hint) = 15", ravi.getScore() == 15);
        check("two hints shown in total, one per hint user",
              count(out, "50/50 hint: two wrong options removed") == 2);
    }

    private static void testHintThenQuit() throws Exception {
        System.out.println("\n--- hint then quit keeps the score ---");
        Player asha = new Player("Asha");
        Player ravi = new Player("Ravi");
        QuizEngine engine = new QuizEngine(
                new ArrayList<>(List.of(asha, ravi)), questions(2), scanner);
        int mark = captured.size();

        boolean ended = playGame(engine, () -> {
            waitForPrompt(mark, 1); type("H"); sleep(300); type("B"); // Asha Q1: 5
            waitForPrompt(mark, 2); type("B");                        // Ravi Q1: 10
            waitForPrompt(mark, 3); type("H"); sleep(300); type("q"); // Asha hints, quits
            waitForPrompt(mark, 4); type("B");                        // Ravi Q2: 10
        });

        String out = output().substring(mark);

        check("game ended", ended);
        check("Asha keeps 5 after hint + quit", asha.getScore() == 5
              && out.contains("Asha has quit the quiz. Final score: 5"));
        check("Asha still on the leaderboard", out.contains("Asha - 5 points"));
        check("Ravi unaffected: 20 and wins",
              ravi.getScore() == 20
              && out.substring(out.indexOf("===== WINNER(S) ====="))
                    .contains("Ravi"));
    }

    // 10 s limit. Hint at ~3 s must NOT push the timeout to ~13 s.
    private static void testHintDoesNotExtendTimeout() throws Exception {
        System.out.println("\n--- hint does not reset or extend the timer (takes ~10 s) ---");
        Player asha = new Player("Asha");
        QuizEngine engine = new QuizEngine(
                new ArrayList<>(List.of(asha)), questions(1), scanner);
        int mark = captured.size();

        long[] promptAt = new long[1];

        boolean ended = playGame(engine, () -> {
            waitForPrompt(mark, 1);
            promptAt[0] = System.currentTimeMillis();
            sleep(3_000);
            type("H");
        }, 15_000);
        long total = System.currentTimeMillis() - promptAt[0];

        String out = output().substring(mark);

        check("game ended by timeout", ended
              && out.contains("Asha did not answer in time!"));
        check("timeout came about 10 s after the question (" + total
              + " ms), not 13 s", total >= 9_300 && total <= 11_300);
        check("timeout scoring unchanged: 0 points",
              asha.getScore() == 0 && out.contains("No points awarded."));
        check("hint was shown before the timeout",
              out.contains("50/50 hint: two wrong options removed"));
        check("no countdown threads left", countdownThreads() == 0);
    }
}
