package database;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.List;

import models.GameHistoryRecord;
import models.GameSessionResult;
import models.PlayerResult;

/**
 * Saves finished quiz sessions into the existing game_sessions and
 * game_history tables (see database/quizverse_schema.sql), and reads a
 * player's saved history back.
 *
 * One session = one game_sessions row + one game_history row per player,
 * written in ONE transaction: either everything is saved or nothing is.
 */
public class GameHistoryDAO implements GameResultStore, GameHistoryReader {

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

    // Only the rows of ONE user (WHERE gh.user_id = ?), newest first.
    // The player's name comes from users, the category from game_sessions.
    static final String SELECT_HISTORY_FOR_USER =
        "SELECT gh.game_id, gh.session_id, u.name, gs.category, "
        + "gs.difficulty, gs.status AS session_status, gh.score, "
        + "gh.correct_answers, gh.total_questions, gh.completion_status, "
        + "gh.played_at "
        + "FROM game_history gh "
        + "JOIN users u ON gh.user_id = u.user_id "
        + "JOIN game_sessions gs ON gh.session_id = gs.session_id "
        + "WHERE gh.user_id = ? "
        + "ORDER BY gh.played_at DESC, gh.game_id DESC";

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

    // Reads the saved attempts of ONE user, newest first.
    // Returns an empty list if the user has no history yet.
    @Override
    public List<GameHistoryRecord> getHistoryForUser(int userId)
            throws SQLException {

        if (userId <= 0) {
            throw new IllegalArgumentException(
                "A valid user ID is needed to read history.");
        }

        List<GameHistoryRecord> history = new ArrayList<>();

        try (Connection con = connections.get();
             PreparedStatement ps =
                 con.prepareStatement(SELECT_HISTORY_FOR_USER)) {

            ps.setInt(1, userId);

            try (ResultSet rs = ps.executeQuery()) {

                while (rs.next()) {

                    Timestamp playedAt = rs.getTimestamp("played_at");

                    history.add(new GameHistoryRecord(
                        rs.getInt("game_id"),
                        rs.getInt("session_id"),
                        rs.getString("name"),
                        rs.getString("category"),
                        rs.getString("difficulty"),
                        rs.getString("session_status"),
                        rs.getInt("score"),
                        rs.getInt("correct_answers"),
                        rs.getInt("total_questions"),
                        rs.getString("completion_status"),
                        playedAt == null ? null : playedAt.toLocalDateTime()
                    ));
                }
            }
        }

        return history;
    }
}
