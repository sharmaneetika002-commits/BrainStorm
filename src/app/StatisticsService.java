
package app;

import java.util.List;
import models.GameHistoryRecord;
import models.PlayerStatistics;

public class StatisticsService {

    public PlayerStatistics calculateStatistics(
            List<GameHistoryRecord> history) {

        if (history == null || history.isEmpty()) {
            return new PlayerStatistics(0, 0, 0, 0, 0.0, 0.0);
        }

        int totalGames = history.size();
        int completedGames = 0;
        int abandonedGames = 0;
        int highestScore = 0;

        int totalScore = 0;
        int totalCorrect = 0;
        int totalQuestions = 0;

        for (GameHistoryRecord record : history) {

            if ("COMPLETED".equalsIgnoreCase(
                    record.getCompletionStatus())) {
                completedGames++;
            }

            if ("ABANDONED".equalsIgnoreCase(
                    record.getSessionStatus())) {
                abandonedGames++;
            }

            int score = record.getScore();

            totalScore += score;

            if (score > highestScore) {
                highestScore = score;
            }

            totalCorrect += record.getCorrectAnswers();
            totalQuestions += record.getTotalQuestions();
        }

        double averageScore = (double) totalScore / totalGames;

        double accuracy = totalQuestions == 0
                ? 0.0
                : (double) totalCorrect / totalQuestions * 100;

        return new PlayerStatistics(
                totalGames,
                completedGames,
                abandonedGames,
                highestScore,
                averageScore,
                accuracy
        );
    }
}
