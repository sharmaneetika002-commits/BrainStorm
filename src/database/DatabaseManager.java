
package database;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.*;

public class DatabaseManager {

    // Interface used to execute multiple operations in one transaction
    @FunctionalInterface
    public interface TransactionWork {
        void execute(Connection connection) throws SQLException;
    }

    // Prevents objects of this utility class from being created
    private DatabaseManager() {
    }

    // 1. Executes multiple queries as one transaction
    public static void executeInTransaction(TransactionWork work)
            throws SQLException {

        try (Connection con = DBConnection.getConnection()) {

            con.setAutoCommit(false);

            try {
                work.execute(con);
                con.commit();

            } catch (SQLException | RuntimeException e) {

                try {
                    con.rollback();
                } catch (SQLException rollbackError) {
                    e.addSuppressed(rollbackError);
                }

                throw e;
            }
        }
    }

    // 2. Executes INSERT, UPDATE or DELETE queries
    public static int executeUpdate(Connection con, String sql,
                                    Object... params) throws SQLException {

        try (PreparedStatement ps = con.prepareStatement(sql)) {

            bindParameters(ps, params);

            return ps.executeUpdate();
        }
    }

    // 3. Inserts a record and returns its generated ID
    public static int executeInsertAndGetId(Connection con, String sql,
                                             Object... params)
            throws SQLException {

        try (PreparedStatement ps = con.prepareStatement(
                sql, Statement.RETURN_GENERATED_KEYS)) {

            bindParameters(ps, params);

            ps.executeUpdate();

            try (ResultSet rs = ps.getGeneratedKeys()) {

                if (rs.next()) {
                    return rs.getInt(1);
                }
            }
        }

        throw new SQLException("Could not retrieve generated ID.");
    }

    // 4. Checks whether a table exists
    public static boolean tableExists(Connection con, String tableName)
            throws SQLException {

        String sql = "SELECT COUNT(*) FROM information_schema.tables "
                   + "WHERE table_schema = DATABASE() AND table_name = ?";

        try (PreparedStatement ps = con.prepareStatement(sql)) {

            ps.setString(1, tableName);

            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getInt(1) > 0;
            }
        }
    }

    // 5. Executes SQL commands from a file

public static void executeSqlScript(Connection con, Path file)
        throws SQLException, IOException {

    String content = Files.readString(file);

    StringBuilder cleaned = new StringBuilder();

    // Remove SQL comment lines
    for (String line : content.split("\\R")) {

        if (!line.trim().startsWith("--")) {
            cleaned.append(line).append("\n");
        }
    }

    // Separate SQL commands using semicolons
    String[] queries = cleaned.toString().split(";");

    // Execute each command
    for (String query : queries) {

        query = query.trim();

        if (!query.isEmpty()) {

            try (Statement st = con.createStatement()) {
                st.execute(query);
            }
        }
    }
}

        // 6. Closes resources safely
    public static void closeQuietly(AutoCloseable... resources) {

        if (resources == null) {
            return;
        }

        for (AutoCloseable resource : resources) {

            if (resource != null) {
                try {
                    resource.close();
                } catch (Exception e) {
                    System.out.println("Error closing resource.");
                }
            }
        }
    }

    // Helper method: fills the ? placeholders in SQL queries
    private static void bindParameters(PreparedStatement ps,
                                       Object... params)
            throws SQLException {

        if (params == null) {
            return;
        }

        for (int i = 0; i < params.length; i++) {
            ps.setObject(i + 1, params[i]);
        }
    }
}
