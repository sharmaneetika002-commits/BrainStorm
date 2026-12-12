
package auth;

import java.sql.SQLException;
import java.security.SecureRandom;
import java.security.MessageDigest;
import java.security.spec.KeySpec;
import java.util.Base64;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

public class AuthenticationService {

    private UserDAO userDAO = new UserDAO();

    // Register a new user
    public boolean register(String name, String email, String password)
            throws SQLException {

        if (name == null || name.trim().isEmpty()) {
            throw new IllegalArgumentException("Name cannot be empty.");
        }

        if (email == null ||
            !email.trim().matches("^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+$")) {
            throw new IllegalArgumentException("Invalid email address.");
        }

        if (password == null || password.length() < 8) {
            throw new IllegalArgumentException(
                "Password must contain at least 8 characters."
            );
        }

        name = name.trim();
        email = email.trim().toLowerCase();

        if (userDAO.emailExists(email)) {
            return false;
        }

        String hashedPassword = hashPassword(password);

        User user = new User(name, email, hashedPassword);

        return userDAO.registerUser(user);
    }

    // Login an existing user
    public User login(String email, String password)
            throws SQLException {

        if (email == null || password == null) {
            return null;
        }

        User user = userDAO.getUserByEmail(email.trim().toLowerCase());

        if (user == null) {
            return null;
        }

        if (verifyPassword(password, user.getPasswordHash())) {
            return user;
        }

        return null;
    }

    // Generate secure password hash
    private String hashPassword(String password) {

        try {
            byte[] salt = new byte[16];
            new SecureRandom().nextBytes(salt);

            KeySpec spec = new PBEKeySpec(
                password.toCharArray(), salt, 120000, 256
            );

            SecretKeyFactory factory =
                SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256");

            byte[] hash = factory.generateSecret(spec).getEncoded();

            return Base64.getEncoder().encodeToString(salt)
                + ":"
                + Base64.getEncoder().encodeToString(hash);

        } catch (Exception e) {
            throw new RuntimeException("Password hashing failed.", e);
        }
    }

    // Verify entered password
    private boolean verifyPassword(String password, String storedHash) {

        try {
            String[] parts = storedHash.split(":");

            if (parts.length != 2) {
                return false;
            }

            byte[] salt = Base64.getDecoder().decode(parts[0]);
            byte[] originalHash = Base64.getDecoder().decode(parts[1]);

            KeySpec spec = new PBEKeySpec(
                password.toCharArray(), salt, 120000, 256
            );

            SecretKeyFactory factory =
                SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256");

            byte[] enteredHash = factory.generateSecret(spec).getEncoded();

            return MessageDigest.isEqual(originalHash, enteredHash);

        } catch (Exception e) {
            return false;
        }
    }
}
