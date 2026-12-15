
package tests;

import java.time.LocalDateTime;
import java.util.List;

import app.StatisticsService;
import models.GameHistoryRecord;
import models.PlayerStatistics;

public class StatisticsServiceTest {

    public static void main(String[] args) {

        List<GameHistoryRecord> history = List.of(

            new GameHistoryRecord(
                1, 101, "Asha", "Java", "Easy",
                "COMPLETED", 80, 8, 10,
                "COMPLETED", LocalDateTime.now()
            ),

            new GameHistoryRecord(
                2, 102, "Asha", "DBMS", "Medium",
                "COMPLETED", 60, 6, 10,
                "COMPLETED", LocalDateTime.now()
            ),

            new GameHistoryRecord(
                3, 103, "Asha", "JavaScript", "Hard",
                "ABANDONED", 20, 2, 10,
                "INCOMPLETE", LocalDateTime.now()
            )
        );

        StatisticsService service = new StatisticsService();

        PlayerStatistics stats =
                service.calculateStatistics(history);

        System.out.println("===== PLAYER STATISTICS =====");
        System.out.println("Total Games: " + stats.getTotalGames());
        System.out.println("Completed Games: " + stats.getCompletedGames());
        System.out.println("Abandoned Games: " + stats.getAbandonedGames());
        System.out.println("Highest Score: " + stats.getHighestScore());
        System.out.printf("Average Score: %.2f%n", stats.getAverageScore());
        System.out.printf("Accuracy: %.2f%%%n", stats.getAccuracy());

        if (stats.getTotalGames() == 3
                && stats.getCompletedGames() == 2
                && stats.getAbandonedGames() == 1
                && stats.getHighestScore() == 80
                && Math.abs(stats.getAverageScore() - 53.33) < 0.01
                && Math.abs(stats.getAccuracy() - 53.33) < 0.01) {

            System.out.println("\nALL TESTS PASSED!");
        } else {
            System.out.println("\nTEST FAILED!");
            System.exit(1);
        }
    }
}
