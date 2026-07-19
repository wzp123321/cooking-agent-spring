-- H2 测试专用迁移
-- H2 模式（MySQL 兼容）不支持 PRIMARY KEY DEFAULT 写法，将 PK 约束放表尾

CREATE TABLE IF NOT EXISTS sessions (
  id                  VARCHAR(36)  NOT NULL,
  title               VARCHAR(255) NOT NULL DEFAULT '新对话',
  created_at          BIGINT       NOT NULL,
  updated_at          BIGINT       NOT NULL,
  pending_interactive CLOB         DEFAULT NULL,
  PRIMARY KEY (id)
);

CREATE TABLE IF NOT EXISTS messages (
  id           INT AUTO_INCREMENT PRIMARY KEY,
  session_id   VARCHAR(36)  NOT NULL,
  role         VARCHAR(20)  NOT NULL,
  content      CLOB         NOT NULL,
  tool_call_id VARCHAR(255) DEFAULT NULL,
  tool_calls   CLOB         DEFAULT NULL,
  created_at   BIGINT       NOT NULL
);
CREATE INDEX IF NOT EXISTS idx_messages_session ON messages(session_id, created_at);
ALTER TABLE messages ADD CONSTRAINT chk_role CHECK (role IN ('system','user','assistant','tool'));

CREATE TABLE IF NOT EXISTS user_profiles (
  id           VARCHAR(36)  NOT NULL,
  allergies    CLOB,
  diet_type    VARCHAR(100) DEFAULT '',
  skill_level  VARCHAR(20)  DEFAULT 'intermediate',
  disliked     CLOB,
  calorie_goal INT          DEFAULT 0,
  created_at   BIGINT       NOT NULL,
  updated_at   BIGINT       NOT NULL,
  PRIMARY KEY (id)
);

CREATE TABLE IF NOT EXISTS user_choice_history (
  id         INT AUTO_INCREMENT PRIMARY KEY,
  session_id VARCHAR(36)  NOT NULL,
  question   CLOB         NOT NULL,
  category   VARCHAR(50)  DEFAULT '',
  "option"   VARCHAR(255) NOT NULL,
  chosen_at  BIGINT       NOT NULL
);
CREATE INDEX IF NOT EXISTS idx_choice_category_option ON user_choice_history(category, "option");
CREATE INDEX IF NOT EXISTS idx_choice_time ON user_choice_history(chosen_at);

-- 种子数据
INSERT INTO user_profiles (id, diet_type, skill_level, calorie_goal, created_at, updated_at)
VALUES ('default', '', 'intermediate', 0, 1700000000000, 1700000000000);
