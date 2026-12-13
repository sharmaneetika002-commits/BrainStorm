package tests;

import gameplay.HintService;
import gameplay.InvalidGameplayActionException;
import gameplay.QuizControl;
import models.MCQQuestion;
import models.Player;
import models.Question;
import scoring.ScoreManager;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Fast tests (no real waiting) for HintService and the hint scoring in
 * ScoreManager. Run: java -cp out tests.HintServiceTest
 */
public class HintServiceTest {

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

    private static class FakeClock implements java.util.function.LongSupplier {
        private final AtomicLong nanos = new AtomicLong(5_000_000_000L);
        public long getAsLong() { return nanos.get(); }
        void advanceMillis(long ms) {
            nanos.addAndGet(TimeUnit.MILLISECONDS.toNanos(ms));
        }
    }

    private interface Action {
        void run() throws InvalidGameplayActionException;
    }

    private static String failureOf(Action a) {
        try { a.run(); return null; }
        catch (InvalidGameplayActionException e) { return e.getMessage(); }
    }

    private static MCQQuestion question(int correctIndex) {
        return new MCQQuestion("Q?", 10,
                new String[]{"opt0", "opt1", "opt2", "opt3"}, correctIndex);
    }

    private static QuizControl freshControl(FakeClock clock) {
        return new QuizControl(10_000, clock);
    }

    public static void main(String[] args) throws Exception {

        testHintShape();
        testNeverRemovesCorrectAnswer();
        testEveryWrongOptionCanStay();
        testRepeatableWithSeed();
        testOnlyOneHintPerQuestion();
        testHintBlockedInBadStates();
        testHintDoesNotTouchTimer();
        testUnsupportedQuestions();
        testScoring();

        System.out.println("\nPassed: " + passed + "  Failed: " + failed);
        System.exit(failed > 0 ? 1 : 0);
    }

    private static void testHintShape() throws Exception {
        MCQQuestion q = question(2);
        HintService hints = new HintService(new Random(1));

        check("hint not used before asking", !hints.isHintUsed());

        HintService.Hint h = hints.useHint(q, freshControl(new FakeClock()));

        check("exactly 2 options remain", h.getRemainingIndexes().length == 2);
        check("exactly 2 options are eliminated",
              h.getEliminatedIndexes().length == 2);
        check("correct option (C) stays",
              contains(h.getRemainingIndexes(), 2));
        check("correct option is not eliminated",
              !contains(h.getEliminatedIndexes(), 2));
        check("hint is marked as used", hints.isHintUsed());

        Set<Integer> all = new HashSet<>();
        for (int i : h.getRemainingIndexes()) all.add(i);
        for (int i : h.getEliminatedIndexes()) all.add(i);
        check("remaining + eliminated cover all 4 options exactly once",
              all.equals(Set.of(0, 1, 2, 3)));
    }

    // 4 possible correct positions x 2000 random hints each
    private static void testNeverRemovesCorrectAnswer() throws Exception {
        boolean allGood = true;
        Random random = new Random(12345);

        for (int correct = 0; correct < 4; correct++) {
            MCQQuestion q = question(correct);

            for (int trial = 0; trial < 2000; trial++) {
                HintService hints = new HintService(random);
                HintService.Hint h = hints.useHint(q, freshControl(new FakeClock()));

                int[] keep = h.getRemainingIndexes();
                int[] gone = h.getEliminatedIndexes();

                boolean ok = keep.length == 2 && gone.length == 2
                        && contains(keep, correct)
                        && !contains(gone, correct)
                        && keep[0] != keep[1] && gone[0] != gone[1];

                if (!ok) {
                    allGood = false;
                }
            }
        }

        check("8000 random hints: correct answer always kept, exactly "
              + "one wrong option kept, two removed", allGood);
    }

    // The kept wrong option is random, so the hint does not give a pattern away
    private static void testEveryWrongOptionCanStay() throws Exception {
        MCQQuestion q = question(1);
        Set<Integer> keptWrong = new HashSet<>();
        Random random = new Random(7);

        for (int i = 0; i < 300; i++) {
            HintService.Hint h = new HintService(random)
                    .useHint(q, freshControl(new FakeClock()));
            for (int index : h.getRemainingIndexes()) {
                if (index != 1) keptWrong.add(index);
            }
        }

        check("each of the 3 wrong options is sometimes the one that stays",
              keptWrong.equals(Set.of(0, 2, 3)));
    }

    private static void testRepeatableWithSeed() throws Exception {
        MCQQuestion q = question(3);
        HintService.Hint a = new HintService(new Random(99))
                .useHint(q, freshControl(new FakeClock()));
        HintService.Hint b = new HintService(new Random(99))
                .useHint(q, freshControl(new FakeClock()));

        check("same seed gives the same hint (testable)",
              Arrays.equals(a.getRemainingIndexes(), b.getRemainingIndexes()));
    }

    private static void testOnlyOneHintPerQuestion() throws Exception {
        MCQQuestion q = question(0);
        HintService hints = new HintService(new Random(3));
        QuizControl control = freshControl(new FakeClock());

        hints.useHint(q, control);
        String second = failureOf(() -> hints.useHint(q, control));
        String third = failureOf(() -> hints.useHint(q, control));

        check("second hint request is rejected with a clear message",
              "You have already used the hint for this question."
                  .equals(second));
        check("third hint request is rejected too",
              "You have already used the hint for this question."
                  .equals(third));
        check("hint stays marked as used", hints.isHintUsed());
        check("quiz is still RUNNING after rejected hints",
              control.getState() == gameplay.QuizState.RUNNING);

        // A new question gets a new HintService, so a new hint is allowed
        check("a new question (new HintService) allows a new hint",
              failureOf(() -> new HintService().useHint(q, control)) == null);
    }

    private static void testHintBlockedInBadStates() throws Exception {
        MCQQuestion q = question(0);

        // paused
        FakeClock c1 = new FakeClock();
        QuizControl paused = freshControl(c1);
        paused.pause();
        HintService h1 = new HintService();
        String m1 = failureOf(() -> h1.useHint(q, paused));
        check("hint blocked while paused",
              m1 != null && m1.contains("paused"));
        check("a rejected hint is not consumed", !h1.isHintUsed());

        paused.resume();
        check("after resume the same HintService can still give the hint",
              failureOf(() -> h1.useHint(q, paused)) == null);

        // quit
        QuizControl quit = freshControl(new FakeClock());
        quit.quit();
        String m2 = failureOf(() -> new HintService().useHint(q, quit));
        check("hint blocked after quitting",
              m2 != null && m2.contains("ended"));

        // time up (question has ended for this player)
        FakeClock c3 = new FakeClock();
        QuizControl late = freshControl(c3);
        c3.advanceMillis(10_000);
        String m3 = failureOf(() -> new HintService().useHint(q, late));
        check("hint blocked after time is up",
              "Cannot use a hint: time is already up.".equals(m3));
    }

    private static void testHintDoesNotTouchTimer() throws Exception {
        FakeClock clock = new FakeClock();
        QuizControl control = freshControl(clock);
        clock.advanceMillis(3_000);

        long before = control.getRemainingMillis();
        new HintService().useHint(question(1), control);
        long after = control.getRemainingMillis();

        check("hint does not reset or extend the timer (7000 ms stays 7000)",
              before == 7_000 && after == 7_000);
        check("hint does not pause the timer",
              control.getState() == gameplay.QuizState.RUNNING);

        clock.advanceMillis(2_000);
        check("timer keeps running after a hint (5000 ms left)",
              control.getRemainingMillis() == 5_000);
    }

    private static void testUnsupportedQuestions() throws Exception {
        QuizControl control = freshControl(new FakeClock());

        MCQQuestion three = new MCQQuestion("Q?", 10,
                new String[]{"a", "b", "c"}, 0);
        HintService h3 = new HintService();
        check("3-option question: no 50/50 hint, nothing removed",
              "No 50/50 hint is available for this question."
                  .equals(failureOf(() -> h3.useHint(three, control)))
              && !h3.isHintUsed());

        MCQQuestion five = new MCQQuestion("Q?", 10,
                new String[]{"a", "b", "c", "d", "e"}, 0);
        check("5-option question: no 50/50 hint",
              failureOf(() -> new HintService().useHint(five, control)) != null);

        boolean nullRejected = false;
        try { new HintService().useHint(null, control); }
        catch (IllegalArgumentException e) { nullRejected = true; }
        check("null question is a programming error (IllegalArgumentException)",
              nullRejected);
    }

    private static void testScoring() {
        ScoreManager scores = new ScoreManager();
        Question q = question(1);

        Player p = new Player("P");
        check("correct without hint (3-arg, old API) = 10",
              scores.processAnswer(p, q, "B") && p.getScore() == 10);

        Player p2 = new Player("P2");
        check("correct without hint (4-arg) = 10",
              scores.processAnswer(p2, q, "B", false) && p2.getScore() == 10);

        Player p3 = new Player("P3");
        check("correct with hint = 5 (half of 10)",
              scores.processAnswer(p3, q, "b", true) && p3.getScore() == 5);

        Player p4 = new Player("P4");
        check("wrong answer with hint = 0, still reported wrong",
              !scores.processAnswer(p4, q, "A", true) && p4.getScore() == 0);

        Player p5 = new Player("P5");
        check("wrong answer without hint = 0",
              !scores.processAnswer(p5, q, "C", false) && p5.getScore() == 0);

        Player p6 = new Player("P6", 20);
        scores.processAnswer(p6, q, "B", true);
        scores.processAnswer(p6, q, "B", false);
        check("existing score is added to (20 + 5 + 10 = 35)",
              p6.getScore() == 35);

        check("points helper: 10 without hint, 5 with hint",
              scores.getCorrectAnswerPoints(false) == 10
              && scores.getCorrectAnswerPoints(true) == 5);

        check("null / blank answers still give false, no points",
              !scores.processAnswer(p, q, null, true)
              && !scores.processAnswer(p, q, "  ", true)
              && !scores.processAnswer(null, q, "B", true)
              && p.getScore() == 10);
    }

    private static boolean contains(int[] array, int value) {
        for (int v : array) {
            if (v == value) return true;
        }
        return false;
    }
}
