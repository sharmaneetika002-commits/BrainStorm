package database;

import java.sql.SQLException;
import java.util.List;
import models.GameHistoryRecord;

/**
 * Anything that can read a player's saved quiz history.
 * GameHistoryDAO is the real (MySQL) implementation; tests use a fake one.
 * (Kept separate from GameResultStore, which only saves.)
 */
public interface GameHistoryReader {

    /**
     * Returns only the attempts that belong to this user, newest first.
     * An empty list means the user has no history yet.
     */
    List<GameHistoryRecord> getHistoryForUser(int userId) throws SQLException;
}
