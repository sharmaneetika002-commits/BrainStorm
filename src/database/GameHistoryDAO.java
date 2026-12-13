package database;

import java.sql.Connection;
import java.sql.SQLException;

import models.GameSessionResult;
import models.PlayerResult;

/**
 * Saves finished quiz sessions into the existing game_sessions and
 * game_history tables (see database/quizverse_schema.sql).
 *
 * One session = one game_sessions row + one game_history row per player,
 * written in ONE transaction: either everything is saved or nothing is.
 */
public class GameHistoryDAO implements GameResultStore {

    /** Gives the DAO a database connection (a test can supply its own). */
    @FunctionalInterface
    public interface ConnectionSupplier {
        Connection get() throws SQLException;
    }

    static final String INSERT_SESSION =
        "INSERT INTO game_sessions (category, difficulty, status) "
        + "VALUES (?, ?, ?)";

    static final String INSERT_HISTORY =
        "INSERT INTO game_history (user_id, session_id, score, "
        + "correct_answers, total_questions, completion_status) "
        + "VALUES (?, ?, ?, ?, ?, ?)";

    private final ConnectionSupplier connections;

    // Normal use: the connection comes from db.properties via DBConnection
    public GameHistoryDAO() {
        this(DBConnection::getConnection);
    }

    public GameHistoryDAO(ConnectionSupplier connections) {

        if (connections == null) {
            throw new IllegalArgumentException(
                "Connection supplier cannot be null.");
        }

        this.connections = connections;
    }

    // Saves the session and all player results; returns the session ID.
    // Any failure rolls the transaction back and is thrown to the caller.
    @Override
    public int saveSession(GameSessionResult result) throws SQLException {

        if (result == null) {
            throw new IllegalArgumentException(
                "Session result cannot be null.");
        }

        try (Connection con = connections.get()) {

            con.setAutoCommit(false);

            try {

                // The game is already over, so the final status is saved
                // directly (no half-finished IN_PROGRESS row is left behind)
                int sessionId = DatabaseManager.executeInsertAndGetId(
                    con, INSERT_SESSION,
                    result.getCategory(),
                    result.getDifficulty(),
                    result.getStatus());

                for (PlayerResult player : result.getPlayerResults()) {

                    DatabaseManager.executeUpdate(
                        con, INSERT_HISTORY,
                        player.getUserId(),
                        sessionId,
                        player.getScore(),
                        player.getCorrectAnswers(),
                        player.getTotalQuestions(),
                        player.getCompletionStatus());
                }

                con.commit();

                return sessionId;

            } catch (SQLException | RuntimeException e) {

                try {
                    con.rollback();
                } catch (SQLException rollbackError) {
                    e.addSuppressed(rollbackError);
                }

                throw e;
            }
        }
    }
}
