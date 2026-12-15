
package app;

import java.util.Scanner;

public class MainMenu {

    private final Scanner sc;
    private final Runnable playQuiz;
    private final Runnable viewHistory;
    private final Runnable viewStatistics;
    private final Runnable exportHistory;

    public MainMenu(Scanner sc, Runnable playQuiz,
                    Runnable viewHistory, Runnable viewStatistics,
                    Runnable exportHistory) {

        if (sc == null || playQuiz == null || viewHistory == null
                || viewStatistics == null || exportHistory == null) {
            throw new IllegalArgumentException(
                "Scanner and menu actions cannot be null.");
        }

        this.sc = sc;
        this.playQuiz = playQuiz;
        this.viewHistory = viewHistory;
        this.viewStatistics = viewStatistics;
        this.exportHistory = exportHistory;
    }

    public void run() {

        while (true) {

            System.out.println("\n===== MAIN MENU =====");
            System.out.println("1. Play Quiz");
            System.out.println("2. View Quiz History");
            System.out.println("3. View Statistics");
            System.out.println("4. Export Quiz History (CSV)");
            System.out.println("5. Exit");
            System.out.print("Enter your choice (1-5): ");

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
                    viewHistory.run();
                    break;

                case "3":
                    viewStatistics.run();
                    break;

                case "4":
                    exportHistory.run();
                    break;

                case "5":
                    System.out.println("Goodbye!");
                    return;

                default:
                    System.out.println(
                        "Invalid choice! Please enter 1, 2, 3, 4 or 5.");
            }
        }
    }
}
