
package app;

import java.util.List;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

import java.util.Scanner;

import models.Player;
import models.Question;
import models.MCQQuestion;
import models.GameSessionResult;
import models.PlayerResult;

import database.GameResultStore;

import scoring.ScoreManager;
import scoring.Leaderboard;

import gameplay.HintService;
import gameplay.InvalidGameplayActionException;
import gameplay.QuizControl;

import ui.TimeService;

public class QuizEngine {

    private List<Player> players;
    private List<Question> questions;

    private static final int QUESTIONS_PER_GAME = 10;

    private ScoreManager scores = new ScoreManager();
    private Leaderboard leaderboard = new Leaderboard();

    private List<Player> winners;

    // Players who pressed Q. They stay on the leaderboard with their score
    // but are skipped in every later turn. (Kept in quit order.)
    private final Set<Player> quitPlayers = new LinkedHashSet<>();

    // Number of correct answers per player in this game (for saved history)
    private final Map<Player, Integer> correctCounts = new HashMap<>();

    // Optional result saving. Stays off (null) unless setResultSaving() is
    // called, so a QuizEngine without a database behaves exactly as before.
    private GameResultStore resultStore;
    private String category;
    private String difficulty;
    private GameSessionResult lastSessionResult;
    private int lastSavedSessionId;

    private Scanner sc;

    public QuizEngine(
            List<Player> players,
            List<Question> questions,
            Scanner sc) {

        this.players = players;
        this.questions = questions;
        this.sc = sc;
    }

    public void startQuiz() {

        System.out.println("\nWelcome to QuizVerse!");
        System.out.println("You have 10 seconds to answer each question.");
        System.out.println(
            "Commands: A-D = answer, P = pause, R = resume, "
            + "H = hint, Q = quit");

        List<Question> selectedQuestions =
                getRandomQuestions(questions);

        if (selectedQuestions.isEmpty()) {
            System.out.println("No questions available!");
            return;
        }

        // Go through each question
        questionLoop:
        for (Question selectedQuestion : selectedQuestions) {

            System.out.println("\n--------------------------------");
            System.out.println(selectedQuestion.getQuestionText());

            // Display MCQ options
            MCQQuestion mcq = (MCQQuestion) selectedQuestion;

            String[] options = mcq.getOptions();

            for (int i = 0; i < options.length; i++) {
                System.out.println(
                    (char) ('A' + i) + ". " + options[i]
                );
            }

            // Each player gets a turn
            for (Player player : players) {

                // A player who quit is skipped in all later turns
                if (quitPlayers.contains(player)) {
                    continue;
                }

                System.out.println(
                    "\n" + player.getName() + " is answering."
                );

                System.out.print("Enter your answer (A/B/C/D): ");

                // One hint allowance per player per question
                HintService hints = new HintService();

                // Get answer using multithreaded timer (supports pause/resume)
                TimeService.TurnResult turn = askPlayer(mcq, hints);

                // Player pressed Q: keep the score, skip them from now on
                if (turn.getKind() == TimeService.TurnResult.Kind.QUIT) {

                    quitPlayers.add(player);

                    System.out.println(
                        player.getName() + " has quit the quiz. "
                        + "Final score: " + scores.getScore(player)
                    );

                    if (allPlayersQuit()) {
                        System.out.println(
                            "\nAll players have quit. Ending the game."
                        );
                        break questionLoop;
                    }

                    continue;
                }

                // null text means the time ran out (as before)
                String answer = turn.getText();

                // Handle timeout
                if (answer == null) {

                    System.out.println(
                        player.getName() + " did not answer in time!"
                    );

                    System.out.println("No points awarded.");
                    continue;
                }

                answer = answer.trim().toUpperCase();

                // Validate answer
                if (answer.length() != 1 ||
                    answer.charAt(0) < 'A' ||
                    answer.charAt(0) >= 'A' + options.length) {

                    System.out.println("Invalid answer!");
                    System.out.println("No points awarded.");
                    continue;
                }

                // Check answer and update score
                boolean hintUsed = hints.isHintUsed();

                boolean isCorrect = scores.processAnswer(
                    player, selectedQuestion, answer, hintUsed
                );

                if (isCorrect) {

                    correctCounts.merge(player, 1, Integer::sum);

                    System.out.println(
                        "Correct answer! You earned "
                        + scores.getCorrectAnswerPoints(hintUsed)
                        + " points!"
                        + (hintUsed ? " (half points: hint used)" : "")
                    );

                } else {

                    System.out.println("Wrong answer!");
                }

                System.out.println(
                    "Current score: " + scores.getScore(player)
                );
            }
        }

        // Display final leaderboard
        System.out.println("\n===== FINAL LEADERBOARD =====");

        System.out.println(
            leaderboard.displayLeaderboard(players)
        );

        // Show who quit (their scores above are kept as they were)
        if (!quitPlayers.isEmpty()) {

            System.out.println("Players who quit:");

            for (Player quitter : quitPlayers) {
                System.out.println(
                    "  " + quitter.getName()
                    + " (score " + scores.getScore(quitter) + ")"
                );
            }
        }

        // Display winner: only players who did not quit can win
        List<Player> finishers = new ArrayList<>(players);
        finishers.removeAll(quitPlayers);

        winners = leaderboard.getWinners(finishers);

        System.out.println("\n===== WINNER(S) =====");

        if (winners.isEmpty()) {
            System.out.println("No winner - all players quit.");
        }

        for (Player winner : winners) {
            System.out.println(winner.getName());
        }

        // Save this game to the database (only if saving was switched on)
        saveResults(selectedQuestions.size());
    }

    // Switches on automatic saving of the finished game to the database
    public void setResultSaving(GameResultStore store,
                                String category, String difficulty) {
        this.resultStore = store;
        this.category = category;
        this.difficulty = difficulty;
    }

    // The result that was built when the last game finished (null if none)
    public GameSessionResult getLastSessionResult() {
        return lastSessionResult;
    }

    // Session ID of the last successful save (0 = nothing was saved)
    public int getLastSavedSessionId() {
        return lastSavedSessionId;
    }

    // Builds one PlayerResult per player and saves the whole session.
    // A database problem is reported but never crashes the program, and the
    // result stays available through getLastSessionResult().
    private void saveResults(int totalQuestions) {

        lastSessionResult = null;
        lastSavedSessionId = 0;

        if (resultStore == null || category == null || difficulty == null) {
            return;
        }

        List<PlayerResult> rows = new ArrayList<>();

        try {

            for (Player player : players) {

                // Only players who logged in with an account can be saved
                if (player.getUserId() <= 0) {
                    System.out.println(
                        "Note: " + player.getName() + " is not linked to "
                        + "an account, so this result is not saved."
                    );
                    continue;
                }

                rows.add(new PlayerResult(
                    player.getUserId(),
                    player.getName(),
                    scores.getScore(player),
                    correctCounts.getOrDefault(player, 0),
                    totalQuestions,
                    quitPlayers.contains(player)
                        ? PlayerResult.INCOMPLETE
                        : PlayerResult.COMPLETED
                ));
            }

            if (rows.isEmpty()) {
                return;
            }

            lastSessionResult = new GameSessionResult(
                category, difficulty,
                allPlayersQuit()
                    ? GameSessionResult.ABANDONED
                    : GameSessionResult.COMPLETED,
                rows
            );

            lastSavedSessionId = resultStore.saveSession(lastSessionResult);

            System.out.println(
                "\nQuiz results saved to history (session #"
                + lastSavedSessionId + ")."
            );

        } catch (Exception e) {

            lastSavedSessionId = 0;

            System.out.println(
                "\nWARNING: Quiz results could not be saved to the "
                + "database: " + e.getMessage()
            );
            System.out.println(
                "The scores shown above are correct, but this game will "
                + "not appear in your history."
            );
        }
    }

    // True if this player pressed Q during the game
    public boolean hasQuit(Player player) {
        return quitPlayers.contains(player);
    }

    // Players who quit, in the order they quit
    public List<Player> getQuitPlayers() {
        return new ArrayList<>(quitPlayers);
    }

    private boolean allPlayersQuit() {
        return quitPlayers.containsAll(players);
    }

    // Reads one player's input for the current question.
    // Returns ANSWER (with text), TIMEOUT or QUIT.
    // A hint request (H) does not end the turn: the hint is shown and the
    // SAME QuizControl keeps counting down, so the timer is not affected.
    private TimeService.TurnResult askPlayer(MCQQuestion mcq,
                                             HintService hints) {

        TimeService.startTurn(sc);

        QuizControl control = new QuizControl(TimeService.TIME_LIMIT);

        while (true) {

            TimeService.TurnResult result =
                    TimeService.getTurnInput(sc, control);

            if (result.getKind() != TimeService.TurnResult.Kind.HINT) {
                return result;
            }

            showHint(mcq, hints, control);
        }
    }

    // Shows the 50/50 hint, or the reason why a hint is not allowed
    private void showHint(MCQQuestion mcq, HintService hints,
                          QuizControl control) {

        try {

            HintService.Hint hint = hints.useHint(mcq, control);

            String[] options = mcq.getOptions();

            System.out.println(
                "\n50/50 hint: two wrong options removed. "
                + "Remaining options:"
            );

            for (int index : hint.getRemainingIndexes()) {
                System.out.println(
                    (char) ('A' + index) + ". " + options[index]
                );
            }

        } catch (InvalidGameplayActionException e) {

            System.out.println(e.getMessage());
        }
    }

    // Select up to 10 random questions
    private List<Question> getRandomQuestions(
            List<Question> allQuestions) {

        if (allQuestions == null || allQuestions.isEmpty()) {
            return new ArrayList<>();
        }

        ArrayList<Question> list =
                new ArrayList<>(allQuestions);

        Collections.shuffle(list);

        int count = Math.min(
            QUESTIONS_PER_GAME, list.size()
        );

        return new ArrayList<>(
            list.subList(0, count)
        );
    }
}
