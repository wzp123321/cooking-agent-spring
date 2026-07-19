-- ============================================================
-- 厨神小助 · H2 测试库 schema（H2 2.x，MySQL 兼容模式）
-- 注：H2 不支持 `PRIMARY KEY DEFAULT '...'` 语法，PK 单独加
-- ============================================================

-- ---------- 会话表 ----------
CREATE TABLE IF NOT EXISTS sessions (
  id                  VARCHAR(36) NOT NULL,
  title               VARCHAR(255) NOT NULL DEFAULT '新对话',
  created_at          BIGINT       NOT NULL,
  updated_at          BIGINT       NOT NULL,
  pending_interactive TEXT         DEFAULT NULL,
  CONSTRAINT pk_sessions PRIMARY KEY (id)
);

-- ---------- 消息表 ----------
CREATE TABLE IF NOT EXISTS messages (
  id           INT AUTO_INCREMENT PRIMARY KEY,
  session_id   VARCHAR(36)  NOT NULL,
  role         VARCHAR(20)  NOT NULL,
  content      TEXT         NOT NULL,
  tool_call_id VARCHAR(255) DEFAULT NULL,
  tool_calls   TEXT         DEFAULT NULL,
  created_at   BIGINT       NOT NULL
);
CREATE INDEX IF NOT EXISTS idx_messages_session ON messages (session_id, created_at);

-- ---------- 用户画像 ----------
CREATE TABLE IF NOT EXISTS user_profiles (
  id           VARCHAR(36)  NOT NULL,
  allergies    TEXT,
  diet_type    VARCHAR(100) DEFAULT '',
  skill_level  VARCHAR(20)  DEFAULT 'intermediate',
  disliked     TEXT,
  calorie_goal INT          DEFAULT 0,
  created_at   BIGINT       NOT NULL,
  updated_at   BIGINT       NOT NULL,
  CONSTRAINT pk_user_profiles PRIMARY KEY (id)
);

-- ---------- 用户选择历史（个性化推荐） ----------
CREATE TABLE IF NOT EXISTS user_choice_history (
  id         INT AUTO_INCREMENT PRIMARY KEY,
  session_id VARCHAR(36)  NOT NULL,
  question   TEXT         NOT NULL,
  category   VARCHAR(50)  DEFAULT '',
  "option"   VARCHAR(255) NOT NULL,
  chosen_at  BIGINT       NOT NULL
);
CREATE INDEX IF NOT EXISTS idx_choice_category_option ON user_choice_history (category, "option");
CREATE INDEX IF NOT EXISTS idx_choice_time ON user_choice_history (chosen_at);

-- ---------- 种子数据：默认用户画像 ----------
INSERT INTO user_profiles
  (id, allergies, diet_type, skill_level, disliked, calorie_goal, created_at, updated_at)
VALUES
  ('default', '', '', 'intermediate', '', 0, 0, 0);
