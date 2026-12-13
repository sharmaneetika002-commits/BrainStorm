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
 * Plays whole games through the real QuizEngine with a scripted "player"
 * (no database needed). Every question here has B as the correct answer,
 * so the random question order does not matter.
 *
 * Uses real time (about 15 seconds). Run:  java -cp out tests.QuizEngineQuitTest
 */
public class QuizEngineQuitTest {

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

    private static String output() {
        return captured.toString();
    }

    // Waits until the engine has printed the n-th answer prompt (in this game)
    private static void waitForPrompt(int startMark, int n) {
        long end = System.currentTimeMillis() + 8_000;
        while (System.currentTimeMillis() < end) {
            if (count(output().substring(startMark),
                      "Enter your answer") >= n) {
                sleep(200);   // the engine clears stale input just after the prompt
                return;
            }
            sleep(20);
        }
    }

    private static List<Question> questions(int n) {
        List<Question> list = new ArrayList<>();
        for (int i = 1; i <= n; i++) {
            list.add(new MCQQuestion("Question " + i + "?", 10,
                    new String[]{"wrong", "right", "wrong", "wrong"}, 1));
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

    // Runs one game on its own thread; returns when startQuiz() has ended
    private static boolean playGame(QuizEngine engine, Script script)
            throws Exception {

        Thread game = new Thread(engine::startQuiz, "test-game");
        game.setDaemon(true);
        game.start();

        script.run();

        game.join(8_000);
        return !game.isAlive();
    }

    private interface Script {
        void run() throws Exception;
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

        testOnePlayerQuitsOthersContinue();
        testAllPlayersQuit();
        testSoloPlayerPausesThenQuits();
        testQuitterWithHigherScoreCannotWin();
        testQuitRightAtStart();

        realOut.println("\nPassed: " + passed + "  Failed: " + failed);
        System.exit(failed > 0 ? 1 : 0);
    }

    // Asha plays Q1, quits on Q2. Ravi plays on alone for Q3.
    private static void testOnePlayerQuitsOthersContinue() throws Exception {
        System.out.println("\n--- one of two players quits; the other continues ---");

        Player asha = new Player("Asha");
        Player ravi = new Player("Ravi");
        List<Player> players = new ArrayList<>(List.of(asha, ravi));
        QuizEngine engine = new QuizEngine(players, questions(3), scanner);

        int mark = captured.size();

        boolean ended = playGame(engine, () -> {
            waitForPrompt(mark, 1); type("B");       // Q1 Asha  +10
            waitForPrompt(mark, 2); type("b");       // Q1 Ravi  +10
            waitForPrompt(mark, 3); type("q");       // Q2 Asha quits
            waitForPrompt(mark, 4); type("B");       // Q2 Ravi  +10
            waitForPrompt(mark, 5); type("A");       // Q3 Ravi (Asha skipped) wrong
        });

        String out = output().substring(mark);

        check("game ended normally", ended);
        check("Asha's score is preserved (10)", asha.getScore() == 10);
        check("Ravi kept playing (20)", ravi.getScore() == 20);
        check("engine reports Asha as quit",
              engine.hasQuit(asha) && !engine.hasQuit(ravi)
              && engine.getQuitPlayers().size() == 1);
        check("quit message shows Asha's score",
              out.contains("Asha has quit the quiz. Final score: 10"));
        check("Asha was skipped on Q3 (she was asked only twice)",
              count(out, "Asha is answering.") == 2);
        check("Ravi was asked on all 3 questions",
              count(out, "Ravi is answering.") == 3);
        check("Asha is still on the final leaderboard",
              out.contains("Asha - 10 points")
              && out.contains("Ravi - 20 points"));
        check("quit note lists Asha", out.contains("Players who quit:")
              && out.contains("Asha (score 10)"));
        check("Ravi is the winner",
              out.substring(out.indexOf("===== WINNER(S) ====="))
                 .contains("Ravi"));
        check("no countdown threads left", countdownThreads() == 0);
    }

    // Both players quit on the first question: game ends at once.
    private static void testAllPlayersQuit() throws Exception {
        System.out.println("\n--- all players quit ---");

        Player asha = new Player("Asha");
        Player ravi = new Player("Ravi");
        QuizEngine engine = new QuizEngine(
                new ArrayList<>(List.of(asha, ravi)), questions(5), scanner);

        int mark = captured.size();

        boolean ended = playGame(engine, () -> {
            waitForPrompt(mark, 1); type("Q");
            waitForPrompt(mark, 2); type("Q");
        });

        String out = output().substring(mark);

        check("game ended without waiting for more questions", ended);
        check("only the first question was shown",
              count(out, "Question ") == 1);
        check("'all players have quit' message shown",
              out.contains("All players have quit. Ending the game."));
        check("final leaderboard still printed with both players",
              out.contains("FINAL LEADERBOARD")
              && out.contains("Asha - 0 points")
              && out.contains("Ravi - 0 points"));
        check("no winner is declared",
              out.contains("No winner - all players quit."));
        check("both reported as quit, in order",
              engine.getQuitPlayers().equals(List.of(asha, ravi)));
        check("no countdown threads left", countdownThreads() == 0);
    }

    // Single player: scores, pauses, resumes, then pauses and quits while paused.
    private static void testSoloPlayerPausesThenQuits() throws Exception {
        System.out.println("\n--- solo player: pause/resume, then quit while paused ---");

        Player asha = new Player("Asha");
        QuizEngine engine = new QuizEngine(
                new ArrayList<>(List.of(asha)), questions(4), scanner);

        int mark = captured.size();

        boolean ended = playGame(engine, () -> {
            waitForPrompt(mark, 1);
            type("p"); sleep(300);
            type("r"); sleep(300);
            type("B");                                 // Q1 +10 after pause/resume
            waitForPrompt(mark, 2);
            type("P"); sleep(300);
            type("Q");                                 // quit while paused
        });

        String out = output().substring(mark);

        check("game ended", ended);
        check("pause/resume still worked (answer scored after resume)",
              out.contains("Quiz paused.") && out.contains("Quiz resumed.")
              && out.contains("Current score: 10"));
        check("score preserved after quitting while paused",
              asha.getScore() == 10 && out.contains("Final score: 10"));
        check("solo quit ends the game",
              out.contains("All players have quit. Ending the game."));
        check("only 2 questions were shown",
              count(out, "Question ") == 2);
        check("no countdown threads left", countdownThreads() == 0);
    }

    // Decision in this step: a player who quits cannot win, even with the top score.
    private static void testQuitterWithHigherScoreCannotWin() throws Exception {
        System.out.println("\n--- quitter with the highest score is not the winner ---");

        Player asha = new Player("Asha");
        Player ravi = new Player("Ravi");
        QuizEngine engine = new QuizEngine(
                new ArrayList<>(List.of(asha, ravi)), questions(2), scanner);

        int mark = captured.size();

        boolean ended = playGame(engine, () -> {
            waitForPrompt(mark, 1); type("B");    // Q1 Asha +10
            waitForPrompt(mark, 2); type("A");    // Q1 Ravi wrong
            waitForPrompt(mark, 3); type("q");    // Q2 Asha quits
            waitForPrompt(mark, 4); type("A");    // Q2 Ravi wrong
        });

        String out = output().substring(mark);
        String winnerPart = out.substring(out.indexOf("===== WINNER(S) ====="));

        check("game ended", ended);
        check("leaderboard ranks Asha first (10) and Ravi second (0)",
              out.indexOf("1. Asha - 10 points") >= 0
              && out.indexOf("2. Ravi - 0 points") >= 0);
        check("winner is Ravi (the player who finished), not Asha",
              winnerPart.contains("Ravi") && !winnerPart.contains("Asha"));
    }

    // Quit as the very first action of a 3-player game.
    private static void testQuitRightAtStart() throws Exception {
        System.out.println("\n--- first player quits immediately in a 3-player game ---");

        Player a = new Player("Asha");
        Player b = new Player("Ravi");
        Player c = new Player("Meera");
        QuizEngine engine = new QuizEngine(
                new ArrayList<>(List.of(a, b, c)), questions(2), scanner);

        int mark = captured.size();

        boolean ended = playGame(engine, () -> {
            waitForPrompt(mark, 1); type("q");    // Q1 Asha quits
            waitForPrompt(mark, 2); type("B");    // Q1 Ravi +10
            waitForPrompt(mark, 3); type("B");    // Q1 Meera +10
            waitForPrompt(mark, 4); type("B");    // Q2 Ravi +10
            waitForPrompt(mark, 5); type("A");    // Q2 Meera wrong
        });

        String out = output().substring(mark);
        String winnerPart = out.substring(out.indexOf("===== WINNER(S) ====="));

        check("game ended", ended);
        check("Asha (quit at start) has score 0 and stays on the leaderboard",
              a.getScore() == 0 && out.contains("Asha - 0 points"));
        check("Ravi and Meera were not affected (20 and 10)",
              b.getScore() == 20 && c.getScore() == 10);
        check("Asha asked only once, the others twice",
              count(out, "Asha is answering.") == 1
              && count(out, "Ravi is answering.") == 2
              && count(out, "Meera is answering.") == 2);
        check("winner is Ravi", winnerPart.contains("Ravi")
              && !winnerPart.contains("Meera"));
        check("no countdown threads left", countdownThreads() == 0);
    }
}
