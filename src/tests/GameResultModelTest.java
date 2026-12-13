package tests;

import java.util.ArrayList;
import java.util.List;

import models.GameSessionResult;
import models.Player;
import models.PlayerResult;

/**
 * Checks the validation of PlayerResult, GameSessionResult and the new
 * Player.userId field. No database needed.
 * Run:  java -cp "out;lib/*" tests.GameResultModelTest
 */
public class GameResultModelTest {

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

    private static boolean rejectsPlayerResult(int userId, String name,
            int score, int correct, int total, String status) {
        try {
            new PlayerResult(userId, name, score, correct, total, status);
            return false;
        } catch (IllegalArgumentException e) {
            return true;
        }
    }

    private static boolean rejectsSession(String category, String difficulty,
            String status, List<PlayerResult> rows) {
        try {
            new GameSessionResult(category, difficulty, status, rows);
            return false;
        } catch (IllegalArgumentException e) {
            return true;
        }
    }

    public static void main(String[] args) {

        // ---- Player.userId
        Player p = new Player("Asha");
        check("new Player has userId 0 (not linked)", p.getUserId() == 0);
        p.setUserId(7);
        check("setUserId / getUserId work", p.getUserId() == 7);
        boolean negativeRejected = false;
        try { p.setUserId(-1); } catch (IllegalArgumentException e) {
            negativeRejected = true;
        }
        check("negative userId is rejected", negativeRejected);
        check("existing Player(name, score) constructor still works",
              new Player("Ravi", 20).getScore() == 20);

        // ---- PlayerResult
        PlayerResult ok = new PlayerResult(3, " Asha ", 15, 2, 10,
                PlayerResult.COMPLETED);
        check("valid PlayerResult keeps its values",
              ok.getUserId() == 3 && ok.getPlayerName().equals("Asha")
              && ok.getScore() == 15 && ok.getCorrectAnswers() == 2
              && ok.getTotalQuestions() == 10
              && ok.getCompletionStatus().equals("COMPLETED"));
        check("INCOMPLETE status is accepted",
              new PlayerResult(3, "A", 0, 0, 0, PlayerResult.INCOMPLETE)
                  .getCompletionStatus().equals("INCOMPLETE"));
        check("userId 0 rejected",
              rejectsPlayerResult(0, "A", 0, 0, 1, "COMPLETED"));
        check("blank name rejected",
              rejectsPlayerResult(1, "  ", 0, 0, 1, "COMPLETED"));
        check("null name rejected",
              rejectsPlayerResult(1, null, 0, 0, 1, "COMPLETED"));
        check("negative score rejected",
              rejectsPlayerResult(1, "A", -1, 0, 1, "COMPLETED"));
        check("correct > total rejected (matches the table CHECK)",
              rejectsPlayerResult(1, "A", 0, 5, 4, "COMPLETED"));
        check("negative correct rejected",
              rejectsPlayerResult(1, "A", 0, -1, 4, "COMPLETED"));
        check("unknown status rejected",
              rejectsPlayerResult(1, "A", 0, 0, 1, "DONE"));
        check("null status rejected",
              rejectsPlayerResult(1, "A", 0, 0, 1, null));

        // ---- GameSessionResult
        List<PlayerResult> rows = new ArrayList<>();
        rows.add(ok);

        GameSessionResult session = new GameSessionResult(
                "Java", "Easy", GameSessionResult.COMPLETED, rows);
        check("valid session keeps category/difficulty/status",
              session.getCategory().equals("Java")
              && session.getDifficulty().equals("Easy")
              && session.getStatus().equals("COMPLETED")
              && session.getPlayerResults().size() == 1);

        rows.add(ok);   // changing the original list must not change the session
        check("session keeps its own copy of the player list",
              session.getPlayerResults().size() == 1);

        boolean readOnly = false;
        try { session.getPlayerResults().add(ok); }
        catch (UnsupportedOperationException e) { readOnly = true; }
        check("player result list cannot be modified", readOnly);

        List<PlayerResult> one = List.of(ok);
        check("ABANDONED session status accepted",
              new GameSessionResult("DBMS", "Hard",
                  GameSessionResult.ABANDONED, one).getStatus()
                  .equals("ABANDONED"));
        check("blank category rejected",
              rejectsSession(" ", "Easy", "COMPLETED", one));
        check("null category rejected",
              rejectsSession(null, "Easy", "COMPLETED", one));
        check("bad difficulty rejected",
              rejectsSession("Java", "Extreme", "COMPLETED", one));
        check("null difficulty rejected",
              rejectsSession("Java", null, "COMPLETED", one));
        check("IN_PROGRESS is not accepted for a finished game",
              rejectsSession("Java", "Easy", "IN_PROGRESS", one));
        check("empty player list rejected",
              rejectsSession("Java", "Easy", "COMPLETED", new ArrayList<>()));
        check("null player list rejected",
              rejectsSession("Java", "Easy", "COMPLETED", null));
        List<PlayerResult> withNull = new ArrayList<>();
        withNull.add(null);
        check("null entry in player list rejected",
              rejectsSession("Java", "Easy", "COMPLETED", withNull));

        System.out.println("\nPassed: " + passed + "  Failed: " + failed);
        System.exit(failed > 0 ? 1 : 0);
    }
}
