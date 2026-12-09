-- QuizVerse Database Schema
-- Compatible with MySQL 8.0+ (Workbench & mysql CLI)

CREATE DATABASE IF NOT EXISTS quizverse
    CHARACTER SET utf8mb4
    COLLATE utf8mb4_unicode_ci;

USE quizverse;

-- 1. Registered users / players
CREATE TABLE IF NOT EXISTS users (
    user_id INT AUTO_INCREMENT PRIMARY KEY,
    name VARCHAR(100) NOT NULL,
    email VARCHAR(150) NOT NULL,
    password_hash VARCHAR(255) NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_users_email UNIQUE (email)
) ENGINE=InnoDB;

-- 2. Quiz game sessions (supports both single-player and multiplayer)
CREATE TABLE IF NOT EXISTS game_sessions (
    session_id INT AUTO_INCREMENT PRIMARY KEY,
    game_date DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    category VARCHAR(50) NOT NULL,
    difficulty VARCHAR(20) NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'IN_PROGRESS',
    CONSTRAINT chk_session_difficulty CHECK (difficulty IN ('Easy', 'Medium', 'Hard')),
    CONSTRAINT chk_session_status CHECK (status IN ('IN_PROGRESS', 'COMPLETED', 'ABANDONED')),
    INDEX idx_game_sessions_cat_diff (category, difficulty)
) ENGINE=InnoDB;

-- 3. Individual player results per game session
CREATE TABLE IF NOT EXISTS game_history (
    game_id INT AUTO_INCREMENT PRIMARY KEY,
    user_id INT NOT NULL,
    session_id INT NOT NULL,
    score INT NOT NULL DEFAULT 0,
    correct_answers INT NOT NULL DEFAULT 0,
    total_questions INT NOT NULL DEFAULT 0,
    completion_status VARCHAR(20) NOT NULL DEFAULT 'COMPLETED',
    played_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_game_history_user
        FOREIGN KEY (user_id) REFERENCES users (user_id)
        ON DELETE CASCADE
        ON UPDATE CASCADE,
    CONSTRAINT fk_game_history_session
        FOREIGN KEY (session_id) REFERENCES game_sessions (session_id)
        ON DELETE CASCADE
        ON UPDATE CASCADE,
    CONSTRAINT uq_game_history_session_user UNIQUE (session_id, user_id),
    CONSTRAINT chk_history_score CHECK (score >= 0),
    CONSTRAINT chk_history_correct CHECK (correct_answers >= 0),
    CONSTRAINT chk_history_total CHECK (total_questions >= 0),
    CONSTRAINT chk_history_correct_lte_total CHECK (correct_answers <= total_questions),
    CONSTRAINT chk_history_completion CHECK (completion_status IN ('COMPLETED', 'INCOMPLETE', 'TIMED_OUT')),
    INDEX idx_game_history_user_id (user_id),
    INDEX idx_game_history_session_id (session_id),
    INDEX idx_game_history_score (score DESC)
) ENGINE=InnoDB;

-- 4. Quiz questions bank (matches database.QuestionDAO)
CREATE TABLE IF NOT EXISTS questions (
    question_id INT AUTO_INCREMENT PRIMARY KEY,
    category VARCHAR(50) NOT NULL,
    difficulty VARCHAR(20) NOT NULL,
    question_text TEXT NOT NULL,
    option_a VARCHAR(255) NOT NULL,
    option_b VARCHAR(255) NOT NULL,
    option_c VARCHAR(255) NOT NULL,
    option_d VARCHAR(255) NOT NULL,
    correct_option CHAR(1) NOT NULL,
    marks INT NOT NULL DEFAULT 10,
    CONSTRAINT chk_question_difficulty CHECK (difficulty IN ('Easy', 'Medium', 'Hard')),
    CONSTRAINT chk_question_correct_option CHECK (correct_option IN ('A', 'B', 'C', 'D')),
    CONSTRAINT chk_question_marks CHECK (marks >= 0),
    INDEX idx_questions_cat_diff (category, difficulty)
) ENGINE=InnoDB;
