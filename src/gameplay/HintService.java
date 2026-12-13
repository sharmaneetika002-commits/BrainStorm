package gameplay;

import java.util.Arrays;
import java.util.Random;

import models.MCQQuestion;

/**
 * Gives ONE 50/50 hint for ONE player's turn on ONE question.
 * Create a new HintService for every turn.
 *
 * A 50/50 hint removes exactly two WRONG options. The correct option and
 * one wrong option stay, so the answer is never revealed or removed.
 * It works on questions with exactly four options (all questions in the
 * database have four).
 *
 * The hint does not touch the timer: it only reads the QuizControl to make
 * sure a hint is allowed right now.
 */
public class HintService {

    /** The result of a hint: which options stay and which are removed. */
    public static class Hint {

        private final int[] remaining;   // 2 indexes, ascending
        private final int[] eliminated;  // 2 indexes, ascending

        private Hint(int[] remaining, int[] eliminated) {
            this.remaining = remaining;
            this.eliminated = eliminated;
        }

        public int[] getRemainingIndexes() { return remaining.clone(); }

        public int[] getEliminatedIndexes() { return eliminated.clone(); }
    }

    private static final int OPTIONS_NEEDED = 4;

    private final Random random;
    private boolean hintUsed = false;

    public HintService() {
        this(new Random());
    }

    // Test constructor: a seeded Random makes the hint repeatable
    public HintService(Random random) {

        if (random == null) {
            throw new IllegalArgumentException("Random cannot be null.");
        }

        this.random = random;
    }

    // True once a hint has been given for this question
    public boolean isHintUsed() {
        return hintUsed;
    }

    /**
     * Gives the 50/50 hint. The hint is only "used up" when this succeeds.
     *
     * @throws InvalidGameplayActionException if a hint was already used,
     *         the quiz is paused / ended / out of time, or the question
     *         does not have exactly four options
     */
    public Hint useHint(MCQQuestion question, QuizControl control)
            throws InvalidGameplayActionException {

        if (question == null || control == null) {
            throw new IllegalArgumentException(
                "Question and control cannot be null.");
        }

        if (hintUsed) {
            throw new InvalidGameplayActionException(
                "You have already used the hint for this question.");
        }

        QuizState state = control.getState();

        if (state == QuizState.PAUSED) {
            throw new InvalidGameplayActionException(
                "Cannot use a hint while the quiz is paused. "
                + "Type R to resume.");
        }

        if (state != QuizState.RUNNING) {
            throw new InvalidGameplayActionException(
                "Cannot use a hint: the quiz has already ended.");
        }

        if (control.isTimeUp()) {
            throw new InvalidGameplayActionException(
                "Cannot use a hint: time is already up.");
        }

        int optionCount = question.getOptions().length;

        if (optionCount != OPTIONS_NEEDED) {
            throw new InvalidGameplayActionException(
                "No 50/50 hint is available for this question.");
        }

        int correct = findCorrectIndex(question, optionCount);

        if (correct < 0) {
            throw new InvalidGameplayActionException(
                "No 50/50 hint is available for this question.");
        }

        // The three wrong options, in index order
        int[] wrong = new int[OPTIONS_NEEDED - 1];
        int w = 0;

        for (int i = 0; i < optionCount; i++) {
            if (i != correct) {
                wrong[w++] = i;
            }
        }

        // Pick which wrong option STAYS (the other two are removed)
        int stays = wrong[random.nextInt(wrong.length)];

        int[] remaining = {correct, stays};
        int[] eliminated = new int[2];
        int e = 0;

        for (int index : wrong) {
            if (index != stays) {
                eliminated[e++] = index;
            }
        }

        Arrays.sort(remaining);
        Arrays.sort(eliminated);

        hintUsed = true;

        return new Hint(remaining, eliminated);
    }

    // Finds the correct option using the question's own public checker
    private static int findCorrectIndex(MCQQuestion question, int count) {

        int found = -1;

        for (int i = 0; i < count; i++) {

            if (question.checkAnswer(String.valueOf((char) ('A' + i)))) {

                if (found >= 0) {
                    return -1;      // more than one "correct" option: unsafe
                }

                found = i;
            }
        }

        return found;
    }
}
