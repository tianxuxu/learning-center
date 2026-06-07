# 架构设计 · ARCHITECTURE

> 返回 [README](README.md) · 相关 [TECH-DECISIONS](TECH-DECISIONS.md) · [FEATURES](FEATURES.md)

本文描述 LearnAgent 的分层架构、四 Agent 协作、上下文注入策略、SSE 流式实现、状态机与数据模型。

---

## 1. 分层架构

```mermaid
flowchart TB
    UI["前端 React<br/>四步态 SPA + SSE 客户端"]
    CTRL["SessionController<br/>REST 入参校验 / SseEmitter 编排 / 全局异常"]
    ORCH["LearningOrchestrator<br/>状态机流转 · 上下文组装 · 持久化 · 闭环回写"]
    AG["Agent 层<br/>Diagnostic / Planner / Tutor / Assessment"]
    LLM["LlmClient<br/>OpenAI 兼容调用 + SSE 解析 + Mock 回退"]
    REPO["Repository 层<br/>Spring Data JPA"]
    DB[("H2")]

    UI --> CTRL --> ORCH --> AG --> LLM
    ORCH --> REPO --> DB
```

职责边界：

| 层 | 职责 | 不做 |
|----|------|------|
| Controller | HTTP/SSE 协议、参数绑定、异常转 JSON | 不含业务规则 |
| Orchestrator | 串联 Agent、状态流转、上下文注入、读写库、画像回写 | 不直接拼 LLM 请求 |
| Agent | 各自的 System Prompt + 组织 user 消息 | 不碰数据库 |
| LlmClient | 协议细节（HTTP、SSE、JSON mode、Mock） | 不含教学逻辑 |
| Repository | 持久化 | 无业务 |

这种「编排与能力分离」让 Agent 可独立演进（换 Prompt/模型），LlmClient 可独立替换（换厂商/加重试），互不影响。

---

## 2. 四 Agent 职责与协作

| Agent | 触发时机 | 输入上下文 | 输出 |
|-------|----------|------------|------|
| **DiagnosticAgent** | 创建会话 / 每轮澄清 | 话题+程度+周期+时间 + 澄清历史 | JSON：needsClarification / questions / profile / summary |
| **PlannerAgent** | 生成/重生成大纲 | 学习者画像 | JSON：章节树（id/title/estimatedMinutes/order/totalMinutes） |
| **TutorAgent** | 打开学习页 / 答疑 | 画像 + 当前节点（+页内容+对话历史） | Markdown 讲解（流式）/ 苏格拉底回复（流式） |
| **AssessmentAgent** | 出题 / 提交评分 | 画像 + 大纲（+题目+作答） | JSON：questions / score+weaknesses+profileUpdates+nextSteps |

```mermaid
sequenceDiagram
    autonumber
    participant U as 用户
    participant C as SessionController
    participant O as Orchestrator
    participant Ag as Agent
    participant L as LlmClient
    participant DB as H2

    U->>C: POST /sessions (topic/level/period/minutes)
    C->>O: createSession
    O->>Ag: DiagnosticAgent.diagnose(intake, history)
    Ag->>L: complete(turns, DIAGNOSE) [JSON mode]
    L-->>Ag: profile JSON
    O->>DB: save session + profile
    O-->>C: needsClarification / profileSummary
    U->>C: POST /outline
    O->>Ag: PlannerAgent.generateOutline(profile)
    Ag->>L: complete(turns, OUTLINE)
    O->>DB: save outline(version+1)
    U->>C: GET /pages/{nodeId} (SSE)
    O->>DB: 命中缓存? 有则回放
    O->>Ag: TutorAgent.streamPage(profile, node)
    Ag->>L: stream(turns, TUTOR_PAGE)
    L-->>C: chunk... chunk... (SseEmitter)
    O->>DB: save lesson_page(content)
    U->>C: POST /assessment/{aid}/submit
    O->>Ag: AssessmentAgent.grade(questions, answers, profile)
    Ag->>L: complete(turns, ASSESSMENT_GRADE)
    O->>DB: 回写 profile(mastered/weak/score)
    O-->>U: score + weaknesses + nextSteps
```

MVP 中四个 Agent 是「同一 `LlmClient` + 不同 System Prompt 的角色」，而非独立进程——见 [TECH-DECISIONS](TECH-DECISIONS.md) 决策 4。

---

## 3. 上下文注入策略

`LearningOrchestrator` 为每次 Agent 调用按需组装上下文，避免无关信息稀释 Prompt：

| Agent 调用 | 画像 | 大纲 | 当前页内容 | 对话历史 |
|------------|:----:|:----:|:----------:|:--------:|
| Diagnostic | 累积 | — | — | 澄清历史（pageId 为空的 chat） |
| Planner | ✅ | 旧版可选 | — | — |
| Tutor 生成页 | ✅ | 当前节点 | — | — |
| Tutor 答疑 | ✅ | — | ✅ 全文 | ✅ 页级最近多轮 |
| Assessment | ✅ | ✅ | — | — |

要点：

- **澄清历史** 用 `chat_message` 中 `page_id IS NULL` 的记录还原，按时间排序拼成 `ChatTurn` 列表。
- **答疑历史** 用 `session_id + page_id` 过滤，做到「页级隔离」，不同知识点的讨论互不串扰。
- **画像是闭环载体**：测验回写后，后续 Tutor/Planner 调用都会读到更新后的 `mastered/weak`。

---

## 4. SSE 流式实现要点

### 后端

- Controller 用 `SseEmitter`（超时 120s），把流式任务提交到独立的 `ExecutorService`（`AsyncConfig`），避免占用 Tomcat 请求线程。
- 每个增量通过 `event:chunk` + `data:{"text":...}` 下发；结束发 `event:done`，异常发 `event:error` 后 `complete()`。
- `LlmClient.stream()` 用 JDK `HttpClient` 的 `BodyHandlers.ofLines()` 逐行读取上游 SSE，解析 `data: {...}` 中的 `choices[0].delta.content`，遇到 `[DONE]` 结束，非 JSON 心跳行忽略。
- **数据用 JSON 包裹**（`{"text": chunk}`）而非裸字符串，规避增量内容含换行破坏 SSE 帧。

### 前端

- 用 `fetch + ReadableStream` 而非 `EventSource`——因为答疑是 POST（`EventSource` 仅支持 GET），统一一套解析器同时服务 GET 学习页与 POST 答疑。
- 按 `\n\n` 切分事件，逐块 `setContent(c => c + text)` 实现打字机效果。
- **请求守卫**：`LearningStep` 用 `loadToken` 只应用「最新一次」加载的流，防止快速切章时多个 SSE 交叉写入导致内容重复（该问题曾在浏览器 e2e 中被发现并修复）。

### 缓存与防重复生成

`GET /pages/{nodeId}` 先查 `lesson_page`：已有内容则**按 80 字/块回放缓存**（不再调用 LLM）；无则真实生成（Mock 下 24 字/块）并落库。二次访问命中缓存，节省 LLM 调用。

---

## 5. 会话状态机

```mermaid
stateDiagram-v2
    [*] --> INTAKE
    INTAKE --> CLARIFYING: 需澄清
    CLARIFYING --> CLARIFYING: 用户回答(轮次<3)
    CLARIFYING --> OUTLINE_PENDING: 画像就绪 / 第3轮强制
    INTAKE --> OUTLINE_PENDING: 信息已足够
    OUTLINE_PENDING --> OUTLINE_CONFIRMED: 用户确认大纲
    OUTLINE_CONFIRMED --> LEARNING: 打开学习页
    LEARNING --> LEARNING: 翻页 / 答疑
    LEARNING --> ASSESSMENT: 触发测验
    ASSESSMENT --> COMPLETED: 提交并分析(回写画像)
    COMPLETED --> OUTLINE_PENDING: 调整大纲再学
    COMPLETED --> [*]
```

澄清轮次上限 `MAX_CLARIFY_ROUND = 3`：达到上限时以 `forceComplete` 让诊断 Agent 直接合成画像，避免无限提问。

---

## 6. 数据模型（H2）

```mermaid
erDiagram
    learning_session ||--o{ outline : has
    learning_session ||--o{ lesson_page : has
    learning_session ||--o{ chat_message : has
    learning_session ||--o{ assessment : has
    lesson_page ||--o{ chat_message : "page_id (可空)"

    learning_session {
        string id PK
        string topic
        string level
        string period
        int daily_minutes
        clob profile_json
        string status
        int clarify_round
        instant created_at
        instant updated_at
    }
    outline {
        string id PK
        string session_id FK
        int version
        clob structure_json
        boolean confirmed
        instant created_at
    }
    lesson_page {
        string id PK
        string session_id FK
        string outline_node_id
        string title
        clob content_md
        int order_index
        string status
        instant created_at
    }
    chat_message {
        string id PK
        string session_id FK
        string page_id
        string role
        clob content
        instant created_at
    }
    assessment {
        string id PK
        string session_id FK
        clob questions_json
        clob answers_json
        int score
        clob weakness_json
        instant created_at
    }
```

设计取舍：

- 大纲树、画像、测验题/答案/薄弱点等**半结构化数据以 JSON 文本存 CLOB**，换取迭代灵活性（Prompt 演进不需频繁改表）；代价是失去字段级查询，符合单用户 MVP 取舍。
- `outline` 保留 `version`，「重新生成」递增版本而非覆盖，便于回溯。
- `chat_message.page_id` 可空：空 = 诊断澄清阶段对话，非空 = 某学习页的答疑，天然区分两类对话。

---

## 7. 错误处理与降级

- `GlobalExceptionHandler` 统一把异常转 JSON：`IllegalArgumentException→400`、`IllegalStateException→409`、`LlmException→502`、其他→500。
- SSE 任务内异常走 `event:error`，前端展示错误并停止打字机。
- LLM 不可用且无 key 时自动 Mock，保证演示链路永不中断。
