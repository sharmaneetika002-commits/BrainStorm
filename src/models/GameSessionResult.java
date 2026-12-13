package models;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The result of one finished quiz session: the category and difficulty
 * (game_sessions table) plus one PlayerResult per player (game_history).
 */
public class GameSessionResult {

    // Allowed values of game_sessions.status for a finished game
    public static final String COMPLETED = "COMPLETED"; // someone finished it
    public static final String ABANDONED = "ABANDONED"; // everybody quit

    private final String category;
    private final String difficulty;
    private final String status;
    private final List<PlayerResult> playerResults;

    public GameSessionResult(String category, String difficulty,
                             String status, List<PlayerResult> playerResults) {

        if (category == null || category.trim().isEmpty()) {
            throw new IllegalArgumentException("Category cannot be empty.");
        }
        // The database only accepts these three difficulty names
        if (!"Easy".equals(difficulty) && !"Medium".equals(difficulty)
                && !"Hard".equals(difficulty)) {
            throw new IllegalArgumentException(
                "Difficulty must be Easy, Medium or Hard.");
        }
        if (!COMPLETED.equals(status) && !ABANDONED.equals(status)) {
            throw new IllegalArgumentException(
                "Invalid session status: " + status);
        }
        if (playerResults == null || playerResults.isEmpty()) {
            throw new IllegalArgumentException(
                "A session needs at least one player result.");
        }
        for (PlayerResult result : playerResults) {
            if (result == null) {
                throw new IllegalArgumentException(
                    "Player result cannot be null.");
            }
        }

        this.category = category.trim();
        this.difficulty = difficulty;
        this.status = status;
        this.playerResults = Collections.unmodifiableList(
            new ArrayList<>(playerResults));
    }

    public String getCategory() { return category; }
    public String getDifficulty() { return difficulty; }
    public String getStatus() { return status; }
    public List<PlayerResult> getPlayerResults() { return playerResults; }
}
