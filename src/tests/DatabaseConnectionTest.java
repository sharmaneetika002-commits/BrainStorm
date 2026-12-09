package tests;

import database.DBConnection;
import database.DatabaseManager;
import database.QuestionDAO;
import models.MCQQuestion;
import models.Question;

import java.nio.file.Paths;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

/**
 * Verifies configuration loading, JDBC error handling, SQL schema tables,
 * foreign key / unique constraints, QuestionDAO retrieval, and multi-player
 * session/history persistence using isolated temporary test rows.
 */
public class DatabaseConnectionTest {

    public static void main(String[] args) {
        System.out.println("=== QuizVerse Database & JDBC Verification ===");

        // 1. Test configuration loading
        try {
            String url = DBConnection.getUrl();
            String username = DBConnection.getUsername();
            assertCondition(url != null && url.contains("quizverse"), "db.url loaded: " + url);
            assertCondition(username != null && !username.isEmpty(), "db.username loaded: " + username);
            System.out.println("[PASS] Configuration loading from config/db.properties");
        } catch (Exception e) {
            System.out.println("[FAIL] Configuration loading failed: " + e.getMessage());
            return;
        }

        // 2. Test invalid credentials / connection failure handling
        try {
            try (Connection ignored = DBConnection.getConnection(
                    "jdbc:mysql://localhost:3306/quizverse?connectTimeout=2000",
                    "nonexistent_test_user",
                    "wrong_password_123")) {
                System.out.println("[FAIL] Invalid credentials unexpectedly succeeded");
            }
        } catch (SQLException expected) {
            System.out.println("[PASS] Invalid credentials handled cleanly with SQLException: "
                    + expected.getMessage());
        }

        try {
            try (Connection ignored = DBConnection.getConnection("", "root", "")) {
                System.out.println("[FAIL] Empty URL unexpectedly succeeded");
            }
        } catch (SQLException expected) {
            System.out.println("[PASS] Empty JDBC URL handled cleanly with SQLException: "
                    + expected.getMessage());
        }

        // 3. Test live MySQL connection (and initialize schema if needed)
        boolean liveConnected = DBConnection.testConnection();
        if (!liveConnected) {
            // Check if server is reachable without the quizverse schema selected yet
            String baseServerUrl = extractServerUrl(DBConnection.getUrl());
            System.out.println("[INFO] Configured database not immediately reachable. Checking MySQL server at "
                    + baseServerUrl);
            try (Connection serverConn = connectWithConfiguredUser(baseServerUrl)) {
                System.out.println("[INFO] MySQL server is reachable; running quizverse_schema.sql...");
                DatabaseManager.executeSqlScript(serverConn, resolveProjectFile("database", "quizverse_schema.sql"));
                liveConnected = DBConnection.testConnection();
            } catch (Exception e) {
                System.out.println("[SKIP/BLOCKED] Live MySQL tests could not run: " + e.getMessage());
                return;
            }
        }

        if (!liveConnected) {
            System.out.println("[FAIL] Live database connection failed even after schema check.");
            return;
        }
        System.out.println("[PASS] Live MySQL database connection succeeded");

        runLiveDatabaseTests();
    }

    private static Connection connectWithConfiguredUser(String serverUrl) throws SQLException {
        // Read credentials via DBConnection test helper by loading config file properties
        java.util.Properties props = new java.util.Properties();
        try (java.io.InputStream in = java.nio.file.Files.newInputStream(resolveProjectFile("config", "db.properties"))) {
            props.load(in);
        } catch (java.io.IOException e) {
            throw new SQLException("Unable to read config/db.properties", e);
        }
        return DBConnection.getConnection(
                serverUrl,
                props.getProperty("db.username", "").trim(),
                props.getProperty("db.password", "")
        );
    }

    private static java.nio.file.Path resolveProjectFile(String dir, String file) {
        java.nio.file.Path current = Paths.get("").toAbsolutePath().normalize();
        for (int i = 0; i < 4 && current != null; i++) {
            java.nio.file.Path candidate = current.resolve(dir).resolve(file);
            if (java.nio.file.Files.isRegularFile(candidate)) {
                return candidate;
            }
            current = current.getParent();
        }
        return Paths.get(dir, file);
    }

    private static String extractServerUrl(String fullUrl) {
        int queryIdx = fullUrl.indexOf('?');
        String withoutQuery = queryIdx >= 0 ? fullUrl.substring(0, queryIdx) : fullUrl;
        String query = queryIdx >= 0 ? fullUrl.substring(queryIdx) : "";
        int lastSlash = withoutQuery.lastIndexOf('/');
        if (lastSlash > "jdbc:mysql://".length()) {
            return withoutQuery.substring(0, lastSlash + 1) + query;
        }
        return fullUrl;
    }

    private static void runLiveDatabaseTests() {
        List<Integer> createdUserIds = new ArrayList<>();
        List<Integer> createdSessionIds = new ArrayList<>();
        List<Integer> createdQuestionIds = new ArrayList<>();
        String uniqueSuffix = String.valueOf(System.currentTimeMillis());

        try (Connection conn = DBConnection.getConnection()) {
            // 4. Verify schema & table creation
            DatabaseManager.executeSqlScript(conn, resolveProjectFile("database", "quizverse_schema.sql"));
            String[] tables = {"users", "game_sessions", "game_history", "questions"};
            for (String table : tables) {
                assertCondition(DatabaseManager.tableExists(conn, table),
                        "Table missing: " + table);
            }
            System.out.println("[PASS] Schema applied and all 4 tables verified (users, game_sessions, game_history, questions)");

            // 5. Insert and retrieve users
            int user1Id = DatabaseManager.executeInsertAndGetId(
                    conn,
                    "INSERT INTO users (name, email, password_hash) VALUES (?, ?, ?)",
                    "Test Player One",
                    "test1_" + uniqueSuffix + "@quizverse.local",
                    "hash_placeholder_1"
            );
            createdUserIds.add(user1Id);

            int user2Id = DatabaseManager.executeInsertAndGetId(
                    conn,
                    "INSERT INTO users (name, email, password_hash) VALUES (?, ?, ?)",
                    "Test Player Two",
                    "test2_" + uniqueSuffix + "@quizverse.local",
                    "hash_placeholder_2"
            );
            createdUserIds.add(user2Id);

            try (PreparedStatement ps = conn.prepareStatement(
                    "SELECT user_id, name, email FROM users WHERE user_id = ?")) {
                ps.setInt(1, user1Id);
                try (ResultSet rs = ps.executeQuery()) {
                    assertCondition(rs.next(), "Inserted user not found");
                    assertCondition("Test Player One".equals(rs.getString("name")), "User name mismatch");
                }
            }
            System.out.println("[PASS] User insert and retrieval verified");

            // 6. Insert a question and retrieve via QuestionDAO
            String testCategory = "__DB_TEST_" + uniqueSuffix + "__";
            int questionId = DatabaseManager.executeInsertAndGetId(
                    conn,
                    "INSERT INTO questions (category, difficulty, question_text, option_a, option_b, option_c, option_d, correct_option, marks) "
                            + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
                    testCategory,
                    "Easy",
                    "Which keyword creates a subclass in Java?",
                    "implements",
                    "extends",
                    "inherits",
                    "super",
                    "B",
                    10
            );
            createdQuestionIds.add(questionId);

            QuestionDAO questionDAO = new QuestionDAO();
            List<Question> fetchedQuestions = questionDAO.getQuestionsByCategoryAndDifficulty(testCategory, "Easy");
            assertCondition(fetchedQuestions.size() == 1,
                    "Expected 1 test question from QuestionDAO, got " + fetchedQuestions.size());
            MCQQuestion mcq = (MCQQuestion) fetchedQuestions.get(0);
            assertCondition(mcq.checkAnswer("B"), "QuestionDAO correct answer mapping failed");
            System.out.println("[PASS] Question insert and QuestionDAO retrieval verified");

            // 7. Record a game session and multiple players' game_history under that session
            int sessionId = DatabaseManager.executeInsertAndGetId(
                    conn,
                    "INSERT INTO game_sessions (category, difficulty, status) VALUES (?, ?, ?)",
                    testCategory,
                    "Easy",
                    "IN_PROGRESS"
            );
            createdSessionIds.add(sessionId);

            DatabaseManager.executeInTransaction(txConn -> {
                DatabaseManager.executeInsertAndGetId(
                        txConn,
                        "INSERT INTO game_history (user_id, session_id, score, correct_answers, total_questions, completion_status) "
                                + "VALUES (?, ?, ?, ?, ?, ?)",
                        user1Id, sessionId, 80, 8, 10, "COMPLETED"
                );
                DatabaseManager.executeInsertAndGetId(
                        txConn,
                        "INSERT INTO game_history (user_id, session_id, score, correct_answers, total_questions, completion_status) "
                                + "VALUES (?, ?, ?, ?, ?, ?)",
                        user2Id, sessionId, 60, 6, 10, "COMPLETED"
                );
                DatabaseManager.executeUpdate(
                        txConn,
                        "UPDATE game_sessions SET status = ? WHERE session_id = ?",
                        "COMPLETED", sessionId
                );
            });

            try (PreparedStatement ps = conn.prepareStatement(
                    "SELECT u.name, gh.score, gs.status "
                            + "FROM game_history gh "
                            + "JOIN users u ON gh.user_id = u.user_id "
                            + "JOIN game_sessions gs ON gh.session_id = gs.session_id "
                            + "WHERE gh.session_id = ? ORDER BY gh.score DESC")) {
                ps.setInt(1, sessionId);
                try (ResultSet rs = ps.executeQuery()) {
                    int rowCount = 0;
                    while (rs.next()) {
                        rowCount++;
                        assertCondition("COMPLETED".equals(rs.getString("status")),
                                "Updated session status mismatch");
                    }
                    assertCondition(rowCount == 2,
                            "Expected 2 game_history rows for multiplayer session, got " + rowCount);
                }
            }
            System.out.println("[PASS] Game session, multiplayer game_history, transaction, and record update verified");

            // 8. Verify foreign key and unique constraints
            boolean fkRejected = false;
            try {
                DatabaseManager.executeUpdate(
                        conn,
                        "INSERT INTO game_history (user_id, session_id, score, correct_answers, total_questions) "
                                + "VALUES (?, ?, ?, ?, ?)",
                        -999, sessionId, 10, 1, 10
                );
            } catch (SQLException expected) {
                fkRejected = true;
            }
            assertCondition(fkRejected, "Foreign key constraint did not reject invalid user_id");
            System.out.println("[PASS] Foreign key constraint verified");

            boolean uniqueRejected = false;
            try {
                DatabaseManager.executeUpdate(
                        conn,
                        "INSERT INTO game_history (user_id, session_id, score, correct_answers, total_questions) "
                                + "VALUES (?, ?, ?, ?, ?)",
                        user1Id, sessionId, 90, 9, 10
                );
            } catch (SQLException expected) {
                uniqueRejected = true;
            }
            assertCondition(uniqueRejected, "Unique constraint (session_id, user_id) did not reject duplicate");
            System.out.println("[PASS] Unique constraint verified");

        } catch (Exception e) {
            System.out.println("[FAIL] Live database test failed: " + e.getMessage());
            e.printStackTrace();
        } finally {
            cleanupTestData(createdSessionIds, createdUserIds, createdQuestionIds);
        }
    }

    private static void cleanupTestData(
            List<Integer> sessionIds,
            List<Integer> userIds,
            List<Integer> questionIds) {
        try (Connection conn = DBConnection.getConnection()) {
            for (Integer sessionId : sessionIds) {
                DatabaseManager.executeUpdate(conn, "DELETE FROM game_sessions WHERE session_id = ?", sessionId);
            }
            for (Integer userId : userIds) {
                DatabaseManager.executeUpdate(conn, "DELETE FROM users WHERE user_id = ?", userId);
            }
            for (Integer questionId : questionIds) {
                DatabaseManager.executeUpdate(conn, "DELETE FROM questions WHERE question_id = ?", questionId);
            }
            System.out.println("[INFO] Temporary test records cleaned up");
        } catch (SQLException e) {
            System.err.println("[WARN] Cleanup encountered an error: " + e.getMessage());
        }
    }

    private static void assertCondition(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
