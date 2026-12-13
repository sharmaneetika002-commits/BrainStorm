package tests;

import database.DBConnection;
import database.DatabaseManager;
import database.GameHistoryDAO;
import models.GameSessionResult;
import models.PlayerResult;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

/**
 * LIVE MySQL test for GameHistoryDAO. It needs MySQL running, the quizverse
 * schema installed and config/db.properties filled in.
 * If the database cannot be reached, it prints SKIPPED and does nothing
 * (it does NOT count as a pass: run it on your machine).
 *
 * It creates temporary users and sessions and deletes them afterwards.
 * Run:  java -cp "out;lib/*" tests.GameHistoryDAOTest
 */
public class GameHistoryDAOTest {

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

    private static int queryInt(Connection con, String sql, Object... params)
            throws SQLException {
        try (PreparedStatement ps = con.prepareStatement(sql)) {
            for (int i = 0; i < params.length; i++) {
                ps.setObject(i + 1, params[i]);
            }
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getInt(1);
            }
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
                    + "live GameHistoryDAO test was NOT run.");
            return;
        }

        String tag = "ZZTEST-" + System.currentTimeMillis();
        List<Integer> userIds = new ArrayList<>();

        try (Connection con = DBConnection.getConnection()) {

            // two temporary users
            for (int i = 1; i <= 2; i++) {
                userIds.add(DatabaseManager.executeInsertAndGetId(con,
                    "INSERT INTO users (name, email, password_hash) "
                    + "VALUES (?, ?, ?)",
                    "Tester" + i, tag.toLowerCase() + "-" + i + "@test.local",
                    "x:y"));
            }
            int u1 = userIds.get(0);
            int u2 = userIds.get(1);

            GameHistoryDAO dao = new GameHistoryDAO();

            // ---------- a good session ----------
            List<PlayerResult> rows = new ArrayList<>();
            rows.add(new PlayerResult(u1, "Tester1", 80, 8, 10,
                    PlayerResult.COMPLETED));
            rows.add(new PlayerResult(u2, "Tester2", 30, 3, 10,
                    PlayerResult.INCOMPLETE));
            int sessionId = dao.saveSession(new GameSessionResult(
                    tag, "Hard", GameSessionResult.COMPLETED, rows));

            check("saveSession returned a session ID", sessionId > 0);

            try (PreparedStatement ps = con.prepareStatement(
                    "SELECT category, difficulty, status FROM game_sessions "
                    + "WHERE session_id = ?")) {
                ps.setInt(1, sessionId);
                try (ResultSet rs = ps.executeQuery()) {
                    check("session row exists with the right values",
                          rs.next() && rs.getString(1).equals(tag)
                          && rs.getString(2).equals("Hard")
                          && rs.getString(3).equals("COMPLETED"));
                }
            }

            check("two game_history rows were saved",
                  queryInt(con, "SELECT COUNT(*) FROM game_history "
                      + "WHERE session_id = ?", sessionId) == 2);

            try (PreparedStatement ps = con.prepareStatement(
                    "SELECT score, correct_answers, total_questions, "
                    + "completion_status, played_at FROM game_history "
                    + "WHERE session_id = ? AND user_id = ?")) {
                ps.setInt(1, sessionId);
                ps.setInt(2, u2);
                try (ResultSet rs = ps.executeQuery()) {
                    check("the quitter's row has INCOMPLETE and her numbers",
                          rs.next() && rs.getInt(1) == 30
                          && rs.getInt(2) == 3 && rs.getInt(3) == 10
                          && rs.getString(4).equals("INCOMPLETE")
                          && rs.getTimestamp(5) != null);
                }
            }

            // ---------- a failing session must leave NOTHING behind ----------
            String badTag = tag + "-BAD";
            List<PlayerResult> badRows = new ArrayList<>();
            badRows.add(new PlayerResult(u1, "Tester1", 10, 1, 10,
                    PlayerResult.COMPLETED));
            badRows.add(new PlayerResult(2_000_000_000, "Nobody", 0, 0, 10,
                    PlayerResult.COMPLETED));   // no such user -> FK error
            boolean rejected = false;
            try {
                dao.saveSession(new GameSessionResult(badTag, "Easy",
                        GameSessionResult.COMPLETED, badRows));
            } catch (SQLException expected) {
                rejected = true;
            }

            check("invalid user_id makes the save fail", rejected);
            check("rollback: no session row was left behind",
                  queryInt(con, "SELECT COUNT(*) FROM game_sessions "
                      + "WHERE category = ?", badTag) == 0);
            check("rollback: the first player's row was not kept either",
                  queryInt(con, "SELECT COUNT(*) FROM game_history gh "
                      + "JOIN game_sessions gs ON gh.session_id = gs.session_id "
                      + "WHERE gs.category = ?", badTag) == 0);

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
