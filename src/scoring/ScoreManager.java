
package scoring;

import models.Player;
import models.Question;

public class ScoreManager {

    private static final int POINTS_PER_CORRECT_ANSWER = 10;

    // A correct answer after using the 50/50 hint is worth half the points
    private static final int POINTS_WITH_HINT = POINTS_PER_CORRECT_ANSWER / 2;

    // Existing method: no hint used (behaviour unchanged)
    public boolean processAnswer(Player player, Question question, String answer) {
        return processAnswer(player, question, answer, false);
    }

    public boolean processAnswer(Player player, Question question,
                                 String answer, boolean hintUsed) {

        if (player == null || question == null || answer == null
                || answer.trim().isEmpty()) {
            return false;
        }

        if (question.checkAnswer(answer.trim())) {
            player.addScore(getCorrectAnswerPoints(hintUsed));
            return true;
        }

        return false;
    }

    // Points for a correct answer: 10 normally, 5 if a hint was used
    public int getCorrectAnswerPoints(boolean hintUsed) {
        return hintUsed ? POINTS_WITH_HINT : POINTS_PER_CORRECT_ANSWER;
    }

    public int getScore(Player player) {
        return player == null ? 0 : player.getScore();
    }

    public void resetScore(Player player) {
        if (player != null) {
            player.setScore(0);
        }
    }
}
