package app;

import java.sql.SQLException;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Scanner;

import auth.AuthenticationService;
import auth.User;
import database.GameHistoryReader;
import models.GameHistoryRecord;

/**
 * The "View Quiz History" screen of the console application.
 * It logs one player in, reads THAT account's saved attempts from the
 * database and prints them. A problem (no history, bad login, database
 * down) is explained on screen and never crashes the program.
 */
public class HistoryConsole {

    private static final DateTimeFormatter DATE_FORMAT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private final GameHistoryReader reader;

    public HistoryConsole(GameHistoryReader reader) {

        if (reader == null) {
            throw new IllegalArgumentException("History reader cannot be null.");
        }

        this.reader = reader;
    }

    // Asks the player to log in, then shows the history of that account
    public void viewHistory(Scanner sc, AuthenticationService auth) {

        System.out.println("\n===== VIEW QUIZ HISTORY =====");
        System.out.println("Log in to see your saved quiz history.");

        System.out.print("Enter email: ");
        String email = readLine(sc);

        if (email == null) {
            System.out.println("No input available.");
            return;
        }

        System.out.print("Enter password: ");
        String password = readLine(sc);

        if (password == null) {
            System.out.println("No input available.");
            return;
        }

        User user;

        try {
            user = auth.login(email, password);
        } catch (SQLException | RuntimeException e) {
            System.out.println("Could not log in: " + e.getMessage());
            System.out.println("Please try again later.");
            return;
        }

        if (user == null) {
            System.out.println("Invalid email or password!");
            return;
        }

        showHistory(user.getUserId(), user.getName());
    }

    // Prints the saved attempts of one account (the logged-in user's ID)
    public void showHistory(int userId, String userName) {

        if (userId <= 0) {
            System.out.println(
                "History is not available: your account could not be "
                + "identified.");
            return;
        }

        List<GameHistoryRecord> history;

        try {
            history = reader.getHistoryForUser(userId);
        } catch (SQLException | RuntimeException e) {
            System.out.println(
                "Could not load your quiz history from the database: "
                + e.getMessage());
            System.out.println("Please try again later.");
            return;
        }

        if (history == null || history.isEmpty()) {
            System.out.println(
                "\nNo quiz history found for " + userName + " yet.");
            System.out.println(
                "Play a quiz and your result will be saved here.");
            return;
        }

        System.out.println(
            "\n===== QUIZ HISTORY: " + userName + " ("
            + history.size() + (history.size() == 1
                ? " attempt" : " attempts") + ", newest first) =====");

        int number = 1;

        for (GameHistoryRecord record : history) {
            System.out.println(formatRecord(number++, record));
        }

        System.out.println("=================================");
    }

    // One attempt as readable text (only stored values are shown)
    static String formatRecord(int number, GameHistoryRecord r) {

        String when = r.getPlayedAt() == null
                ? "date unknown"
                : r.getPlayedAt().format(DATE_FORMAT);

        return "[" + number + "] " + when + "  -  "
            + orUnknown(r.getCategory()) + " (" + orUnknown(r.getDifficulty())
            + ")\n"
            + "    Player  : " + orUnknown(r.getPlayerName()) + "\n"
            + "    Score   : " + r.getScore() + "\n"
            + "    Correct : " + r.getCorrectAnswers() + " of "
            + r.getTotalQuestions() + " questions\n"
            + "    Status  : "
            + describeStatus(r.getCompletionStatus(), r.getSessionStatus());
    }

    // The stored status values, with a short explanation for the known ones
    static String describeStatus(String completionStatus,
                                 String sessionStatus) {

        String text;

        if ("COMPLETED".equals(completionStatus)) {
            text = "COMPLETED";
        } else if ("INCOMPLETE".equals(completionStatus)) {
            text = "INCOMPLETE (quit before the end)";
        } else {
            text = orUnknown(completionStatus);
        }

        if ("ABANDONED".equals(sessionStatus)) {
            text += " - game ABANDONED (all players quit)";
        }

        return text;
    }

    private static String orUnknown(String value) {
        return value == null || value.trim().isEmpty() ? "unknown" : value;
    }

    private static String readLine(Scanner sc) {
        return sc.hasNextLine() ? sc.nextLine() : null;
    }
}
