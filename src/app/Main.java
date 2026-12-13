
package app;

import java.util.ArrayList;
import java.util.List;
import java.util.Scanner;
import java.util.Set;
import java.util.HashSet;
import java.util.Locale;

import models.Player;
import models.Question;
import database.QuestionDAO;
import database.GameHistoryDAO;
import auth.AuthenticationService;
import auth.User;
import auth.UserSession;
import auth.UserProfile;

public class Main {

    public static void main(String[] args) {

        System.out.println("================================");
        System.out.println("       WELCOME TO BRAINSTORM");
        System.out.println("================================");

        Scanner sc = new Scanner(System.in);

        GameHistoryDAO dao = new GameHistoryDAO();

        HistoryConsole history = new HistoryConsole(dao);
        PlayerHistoryService playerHistory = new PlayerHistoryService(dao);

        new MainMenu(
            sc,

            // Option 1: Play Quiz
            () -> playQuiz(sc),

            // Option 2: View Quiz History
            () -> history.viewHistory(sc, new AuthenticationService()),

            // Option 3: View Statistics
            () -> {
                User user = loginForHistory(sc);

                if (user != null) {
                    playerHistory.viewStatistics(
                        user.getUserId(),
                        user.getName()
                    );
                }
            },

            // Option 4: Export Quiz History
            () -> {
                User user = loginForHistory(sc);

                if (user != null) {
                    System.out.print("Enter CSV file name: ");

                    if (sc.hasNextLine()) {
                        String fileName = sc.nextLine().trim();

                        if (!fileName.isEmpty()) {

                            if (!fileName.toLowerCase(Locale.ROOT).endsWith(".csv")) {
                                fileName += ".csv";
                            }

                            playerHistory.exportHistory(
                                user.getUserId(),
                                user.getName(),
                                fileName
                            );

                        } else {
                            System.out.println("File name cannot be empty.");
                        }
                    }
                }
            }

        ).run();

        sc.close();
    }

    // Login helper for viewing statistics and exporting history
    private static User loginForHistory(Scanner sc) {

        AuthenticationService auth = new AuthenticationService();

        System.out.println("\n===== ACCOUNT LOGIN =====");
        System.out.print("Enter email: ");

        if (!sc.hasNextLine()) {
            System.out.println("No input available.");
            return null;
        }

        String email = sc.nextLine();

        System.out.print("Enter password: ");

        if (!sc.hasNextLine()) {
            System.out.println("No input available.");
            return null;
        }

        String password = sc.nextLine();

        try {
            User user = auth.login(email, password);

            if (user == null) {
                System.out.println("Invalid email or password!");
            }

            return user;

        } catch (Exception e) {
            System.out.println("Could not log in: " + e.getMessage());
            return null;
        }
    }

    // Original quiz flow
    private static void playQuiz(Scanner sc) {

        // Player registration with authentication
        System.out.print("Enter number of players: ");
        int numberOfPlayers = Integer.parseInt(sc.nextLine());

        if (numberOfPlayers <= 0) {
            System.out.println("You need at least one player!");
            return;
        }

        List<Player> players = new ArrayList<>();
        Set<String> usedNames = new HashSet<>();

        AuthenticationService auth = new AuthenticationService();

        for (int i = 0; i < numberOfPlayers; i++) {

            User user = null;

            while (user == null) {

                System.out.println("\nPlayer " + (i + 1));
                System.out.println("1. Register");
                System.out.println("2. Login");
                System.out.print("Enter choice: ");

                if (!sc.hasNextLine()) {
                    System.out.println("No input available. Exiting safely.");
                    return;
                }

                String choiceInput = sc.nextLine();

                try {
                    int authChoice = Integer.parseInt(choiceInput);

                    System.out.print("Enter email: ");
                    String email = sc.nextLine();

                    System.out.print("Enter password: ");
                    String password = sc.nextLine();

                    if (authChoice == 1) {

                        System.out.print("Enter name: ");
                        String name = sc.nextLine();

                        try {
                            if (auth.register(name, email, password)) {
                                System.out.println("Registration successful!");
                            } else {
                                System.out.println(
                                    "Registration failed. Email may already exist."
                                );
                                continue;
                            }

                        } catch (IllegalArgumentException e) {
                            System.out.println(
                                "Registration error: " + e.getMessage()
                            );
                            continue;
                        }

                    } else if (authChoice != 2) {
                        System.out.println("Invalid choice!");
                        continue;
                    }

                    user = auth.login(email, password);

                    if (user == null) {
                        System.out.println("Invalid email or password!");
                    } else {
                        UserSession.login(user);
                        UserProfile.displayProfile();
                    }

                } catch (Exception e) {
                    System.out.println("Error: " + e.getMessage());
                    System.out.println("Please try again.");
                }
            }

            String name = user.getName();

            if (usedNames.contains(name.toLowerCase(Locale.ROOT))) {
                System.out.println(
                    "This player is already added. Login with another account."
                );
                i--;
                continue;
            }

            usedNames.add(name.toLowerCase(Locale.ROOT));

            Player newPlayer = new Player(name);
            newPlayer.setUserId(user.getUserId());
            players.add(newPlayer);

            System.out.println("Welcome, " + name + "!");
        }

        // Subject selection
        System.out.println("\nSelect a subject:");
        System.out.println("1. Java");
        System.out.println("2. JavaScript");
        System.out.println("3. C Programming");
        System.out.println("4. DBMS");

        int choice = 0;

        while (choice < 1 || choice > 4) {

            System.out.print("Enter your choice (1-4): ");
            String input = sc.nextLine();

            try {
                choice = Integer.parseInt(input);

                if (choice < 1 || choice > 4) {
                    System.out.println(
                        "Please enter a number between 1 and 4."
                    );
                }

            } catch (NumberFormatException e) {
                System.out.println(
                    "Invalid input! Please enter a number, not text."
                );
            }
        }

        String category;

        switch (choice) {
            case 1:
                category = "Java";
                break;
            case 2:
                category = "JavaScript";
                break;
            case 3:
                category = "C Programming";
                break;
            case 4:
                category = "DBMS";
                break;
            default:
                return;
        }

        // Difficulty selection
        System.out.println("\nSelect difficulty:");
        System.out.println("1. Easy");
        System.out.println("2. Medium");
        System.out.println("3. Hard");

        int difficultyChoice = 0;

        while (difficultyChoice < 1 || difficultyChoice > 3) {

            System.out.print("Enter your choice (1-3): ");
            String input = sc.nextLine();

            try {
                difficultyChoice = Integer.parseInt(input);

                if (difficultyChoice < 1 || difficultyChoice > 3) {
                    System.out.println(
                        "Please enter a number between 1 and 3."
                    );
                }

            } catch (NumberFormatException e) {
                System.out.println(
                    "Invalid input! Please enter a number."
                );
            }
        }

        String difficulty;

        switch (difficultyChoice) {
            case 1:
                difficulty = "Easy";
                break;
            case 2:
                difficulty = "Medium";
                break;
            case 3:
                difficulty = "Hard";
                break;
            default:
                difficulty = "Easy";
        }

        // Fetch questions from MySQL
        QuestionDAO dao = new QuestionDAO();

        System.out.println(
            "\nLoading " + difficulty + " " + category + " questions..."
        );

        List<Question> questions = dao.getQuestionsByCategoryAndDifficulty(
            category, difficulty
        );

        if (questions.isEmpty()) {
            System.out.println(
                "No questions available for this subject and difficulty!"
            );
            return;
        }

        System.out.println(
            "Successfully loaded " + questions.size() + " questions!"
        );

        // Start the quiz
        QuizEngine game = new QuizEngine(players, questions, sc);

        // Save quiz results to the database
        game.setResultSaving(new GameHistoryDAO(), category, difficulty);

        game.startQuiz();

        // Logout current user
        UserSession.logout();
        System.out.println("\nYou have been logged out successfully!");
    }
}
