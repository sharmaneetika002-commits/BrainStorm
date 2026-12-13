package models;

/**
 * One player's result in one finished quiz session.
 * Maps to one row of the game_history table.
 * (The player's name is stored in the users table, which game_history
 * links to through user_id; it is kept here for messages and display.)
 */
public class PlayerResult {

    // Allowed values of game_history.completion_status that we use
    public static final String COMPLETED = "COMPLETED";   // played to the end
    public static final String INCOMPLETE = "INCOMPLETE"; // pressed Q (quit)

    private final int userId;
    private final String playerName;
    private final int score;
    private final int correctAnswers;
    private final int totalQuestions;
    private final String completionStatus;

    public PlayerResult(int userId, String playerName, int score,
                        int correctAnswers, int totalQuestions,
                        String completionStatus) {

        if (userId <= 0) {
            throw new IllegalArgumentException(
                "A saved result needs a valid user ID.");
        }
        if (playerName == null || playerName.trim().isEmpty()) {
            throw new IllegalArgumentException(
                "Player name cannot be empty.");
        }
        if (score < 0) {
            throw new IllegalArgumentException("Score cannot be negative.");
        }
        if (correctAnswers < 0 || totalQuestions < 0
                || correctAnswers > totalQuestions) {
            throw new IllegalArgumentException(
                "Correct answers must be between 0 and total questions.");
        }
        if (!COMPLETED.equals(completionStatus)
                && !INCOMPLETE.equals(completionStatus)) {
            throw new IllegalArgumentException(
                "Invalid completion status: " + completionStatus);
        }

        this.userId = userId;
        this.playerName = playerName.trim();
        this.score = score;
        this.correctAnswers = correctAnswers;
        this.totalQuestions = totalQuestions;
        this.completionStatus = completionStatus;
    }

    public int getUserId() { return userId; }
    public String getPlayerName() { return playerName; }
    public int getScore() { return score; }
    public int getCorrectAnswers() { return correctAnswers; }
    public int getTotalQuestions() { return totalQuestions; }
    public String getCompletionStatus() { return completionStatus; }
}
