
package models;

public class PlayerStatistics {

    private final int totalGames;
    private final int completedGames;
    private final int abandonedGames;
    private final int highestScore;
    private final double averageScore;
    private final double accuracy;

    public PlayerStatistics(int totalGames, int completedGames,
                            int abandonedGames, int highestScore,
                            double averageScore, double accuracy) {

        this.totalGames = totalGames;
        this.completedGames = completedGames;
        this.abandonedGames = abandonedGames;
        this.highestScore = highestScore;
        this.averageScore = averageScore;
        this.accuracy = accuracy;
    }

    public int getTotalGames() {
        return totalGames;
    }

    public int getCompletedGames() {
        return completedGames;
    }

    public int getAbandonedGames() {
        return abandonedGames;
    }

    public int getHighestScore() {
        return highestScore;
    }

    public double getAverageScore() {
        return averageScore;
    }

    public double getAccuracy() {
        return accuracy;
    }
}
