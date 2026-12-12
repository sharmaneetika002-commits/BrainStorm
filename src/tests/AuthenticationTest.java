
package tests;

import auth.AuthenticationService;
import auth.User;
import auth.UserSession;
import database.DBConnection;

import java.sql.Connection;
import java.sql.PreparedStatement;

public class AuthenticationTest {

    public static void main(String[] args) {

        AuthenticationService auth = new AuthenticationService();

        String email = "test" + System.currentTimeMillis() + "@gmail.com";
        String password = "Test@12345";

        try {
            // 1. Registration test
            boolean registered = auth.register(
                "Test User", email, password
            );

            System.out.println(
                registered ? "[PASS] User registration"
                           : "[FAIL] User registration"
            );

            // 2. Duplicate email test
            boolean duplicate = auth.register(
                "Test User", email, password
            );

            System.out.println(
                !duplicate ? "[PASS] Duplicate email rejected"
                           : "[FAIL] Duplicate email accepted"
            );

            // 3. Correct password login
            User user = auth.login(email, password);

            System.out.println(
                user != null ? "[PASS] Correct password login"
                             : "[FAIL] Correct password login"
            );

            // 4. Wrong password login
            User wrongLogin = auth.login(email, "WrongPassword");

            System.out.println(
                wrongLogin == null ? "[PASS] Wrong password rejected"
                                   : "[FAIL] Wrong password accepted"
            );

            // 5. Session test
            if (user != null) {
                UserSession.login(user);

                System.out.println(
                    UserSession.isLoggedIn()
                    ? "[PASS] User session created"
                    : "[FAIL] User session creation"
                );

                UserSession.logout();

                System.out.println(
                    !UserSession.isLoggedIn()
                    ? "[PASS] Logout successful"
                    : "[FAIL] Logout failed"
                );
            }

        } catch (Exception e) {
            System.out.println("[FAIL] " + e.getMessage());

        } finally {
            // Delete temporary test user
            try (Connection conn = DBConnection.getConnection();
                 PreparedStatement ps = conn.prepareStatement(
                     "DELETE FROM users WHERE email = ?")) {

                ps.setString(1, email);
                ps.executeUpdate();

                System.out.println("[INFO] Test user cleaned up");

            } catch (Exception e) {
                System.out.println("[WARNING] Cleanup failed: " + e.getMessage());
            }
        }
    }
}
