package tests;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import database.GameHistoryDAO;
import models.GameHistoryRecord;

/**
 * Tests GameHistoryDAO.getHistoryForUser() WITHOUT a database, using a fake
 * JDBC connection. It checks the SQL, the bound user ID, the mapping of rows
 * to GameHistoryRecord, the error handling and that resources are closed.
 *
 * The fake database emulates "WHERE gh.user_id = ?" by returning only the
 * rows of the user ID the DAO bound. That the REAL MySQL query filters
 * correctly is checked by tests.GameHistoryRetrievalLiveTest.
 *
 * Run:  java -cp "out;lib/*" tests.GameHistoryRetrievalMockTest
 */
public class GameHistoryRetrievalMockTest {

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

    // ---------------- fake JDBC ----------------

    private static class FakeDb {
        // rows stored per user (what the real table would hold)
        final Map<Integer, List<Map<String, Object>>> rowsByUser =
                new HashMap<>();
        final List<String> sqls = new ArrayList<>();
        final List<Integer> boundUserIds = new ArrayList<>();
        int connectionsOpened = 0;
        boolean connectionClosed, statementClosed, resultSetClosed;
        boolean failOnExecute = false;
    }

    private static Map<String, Object> row(int gameId, int sessionId,
            String name, String category, String difficulty,
            String sessionStatus, int score, int correct, int total,
            String completion, Timestamp playedAt) {
        Map<String, Object> m = new HashMap<>();
        m.put("game_id", gameId);
        m.put("session_id", sessionId);
        m.put("name", name);
        m.put("category", category);
        m.put("difficulty", difficulty);
        m.put("session_status", sessionStatus);
        m.put("score", score);
        m.put("correct_answers", correct);
        m.put("total_questions", total);
        m.put("completion_status", completion);
        m.put("played_at", playedAt);
        return m;
    }

    private static Connection fakeConnection(FakeDb db) {
        db.connectionsOpened++;
        InvocationHandler h = (proxy, method, args) -> {
            switch (method.getName()) {
                case "prepareStatement":
                    db.sqls.add((String) args[0]);
                    return fakeStatement(db);
                case "close":
                    db.connectionClosed = true;
                    return null;
                default:
                    return defaultValue(method.getReturnType());
            }
        };
        return (Connection) Proxy.newProxyInstance(
            GameHistoryRetrievalMockTest.class.getClassLoader(),
            new Class<?>[]{Connection.class}, h);
    }

    private static PreparedStatement fakeStatement(FakeDb db) {
        InvocationHandler h = (proxy, method, args) -> {
            switch (method.getName()) {
                case "setInt":
                    db.boundUserIds.add((Integer) args[1]);
                    return null;
                case "executeQuery":
                    if (db.failOnExecute) {
                        throw new SQLException("simulated query failure");
                    }
                    int user = db.boundUserIds.get(db.boundUserIds.size() - 1);
                    return fakeResultSet(db,
                        db.rowsByUser.getOrDefault(user, new ArrayList<>()));
                case "close":
                    db.statementClosed = true;
                    return null;
                default:
                    return defaultValue(method.getReturnType());
            }
        };
        return (PreparedStatement) Proxy.newProxyInstance(
            GameHistoryRetrievalMockTest.class.getClassLoader(),
            new Class<?>[]{PreparedStatement.class}, h);
    }

    private static ResultSet fakeResultSet(FakeDb db,
            List<Map<String, Object>> rows) {
        int[] position = {-1};
        InvocationHandler h = (proxy, method, args) -> {
            switch (method.getName()) {
                case "next":
                    position[0]++;
                    return position[0] < rows.size();
                case "getInt": {
                    Object v = rows.get(position[0]).get((String) args[0]);
                    return v == null ? 0 : (Integer) v;
                }
                case "getString":
                    return (String) rows.get(position[0]).get((String) args[0]);
                case "getTimestamp":
                    return (Timestamp) rows.get(position[0]).get((String) args[0]);
                case "close":
                    db.resultSetClosed = true;
                    return null;
                default:
                    return defaultValue(method.getReturnType());
            }
        };
        return (ResultSet) Proxy.newProxyInstance(
            GameHistoryRetrievalMockTest.class.getClassLoader(),
            new Class<?>[]{ResultSet.class}, h);
    }

    private static Object defaultValue(Class<?> type) {
        if (type == boolean.class) return false;
        if (type == int.class) return 0;
        if (type == long.class) return 0L;
        return null;
    }

    private static Timestamp ts(int h, int min) {
        return Timestamp.valueOf(LocalDateTime.of(2026, 12, 13, h, min, 0));
    }

    public static void main(String[] args) {

        FakeDb db = new FakeDb();

        // user 5 (Asha): three attempts, newest first (as the SQL would order)
        db.rowsByUser.put(5, new ArrayList<>(List.of(
            row(103, 53, "Asha", "DBMS", "Hard", "ABANDONED",
                0, 0, 10, "INCOMPLETE", ts(16, 30)),
            row(102, 52, "Asha", "JavaScript", "Medium", "COMPLETED",
                30, 3, 10, "INCOMPLETE", ts(15, 0)),
            row(101, 51, "Asha", "Java", "Easy", "COMPLETED",
                85, 9, 10, "COMPLETED", ts(14, 5)))));

        // user 6 (Ravi): one attempt, in a session he shared with Asha
        db.rowsByUser.put(6, new ArrayList<>(List.of(
            row(201, 51, "Ravi", "Java", "Easy", "COMPLETED",
                60, 6, 10, "COMPLETED", ts(14, 5)))));

        // user 8: has a row whose time is missing
        db.rowsByUser.put(8, new ArrayList<>(List.of(
            row(301, 90, "Meera", "C Programming", "Easy", "COMPLETED",
                10, 1, 10, "COMPLETED", null))));

        GameHistoryDAO dao = new GameHistoryDAO(() -> fakeConnection(db));

        // ---------- successful retrieval ----------
        List<GameHistoryRecord> asha = null;
        try {
            asha = dao.getHistoryForUser(5);
        } catch (SQLException e) {
            System.out.println("unexpected: " + e);
        }

        String sql = db.sqls.isEmpty() ? "" : db.sqls.get(0);

        check("one query was run", db.sqls.size() == 1);
        check("SQL filters by the user: WHERE gh.user_id = ?",
              sql.contains("WHERE gh.user_id = ?"));
        check("SQL uses a placeholder, no user ID is written into the text",
              !sql.matches(".*user_id\\s*=\\s*\\d.*"));
        check("SQL reads game_history joined with users and game_sessions",
              sql.contains("FROM game_history gh")
              && sql.contains("JOIN users u ON gh.user_id = u.user_id")
              && sql.contains("JOIN game_sessions gs "
                              + "ON gh.session_id = gs.session_id"));
        check("SQL sorts newest first",
              sql.contains("ORDER BY gh.played_at DESC, gh.game_id DESC"));
        check("the logged-in user's ID (5) was bound to the query",
              db.boundUserIds.equals(List.of(5)));
        check("multiple attempts are returned (3)",
              asha != null && asha.size() == 3);
        check("database order is kept (newest first)",
              asha != null && asha.get(0).getGameId() == 103
              && asha.get(1).getGameId() == 102
              && asha.get(2).getGameId() == 101);

        GameHistoryRecord completed = asha == null ? null : asha.get(2);
        check("COMPLETED record: every field is mapped correctly",
              completed != null
              && completed.getGameId() == 101
              && completed.getSessionId() == 51
              && completed.getPlayerName().equals("Asha")
              && completed.getCategory().equals("Java")
              && completed.getDifficulty().equals("Easy")
              && completed.getSessionStatus().equals("COMPLETED")
              && completed.getScore() == 85
              && completed.getCorrectAnswers() == 9
              && completed.getTotalQuestions() == 10
              && completed.getCompletionStatus().equals("COMPLETED"));
        check("played_at is mapped to the exact date and time",
              completed != null && completed.getPlayedAt()
                  .equals(LocalDateTime.of(2026, 12, 13, 14, 5, 0)));
        check("INCOMPLETE (quit) record keeps its status and numbers",
              asha != null && asha.get(1).getCompletionStatus()
                  .equals("INCOMPLETE")
              && asha.get(1).getScore() == 30
              && asha.get(1).getCorrectAnswers() == 3);
        check("ABANDONED session status is mapped",
              asha != null && asha.get(0).getSessionStatus()
                  .equals("ABANDONED"));
        check("connection, statement and result set were all closed",
              db.connectionClosed && db.statementClosed
              && db.resultSetClosed);

        // ---------- filtering: one player cannot see another's records ----------
        List<GameHistoryRecord> ravi = null;
        try {
            ravi = dao.getHistoryForUser(6);
        } catch (SQLException e) {
            System.out.println("unexpected: " + e);
        }
        check("the second user's ID (6) was bound",
              db.boundUserIds.equals(List.of(5, 6)));
        check("Ravi gets only his own single record",
              ravi != null && ravi.size() == 1
              && ravi.get(0).getPlayerName().equals("Ravi")
              && ravi.get(0).getGameId() == 201);
        check("Ravi sees none of Asha's records",
              ravi != null && ravi.stream().noneMatch(r ->
                  r.getPlayerName().equals("Asha")
                  || r.getGameId() >= 101 && r.getGameId() <= 103));
        check("Asha's list contains none of Ravi's records",
              asha != null && asha.stream().noneMatch(r ->
                  r.getPlayerName().equals("Ravi") || r.getGameId() == 201));
        check("a shared session appears in both histories, each with own score",
              asha != null && ravi != null
              && asha.get(2).getSessionId() == ravi.get(0).getSessionId()
              && asha.get(2).getScore() != ravi.get(0).getScore());

        // ---------- empty history ----------
        List<GameHistoryRecord> none = null;
        try {
            none = dao.getHistoryForUser(7);
        } catch (SQLException e) {
            System.out.println("unexpected: " + e);
        }
        check("a user with no history gets an empty list (not null, no error)",
              none != null && none.isEmpty());

        // ---------- missing timestamp ----------
        List<GameHistoryRecord> meera = null;
        try {
            meera = dao.getHistoryForUser(8);
        } catch (SQLException e) {
            System.out.println("unexpected: " + e);
        }
        check("a missing played_at is mapped to null (nothing invented)",
              meera != null && meera.size() == 1
              && meera.get(0).getPlayedAt() == null);

        // ---------- invalid user ID ----------
        FakeDb untouched = new FakeDb();
        GameHistoryDAO strict = new GameHistoryDAO(
            () -> fakeConnection(untouched));
        boolean zeroRejected = false, negativeRejected = false;
        try { strict.getHistoryForUser(0); }
        catch (IllegalArgumentException | SQLException e) {
            zeroRejected = e instanceof IllegalArgumentException;
        }
        try { strict.getHistoryForUser(-4); }
        catch (IllegalArgumentException | SQLException e) {
            negativeRejected = e instanceof IllegalArgumentException;
        }
        check("user ID 0 is rejected", zeroRejected);
        check("negative user ID is rejected", negativeRejected);
        check("no database connection is even opened for an invalid ID",
              untouched.connectionsOpened == 0);

        // ---------- database failures ----------
        FakeDb failing = new FakeDb();
        failing.failOnExecute = true;
        boolean sqlFailure = false;
        try {
            new GameHistoryDAO(() -> fakeConnection(failing))
                .getHistoryForUser(5);
        } catch (SQLException e) {
            sqlFailure = e.getMessage().contains("simulated query failure");
        }
        check("a failing query is reported as SQLException", sqlFailure);
        check("connection and statement are closed after a failed query",
              failing.connectionClosed && failing.statementClosed);

        boolean connectFailure = false;
        try {
            new GameHistoryDAO(() -> {
                throw new SQLException("cannot connect");
            }).getHistoryForUser(5);
        } catch (SQLException e) {
            connectFailure = e.getMessage().equals("cannot connect");
        }
        check("a connection failure is reported as SQLException",
              connectFailure);

        System.out.println("\nPassed: " + passed + "  Failed: " + failed);
        System.exit(failed > 0 ? 1 : 0);
    }
}
