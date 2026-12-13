
package app;

import java.sql.SQLException;
import java.util.List;
import java.io.IOException;
import auth.AuthenticationService;
import auth.User;
import database.GameHistoryReader;
import models.GameHistoryRecord;
import models.PlayerStatistics;

public class PlayerHistoryService {

    private final GameHistoryReader reader;
    private final StatisticsService statisticsService;

    public PlayerHistoryService(GameHistoryReader reader) {

        if (reader == null) {
            throw new IllegalArgumentException(
                "History reader cannot be null.");
        }

        this.reader = reader;
        this.statisticsService = new StatisticsService();
    }

    public void viewStatistics(int userId, String userName) {

        try {
            List<GameHistoryRecord> history =
                    reader.getHistoryForUser(userId);

            if (history == null || history.isEmpty()) {
                System.out.println("No quiz history available yet.");
                return;
            }

            PlayerStatistics stats =
                    statisticsService.calculateStatistics(history);

            System.out.println("\n===== PLAYER STATISTICS: "
                    + userName + " =====");

            System.out.println("Total Games: " + stats.getTotalGames());
            System.out.println("Completed Games: "
                    + stats.getCompletedGames());
            System.out.println("Abandoned Games: "
                    + stats.getAbandonedGames());
            System.out.println("Highest Score: "
                    + stats.getHighestScore());

            System.out.printf("Average Score: %.2f%n",
                    stats.getAverageScore());

            System.out.printf("Accuracy: %.2f%%%n",
                    stats.getAccuracy());

        } catch (SQLException | RuntimeException e) {
            System.out.println("Could not load statistics: "
                    + e.getMessage());
        }
    }
    public void exportHistory(int userId, String userName,
                          String fileName) {

    try {
        List<GameHistoryRecord> history =
                reader.getHistoryForUser(userId);

        if (history == null || history.isEmpty()) {
            System.out.println("No quiz history available to export.");
            return;
        }

        new HistoryCSVExporter().exportHistory(history, fileName);

        System.out.println("Quiz history exported successfully!");
        System.out.println("File: " + fileName);

    } catch (SQLException | IOException | RuntimeException e) {
        System.out.println("Could not export quiz history: "
                + e.getMessage());
    }
}
}
