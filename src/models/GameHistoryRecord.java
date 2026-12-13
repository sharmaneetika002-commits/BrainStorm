package models;

import java.time.LocalDateTime;

/**
 * One saved quiz attempt of one player, as read back from the database
 * (one game_history row joined with its game_sessions row and the user's name).
 * Every value is exactly what was stored; nothing is calculated.
 */
public class GameHistoryRecord {

    private final int gameId;
    private final int sessionId;
    private final String playerName;
    private final String category;
    private final String difficulty;
    private final String sessionStatus;
    private final int score;
    private final int correctAnswers;
    private final int totalQuestions;
    private final String completionStatus;
    private final LocalDateTime playedAt;

    public GameHistoryRecord(int gameId, int sessionId, String playerName,
                             String category, String difficulty,
                             String sessionStatus, int score,
                             int correctAnswers, int totalQuestions,
                             String completionStatus,
                             LocalDateTime playedAt) {

        this.gameId = gameId;
        this.sessionId = sessionId;
        this.playerName = playerName;
        this.category = category;
        this.difficulty = difficulty;
        this.sessionStatus = sessionStatus;
        this.score = score;
        this.correctAnswers = correctAnswers;
        this.totalQuestions = totalQuestions;
        this.completionStatus = completionStatus;
        this.playedAt = playedAt;
    }

    public int getGameId() { return gameId; }
    public int getSessionId() { return sessionId; }
    public String getPlayerName() { return playerName; }
    public String getCategory() { return category; }
    public String getDifficulty() { return difficulty; }
    public String getSessionStatus() { return sessionStatus; }
    public int getScore() { return score; }
    public int getCorrectAnswers() { return correctAnswers; }
    public int getTotalQuestions() { return totalQuestions; }
    public String getCompletionStatus() { return completionStatus; }
    // May be null if the database stored no time
    public LocalDateTime getPlayedAt() { return playedAt; }
}
