
package database;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Properties;

public class DBConnection {

    private static final String CONFIG_FILE = "db.properties";
    private static final String DRIVER = "com.mysql.cj.jdbc.Driver";

    private static DbConfig cachedConfig;

    // Prevents creating objects of this class
    private DBConnection() {
    }

    // 1. Connects using credentials from db.properties
    public static Connection getConnection() throws SQLException {

        DbConfig config = getConfig();

        return getConnection(
            config.url,
            config.username,
            config.password
        );
    }

    // 2. Connects using manually provided credentials
    public static Connection getConnection(
            String url, String username, String password)
            throws SQLException {

        try {
            Class.forName(DRIVER);
        } catch (ClassNotFoundException e) {
            throw new SQLException("MySQL JDBC driver not found.", e);
        }

        if (url == null || url.trim().isEmpty()) {
            throw new SQLException("Database URL cannot be empty.");
        }

        return DriverManager.getConnection(url, username, password);
    }

    // 3. Tests whether the database connection works
    public static boolean testConnection() {

        try (Connection con = getConnection()) {

            return con.isValid(3);

        } catch (SQLException | IllegalStateException e) {

            System.out.println("Connection failed: " + e.getMessage());
            return false;
        }
    }

    // 4. Reloads the configuration file
    public static synchronized void reloadConfig() {
        cachedConfig = null;
    }

    // 5. Returns the database URL
    public static String getUrl() {
        return getConfig().url;
    }

    // 6. Returns the database username
    public static String getUsername() {
        return getConfig().username;
    }

    // Loads configuration only once and reuses it
    private static synchronized DbConfig getConfig() {

        if (cachedConfig == null) {
            cachedConfig = loadConfig();
        }

        return cachedConfig;
    }

    // Reads database settings from db.properties
    private static DbConfig loadConfig() {

        Properties props = new Properties();

        try {

            Path file = Paths.get("config", CONFIG_FILE);

            InputStream in;

            if (Files.exists(file)) {
                in = Files.newInputStream(file);
            } else {
                in = DBConnection.class.getClassLoader()
                        .getResourceAsStream(CONFIG_FILE);
            }

            if (in == null) {
                throw new IllegalStateException(
                    "db.properties not found. Copy db.properties.example "
                    + "to config/db.properties and enter your credentials."
                );
            }

            try (InputStream input = in) {
                props.load(input);
            }

        } catch (Exception e) {

            if (e instanceof IllegalStateException) {
                throw (IllegalStateException) e;
            }

            throw new IllegalStateException(
                "Could not load database configuration.", e
            );
        }

        String url = props.getProperty("db.url", "").trim();
        String username = props.getProperty("db.username", "").trim();
        String password = props.getProperty("db.password");

        if (url.isEmpty() || username.isEmpty() || password == null) {
            throw new IllegalStateException(
                "Database URL, username or password is missing."
            );
        }

        return new DbConfig(url, username, password);
    }

    // Stores database configuration
    private static class DbConfig {

        private final String url;
        private final String username;
        private final String password;

        private DbConfig(String url, String username, String password) {
            this.url = url;
            this.username = username;
            this.password = password;
        }
    }
}
