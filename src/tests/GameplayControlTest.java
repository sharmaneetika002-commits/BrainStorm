package tests;

import gameplay.InvalidGameplayActionException;
import gameplay.QuizState;

public class GameplayControlTest {

    private static int passed = 0;
    private static int failed = 0;

    private static void check(String name, boolean condition) {
        if (condition) {
            passed++;
            System.out.println("PASS: " + name);
        } else {
            failed++;
            System.out.println("FAIL: " + name);
        }
    }

    public static void main(String[] args) {

        testStateTransitions();
        testHelperMethods();
        testException();

        System.out.println("\nPassed: " + passed + "  Failed: " + failed);

        if (failed > 0) {
            System.exit(1);
        }
    }

    private static void testStateTransitions() {

        // Legal transitions
        check("RUNNING -> PAUSED",
              QuizState.RUNNING.canMoveTo(QuizState.PAUSED));
        check("RUNNING -> COMPLETED",
              QuizState.RUNNING.canMoveTo(QuizState.COMPLETED));
        check("RUNNING -> QUIT",
              QuizState.RUNNING.canMoveTo(QuizState.QUIT));
        check("PAUSED -> RUNNING",
              QuizState.PAUSED.canMoveTo(QuizState.RUNNING));
        check("PAUSED -> QUIT",
              QuizState.PAUSED.canMoveTo(QuizState.QUIT));

        // Illegal transitions
        check("RUNNING -> RUNNING is illegal",
              !QuizState.RUNNING.canMoveTo(QuizState.RUNNING));
        check("PAUSED -> PAUSED is illegal (already paused)",
              !QuizState.PAUSED.canMoveTo(QuizState.PAUSED));
        check("PAUSED -> COMPLETED is illegal",
              !QuizState.PAUSED.canMoveTo(QuizState.COMPLETED));
        check("COMPLETED -> RUNNING is illegal (cannot resume)",
              !QuizState.COMPLETED.canMoveTo(QuizState.RUNNING));
        check("COMPLETED -> QUIT is illegal",
              !QuizState.COMPLETED.canMoveTo(QuizState.QUIT));
        check("QUIT -> RUNNING is illegal",
              !QuizState.QUIT.canMoveTo(QuizState.RUNNING));
        check("QUIT -> PAUSED is illegal",
              !QuizState.QUIT.canMoveTo(QuizState.PAUSED));
        check("null target is illegal",
              !QuizState.RUNNING.canMoveTo(null));

        // Every state: nothing leaves a finished state
        boolean finishedStatesAreFinal = true;
        for (QuizState from : QuizState.values()) {
            if (from.isFinished()) {
                for (QuizState to : QuizState.values()) {
                    if (from.canMoveTo(to)) {
                        finishedStatesAreFinal = false;
                    }
                }
            }
        }
        check("no transition leaves COMPLETED or QUIT",
              finishedStatesAreFinal);
    }

    private static void testHelperMethods() {

        check("only RUNNING can answer",
              QuizState.RUNNING.canAnswer()
              && !QuizState.PAUSED.canAnswer()
              && !QuizState.COMPLETED.canAnswer()
              && !QuizState.QUIT.canAnswer());

        check("COMPLETED and QUIT are finished",
              QuizState.COMPLETED.isFinished()
              && QuizState.QUIT.isFinished());

        check("RUNNING and PAUSED are not finished",
              !QuizState.RUNNING.isFinished()
              && !QuizState.PAUSED.isFinished());
    }

    private static void testException() {

        try {
            throw new InvalidGameplayActionException(
                "Cannot pause: quiz is already paused.");
        } catch (InvalidGameplayActionException e) {
            check("exception carries its message",
                  "Cannot pause: quiz is already paused."
                      .equals(e.getMessage()));
        }

        check("exception is a checked exception",
              Exception.class.isAssignableFrom(
                  InvalidGameplayActionException.class)
              && !RuntimeException.class.isAssignableFrom(
                  InvalidGameplayActionException.class));
    }
}