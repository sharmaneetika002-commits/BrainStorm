
package database;

import java.sql.*;
import java.util.ArrayList;
import java.util.List;

import models.MCQQuestion;
import models.Question;

public class QuestionDAO {

    // 1. Gets questions using category
    public List<Question> getQuestionsByCategory(String category) {

        String sql = "SELECT * FROM questions WHERE category = ?";

        return fetchQuestions(sql, category);
    }

    // 2. Gets questions using category and difficulty
    public List<Question> getQuestionsByCategoryAndDifficulty(
            String category, String difficulty) {

        String sql = "SELECT * FROM questions "
                   + "WHERE category = ? AND difficulty = ?";

        return fetchQuestions(sql, category, difficulty);
    }

    // 3. Common method to retrieve questions from MySQL
    private List<Question> fetchQuestions(String sql, String... params) {

        List<Question> questions = new ArrayList<>();

        try (Connection con = DBConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {

            // Fill SQL placeholders
            for (int i = 0; i < params.length; i++) {
                ps.setString(i + 1, params[i]);
            }

            // Execute SELECT query
            try (ResultSet rs = ps.executeQuery()) {

                while (rs.next()) {

                    String questionText =
                            rs.getString("question_text");

                    String[] options = {
                        rs.getString("option_a"),
                        rs.getString("option_b"),
                        rs.getString("option_c"),
                        rs.getString("option_d")
                    };

                    // Convert A, B, C or D into 0, 1, 2 or 3
                    String correctOption =
                            rs.getString("correct_option");

                    int correctAnswer =
                            correctOption.charAt(0) - 'A';

                    int marks = rs.getInt("marks");

                    // Create question object
                    MCQQuestion question = new MCQQuestion(
                        questionText,
                        marks,
                        options,
                        correctAnswer
                    );

                    questions.add(question);
                }
            }

        } catch (SQLException e) {
            System.err.println("Error retrieving questions: "
                    + e.getMessage());
        }

        return questions;
    }
}
