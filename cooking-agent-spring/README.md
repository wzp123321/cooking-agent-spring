# 厨神小助 · Spring AI Alibaba 重构版

> 完整设计文档请看 [DESIGN.md](../DESIGN.md)

## 当前进度

| 阶段 | 状态 | 备注 |
| --- | --- | --- |
| **P0 脚手架** | ✅ 完成 | Spring Boot 3.3.5 + Java 21 + DeepSeek 配置 + `/health` 端点 |
| **P1 数据层** | ✅ 完成 | MyBatis-Plus + Flyway + 4 张表 Entity/Mapper/Service + 14 个测试 |
| P2 工具层 | ⏳ 待开始 | 8 个 `@Tool` 改写（不含 ask_user_choice） |
| P3 LLM 接入 | ⏳ 待开始 | DeepSeek ChatModel 流式调用 |
| P4 Graph 编排 | ⏳ 待开始 | Spring AI Alibaba Graph + 5 个节点 |
| P5 HITL | ⏳ 待开始 | ask_user_choice 中断/续点 |
| P6 SSE | ⏳ 待开始 | SseEmitter + 心跳 + 进度事件 |
| P7 知识库 + Skill | ⏳ 待开始 | TF-IDF 移植 + .md 加载 |
| P8 E2E 联调 | ⏳ 待开始 | 12 个接口全绿 |
| P9 性能 & 灰度 | ⏳ 待开始 | 限流/健康/日志/超时清理 |

## 技术栈

| 组件 | 版本 | 用途 |
| --- | --- | --- |
| Spring Boot | 3.3.5 | Web 容器 |
| Java | 21 | 运行时 |
| Spring AI | 1.0.0 | LLM 抽象 + Function Calling |
| Spring AI Alibaba Graph | 1.0.0.3 | ReAct 编排（HITL interrupt） |
| MyBatis-Plus | 3.5.9 | ORM |
| Flyway | 10.10.0 | DB 迁移 |
| MySQL | 8.x | 持久化 |
| H2 | 2.2.224 | 测试 |
| Bucket4j | 8.10.1 | 限流（计划中） |
| Lombok | 1.18.34 | 样板代码 |

## 快速开始

### 1. 准备 MySQL

```sql
CREATE DATABASE IF NOT EXISTS cooking CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
```

### 2. 配置环境变量

```bash
export DEEPSEEK_API_KEY=sk-xxxxxx
# 可选：默认 https://api.deepseek.com
export DEEPSEEK_BASE_URL=https://api.deepseek.com
```

### 3. 启动

```bash
# 开发模式（连接本机 MySQL）
mvn spring-boot:run

# 或打包后启动
mvn package -DskipTests
java -jar target/cooking-agent-spring-0.1.0-SNAPSHOT.jar
```

启动后访问：
- `http://localhost:8080/health` → 健康检查
- `http://localhost:8080/actuator/health` → 详细健康

## 测试

```bash
mvn test
```

测试覆盖：
- 4 张表的 CRUD（Session/Message/UserProfile/ChoiceHistory）
- 边界场景（cascade delete、JSON 工具消息更新、pending_interactive 生命周期）
- H2 内存数据库跑通；MySQL 专属 JSON 函数测试通过 `DB_VENDOR=mysql` 启用

## 项目结构

```
cooking-agent-spring/
├── pom.xml
├── .mvn-settings.xml          ← 沙箱内 Maven 配置
├── src/main/java/com/cooking/agent/
│   ├── CookingAiApplication.java
│   ├── config/
│   │   ├── MybatisPlusConfig.java
│   │   └── WebMvcConfig.java
│   ├── controller/
│   │   └── HealthController.java
│   ├── repository/
│   │   ├── SessionMapper.java
│   │   ├── MessageMapper.java
│   │   ├── UserProfileMapper.java
│   │   ├── ChoiceHistoryMapper.java
│   │   └── entity/
│   └── service/
│       ├── SessionService.java
│       ├── MessageService.java
│       ├── ProfileService.java
│       └── ChoiceHistoryService.java
├── src/main/resources/
│   ├── application.yml
│   ├── application-dev.yml
│   ├── logback-spring.xml
│   ├── db/migration/
│   │   └── V1__init.sql          ← MySQL 生产迁移
│   └── skills/                    ← P7 阶段填充
└── src/test/
    ├── java/com/cooking/agent/
    │   ├── CookingAiApplicationTests.java
    │   └── repository/           ← 4 个 Mapper 测试
    └── resources/
        ├── application-test.yml
        └── db/migration-h2/
            └── V1__init.sql      ← H2 测试迁移
```

## 数据表

| 表名 | 作用 | 与原项目兼容性 |
| --- | --- | --- |
| `sessions` | 会话元信息 + pending_interactive | ✅ 100% 兼容 |
| `messages` | 消息历史（含 tool_calls） | ✅ 100% 兼容 |
| `user_profiles` | 单用户画像（id='default'） | ✅ 100% 兼容 |
| `user_choice_history` | 选择历史（个性化推荐） | ✅ 100% 兼容 |

## 下一步

进入 **P2 工具层**：8 个 `@Tool` 改写，复用原项目的 8 道菜谱 + 烹饪知识数据。
