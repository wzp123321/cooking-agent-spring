# 厨神小助 · Spring AI Alibaba 重构方案

> **目标**：在 `ai-agent-lang-chain-graph` 目录下，使用 Spring Boot + Spring AI Alibaba 重构现有 Node.js 智能体
> **模型**：保持 DeepSeek 不变（OpenAI 兼容协议，可走 OpenAI Starter 或阿里 DashScope）
> **前端**：保持不动（接口契约 1:1 兼容）
> **设计原则**：保留所有功能与流式协议，模块逐一映射、灰度切换

---

## 1. 总体策略

| 维度 | 原项目（Node.js / TS） | 新项目（Spring AI Alibaba） | 策略 |
| --- | --- | --- | --- |
| HTTP 框架 | Express 4 | Spring Boot 3.3 + WebMVC | 用 `@RestController` 重写 |
| LLM 客户端 | `openai` SDK 直连 DeepSeek | `spring-ai-openai-spring-boot-starter` | 改 `base-url` 指向 DeepSeek |
| Agent 框架 | 手写 ReAct 循环（`react-loop.ts`） | **Spring AI Alibaba Graph** + 自定义 ReAct 节点 | 用官方 Graph，ReAct 编排托管给框架 |
| Function Calling | `TOOL_LIST` 注册表 | `@Tool` 注解 + `FunctionCallback` | 7 个工具全部用 `@Tool` 改写 |
| 交互式工具（HITL） | `ask_user_choice` 暂停 + `/chat/continue` | Graph 的 `HumanNode` + 自定义 `interrupt` 机制 | 保留"暂停-续点"语义 |
| SSE | 手写 `setSSEHeaders` + 15s 心跳 | `SseEmitter` + `ScheduledExecutorService` | 协议 1:1 兼容 |
| 数据库 | MySQL（`mysql2/promise`） | MyBatis-Plus + MySQL | 复用原 schema，零迁移 |
| 知识库 | 内存 TF-IDF（`TFIDFRetriever`） | 内存 TF-IDF（保留） → 后续可接 Milvus/ES | 短期保留，端口隔离 |
| 图片识别 | OpenAI Vision SDK | Spring AI `ChatModel.call` + 多模态消息 | 用同一个 ChatClient |
| 限流 | 自写 `ipRateLimit` 中间件 | Resilience4j 或 Bucket4j | 用 Bucket4j 替换 |
| 配置 | `.env` + `dotenv` | `application.yml` + Spring Profile | 1:1 字段映射 |

---

## 2. 技术栈选型

```yaml
Spring Boot:      3.3.5
Java:             17 (LTS)
Spring AI:        1.0.1
Spring AI Alibaba Graph: 1.0.1
构建工具:           Maven 3.9+
MyBatis-Plus:     3.5.9
MySQL Driver:     8.x
连接池:             HikariCP (默认)
JSON Schema:      networknt/json-schema-validator (参数校验)
SSE:              SseEmitter (Spring MVC 原生)
限流:             bucket4j-core 8.x
日志:             SLF4J + Logback (默认)
工具库:            Lombok + MapStruct
测试:             JUnit 5 + Testcontainers (MySQL)
```

**为什么用 OpenAI Starter 而不是 DashScope？**
- DeepSeek 100% 兼容 OpenAI Chat Completions 协议，`spring-ai-openai-spring-boot-starter` 改 `base-url` 即用
- DashScope Starter 主要面向 Qwen 系列，DeepSeek 走它需要额外协议适配
- 后续若要切 Qwen，只需要换 starter 依赖 + `application.yml`，业务代码不动

---

## 3. 架构总览

```
┌──────────────────────────────────────────────────────────────────┐
│  cooking-app (Vue3 + Vite)            【保持不变】                │
│  └─ vite proxy /api → http://localhost:8080                      │
└────────────────────────────┬─────────────────────────────────────┘
                             │ HTTP / SSE
┌────────────────────────────▼─────────────────────────────────────┐
│  Spring Boot Application (port 8080)                             │
│  ┌────────────────────────────────────────────────────────────┐  │
│  │  Controller 层                                              │  │
│  │  ├─ ChatController       /api/chat, /api/chat/stream,      │  │
│  │  │                       /api/chat/continue,                │  │
│  │  │                       /api/chat/cancel-interactive,      │  │
│  │  │                       /api/chat/undo-interactive        │  │
│  │  ├─ VisionController     /api/vision/chat                  │  │
│  │  ├─ SessionController    /api/sessions, /api/history/:id,   │  │
│  │  │                       /api/session/:id                  │  │
│  │  └─ ProfileController    /api/profile (GET / PUT)          │  │
│  └──────────────┬─────────────────────────────────────────────┘  │
│  ┌──────────────▼─────────────────────────────────────────────┐  │
│  │  Service 层 (Agent 编排)                                    │  │
│  │  ├─ CookingAgent (门面)                                     │  │
│  │  ├─ CookingGraph (Spring AI Alibaba Graph)                  │  │
│  │  │    ├─ LlmNode        → DeepSeek chat/completions        │  │
│  │  │    ├─ ToolNode       → 7 个 @Tool 函数                  │  │
│  │  │    ├─ HumanNode      → ask_user_choice 中断点           │  │
│  │  │    └─ FinalizeNode   → 流式输出收尾                     │  │
│  │  ├─ SessionService                                            │  │
│  │  ├─ MessageService                                            │  │
│  │  └─ ProfileService / ChoiceHistoryService                    │  │
│  └──────────────┬─────────────────────────────────────────────┘  │
│  ┌──────────────▼─────────────────────────────────────────────┐  │
│  │  Tool 层 (@Component + @Tool)                                │  │
│  │  ├─ SearchRecipeTool        ├─ CheckFoodSafetyTool          │  │
│  │  ├─ CalculateNutritionTool  ├─ ExplainTechniqueTool         │  │
│  │  ├─ SuggestDishesTool       ├─ SuggestSubstituteTool        │  │
│  │  ├─ FilterByDietTool        ├─ SearchKnowledgeTool          │  │
│  │  └─ AskUserChoiceTool (HITL)                                │  │
│  └────────────────────────────────────────────────────────────┘  │
│  ┌────────────────────────────────────────────────────────────┐  │
│  │  Data 层                                                    │  │
│  │  ├─ MyBatis-Plus Mappers:                                    │  │
│  │  │   SessionMapper, MessageMapper,                          │  │
│  │  │   UserProfileMapper, ChoiceHistoryMapper                │  │
│  │  ├─ KnowledgeRetriever (TF-IDF, 内存)                       │  │
│  │  └─ SkillLoader (.md 解析, 启动时加载)                      │  │
│  └────────────────────────────────────────────────────────────┘  │
│  ┌────────────────────────────────────────────────────────────┐  │
│  │  基础设施                                                    │  │
│  │  ├─ SseEmitterRegistry   连接生命周期                       │  │
│  │  ├─ HeartbeatScheduler   15s :heartbeat                     │  │
│  │  ├─ ProgressBroadcaster  ReAct 阶段进度推送                  │  │
│  │  └─ RateLimitFilter      Bucket4j 限流                      │  │
│  └────────────────────────────────────────────────────────────┘  │
└──────────────────────────────────────────────────────────────────┘
                            │
                            ▼
            ┌──────────────────────────────┐
            │  MySQL 8.x (cooking 库)       │
            │  schema 与原项目 100% 兼容    │
            └──────────────────────────────┘
```

---

## 4. 模块映射表（旧 → 新）

| 旧项目 (Node.js / TS) | 新项目 (Spring AI Alibaba) | 关键差异 |
| --- | --- | --- |
| `cooking-agent/src/index.ts` (Express 入口) | `CookingAiApplication.java` + `application.yml` | 用 Spring Boot 启动，零样板 |
| `cooking-agent/src/agent.ts` (CookingAgent 类) | `CookingAgent.java` (Service 门面) | 仅保留对外 4 个方法：`chat` / `chatStream` / `resumeInteractive` / `cancelInteractive` |
| `cooking-agent/src/agent/react-loop.ts` | `CookingGraph.java` (StateGraph 定义) | 用 Spring AI Alibaba Graph 描述节点 + 边 |
| `cooking-agent/src/agent/stream-finalizer.ts` | `FinalizeNode.java` (Graph 子节点) | 直接成为 Graph 的一环 |
| `cooking-agent/src/agent/timeout-watcher.ts` | `PendingInteractiveScheduler.java` (@Scheduled) | 用 Spring 定时任务 |
| `cooking-agent/src/agent/interactive/*` | `InteractiveRequest.java` (record) + `AskUserChoiceTool.java` | record 替代 interface，校验逻辑保留 |
| `cooking-agent/src/agent/preferences/*` | `ChoiceHistoryService.java` + `PreferencePromptBuilder.java` | 业务逻辑不变，类型换 Java |
| `cooking-agent/src/tools/*.ts` (9 个) | `tools/*.java` 9 个 `@Component` | 全部用 `@Tool` 注解 + `@Description` 描述 |
| `cooking-agent/src/prompts.ts` | `SystemPromptBuilder.java` + `skills/*.md` | 保留 .md 加载，用 Java 实现 Markdown 解析 |
| `cooking-agent/src/loader.ts` | `SkillLoader.java` | 用 Java 写一次 .md 解析（参考 loader.ts） |
| `cooking-agent/src/llm/deepseek.ts` | `application.yml` 配 `spring.ai.openai.base-url` | 删掉整个 Provider，框架接管 |
| `cooking-agent/src/llm/types.ts` | Spring AI `ChatResponse` / `ToolCall` | 直接用框架类型 |
| `cooking-agent/src/db/*.repository.ts` | `repository/*.java` (MyBatis-Plus BaseMapper) | 1:1 移植 |
| `cooking-agent/src/db/migrate.ts` | `db/migration/V1__init.sql` (Flyway) | 改用 Flyway 版本化迁移 |
| `cooking-agent/src/knowledge/retriever.ts` | `KnowledgeRetriever.java` (TF-IDF) | 1:1 移植，启动时初始化 |
| `cooking-agent/src/http/sse.ts` | `SseEmitterRegistry.java` + `SseEventBuilder` | 用 Spring `SseEmitter` 替代手写 |
| `cooking-agent/src/http/routes/*.ts` | `controller/*Controller.java` | 1:1 移植 |
| `cooking-agent/src/http/middleware/rate-limit.ts` | `RateLimitFilter.java` (Bucket4j) | 改用成熟库 |
| `cooking-agent/src/vision.ts` | `VisionService.java` (注入 `ChatModel`) | 用 Spring AI `ChatModel.call(...)` |
| `cooking-agent/src/types.ts` | `dto/*.java` (Java record) | record 替代 interface |

---

## 5. API 契约兼容性

**前端无任何改动，外部 HTTP/SSE 协议保持完全一致。**

| HTTP 端点 | 状态 | 说明 |
| --- | --- | --- |
| `POST /api/chat` | ✅ 保留 | 一次性返回 `{success, message, sessionId, usage?}` |
| `POST /api/chat/stream` | ✅ 保留 | SSE 事件 `chunk` / `progress` / `interactive_request` / `done` / `error` + `heartbeat` 注释行 |
| `POST /api/chat/continue` | ✅ 保留 | 与 stream 相同事件，附加 `interactive_request` 带 `isReinteractive=true` |
| `POST /api/chat/cancel-interactive` | ✅ 保留 | `{sessionId, interactiveId}` → `{cancelled, reason?, remaining?, sessionId}` |
| `POST /api/chat/undo-interactive` | ✅ 保留 | `{sessionId}` → `{undone, interactiveId?, reason?, sessionId}` |
| `POST /api/vision/chat` | ✅ 保留 | `{image, message?}` → `{success, content, usage?}` |
| `GET  /api/sessions` | ✅ 保留 | 会话列表 |
| `GET  /api/history/:id` | ✅ 保留 | 历史消息（不含 system） |
| `DELETE /api/session/:id` | ✅ 保留 | 删除会话 |
| `GET  /api/profile` | ✅ 保留 | 用户画像 |
| `PUT  /api/profile` | ✅ 保留 | 更新画像 |
| `GET  /health` | ✅ 保留 | 健康检查（K8s liveness） |

**SSE 事件格式严格一致**（前端 `api/sse.ts` 零改动）：

```
event: chunk            data: {"content":"..."}
event: progress         data: {"type":"thinking","step":1,"maxSteps":5}
event: tool_call        data: {"type":"tool_call","step":1,"toolNames":["search_recipe"]}
event: tool_result      data: {"type":"tool_result","step":1,"count":1}
event: streaming        data: {"type":"streaming","step":2}
event: interactive_request  data: {"interactiveId":"...","question":"...","options":[...],"type":"choice",...}
event: done             data: {"content":"...","sessionId":"...","finish_reason":"stop"}
event: error            data: {"error":"..."}
:heartbeat\n\n          （每 15s 注释行）
```

---

## 6. ReAct 循环设计（核心）

### 6.1 为什么用 Spring AI Alibaba Graph

原项目手写了一个 4 步循环（`react-loop.ts`），里面管理 6 个状态转移。Spring AI Alibaba Graph 提供声明式编排：

- **StateGraph**：把"推理 → 工具 → 人类 → 收尾"建模为图节点
- **CompiledGraph**：编译后自动管理状态机
- **`interrupt` 机制**：原生支持 Human-in-the-Loop（用于 ask_user_choice）
- **`Flux<StreamingOutput>`**：内置流式输出，无需自己拼 SSE

### 6.2 Graph 节点设计

```java
StateGraph<CookingState> graph = new StateGraph<>(CookingState.SCHEMA, initFactory)
    .addNode("llm",       new LlmNode(chatModel, toolCallbacks))   // 调 DeepSeek
    .addNode("execute",   new ToolNode(toolCallbacks))             // 跑 7 个 @Tool
    .addNode("human",     new HumanNode(interactiveService))       // ask_user_choice 中断
    .addNode("finalize",  new FinalizeNode(messageService))        // 收尾 + 持久化

    .addEdge(START,        "llm")
    .addEdge("llm",        "execute")        // 当 LLM 返回 tool_calls
    .addEdge("llm",        "finalize")       // 当 LLM 直接给最终回答
    .addEdge("execute",    "human")          // 检测到交互式工具
    .addEdge("execute",    "llm")            // 普通工具执行完，继续推理
    .addEdge("execute",    "finalize")       // 无更多 tool_calls，进入收尾
    .addEdge("human",      "llm")            // 用户回答后，恢复 ReAct
    .addEdge("finalize",   END);
```

### 6.3 状态对象 CookingState

```java
public class CookingState implements Serializable {
    private String sessionId;
    private List<Message> messages;        // 完整对话历史
    private int currentStep;                // 当前 ReAct 步数
    private int maxSteps = 5;
    private StringBuilder fullContent;      // 流式累积
    private List<ReActStep> reactLog;
    private boolean cancelled;
    private boolean paused;                 // 交互式工具暂停
    private PendingInteractive pending;     // 当前待回答的交互
}
```

### 6.4 与原 ReAct 循环的语义对齐

| 原 react-loop.ts 的逻辑 | Graph 中的对应位置 | 备注 |
| --- | --- | --- |
| `for (step 1..maxSteps)` | Graph 编译时自动循环（LlmNode → ExecuteNode → LlmNode） | 通过边的回环实现 |
| `if tool_calls.length > 0` 走工具 | `LlmNode` 检测到 `tool_calls` 时路由到 `execute` | 边条件 |
| `if paused` 暂停 | `HumanNode` 调 `interrupt(...)` 抛 `GraphInterruptException` | 框架原生 |
| 进度事件 (P1-①) | `LlmNode` 构造时注入 `ProgressListener` | 通过 listener 推送 |
| 心跳 15s (P1-②) | `HeartbeatScheduler` 监听 `SseEmitter` 活跃列表 | 独立线程 |
| 中止信号 (signal.aborted) | `SseEmitter.onCompletion/onTimeout` 触发 Graph 状态写入 `cancelled=true` | 通过 `State` 流转 |

### 6.5 LLM 调用（DeepSeek）

```yaml
# application.yml
spring:
  ai:
    openai:
      api-key: ${DEEPSEEK_API_KEY}
      base-url: https://api.deepseek.com
      chat:
        options:
          model: deepseek-chat
          temperature: 0.7
          max-tokens: 2048
```

```java
@Bean
ChatModel deepseekChatModel(OpenAiConnectionProperties props) {
    return new OpenAiChatModel(props, ...);
}
```

---

## 7. 交互式工具（HITL）设计

### 7.1 现有交互模式回顾

```
用户提问 → LLM 决定调 ask_user_choice → Agent 暂停 → 推送 SSE interactive_request
                                                              ↓
                                              前端弹出卡片，用户点击选项
                                                              ↓
                          POST /api/chat/continue → 恢复 ReAct 循环
```

### 7.2 Spring AI Alibaba Graph 的 interrupt 机制

Spring AI Alibaba Graph 提供 `NodeOutput` 抛 `GraphInterruptException`：

```java
public class HumanNode implements NodeAction {
    @Override
    public Map<String, Object> apply(OverAllState state) {
        if (state.value("pending_interactive") == null) {
            // 没有待回答问题，跳过
            return Map.of("skip", true);
        }

        // 抛中断异常，框架自动暂停 Graph
        throw new GraphInterruptException(
            "WAITING_FOR_USER_CHOICE",
            state.value("pending_interactive")
        );
    }
}
```

### 7.3 续点（resume）

前端调 `/api/chat/continue` 时：

```java
@PostMapping("/api/chat/continue")
public SseEmitter continueInteractive(@RequestBody ContinueRequestBody body) {
    String threadId = body.sessionId();
    String interactiveId = body.interactiveId();
    List<String> choice = body.choice();

    // 1. 把用户选择写入 CookingState
    graphStateRepository.appendChoice(threadId, interactiveId, choice);

    // 2. 恢复 Graph（从 HumanNode 之后的边继续）
    SseEmitter emitter = new SseEmitter(60_000L);
    graphExecutor.resumeWithUpdate(threadId, update -> {
        // 注入 tool 响应消息
    }).subscribeOn(Schedulers.boundedElastic())
       .subscribe(
           chunk -> sendChunk(emitter, chunk),
           err   -> sendError(emitter, err),
           ()    -> sendDone(emitter)
       );
    return emitter;
}
```

### 7.4 关键不变量（与原项目一致）

- `assistant(tool_calls)` 之后必须有对应 `tool` 消息（OpenAI 协议要求）
- 占位 `tool` 消息必须在 `HumanNode` 触发时立即写入（防上下文截断后丢失）
- 用户选择到达时 `UPDATE` 占位消息的 content（不是 INSERT 新消息）
- 多交互式工具（LLM 同轮调 N 个）支持数组

---

## 8. SSE 流式设计

### 8.1 与原项目的差异

| 维度 | 原项目 | 新项目 |
| --- | --- | --- |
| 写入器 | `res.write(\`event: ${e}\ndata: ...\n\n\`)` | `SseEmitter.send(SseEventBuilder)` |
| 客户端断开检测 | `req.on('close')` + `AbortController` | `emitter.onCompletion/onError/onTimeout` |
| 心跳 | `setInterval(15s)` 手写 | `ScheduledExecutorService.scheduleAtFixedRate` |
| 中止信号 | `AbortSignal` 传进 agent | `SseEmitter` 取消时调 `GraphExecutor.cancel(threadId)` |

### 8.2 关键代码骨架

```java
@RestController
public class ChatController {
    private final CookingAgent agent;
    private final SseEmitterRegistry registry;
    private final HeartbeatScheduler heartbeat;

    @PostMapping("/api/chat/stream")
    public SseEmitter stream(@RequestBody ChatRequestBody body) {
        SseEmitter emitter = new SseEmitter(60_000L); // 60s 超时
        String threadId = body.sessionId();

        registry.register(threadId, emitter);
        heartbeat.startFor(emitter);   // 启动 15s 心跳

        emitter.onCompletion(() -> { registry.unregister(threadId); heartbeat.stop(emitter); });
        emitter.onTimeout(   () -> { registry.unregister(threadId); heartbeat.stop(emitter); });
        emitter.onError(     e  -> { registry.unregister(threadId); heartbeat.stop(emitter); });

        agent.chatStream(
            body.message(),
            threadId,
            chunk    -> safeSend(emitter, "chunk", new ChunkEvent(chunk)),
            progress -> safeSend(emitter, "progress", progress),
            interactive -> safeSend(emitter, "interactive_request", buildInteractivePayload(...)),
            () -> {
                safeSend(emitter, "done", new DoneEvent(...));
                emitter.complete();
            },
            err -> safeSend(emitter, "error", new ErrorEvent(err.getMessage()))
        );

        return emitter;
    }
}
```

---

## 9. 数据层设计

### 9.1 Schema（与原项目 100% 兼容，零迁移）

```sql
-- sessions
CREATE TABLE sessions (
  id VARCHAR(36) PRIMARY KEY,
  title VARCHAR(255) NOT NULL DEFAULT '新对话',
  created_at BIGINT NOT NULL,
  updated_at BIGINT NOT NULL,
  pending_interactive TEXT
);

-- messages
CREATE TABLE messages (
  id INT AUTO_INCREMENT PRIMARY KEY,
  session_id VARCHAR(36) NOT NULL,
  role VARCHAR(20) NOT NULL,
  content TEXT NOT NULL,
  tool_call_id VARCHAR(255),
  tool_calls TEXT,
  created_at BIGINT NOT NULL,
  INDEX idx_messages_session (session_id, created_at)
);

-- user_profiles
CREATE TABLE user_profiles (
  id VARCHAR(36) PRIMARY KEY DEFAULT 'default',
  allergies TEXT,
  diet_type VARCHAR(100) DEFAULT '',
  skill_level VARCHAR(20) DEFAULT 'intermediate',
  disliked TEXT,
  calorie_goal INT DEFAULT 0,
  created_at BIGINT NOT NULL,
  updated_at BIGINT NOT NULL
);

-- user_choice_history
CREATE TABLE user_choice_history (
  id INT AUTO_INCREMENT PRIMARY KEY,
  session_id VARCHAR(36) NOT NULL,
  question TEXT NOT NULL,
  category VARCHAR(50) DEFAULT '',
  `option` VARCHAR(255) NOT NULL,
  chosen_at BIGINT NOT NULL,
  INDEX idx_choice_category_option (category, `option`),
  INDEX idx_choice_time (chosen_at)
);
```

### 9.2 MyBatis-Plus 配置

```java
@Configuration
@MapperScan("com.cooking.agent.repository")
public class MybatisConfig {
    @Bean
    public MybatisPlusInterceptor mybatisPlusInterceptor() {
        MybatisPlusInterceptor interceptor = new MybatisPlusInterceptor();
        interceptor.addInnerInterceptor(new PaginationInnerInterceptor(DbType.MYSQL));
        return interceptor;
    }
}
```

### 9.3 迁移策略：Flyway

```java
// src/main/resources/db/migration/V1__init.sql
// 内容与上面 schema 1:1 一致
```

> 数据库可由新旧项目共享（同一 MySQL 实例），便于灰度验证。

---

## 10. Tool 改写示例

以 `search_recipe` 为例：

### 旧 TS 实现（100+ 行）
```ts
export const recipe_tool: Tool = {
  name: 'search_recipe',
  description: '...',
  parameters: { type: 'object', properties: { dish_name: {...} }, required: ['dish_name'] }
}
export const recipe_impl: ToolImpl<RecipeArgs> = async ({ dish_name, difficulty }) => { ... }
```

### 新 Java 实现
```java
@Component
public class SearchRecipeTool {

    @Tool(description = "当用户询问某个菜名的具体做法、配方、步骤时使用。例如：'红烧肉怎么做'、'宫保鸡丁的配方'...")
    public RecipeResult searchRecipe(
        @ToolParam(description = "要查询的菜名，如：红烧肉、宫保鸡丁、番茄炒蛋") String dishName,
        @ToolParam(required = false, description = "用户期望的难度级别（可选）") String difficulty
    ) {
        long start = System.currentTimeMillis();
        List<Recipe> matched = RECIPE_DB.stream()
            .filter(r -> r.name().contains(dishName) || dishName.contains(r.name()))
            .filter(r -> difficulty == null || r.difficulty().equals(difficulty))
            .toList();
        // ... 业务逻辑与原 TS 完全一致
        return new RecipeResult(matched, elapsed);
    }
}
```

注册到 `ChatModel`：

```java
@Bean
public List<FunctionCallback> cookingToolCallbacks(
    SearchRecipeTool recipe, CalculateNutritionTool nutrition, /* ... */
) {
    return List.of(
        FunctionCallback.builder().function("search_recipe", recipe).build(),
        // ... 共 9 个
    );
}
```

---

## 11. 知识库 & Skill 加载

### 11.1 TF-IDF 检索器

`KnowledgeRetriever.java` — 1:1 移植 `retriever.ts`，启动时加载：
- `skills/*.md`（8 个 Skill）
- 内置菜谱 8 道
- 内置烹饪知识 10 条

### 11.2 Skill .md 加载器

`SkillLoader.java` — 移植 `loader.ts`：
- `@PostConstruct` 启动时扫描 `classpath:skills/*.md`
- 解析 `## 元数据` / `## 角色设定` / `## 工具` / `## 回答格式` / `## 触发关键词`
- 缓存到内存 `Map<String, Skill>`

### 11.3 提示词构建

`SystemPromptBuilder.java` — 移植 `prompts.ts`：
- 拼 BASE_SYSTEM_PROMPT + skillsBlock + toolsBlock + 偏好历史

---

## 12. 限流、健康检查、图片识别

| 模块 | 实现 |
| --- | --- |
| **限流** | `RateLimitFilter extends OncePerRequestFilter`，Bucket4j 内存桶，1s/10req/IP |
| **健康检查** | `@RestController` `/health` 返回 `{status, agent, version, timestamp}` |
| **图片识别** | 注入 `ChatModel`（DeepSeek），构造多模态 `UserMessage`，`chatModel.call(prompt)` |
| **超时清理** | `@Scheduled(fixedRate = 60_000)` 扫描 `pending_interactive` 超时（>10min）的会话，写入 timeout tool 消息 |
| **CORS** | `WebMvcConfigurer.addCorsMappings` 配置 `*` |
| **日志** | Logback + MDC（带 sessionId），`%X{sessionId}` 输出 |

---

## 13. 配置 & 部署

### 13.1 application.yml

```yaml
server:
  port: 8080
  servlet:
    encoding:
      charset: UTF-8

spring:
  application:
    name: cooking-agent
  datasource:
    url: jdbc:mysql://localhost:3306/cooking?useSSL=false&serverTimezone=Asia/Shanghai&characterEncoding=utf8
    username: root
    password: 123456
    driver-class-name: com.mysql.cj.jdbc.Driver
    hikari:
      maximum-pool-size: 10
  ai:
    openai:
      api-key: ${DEEPSEEK_API_KEY}
      base-url: ${DEEPSEEK_BASE_URL:https://api.deepseek.com}
      chat:
        options:
          model: deepseek-chat
          temperature: 0.7
          max-tokens: 2048
  flyway:
    enabled: true
    locations: classpath:db/migration

cooking:
  agent:
    max-react-steps: 5
    max-retries: 3
    max-context-messages: 40
    preference-window-days: 90
  sse:
    timeout-ms: 60000
    heartbeat-interval-ms: 15000
  rate-limit:
    requests-per-second: 10
```

### 13.2 目录结构

```
ai-agent-lang-chain-graph/
├── DESIGN.md                          ← 本文档
├── README.md
├── cooking-agent-spring/              ← 新后端
│   ├── pom.xml
│   ├── Dockerfile
│   ├── src/main/java/com/cooking/agent/
│   │   ├── CookingAiApplication.java
│   │   ├── agent/
│   │   │   ├── CookingAgent.java
│   │   │   ├── CookingGraph.java
│   │   │   ├── CookingState.java
│   │   │   ├── node/
│   │   │   │   ├── LlmNode.java
│   │   │   │   ├── ToolNode.java
│   │   │   │   ├── HumanNode.java
│   │   │   │   └── FinalizeNode.java
│   │   │   ├── interactive/
│   │   │   │   ├── InteractiveRequest.java
│   │   │   │   ├── AskUserChoiceTool.java
│   │   │   │   ├── InteractiveParser.java
│   │   │   │   └── InteractiveValidator.java
│   │   │   ├── preferences/
│   │   │   │   ├── PreferencePromptBuilder.java
│   │   │   │   └── PreferenceCategories.java
│   │   │   └── progress/
│   │   │       ├── ProgressListener.java
│   │   │       └── ProgressBroadcaster.java
│   │   ├── tools/
│   │   │   ├── SearchRecipeTool.java
│   │   │   ├── CalculateNutritionTool.java
│   │   │   ├── CheckFoodSafetyTool.java
│   │   │   ├── ExplainTechniqueTool.java
│   │   │   ├── SuggestDishesTool.java
│   │   │   ├── SuggestSubstituteTool.java
│   │   │   ├── FilterByDietTool.java
│   │   │   └── SearchKnowledgeTool.java
│   │   ├── controller/
│   │   │   ├── ChatController.java
│   │   │   ├── VisionController.java
│   │   │   ├── SessionController.java
│   │   │   └── ProfileController.java
│   │   ├── service/
│   │   │   ├── SessionService.java
│   │   │   ├── MessageService.java
│   │   │   ├── ProfileService.java
│   │   │   └── ChoiceHistoryService.java
│   │   ├── repository/
│   │   │   ├── SessionMapper.java
│   │   │   ├── MessageMapper.java
│   │   │   ├── UserProfileMapper.java
│   │   │   └── ChoiceHistoryMapper.java
│   │   ├── knowledge/
│   │   │   ├── KnowledgeRetriever.java
│   │   │   ├── TfIdfRetriever.java
│   │   │   ├── KnowledgeTypes.java
│   │   │   └── RecipeDataSource.java
│   │   ├── skills/
│   │   │   ├── SkillLoader.java
│   │   │   └── Skill.java
│   │   ├── prompt/
│   │   │   ├── SystemPromptBuilder.java
│   │   │   └── ToolsBlockBuilder.java
│   │   ├── vision/
│   │   │   └── VisionService.java
│   │   ├── sse/
│   │   │   ├── SseEmitterRegistry.java
│   │   │   ├── HeartbeatScheduler.java
│   │   │   └── SseEventBuilder.java
│   │   ├── ratelimit/
│   │   │   └── RateLimitFilter.java
│   │   ├── config/
│   │   │   ├── ChatModelConfig.java
│   │   │   ├── MybatisConfig.java
│   │   │   └── WebMvcConfig.java
│   │   └── dto/
│   │       ├── ChatRequestBody.java
│   │       ├── ContinueRequestBody.java
│   │       ├── InteractiveRequestEvent.java
│   │       ├── ReActProgressEvent.java
│   │       └── ...
│   └── src/main/resources/
│       ├── application.yml
│       ├── application-dev.yml
│       ├── db/migration/
│       │   └── V1__init.sql
│       ├── skills/
│       │   ├── diet.md
│       │   ├── nutrition.md
│       │   ├── recipe.md
│       │   ├── safety.md
│       │   ├── substitute.md
│       │   ├── suggest.md
│       │   └── technique.md
│       └── logback-spring.xml
├── cooking-app/                       ← 前端（从旧项目复制，不改）
└── docker-compose.yml                 ← 编排：mysql + agent(8080) + app(5173)
```

---

## 14. 分阶段实施计划

| 阶段 | 目标 | 周期 | 验收 |
| --- | --- | --- | --- |
| **P0 脚手架** | Spring Boot 项目初始化、依赖、配置文件、`/health` 端点 | 0.5 天 | 启动后 `GET /health` 返回 ok |
| **P1 数据层** | MyBatis-Plus 接入、4 张表 Mapper + 单元测试 | 1 天 | 复用旧库，CRUD 通过 |
| **P2 工具层** | 8 个 `@Tool` 改写（不含 ask_user_choice），含单元测试 | 1.5 天 | 工具能调通，能返回正确 JSON |
| **P3 LLM 接入** | DeepSeek ChatModel 配置、流式调用测试 | 0.5 天 | 一个 hello world 流式对话走通 |
| **P4 Graph 编排** | CookingGraph 节点 + 边，能跑通非交互式 ReAct | 2 天 | 7 个工具非交互式调用 OK |
| **P5 HITL** | HumanNode + interrupt + continue 接口 | 1.5 天 | ask_user_choice 暂停-续点 跑通 |
| **P6 SSE 协议** | SseEmitter + 心跳 + 进度事件，事件格式与旧版一致 | 1 天 | 前端接入测试，全部事件正常 |
| **P7 知识库 + Skill** | TF-IDF 移植、Skill .md 加载、提示词构建 | 1 天 | RAG 检索返回正确 |
| **P8 端到端联调** | 全部 API 跑通，前端对接，E2E 测试 | 1.5 天 | 12 个接口全绿 |
| **P9 性能 & 灰度** | 限流、健康检查、日志、超时清理、生产配置 | 0.5 天 | 压测 + 切流 1 天观察 |

**总计：约 11 个工作日（约 2.5 周）**

---

## 15. 风险与应对

| 风险 | 影响 | 应对 |
| --- | --- | --- |
| **Spring AI Alibaba Graph API 较新，可能有 breaking change** | 阻塞 P4 | 锁定 1.0.1 版本，封装 `CookingGraph` 适配层，未来换框架只改适配层 |
| **DeepSeek 协议对 Function Calling 的兼容性** | 工具可能调不起来 | 先用 `gpt-4o-mini` 或 Qwen 走通 Graph，再切 DeepSeek |
| **interrupt 机制与原项目"pending 写库"语义不完全等价** | 上下文截断后 resume 失败 | 保留 `pending_interactive` 列的写入逻辑（HumanNode 触发时同步落库） |
| **MyBatis-Plus 与手写 SQL 的 JSON_SEARCH 行为差异** | `hasAssistantToolCall` 失效 | 用 `JSON_SEARCH` 原生 SQL 自定义方法 |
| **SseEmitter 在 Nginx 反代下的超时** | 流被切断 | 保留原心跳机制，并在 application.yml 注释 Nginx 配置要点 |
| **Lombok / MapStruct / Java 17 学习曲线** | 团队上手慢 | 工具类与模型类都用 record，零样板 |
| **JVM 启动比 Node.js 慢** | 容器扩容慢 | 镜像用 `eclipse-temurin:17-jre-alpine` 约 250MB，启动 < 5s |

---

## 16. 灰度切换策略

由于前端、API 契约、SSE 协议全部保持不变，可以做到 **零停机切换**：

```
阶段 1：旧 (9000) + 新 (8080) 共存，新后端旁路测试
阶段 2：Nginx / Vite Proxy 切 10% 流量到新后端
阶段 3：50% 流量观察 24h
阶段 4：100% 切流，保留旧实例 7 天做回滚
阶段 5：下线旧实例
```

**回滚保障**：新后端复用旧 MySQL 实例，旧数据无需迁移；前端无任何感知。

---

## 17. 已确认决策（2026-07-19）

| # | 决策项 | 结论 | 理由 |
| --- | --- | --- | --- |
| 1 | LLM 接入 | **OpenAI Starter + DeepSeek 直连** | 阿里 DashScope Starter 通过百炼平台可调用 DeepSeek，但百炼将于 **2026-10-10 下架 DeepSeek 系列**模型；直连 DeepSeek 官方 API 更稳定。YAML 改 1 行 `base-url` |
| 2 | Agent 编排 | **Spring AI Alibaba Graph 1.0.1** | 原生支持 ReAct + HITL interrupt + Flux 流式 |
| 3 | 数据库 | **复用现有 MySQL 实例** | schema 1:1 兼容，零迁移成本，灰度切流 |

---

## 18. Skill 介入方式详解

### 18.1 原项目 Skill 的双重作用

你的 `skills/*.md`（8 个文件）在原项目里同时承担 **两重职责**：

| 职责 | 触发点 | 用途 |
| --- | --- | --- |
| **① System Prompt 注入** | `prompts.ts` 构建 `BASE_SYSTEM_PROMPT` | 把"角色设定 / 回答格式 / 触发关键词 / 禁忌"塞进 system message，告诉 LLM "你是谁、该怎么做" |
| **② RAG 知识库文档** | `knowledge/indexer.ts` → TF-IDF 索引 | 把 .md 全文作为可检索文档，由 `search_knowledge` 工具按需召回 |

举例 `recipe.md`（菜谱查询 Skill）— 它的作用是：
- **Prompt 注入**：告诉 LLM "你是一位中华料理大师，必须按此格式输出菜谱，800 字以内"
- **RAG 文档**：当 LLM 调 `search_knowledge("红烧肉 火候")` 时，从 .md 全文里查最相关的片段

### 18.2 Spring AI 重构后的 Skill 介入架构

```
                       ┌─────────────────────────────┐
                       │ classpath:skills/*.md        │
                       │  ├─ recipe.md               │
                       │  ├─ diet.md                 │
                       │  ├─ nutrition.md            │
                       │  └─ ... (8 个)              │
                       └──────────────┬──────────────┘
                                      │ @PostConstruct
                                      ▼
                  ┌────────────────────────────────────┐
                  │ SkillLoader (启动时扫描 + 解析)     │
                  │  ├─ MarkdownDocumentReader         │
                  │  └─ SkillFrontmatterParser         │
                  └─────┬──────────────────────┬───────┘
                        │                      │
            元数据 / 角色设定 / 回答格式 / 触发词 / 禁忌
                        │                      │ 全文段落
                        ▼                      ▼
        ┌────────────────────────┐   ┌──────────────────────┐
        │ SkillRegistry          │   │ KnowledgeIndex       │
        │ (Map<name, Skill>)     │   │  ├─ TF-IDF 索引       │
        └────────────┬───────────┘   │  │   (短期保留)        │
                     │               │  └─ VectorStore       │
                     │               │     (后续升级 Milvus) │
                     ▼               └──────────┬───────────┘
        ┌────────────────────────┐              │
        │ SystemPromptBuilder    │              │ 检索
        │ (组装完整 system 消息)  │              │
        │  = BASE + Skills Block  │              │
        │   + Tools Block         │              │
        │   + 用户偏好历史        │              │
        └────────────┬───────────┘              │
                     │                          │
                     ▼                          ▼
              ┌─────────────────────────────────────┐
              │ ChatClient.prompt().system(...)      │
              │  ├─ system = SystemPromptBuilder     │
              │  ├─ user   = 用户输入                │
              │  └─ tools  = 7 @Tool + AskUserChoice │
              │             + SearchKnowledge       │←───┘
              └─────────────────────────────────────┘
```

### 18.3 关键代码骨架

#### ① Skill 数据模型

```java
public record Skill(
    String name,            // "recipe"
    String trigger,         // "菜谱查询、做法、配方"
    int    priority,        // 1
    String roleSection,     // ## 角色设定 之后的正文
    String formatSection,   // ## 回答格式 之后的正文
    String triggerKeywords, // ## 触发关键词 列表
    String constraints,     // ## 禁忌 / ## 注意事项
    String rawContent       // 全文（给 TF-IDF 索引用）
) {}
```

#### ② SkillLoader（启动时一次性加载）

```java
@Component
public class SkillLoader {
    private static final Logger log = LoggerFactory.getLogger(SkillLoader.class);

    @Value("classpath:skills/*.md")
    private Resource[] skillFiles;

    @PostConstruct
    public List<Skill> loadAll() {
        return Stream.of(skillFiles).map(this::parseOne).toList();
    }

    private Skill parseOne(Resource res) {
        String content = new String(res.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        return new Skill(
            extractYamlValue(content, "name"),
            extractYamlValue(content, "trigger"),
            Integer.parseInt(extractYamlValue(content, "priority", "999")),
            extractSection(content, "角色设定"),
            extractSection(content, "回答格式"),
            extractSection(content, "触发关键词"),
            mergeSections(content, "禁忌", "注意事项"),
            content
        );
    }
}
```

#### ③ SystemPromptBuilder（替换 `prompts.ts`）

```java
@Component
public class SystemPromptBuilder {

    private final List<Skill> skills;
    private final List<FunctionCallback> tools;
    private final PreferencePromptBuilder prefBuilder;

    public String build(UserProfile profile) {
        String skillsBlock = skills.stream()
            .sorted(Comparator.comparingInt(Skill::priority))
            .map(this::formatSkill)
            .collect(Collectors.joining("\n\n---\n\n"));

        return """
            你是一位「厨神小助」智能体，专注于解答烹饪相关问题。

            ════════════════════════════════════════
            你的专业技能
            ════════════════════════════════════════

            %s

            ════════════════════════════════════════
            你可以调用的工具
            ════════════════════════════════════════

            %s

            ════════════════════════════════════════
            用户偏好
            ════════════════════════════════════════

            %s
            """.formatted(skillsBlock, formatTools(), prefBuilder.build(profile));
    }

    private String formatSkill(Skill s) {
        return """
            【%s · 优先级 %d】
            触发场景：%s
            触发关键词：%s

            角色设定：
            %s

            回答格式：
            %s

            约束：
            %s
            """.formatted(s.name(), s.priority(), s.trigger(),
                          s.triggerKeywords(), s.roleSection(),
                          s.formatSection(), s.constraints());
    }
}
```

#### ④ KnowledgeIndex（替换 `indexer.ts` + `retriever.ts`）

**短期方案（1:1 保留 TF-IDF）**：

```java
@Component
public class KnowledgeIndex {
    private final List<String> documents = new ArrayList<>();
    private TfIdfIndex index;

    @PostConstruct
    public void init(List<Skill> skills) {
        // 1. 索引 .md 全文
        skills.forEach(s -> documents.add(s.rawContent()));
        // 2. 索引内置菜谱 + 烹饪知识（与原项目一致）
        documents.addAll(RecipeDataSource.RECIPES.stream()
            .map(Recipe::toIndexableText).toList());

        this.index = new TfIdfIndex(documents);
    }

    public List<String> search(String query, int topK) {
        return index.search(query, topK);
    }
}
```

**SearchKnowledgeTool 调它**：

```java
@Component
public class SearchKnowledgeTool {

    private final KnowledgeIndex knowledge;

    @Tool(description = "当用户的问题涉及烹饪常识、食材搭配、技法原理等知识查询时调用，返回相关知识片段。")
    public String searchKnowledge(
        @ToolParam(description = "用户的查询关键词") String query,
        @ToolParam(description = "返回结果数量", required = false) Integer topK
    ) {
        List<String> hits = knowledge.search(query, topK == null ? 3 : topK);
        if (hits.isEmpty()) return "（未找到相关知识）";
        return "找到以下相关知识：\n" +
            IntStream.range(0, hits.size())
                .mapToObj(i -> "【%d】%s".formatted(i + 1, hits.get(i)))
                .collect(Collectors.joining("\n"));
    }
}
```

#### ⑤ LlmNode 里组装 Prompt

```java
public class LlmNode implements NodeAction {
    private final ChatModel chatModel;
    private final SystemPromptBuilder promptBuilder;
    private final List<FunctionCallback> toolCallbacks;

    @Override
    public Map<String, Object> apply(OverAllState state) {
        String sessionId = (String) state.value("sessionId");
        UserProfile profile = sessionService.getProfile(sessionId);

        String systemPrompt = promptBuilder.build(profile);  // ← 注入 Skills
        List<Message> history = (List<Message>) state.value("messages");

        ChatResponse response = chatModel.call(
            new Prompt(history, ChatOptions.builder()
                .withModel("deepseek-chat")
                .withTemperature(0.7)
                .build())
        );
        return Map.of("last_response", response);
    }
}
```

### 18.4 三种 Skill 介入的对比

| 介入方式 | 实现位置 | 与原项目差异 | 适合场景 |
| --- | --- | --- | --- |
| **A. System Prompt 注入** | `SystemPromptBuilder.java` | 行为完全一致，仅语言从 TS → Java | 8 个 .md 全部走这个 |
| **B. RAG 检索（TF-IDF）** | `KnowledgeIndex.java` + `SearchKnowledgeTool.java` | 完全一致的检索语义 | 短期方案，1:1 保留 |
| **C. RAG 检索（VectorStore）** | `VectorStore` + `EmbeddingModel` | **升级**：基于语义相似度而非词频 | 后续可升级 Milvus/ES |

### 18.5 增强点（可选，列入 P10 之后）

1. **Skill 路由优化**：当前所有 skill 都注入到 prompt，对 token 有消耗。可加一层"触发关键词匹配"：
   ```java
   if (matchesTrigger(userMessage, skill.triggerKeywords())) {
       // 只注入匹配的 skill；其他 skill 摘要即可
   }
   ```
2. **Skill 热加载**：监听 .md 文件变化（`WatchService`），无需重启服务更新 prompt
3. **Skill 版本化**：在 .md frontmatter 加 `version`，变更时记录 audit log

### 18.6 目录放置

```
cooking-agent-spring/
└── src/main/resources/
    └── skills/                    ← 从原项目直接复制，不改一行
        ├── diet.md
        ├── nutrition.md
        ├── recipe.md
        ├── safety.md
        ├── substitute.md
        ├── suggest.md
        └── technique.md
```

> **重要**：8 个 .md 文件 0 改动复用，解析逻辑在 Java 端实现。

---
