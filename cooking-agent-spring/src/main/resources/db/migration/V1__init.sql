-- ============================================================
-- 厨神小助 · 初始数据库结构
-- 与原项目 (Node.js) schema 1:1 兼容
-- ============================================================

-- ---------- 会话表 ----------
CREATE TABLE IF NOT EXISTS sessions (
  id                  VARCHAR(36) PRIMARY KEY,
  title               VARCHAR(255) NOT NULL DEFAULT '新对话',
  created_at          BIGINT       NOT NULL,
  updated_at          BIGINT       NOT NULL,
  pending_interactive TEXT         DEFAULT NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- ---------- 消息表 ----------
CREATE TABLE IF NOT EXISTS messages (
  id           INT AUTO_INCREMENT PRIMARY KEY,
  session_id   VARCHAR(36)  NOT NULL,
  role         VARCHAR(20)  NOT NULL,
  content      TEXT         NOT NULL,
  tool_call_id VARCHAR(255) DEFAULT NULL,
  tool_calls   TEXT         DEFAULT NULL,
  created_at   BIGINT       NOT NULL,
  INDEX idx_messages_session (session_id, created_at),
  CONSTRAINT chk_role CHECK (role IN ('system','user','assistant','tool'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- ---------- 用户画像 ----------
CREATE TABLE IF NOT EXISTS user_profiles (
  id           VARCHAR(36) PRIMARY KEY DEFAULT 'default',
  allergies    TEXT,
  diet_type    VARCHAR(100) DEFAULT '',
  skill_level  VARCHAR(20)  DEFAULT 'intermediate',
  disliked     TEXT,
  calorie_goal INT          DEFAULT 0,
  created_at   BIGINT       NOT NULL,
  updated_at   BIGINT       NOT NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- ---------- 用户选择历史（个性化推荐） ----------
CREATE TABLE IF NOT EXISTS user_choice_history (
  id         INT AUTO_INCREMENT PRIMARY KEY,
  session_id VARCHAR(36)  NOT NULL,
  question   TEXT         NOT NULL,
  category   VARCHAR(50)  DEFAULT '',
  `option`   VARCHAR(255) NOT NULL,
  chosen_at  BIGINT       NOT NULL,
  INDEX idx_choice_category_option (category, `option`),
  INDEX idx_choice_question (question(100)),
  INDEX idx_choice_time (chosen_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- ---------- 种子数据：默认用户画像 ----------
INSERT INTO user_profiles
  (id, allergies, diet_type, skill_level, disliked, calorie_goal, created_at, updated_at)
VALUES
  ('default', '', '', 'intermediate', '', 0, UNIX_TIMESTAMP() * 1000, UNIX_TIMESTAMP() * 1000)
ON DUPLICATE KEY UPDATE id = id;
