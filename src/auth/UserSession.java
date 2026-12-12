
package auth;

public class UserSession {

    private static User currentUser;

    // Set logged-in user
    public static void login(User user) {
        currentUser = user;
    }

    // Get currently logged-in user
    public static User getCurrentUser() {
        return currentUser;
    }

    // Check whether someone is logged in
    public static boolean isLoggedIn() {
        return currentUser != null;
    }

    // Logout and clear session
    public static void logout() {
        currentUser = null;
    }
}
