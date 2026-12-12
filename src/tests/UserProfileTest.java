
package tests;

import auth.User;
import auth.UserSession;
import auth.UserProfile;

public class UserProfileTest {

    public static void main(String[] args) {

        // Test 1: Profile without login
        System.out.println("Test 1: Without Login");
        UserProfile.displayProfile();

        // Create sample user
        User user = new User(
            1,
            "Test User",
            "test@gmail.com",
            "sample_hash"
        );

        // Test 2: Login and display profile
        UserSession.login(user);

        System.out.println("\nTest 2: After Login");
        UserProfile.displayProfile();

        // Test 3: Logout
        UserSession.logout();

        System.out.println("\nTest 3: After Logout");

        if (!UserSession.isLoggedIn()) {
            System.out.println("[PASS] Session cleared after logout");
        } else {
            System.out.println("[FAIL] Session not cleared");
        }
    }
}
