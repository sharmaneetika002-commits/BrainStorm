
package tests;

import java.io.File;
import java.nio.file.Files;
import java.time.LocalDateTime;
import java.util.List;

import app.HistoryCSVExporter;
import models.GameHistoryRecord;

public class HistoryCSVExporterTest {

    public static void main(String[] args) throws Exception {

        List<GameHistoryRecord> history = List.of(
            new GameHistoryRecord(
                1, 101, "Asha", "Java", "Easy",
                "COMPLETED", 80, 8, 10,
                "COMPLETED", LocalDateTime.of(2026, 12, 13, 14, 30)
            )
        );

        String fileName = "test_history.csv";

        new HistoryCSVExporter().exportHistory(history, fileName);

        File file = new File(fileName);

        if (!file.exists()) {
            throw new AssertionError("CSV file was not created.");
        }

        List<String> lines = Files.readAllLines(file.toPath());

        if (lines.size() != 2) {
            throw new AssertionError("CSV should contain a header and one record.");
        }

        if (!lines.get(1).contains("\"Asha\"")
                || !lines.get(1).contains("80")) {
            throw new AssertionError("CSV record contains incorrect data.");
        }

        System.out.println("CSV export test passed!");
        System.out.println("Created: " + file.getAbsolutePath());

        file.delete();
    }
}
