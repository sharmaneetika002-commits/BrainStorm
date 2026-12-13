package app;

import java.util.Scanner;

/**
 * The start menu shown when BrainStorm opens:
 *   1. Play Quiz   2. View Quiz History   3. Exit
 *
 * "Play Quiz" runs the existing quiz flow, which ends the program when the
 * quiz is over (as before). "View Quiz History" can be used any number of
 * times before that.
 */
public class MainMenu {

    private final Scanner sc;
    private final Runnable playQuiz;
    private final Runnable viewHistory;

    public MainMenu(Scanner sc, Runnable playQuiz, Runnable viewHistory) {

        if (sc == null || playQuiz == null || viewHistory == null) {
            throw new IllegalArgumentException(
                "Scanner and menu actions cannot be null.");
        }

        this.sc = sc;
        this.playQuiz = playQuiz;
        this.viewHistory = viewHistory;
    }

    public void run() {

        while (true) {

            System.out.println("\n===== MAIN MENU =====");
            System.out.println("1. Play Quiz");
            System.out.println("2. View Quiz History");
            System.out.println("3. Exit");
            System.out.print("Enter your choice (1-3): ");

            if (!sc.hasNextLine()) {
                System.out.println("\nNo input available. Exiting safely.");
                return;
            }

            String choice = sc.nextLine().trim();

            switch (choice) {

                case "1":
                    playQuiz.run();
                    return;

                case "2":
                    try {
                        viewHistory.run();
                    } catch (RuntimeException e) {
                        System.out.println(
                            "Could not show the history: " + e.getMessage());
                    }
                    break;

                case "3":
                    System.out.println("Goodbye!");
                    return;

                default:
                    System.out.println(
                        "Invalid choice! Please enter 1, 2 or 3.");
            }
        }
    }
}
