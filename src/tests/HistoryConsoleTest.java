package tests;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Scanner;

import app.HistoryConsole;
import auth.AuthenticationService;
import auth.User;
import database.GameHistoryReader;
import models.GameHistoryRecord;

/**
 * Tests the "View Quiz History" screen with a fake reader and a fake login
 * (no database needed): display, empty history, errors, login handling and
 * that each account only sees its own records.
 *
 * Run:  java -cp "out;lib/*" tests.HistoryConsoleTest
 */
public class HistoryConsoleTest {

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

    // ---------------- fakes ----------------

    private static class FakeReader implements GameHistoryReader {
        final Map<Integer, List<GameHistoryRecord>> data = new HashMap<>();
        final List<Integer> askedFor = new ArrayList<>();
        Exception failWith;

        @Override
        public List<GameHistoryRecord> getHistoryForUser(int userId)
                throws SQLException {
            askedFor.add(userId);
            if (failWith instanceof SQLException) throw (SQLException) failWith;
            if (failWith instanceof RuntimeException) throw (RuntimeException) failWith;
            return data.getOrDefault(userId, new ArrayList<>());
        }
    }

    // Fake login: knows two accounts
    private static class StubAuth extends AuthenticationService {
        final List<String> attempts = new ArrayList<>();
        Exception failWith;

        @Override
        public User login(String email, String password) throws SQLException {
            attempts.add(email + "/" + password);
            if (failWith instanceof SQLException) throw (SQLException) failWith;
            if (failWith instanceof RuntimeException) throw (RuntimeException) failWith;
            if (email.equals("asha@x.com") && password.equals("secret123")) {
                return new User(7, "Asha", email, "hash");
            }
            if (email.equals("ravi@x.com") && password.equals("secret456")) {
                return new User(8, "Ravi", email, "hash");
            }
            return null;
        }
    }

    private static GameHistoryRecord rec(int gameId, String name,
            String category, String difficulty, String sessionStatus,
            int score, int correct, int total, String completion,
            LocalDateTime at) {
        return new GameHistoryRecord(gameId, gameId + 1000, name, category,
            difficulty, sessionStatus, score, correct, total, completion, at);
    }

    // Runs code and returns everything it printed
    private static String capture(Runnable action) {
        PrintStream real = System.out;
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        System.setOut(new PrintStream(buffer, true));
        try {
            action.run();
        } finally {
            System.setOut(real);
        }
        return buffer.toString();
    }

    private static Scanner typed(String text) {
        return new Scanner(text);
    }

    public static void main(String[] args) {

        LocalDateTime t1 = LocalDateTime.of(2026, 12, 13, 14, 5);
        LocalDateTime t2 = LocalDateTime.of(2026, 12, 12, 9, 30);
        LocalDateTime t3 = LocalDateTime.of(2026, 12, 1, 18, 45);

        // ---------- display of saved attempts ----------
        FakeReader reader = new FakeReader();
        reader.data.put(7, List.of(
            rec(3, "Asha", "DBMS", "Hard", "ABANDONED",
                0, 0, 10, "INCOMPLETE", t1),
            rec(2, "Asha", "JavaScript", "Medium", "COMPLETED",
                30, 3, 10, "INCOMPLETE", t2),
            rec(1, "Asha", "Java", "Easy", "COMPLETED",
                85, 9, 10, "COMPLETED", t3)));
        reader.data.put(8, List.of(
            rec(9, "Ravi", "C Programming", "Easy", "COMPLETED",
                60, 6, 10, "COMPLETED", t3)));

        HistoryConsole console = new HistoryConsole(reader);

        String out = capture(() -> console.showHistory(7, "Asha"));

        check("the reader is asked for the logged-in user's ID (7)",
              reader.askedFor.equals(List.of(7)));
        check("header shows the player and the number of attempts",
              out.contains("QUIZ HISTORY: Asha (3 attempts"));
        check("player name is displayed", out.contains("Player  : Asha"));
        check("category and difficulty are displayed",
              out.contains("Java (Easy)") && out.contains("DBMS (Hard)")
              && out.contains("JavaScript (Medium)"));
        check("score is displayed",
              out.contains("Score   : 85") && out.contains("Score   : 30"));
        check("correct answers and total questions are displayed",
              out.contains("Correct : 9 of 10 questions")
              && out.contains("Correct : 3 of 10 questions"));
        check("date and time are displayed",
              out.contains("2026-12-13 14:05")
              && out.contains("2026-12-12 09:30")
              && out.contains("2026-12-01 18:45"));
        check("COMPLETED status is displayed",
              out.contains("Status  : COMPLETED"));
        check("INCOMPLETE (quit) status is displayed and explained",
              out.contains("INCOMPLETE (quit before the end)"));
        check("an abandoned game is marked as such",
              out.contains("game ABANDONED (all players quit)"));
        check("attempts are numbered in the given (newest first) order",
              out.indexOf("[1] 2026-12-13") >= 0
              && out.indexOf("[1] ") < out.indexOf("[2] ")
              && out.indexOf("[2] ") < out.indexOf("[3] "));
        check("another player's data is not shown",
              !out.contains("Ravi") && !out.contains("C Programming"));

        String single = capture(() -> console.showHistory(8, "Ravi"));
        check("one attempt is worded in the singular ('1 attempt')",
              single.contains("(1 attempt,"));
        check("Ravi sees only his own attempt",
              single.contains("C Programming") && !single.contains("Asha")
              && !single.contains("DBMS"));

        // ---------- empty history ----------
        reader.askedFor.clear();
        String empty = capture(() -> console.showHistory(99, "Newbie"));
        check("empty history gives a friendly message",
              empty.contains("No quiz history found for Newbie yet."));
        check("empty history does not print a table",
              !empty.contains("[1]") && !empty.contains("QUIZ HISTORY"));

        // ---------- invalid user ----------
        reader.askedFor.clear();
        String zero = capture(() -> console.showHistory(0, "Ghost"));
        String negative = capture(() -> console.showHistory(-5, "Ghost"));
        check("user ID 0 is explained, not queried",
              zero.contains("could not be identified"));
        check("negative user ID is explained, not queried",
              negative.contains("could not be identified"));
        check("the database is not queried for an invalid ID",
              reader.askedFor.isEmpty());

        // ---------- database failures ----------
        FakeReader broken = new FakeReader();
        broken.failWith = new SQLException("connection refused");
        String sqlError = capture(() ->
            new HistoryConsole(broken).showHistory(7, "Asha"));
        check("SQL/database failure shows a clear message, no crash",
              sqlError.contains("Could not load your quiz history")
              && sqlError.contains("connection refused")
              && sqlError.contains("try again later"));

        broken.failWith = new IllegalStateException("db.properties not found");
        String configError = capture(() ->
            new HistoryConsole(broken).showHistory(7, "Asha"));
        check("a missing configuration is handled the same way",
              configError.contains("Could not load your quiz history")
              && configError.contains("db.properties not found"));

        // ---------- odd stored values ----------
        FakeReader odd = new FakeReader();
        odd.data.put(1, List.of(
            rec(1, "Meera", "Java", "Easy", "COMPLETED",
                10, 1, 10, "TIMED_OUT", null)));
        String oddOut = capture(() ->
            new HistoryConsole(odd).showHistory(1, "Meera"));
        check("a missing date is shown as 'date unknown' (nothing invented)",
              oddOut.contains("date unknown"));
        check("an unexpected stored status is shown exactly as stored",
              oddOut.contains("Status  : TIMED_OUT"));

        // ---------- login + history flow ----------
        StubAuth auth = new StubAuth();
        reader.askedFor.clear();

        String ok = capture(() -> console.viewHistory(
            typed("asha@x.com\nsecret123\n"), auth));
        check("login screen asks for email and password",
              ok.contains("Enter email:") && ok.contains("Enter password:"));
        check("the typed email and password are passed to the login",
              auth.attempts.equals(List.of("asha@x.com/secret123")));
        check("after login, the account's own ID (7) is used",
              reader.askedFor.equals(List.of(7)));
        check("after login, that account's history is shown",
              ok.contains("QUIZ HISTORY: Asha") && ok.contains("Java (Easy)"));

        reader.askedFor.clear();
        String raviOut = capture(() -> console.viewHistory(
            typed("ravi@x.com\nsecret456\n"), auth));
        check("a different account (Ravi) uses a different ID (8)",
              reader.askedFor.equals(List.of(8)));
        check("Ravi's login shows only Ravi's history",
              raviOut.contains("QUIZ HISTORY: Ravi")
              && raviOut.contains("C Programming")
              && !raviOut.contains("Asha") && !raviOut.contains("DBMS"));

        reader.askedFor.clear();
        String wrong = capture(() -> console.viewHistory(
            typed("asha@x.com\nwrongpass\n"), auth));
        check("wrong password: 'Invalid email or password!'",
              wrong.contains("Invalid email or password!"));
        check("wrong password: no history is read or shown",
              reader.askedFor.isEmpty() && !wrong.contains("QUIZ HISTORY:"));

        StubAuth dbDown = new StubAuth();
        dbDown.failWith = new SQLException("database is down");
        reader.askedFor.clear();
        String loginError = capture(() -> console.viewHistory(
            typed("asha@x.com\nsecret123\n"), dbDown));
        check("database failure during login is explained, no crash",
              loginError.contains("Could not log in")
              && loginError.contains("database is down"));
        check("no history is read when login failed",
              reader.askedFor.isEmpty());

        String noInput = capture(() -> console.viewHistory(typed(""), auth));
        check("no input at the email prompt ends safely",
              noInput.contains("No input available."));
        String halfInput = capture(() ->
            console.viewHistory(typed("asha@x.com\n"), auth));
        check("no input at the password prompt ends safely",
              halfInput.contains("No input available."));

        // ---------- construction ----------
        boolean nullRejected = false;
        try { new HistoryConsole(null); }
        catch (IllegalArgumentException e) { nullRejected = true; }
        check("a null reader is rejected", nullRejected);

        System.out.println("\nPassed: " + passed + "  Failed: " + failed);
        System.exit(failed > 0 ? 1 : 0);
    }
}
