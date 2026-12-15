
package app;

import java.io.FileWriter;
import java.io.IOException;
import java.io.PrintWriter;
import java.util.List;

import models.GameHistoryRecord;

public class HistoryCSVExporter {

    public void exportHistory(List<GameHistoryRecord> history,
                              String fileName) throws IOException {

        if (history == null) {
            throw new IllegalArgumentException("History cannot be null.");
        }

        if (fileName == null || fileName.trim().isEmpty()) {
            throw new IllegalArgumentException("File name cannot be empty.");
        }

        try (PrintWriter writer =
                     new PrintWriter(new FileWriter(fileName))) {

            writer.println(
                "Game ID,Session ID,Player,Category,Difficulty,"
                + "Score,Correct Answers,Total Questions,"
                + "Session Status,Completion Status,Played At"
            );

            for (GameHistoryRecord record : history) {

                writer.println(
                    record.getGameId() + ","
                    + record.getSessionId() + ","
                    + escapeCSV(record.getPlayerName()) + ","
                    + escapeCSV(record.getCategory()) + ","
                    + escapeCSV(record.getDifficulty()) + ","
                    + record.getScore() + ","
                    + record.getCorrectAnswers() + ","
                    + record.getTotalQuestions() + ","
                    + escapeCSV(record.getSessionStatus()) + ","
                    + escapeCSV(record.getCompletionStatus()) + ","
                    + escapeCSV(record.getPlayedAt() == null
                        ? "Unknown" : record.getPlayedAt().toString())
                );
            }
        }
    }

    private String escapeCSV(String value) {

        if (value == null) {
            return "";
        }

        return "\"" + value.replace("\"", "\"\"") + "\"";
    }
}
