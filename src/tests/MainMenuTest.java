package tests;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Scanner;

import app.MainMenu;

/**
 * Tests the start menu (1 Play Quiz / 2 View Quiz History / 3 Exit) with
 * scripted keyboard input. No database needed.
 *
 * Run:  java -cp "out;lib/*" tests.MainMenuTest
 */
public class MainMenuTest {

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

    private static int count(String text, String part) {
        int n = 0;
        for (int i = text.indexOf(part); i >= 0; i = text.indexOf(part, i + 1)) {
            n++;
        }
        return n;
    }

    private static class Result {
        final List<String> calls = new ArrayList<>();
        String output;
    }

    // Runs the menu with the typed text; records which actions were called
    private static Result run(String typed, RuntimeException historyFails) {
        Result result = new Result();
        PrintStream real = System.out;
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        System.setOut(new PrintStream(buffer, true));
        try {
            new MainMenu(new Scanner(typed),
                () -> result.calls.add("play"),
                () -> {
                    result.calls.add("history");
                    if (historyFails != null) throw historyFails;
                }).run();
        } finally {
            System.setOut(real);
        }
        result.output = buffer.toString();
        return result;
    }

    public static void main(String[] args) {

        Result menu = run("3\n", null);
        check("menu offers 1. Play Quiz",
              menu.output.contains("1. Play Quiz"));
        check("menu offers 2. View Quiz History",
              menu.output.contains("2. View Quiz History"));
        check("menu offers 3. Exit", menu.output.contains("3. Exit"));

        check("3 exits without calling anything",
              menu.calls.isEmpty() && menu.output.contains("Goodbye!"));

        Result play = run("1\n", null);
        check("1 starts the existing quiz flow once",
              play.calls.equals(List.of("play")));
        check("after the quiz the menu does not ask again (as before)",
              count(play.output, "MAIN MENU") == 1);

        Result history = run("2\n3\n", null);
        check("2 opens the history screen",
              history.calls.equals(List.of("history")));
        check("after history the menu is shown again, then 3 exits",
              count(history.output, "MAIN MENU") == 2
              && history.output.contains("Goodbye!"));

        Result twice = run("2\n2\n3\n", null);
        check("history can be viewed several times",
              twice.calls.equals(List.of("history", "history")));

        Result both = run("2\n1\n", null);
        check("history first, then play: both run in that order",
              both.calls.equals(List.of("history", "play")));

        Result invalid = run("x\n\n9\n0\n3\n", null);
        check("invalid input is rejected 4 times with a message",
              count(invalid.output, "Invalid choice! Please enter 1, 2 or 3.")
                  == 4);
        check("invalid input calls nothing", invalid.calls.isEmpty());

        Result spaced = run(" 2 \n3\n", null);
        check("spaces around the choice are ignored",
              spaced.calls.equals(List.of("history")));

        Result eof = run("", null);
        check("no input at all exits safely, nothing called",
              eof.calls.isEmpty() && eof.output.contains("Exiting safely"));

        Result eofAfter = run("2\n", null);
        check("input ending after history exits safely",
              eofAfter.calls.equals(List.of("history"))
              && eofAfter.output.contains("Exiting safely"));

        Result failing = run("2\n3\n", new IllegalStateException("boom"));
        check("a failing history screen does not crash the menu",
              failing.calls.equals(List.of("history"))
              && failing.output.contains("Could not show the history: boom"));
        check("the menu keeps working after a history failure",
              failing.output.contains("Goodbye!"));

        boolean nullScannerRejected = false;
        boolean nullActionRejected = false;
        try { new MainMenu(null, () -> { }, () -> { }); }
        catch (IllegalArgumentException e) { nullScannerRejected = true; }
        try { new MainMenu(new Scanner(""), null, () -> { }); }
        catch (IllegalArgumentException e) { nullActionRejected = true; }
        boolean rejected = nullScannerRejected && nullActionRejected;
        check("null scanner or action is rejected", rejected);

        System.out.println("\nPassed: " + passed + "  Failed: " + failed);
        System.exit(failed > 0 ? 1 : 0);
    }
}
