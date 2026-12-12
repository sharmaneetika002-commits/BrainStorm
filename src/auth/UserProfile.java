
package auth;

public class UserProfile {

    public static void displayProfile() {

        User user = UserSession.getCurrentUser();

        if (user == null) {
            System.out.println("Please login first.");
            return;
        }

        System.out.println("\n===== USER PROFILE =====");
        System.out.println("User ID : " + user.getUserId());
        System.out.println("Name    : " + user.getName());
        System.out.println("Email   : " + user.getEmail());
        System.out.println("========================");
    }
}
