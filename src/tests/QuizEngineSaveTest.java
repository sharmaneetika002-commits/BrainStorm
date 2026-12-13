package tests;

import app.QuizEngine;
import database.GameResultStore;
import models.GameSessionResult;
import models.MCQQuestion;
import models.Player;
import models.PlayerResult;
import models.Question;
import ui.TimeService;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.PipedInputStream;
import java.io.PipedOutputStream;
import java.io.PrintStream;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Scanner;

/**
 * Plays whole games through the real QuizEngine with a scripted "player" and
 * a FAKE result store (no database needed), to check that the right data is
 * handed over for saving. Every question has B as the correct answer.
 *
 * Run:  java -cp "out;lib/*" tests.QuizEngineSaveTest   (takes a few seconds)
 */
public class QuizEngineSaveTest {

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

    private static void waitForPrompt(int startMark, int n) {
        long end = System.currentTimeMillis() + 8_000;
        while (System.currentTimeMillis() < end) {
            if (count(output().substring(startMark),
                      "Enter your answer") >= n) {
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
                    new String[]{"wrong", "right", "wrong", "wrong"}, 1));
        }
        return list;
    }

    private static Player player(String name, int userId) {
        Player p = new Player(name);
        p.setUserId(userId);
        return p;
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

    // A fake store that remembers what it was asked to save
    private static class FakeStore implements GameResultStore {
        GameSessionResult saved;
        int calls = 0;
        Exception failWith;

        @Override
        public int saveSession(GameSessionResult result) throws SQLException {
            calls++;
            if (failWith instanceof SQLException) {
                throw (SQLException) failWith;
            }
            if (failWith instanceof RuntimeException) {
                throw (RuntimeException) failWith;
            }
            saved = result;
            return 42;
        }
    }

    private static PlayerResult find(GameSessionResult r, String name) {
        for (PlayerResult p : r.getPlayerResults()) {
            if (p.getPlayerName().equals(name)) return p;
        }
        return null;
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

        testTwoPlayersFinishWithHint();
        testOnePlayerQuits();
        testAllPlayersQuit();
        testDatabaseErrorDoesNotCrash();
        testUnexpectedErrorDoesNotCrash();
        testSavingNotSwitchedOn();
        testPlayerWithoutAccountIsSkipped();

        realOut.println("\nPassed: " + passed + "  Failed: " + failed);
        System.exit(failed > 0 ? 1 : 0);
    }

    // Asha: Q1 correct (10), Q2 hint + correct (5).  Ravi: Q1 wrong, Q2 correct.
    private static void testTwoPlayersFinishWithHint() throws Exception {
        System.out.println("\n--- two players finish; one uses a hint ---");

        Player asha = player("Asha", 11);
        Player ravi = player("Ravi", 12);
        QuizEngine engine = new QuizEngine(
                new ArrayList<>(List.of(asha, ravi)), questions(2), scanner);
        FakeStore store = new FakeStore();
        engine.setResultSaving(store, "Java", "Medium");

        int mark = captured.size();

        boolean ended = playGame(engine, () -> {
            waitForPrompt(mark, 1); type("B");               // Asha Q1 +10
            waitForPrompt(mark, 2); type("A");               // Ravi Q1 wrong
            waitForPrompt(mark, 3); type("H"); sleep(300);   // Asha Q2 hint
                                    type("B");               //   +5
            waitForPrompt(mark, 4); type("B");               // Ravi Q2 +10
        });

        String out = output().substring(mark);
        GameSessionResult r = store.saved;

        check("game ended normally", ended);
        check("saveSession was called exactly once", store.calls == 1);
        check("session has category and difficulty",
              r != null && r.getCategory().equals("Java")
              && r.getDifficulty().equals("Medium"));
        check("session status is COMPLETED",
              r != null && r.getStatus().equals("COMPLETED"));
        check("both players are in the session",
              r != null && r.getPlayerResults().size() == 2);

        PlayerResult a = r == null ? null : find(r, "Asha");
        PlayerResult v = r == null ? null : find(r, "Ravi");

        check("Asha: linked to her account (user 11)",
              a != null && a.getUserId() == 11);
        check("Asha: score 15 (10 + half points 5 for the hint)",
              a != null && a.getScore() == 15);
        check("Asha: 2 correct answers out of 2",
              a != null && a.getCorrectAnswers() == 2
              && a.getTotalQuestions() == 2);
        check("Asha: COMPLETED", a != null
              && a.getCompletionStatus().equals("COMPLETED"));
        check("Ravi: linked to his account (user 12)",
              v != null && v.getUserId() == 12);
        check("Ravi: score 10, 1 correct out of 2",
              v != null && v.getScore() == 10
              && v.getCorrectAnswers() == 1 && v.getTotalQuestions() == 2);
        check("Ravi: COMPLETED", v != null
              && v.getCompletionStatus().equals("COMPLETED"));
        check("saved scores equal the players' real scores",
              a != null && v != null
              && a.getScore() == asha.getScore()
              && v.getScore() == ravi.getScore());
        check("engine reports the saved session ID",
              engine.getLastSavedSessionId() == 42
              && engine.getLastSessionResult() == r);
        check("'results saved' message shown",
              out.contains("Quiz results saved to history (session #42)"));
        check("saving happens after the winner is shown",
              out.indexOf("Quiz results saved")
                  > out.indexOf("===== WINNER(S) ====="));
        check("no countdown threads left", countdownThreads() == 0);
    }

    // Asha plays Q1, quits on Q2. Ravi plays on alone for Q3.
    private static void testOnePlayerQuits() throws Exception {
        System.out.println("\n--- one player quits, the other finishes ---");

        Player asha = player("Asha", 11);
        Player ravi = player("Ravi", 12);
        QuizEngine engine = new QuizEngine(
                new ArrayList<>(List.of(asha, ravi)), questions(3), scanner);
        FakeStore store = new FakeStore();
        engine.setResultSaving(store, "DBMS", "Hard");

        int mark = captured.size();

        boolean ended = playGame(engine, () -> {
            waitForPrompt(mark, 1); type("B");       // Q1 Asha  +10
            waitForPrompt(mark, 2); type("b");       // Q1 Ravi  +10
            waitForPrompt(mark, 3); type("q");       // Q2 Asha quits
            waitForPrompt(mark, 4); type("B");       // Q2 Ravi  +10
            waitForPrompt(mark, 5); type("A");       // Q3 Ravi  wrong
        });

        GameSessionResult r = store.saved;
        PlayerResult a = r == null ? null : find(r, "Asha");
        PlayerResult v = r == null ? null : find(r, "Ravi");

        check("game ended normally", ended);
        check("session is COMPLETED (Ravi finished)",
              r != null && r.getStatus().equals("COMPLETED"));
        check("category and difficulty come from the game",
              r != null && r.getCategory().equals("DBMS")
              && r.getDifficulty().equals("Hard"));
        check("the quitter is still saved, with her score (10)",
              a != null && a.getScore() == 10);
        check("the quitter is marked INCOMPLETE",
              a != null && a.getCompletionStatus().equals("INCOMPLETE"));
        check("the quitter's correct answers are kept (1)",
              a != null && a.getCorrectAnswers() == 1);
        check("total_questions is the game's question count (3)",
              a != null && a.getTotalQuestions() == 3
              && v != null && v.getTotalQuestions() == 3);
        check("the finisher is COMPLETED with 20 points, 2 correct",
              v != null && v.getCompletionStatus().equals("COMPLETED")
              && v.getScore() == 20 && v.getCorrectAnswers() == 2);
        check("correct answers never exceed total questions",
              a != null && v != null
              && a.getCorrectAnswers() <= a.getTotalQuestions()
              && v.getCorrectAnswers() <= v.getTotalQuestions());
        check("no countdown threads left", countdownThreads() == 0);
    }

    private static void testAllPlayersQuit() throws Exception {
        System.out.println("\n--- all players quit ---");

        QuizEngine engine = new QuizEngine(
                new ArrayList<>(List.of(player("Asha", 11), player("Ravi", 12))),
                questions(5), scanner);
        FakeStore store = new FakeStore();
        engine.setResultSaving(store, "C Programming", "Easy");

        int mark = captured.size();

        boolean ended = playGame(engine, () -> {
            waitForPrompt(mark, 1); type("Q");
            waitForPrompt(mark, 2); type("Q");
        });

        GameSessionResult r = store.saved;

        check("game ended", ended);
        check("the abandoned game is still saved", r != null
              && store.calls == 1);
        check("session status is ABANDONED",
              r != null && r.getStatus().equals("ABANDONED"));
        check("both players are saved as INCOMPLETE with score 0",
              r != null && r.getPlayerResults().size() == 2
              && r.getPlayerResults().stream().allMatch(p ->
                  p.getCompletionStatus().equals("INCOMPLETE")
                  && p.getScore() == 0 && p.getCorrectAnswers() == 0));
        check("total_questions is 5", r != null
              && r.getPlayerResults().get(0).getTotalQuestions() == 5);
        check("no countdown threads left", countdownThreads() == 0);
    }

    // The database is down: the game must still end normally
    private static void testDatabaseErrorDoesNotCrash() throws Exception {
        System.out.println("\n--- database error while saving ---");

        Player asha = player("Asha", 11);
        QuizEngine engine = new QuizEngine(
                new ArrayList<>(List.of(asha)), questions(1), scanner);
        FakeStore store = new FakeStore();
        store.failWith = new SQLException("database is down");
        engine.setResultSaving(store, "Java", "Easy");

        int mark = captured.size();

        boolean ended = playGame(engine, () -> {
            waitForPrompt(mark, 1); type("B");
        });

        String out = output().substring(mark);

        check("game still ends normally", ended);
        check("the final leaderboard was shown before saving",
              out.contains("FINAL LEADERBOARD")
              && out.contains("Asha - 10 points"));
        check("the winner was shown",
              out.substring(out.indexOf("===== WINNER(S) ====="))
                 .contains("Asha"));
        check("a clear warning with the reason is printed",
              out.contains("could not be saved to the database")
              && out.contains("database is down"));
        check("the player is told the game is not in the history",
              out.contains("will not appear in your history"));
        check("no 'saved' message is printed",
              !out.contains("Quiz results saved to history"));
        check("saved session ID stays 0",
              engine.getLastSavedSessionId() == 0);
        check("the result is kept in memory, not lost",
              engine.getLastSessionResult() != null
              && engine.getLastSessionResult().getPlayerResults()
                       .get(0).getScore() == 10);
        check("no countdown threads left", countdownThreads() == 0);
    }

    // e.g. config/db.properties missing -> IllegalStateException
    private static void testUnexpectedErrorDoesNotCrash() throws Exception {
        System.out.println("\n--- unexpected (runtime) error while saving ---");

        QuizEngine engine = new QuizEngine(
                new ArrayList<>(List.of(player("Asha", 11))),
                questions(1), scanner);
        FakeStore store = new FakeStore();
        store.failWith = new IllegalStateException("db.properties not found");
        engine.setResultSaving(store, "Java", "Easy");

        int mark = captured.size();

        boolean ended = playGame(engine, () -> {
            waitForPrompt(mark, 1); type("B");
        });

        String out = output().substring(mark);

        check("game still ends normally", ended);
        check("the runtime error is reported as a warning",
              out.contains("could not be saved")
              && out.contains("db.properties not found"));
    }

    // Existing behaviour: QuizEngine without setResultSaving() saves nothing
    private static void testSavingNotSwitchedOn() throws Exception {
        System.out.println("\n--- saving not switched on (old behaviour) ---");

        Player asha = new Player("Asha");   // no account, no saving
        QuizEngine engine = new QuizEngine(
                new ArrayList<>(List.of(asha)), questions(1), scanner);

        int mark = captured.size();

        boolean ended = playGame(engine, () -> {
            waitForPrompt(mark, 1); type("B");
        });

        String out = output().substring(mark);

        check("game ends normally", ended);
        check("score is still 10", asha.getScore() == 10);
        check("nothing is saved and nothing is printed about saving",
              !out.contains("saved") && !out.contains("WARNING")
              && engine.getLastSessionResult() == null
              && engine.getLastSavedSessionId() == 0);
    }

    // A player who is not linked to an account cannot be stored
    private static void testPlayerWithoutAccountIsSkipped() throws Exception {
        System.out.println("\n--- player without an account ---");

        Player guest = new Player("Guest");          // userId 0
        Player asha = player("Asha", 11);
        QuizEngine engine = new QuizEngine(
                new ArrayList<>(List.of(guest, asha)), questions(1), scanner);
        FakeStore store = new FakeStore();
        engine.setResultSaving(store, "Java", "Easy");

        int mark = captured.size();

        boolean ended = playGame(engine, () -> {
            waitForPrompt(mark, 1); type("B");
            waitForPrompt(mark, 2); type("B");
        });

        String out = output().substring(mark);

        check("game ends normally", ended);
        check("only the player with an account is saved",
              store.saved != null && store.saved.getPlayerResults().size() == 1
              && store.saved.getPlayerResults().get(0)
                     .getPlayerName().equals("Asha"));
        check("the guest is told his result is not saved",
              out.contains("Guest is not linked to an account"));
    }
}
