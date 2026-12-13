package tests;

import database.DBConnection;
import database.DatabaseManager;
import database.GameHistoryDAO;
import models.GameHistoryRecord;
import models.GameSessionResult;
import models.PlayerResult;

import java.sql.Connection;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * LIVE MySQL test for reading history with GameHistoryDAO. It needs MySQL
 * running, the quizverse schema installed and config/db.properties filled in.
 * If the database cannot be reached it prints SKIPPED and does nothing
 * (that is NOT a pass: run it on your machine).
 *
 * It creates temporary users and sessions, saves results with the real
 * saveSession(), reads them back with getHistoryForUser(), then deletes
 * everything it created.
 *
 * Run:  java -cp "out;lib/*" tests.GameHistoryRetrievalLiveTest
 */
public class GameHistoryRetrievalLiveTest {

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

        boolean reachable;
        try {
            reachable = DBConnection.testConnection();
        } catch (RuntimeException e) {
            System.out.println("[SKIPPED] Database configuration problem: "
                    + e.getMessage());
            return;
        }
        if (!reachable) {
            System.out.println("[SKIPPED] MySQL is not reachable, so the "
                    + "live history-retrieval test was NOT run.");
            return;
        }

        String tag = "ZZHIST-" + System.currentTimeMillis();
        List<Integer> userIds = new ArrayList<>();

        try (Connection con = DBConnection.getConnection()) {

            // three temporary users: A and B play, C never plays
            for (String who : new String[]{"A", "B", "C"}) {
                userIds.add(DatabaseManager.executeInsertAndGetId(con,
                    "INSERT INTO users (name, email, password_hash) "
                    + "VALUES (?, ?, ?)",
                    "Hist" + who, tag.toLowerCase() + "-" + who + "@test.local",
                    "x:y"));
            }
            int a = userIds.get(0);
            int b = userIds.get(1);
            int c = userIds.get(2);

            GameHistoryDAO dao = new GameHistoryDAO();

            // session 1: A finishes, B quits (multiplayer)
            List<PlayerResult> s1 = new ArrayList<>();
            s1.add(new PlayerResult(a, "HistA", 80, 8, 10,
                    PlayerResult.COMPLETED));
            s1.add(new PlayerResult(b, "HistB", 30, 3, 10,
                    PlayerResult.INCOMPLETE));
            int session1 = dao.saveSession(new GameSessionResult(
                    tag + "-1", "Easy", GameSessionResult.COMPLETED, s1));

            // session 2: A alone, quits -> game abandoned (saved later)
            List<PlayerResult> s2 = new ArrayList<>();
            s2.add(new PlayerResult(a, "HistA", 0, 0, 10,
                    PlayerResult.INCOMPLETE));
            int session2 = dao.saveSession(new GameSessionResult(
                    tag + "-2", "Hard", GameSessionResult.ABANDONED, s2));

            List<GameHistoryRecord> historyA = dao.getHistoryForUser(a);
            List<GameHistoryRecord> historyB = dao.getHistoryForUser(b);
            List<GameHistoryRecord> historyC = dao.getHistoryForUser(c);

            check("A has exactly 2 attempts", historyA.size() == 2);
            check("B has exactly 1 attempt (own row of the shared session)",
                  historyB.size() == 1);
            check("C has no history: empty list", historyC.isEmpty());

            check("newest attempt comes first (session 2 before session 1)",
                  historyA.size() == 2
                  && historyA.get(0).getSessionId() == session2
                  && historyA.get(1).getSessionId() == session1);

            GameHistoryRecord first = historyA.get(1);
            check("A's finished attempt is mapped correctly",
                  first.getPlayerName().equals("HistA")
                  && first.getCategory().equals(tag + "-1")
                  && first.getDifficulty().equals("Easy")
                  && first.getSessionStatus().equals("COMPLETED")
                  && first.getScore() == 80
                  && first.getCorrectAnswers() == 8
                  && first.getTotalQuestions() == 10
                  && first.getCompletionStatus().equals("COMPLETED"));
            check("the date and time were stored by MySQL",
                  first.getPlayedAt() != null
                  && first.getPlayedAt().isAfter(
                         LocalDateTime.now().minusDays(1)));

            check("A's abandoned attempt keeps INCOMPLETE / ABANDONED",
                  historyA.get(0).getCompletionStatus().equals("INCOMPLETE")
                  && historyA.get(0).getSessionStatus().equals("ABANDONED"));

            check("B sees only B's own numbers for the shared session",
                  historyB.get(0).getPlayerName().equals("HistB")
                  && historyB.get(0).getScore() == 30
                  && historyB.get(0).getCorrectAnswers() == 3
                  && historyB.get(0).getCompletionStatus().equals("INCOMPLETE"));
            check("B cannot see A's records",
                  historyB.stream().noneMatch(r ->
                      r.getPlayerName().equals("HistA")
                      || r.getSessionId() == session2));
            check("A cannot see B's records",
                  historyA.stream().noneMatch(r ->
                      r.getPlayerName().equals("HistB")));

        } catch (Exception e) {
            failed++;
            System.out.println("FAIL: unexpected error: " + e);
            e.printStackTrace(System.out);
        } finally {
            try (Connection con = DBConnection.getConnection()) {
                // game_history rows are removed by ON DELETE CASCADE
                DatabaseManager.executeUpdate(con,
                    "DELETE FROM game_sessions WHERE category LIKE ?",
                    tag + "%");
                for (int id : userIds) {
                    DatabaseManager.executeUpdate(con,
                        "DELETE FROM users WHERE user_id = ?", id);
                }
                System.out.println("[INFO] Temporary test records cleaned up");
            } catch (Exception e) {
                System.out.println("[WARN] Cleanup problem: " + e.getMessage());
            }
        }

        System.out.println("\nPassed: " + passed + "  Failed: " + failed);
        System.exit(failed > 0 ? 1 : 0);
    }
}
