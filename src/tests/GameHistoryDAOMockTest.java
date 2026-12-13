package tests;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import database.GameHistoryDAO;
import models.GameSessionResult;
import models.PlayerResult;

/**
 * Tests GameHistoryDAO WITHOUT a database, using a fake JDBC connection that
 * records everything the DAO does. It proves the SQL, the parameters and the
 * transaction behaviour (commit / rollback). It does NOT prove that MySQL
 * accepts the SQL: tests.GameHistoryDAOTest does that when MySQL is running.
 *
 * Run:  java -cp "out;lib/*" tests.GameHistoryDAOMockTest
 */
public class GameHistoryDAOMockTest {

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

    // ---------------- fake JDBC objects ----------------

    private static class FakeDb {
        final List<String> events = new ArrayList<>();
        int executeUpdateCalls = 0;
        int failOnUpdateNumber = -1;      // fail on this executeUpdate call
        boolean connectionClosed = false;
        final int generatedSessionId = 77;
    }

    private static Connection fakeConnection(FakeDb db) {

        InvocationHandler handler = (proxy, method, args) -> {
            switch (method.getName()) {
                case "setAutoCommit":
                    db.events.add("setAutoCommit(" + args[0] + ")");
                    return null;
                case "commit":
                    db.events.add("commit");
                    return null;
                case "rollback":
                    db.events.add("rollback");
                    return null;
                case "close":
                    db.events.add("close");
                    db.connectionClosed = true;
                    return null;
                case "prepareStatement":
                    db.events.add("sql: " + args[0]);
                    return fakeStatement(db);
                default:
                    return defaultValue(method.getReturnType());
            }
        };

        return (Connection) Proxy.newProxyInstance(
            GameHistoryDAOMockTest.class.getClassLoader(),
            new Class<?>[]{Connection.class}, handler);
    }

    private static PreparedStatement fakeStatement(FakeDb db) {

        List<Object> params = new ArrayList<>();

        InvocationHandler handler = (proxy, method, args) -> {
            switch (method.getName()) {
                case "setObject":
                    int index = (Integer) args[0];
                    while (params.size() < index) params.add(null);
                    params.set(index - 1, args[1]);
                    return null;
                case "executeUpdate":
                    db.executeUpdateCalls++;
                    db.events.add("params: " + params);
                    if (db.executeUpdateCalls == db.failOnUpdateNumber) {
                        throw new SQLException("simulated database failure");
                    }
                    return 1;
                case "getGeneratedKeys":
                    return fakeKeys(db);
                default:
                    return defaultValue(method.getReturnType());
            }
        };

        return (PreparedStatement) Proxy.newProxyInstance(
            GameHistoryDAOMockTest.class.getClassLoader(),
            new Class<?>[]{PreparedStatement.class}, handler);
    }

    private static ResultSet fakeKeys(FakeDb db) {

        boolean[] read = {false};

        InvocationHandler handler = (proxy, method, args) -> {
            switch (method.getName()) {
                case "next":
                    boolean has = !read[0];
                    read[0] = true;
                    return has;
                case "getInt":
                    return db.generatedSessionId;
                default:
                    return defaultValue(method.getReturnType());
            }
        };

        return (ResultSet) Proxy.newProxyInstance(
            GameHistoryDAOMockTest.class.getClassLoader(),
            new Class<?>[]{ResultSet.class}, handler);
    }

    private static Object defaultValue(Class<?> type) {
        if (type == boolean.class) return false;
        if (type == int.class) return 0;
        if (type == long.class) return 0L;
        return null;
    }

    // ---------------- helpers ----------------

    private static GameSessionResult sampleSession() {
        List<PlayerResult> rows = new ArrayList<>();
        rows.add(new PlayerResult(11, "Asha", 15, 2, 10,
                PlayerResult.COMPLETED));
        rows.add(new PlayerResult(12, "Ravi", 10, 1, 10,
                PlayerResult.INCOMPLETE));
        return new GameSessionResult("Java", "Medium",
                GameSessionResult.COMPLETED, rows);
    }

    private static int indexOf(List<String> events, String text) {
        for (int i = 0; i < events.size(); i++) {
            if (events.get(i).equals(text)) return i;
        }
        return -1;
    }

    public static void main(String[] args) {

        // ---------- successful save ----------
        FakeDb db = new FakeDb();
        GameHistoryDAO dao = new GameHistoryDAO(() -> fakeConnection(db));
        int id = -1;
        try {
            id = dao.saveSession(sampleSession());
        } catch (SQLException e) {
            System.out.println("unexpected: " + e);
        }

        System.out.println("events: " + db.events);

        check("returns the generated session ID (77)", id == 77);
        check("auto-commit is switched off first (transaction)",
              db.events.size() > 0
              && db.events.get(0).equals("setAutoCommit(false)"));
        check("session inserted into game_sessions",
              db.events.contains("sql: " + GameHistoryDAO_INSERT_SESSION()));
        check("session parameters: category, difficulty, status",
              db.events.contains("params: [Java, Medium, COMPLETED]"));
        check("one game_history insert per player (2 + 1 session = 3 updates)",
              db.executeUpdateCalls == 3);
        check("player 1 row uses user 11, session 77, score 15, 2/10, COMPLETED",
              db.events.contains("params: [11, 77, 15, 2, 10, COMPLETED]"));
        check("player 2 row uses user 12, session 77, score 10, 1/10, INCOMPLETE",
              db.events.contains("params: [12, 77, 10, 1, 10, INCOMPLETE]"));
        check("committed exactly once",
              Collections_count(db.events, "commit") == 1);
        check("no rollback on success", indexOf(db.events, "rollback") < 0);
        check("commit happens after the last insert",
              indexOf(db.events, "commit")
                  > db.events.lastIndexOf("params: [12, 77, 10, 1, 10, INCOMPLETE]"));
        check("connection is closed", db.connectionClosed);

        // ---------- failure while saving the 2nd player ----------
        FakeDb bad = new FakeDb();
        bad.failOnUpdateNumber = 3;   // session=1, player1=2, player2=3
        GameHistoryDAO badDao = new GameHistoryDAO(() -> fakeConnection(bad));
        boolean thrown = false;
        try {
            badDao.saveSession(sampleSession());
        } catch (SQLException e) {
            thrown = e.getMessage().contains("simulated");
        }

        check("a failing insert is reported to the caller (SQLException)",
              thrown);
        check("transaction is rolled back after the failure",
              indexOf(bad.events, "rollback") >= 0);
        check("nothing is committed after a failure",
              indexOf(bad.events, "commit") < 0);
        check("connection is closed even after a failure",
              bad.connectionClosed);

        // ---------- failure while saving the session row ----------
        FakeDb bad2 = new FakeDb();
        bad2.failOnUpdateNumber = 1;
        boolean thrown2 = false;
        try {
            new GameHistoryDAO(() -> fakeConnection(bad2))
                .saveSession(sampleSession());
        } catch (SQLException e) {
            thrown2 = true;
        }
        check("failure on the session insert is rolled back too",
              thrown2 && indexOf(bad2.events, "rollback") >= 0
              && indexOf(bad2.events, "commit") < 0);

        // ---------- cannot connect ----------
        boolean connectFailed = false;
        try {
            new GameHistoryDAO(() -> {
                throw new SQLException("cannot connect");
            }).saveSession(sampleSession());
        } catch (SQLException e) {
            connectFailed = e.getMessage().equals("cannot connect");
        }
        check("connection failure reaches the caller as SQLException",
              connectFailed);

        // ---------- bad arguments ----------
        boolean nullRejected = false;
        try { dao.saveSession(null); }
        catch (IllegalArgumentException | SQLException e) {
            nullRejected = e instanceof IllegalArgumentException;
        }
        check("null session is rejected", nullRejected);

        boolean nullSupplierRejected = false;
        try { new GameHistoryDAO(null); }
        catch (IllegalArgumentException e) { nullSupplierRejected = true; }
        check("null connection supplier is rejected", nullSupplierRejected);

        System.out.println("\nPassed: " + passed + "  Failed: " + failed);
        System.exit(failed > 0 ? 1 : 0);
    }

    private static int Collections_count(List<String> list, String text) {
        int n = 0;
        for (String s : list) if (s.equals(text)) n++;
        return n;
    }

    // Same SQL text the DAO uses (kept here so the test fails if it changes)
    private static String GameHistoryDAO_INSERT_SESSION() {
        return "INSERT INTO game_sessions (category, difficulty, status) "
             + "VALUES (?, ?, ?)";
    }
}
