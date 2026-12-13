package database;

import java.sql.SQLException;
import models.GameSessionResult;

/**
 * Anything that can save a finished quiz session.
 * GameHistoryDAO is the real (MySQL) implementation; tests use a fake one
 * so the game logic can be tested without a database.
 */
public interface GameResultStore {

    /** Saves the whole session or nothing. Returns the new session ID. */
    int saveSession(GameSessionResult result) throws SQLException;
}
