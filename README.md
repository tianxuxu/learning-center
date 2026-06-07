# LearnAgent · AI 个性化学习 Agent 平台（MVP）

> 输入「话题 + 程度 + 周期 + 每日时间」，AI 用多 Agent 闭环陪你从「不知道学什么」走到「真正学明白、并被检验记住」。

一个页面完成 **诊断澄清 → 大纲确认 → 逐页学习/苏格拉底答疑 → 测验与薄弱分析 → 画像回写** 的完整学习闭环。
后端 Spring Boot + H2，前端 React + Vite，LLM 走 **OpenAI 兼容可配置接口**。

> 配套文档：[架构设计 ARCHITECTURE](ARCHITECTURE.md) · [能力清单 FEATURES](FEATURES.md) · [技术选型 TECH-DECISIONS](TECH-DECISIONS.md) · [演示走查 DEMO](DEMO.md) · [阿里云部署 docs/DEPLOY-aliyun.md](docs/DEPLOY-aliyun.md)

---

## 关键特性

- **多 Agent 闭环**：诊断 / 规划 / 辅导 / 评估四个 Agent 分工协作，形成 Diagnose→Plan→Tutor→Assess 闭环。
- **苏格拉底式答疑**：默认不直接给答案，通过追问引导学员自己推导；连续卡住才分级给提示（对齐 Khanmigo 的 Telling 控制）。
- **SSE 流式体验**：学习页生成与答疑均为打字机式流式输出（`SseEmitter` + JDK `HttpClient` 流式解析）。
- **画像回写闭环**：测验结果（掌握/薄弱）写回 `profile_json`，驱动后续内容与路径个性化。
- **零配置可跑**：未配置 `LLM_API_KEY` 时自动启用本地 Mock，整条流程离线可演示；配置 key 即切真实模型。
- **OpenAI 兼容可换模型**：`base-url / api-key / model` 全部走配置，OpenAI / DeepSeek / 通义等一键切换。
- **极少外部依赖**：后端不引入任何 LLM SDK，仅 `web + data-jpa + h2 + lombok`；本机只需 JDK 17+ / Maven / Node 18+。

---

## 系统架构

```mermaid
flowchart LR
    subgraph FE [前端 React + Vite]
        UI["四步态单页 SPA<br/>Intake / Outline / Learning / Assessment"]
        SSE["SSE 客户端<br/>(fetch + ReadableStream)"]
    end
    subgraph BE [后端 Spring Boot]
        CTRL["SessionController<br/>REST + SseEmitter"]
        ORCH["LearningOrchestrator<br/>状态流转 + 上下文注入"]
        subgraph AG [Agent 层 同 LLM 不同 Prompt]
            DIAG[DiagnosticAgent]
            PLAN[PlannerAgent]
            TUTOR[TutorAgent]
            ASSESS[AssessmentAgent]
        end
        LLM["LlmClient<br/>OpenAI 兼容 + Mock 回退"]
        REPO["JPA Repository"]
    end
    DB[("H2 内嵌库")]
    EXT[["OpenAI 兼容 LLM 服务"]]

    UI --> CTRL
    SSE -->|"text/event-stream"| CTRL
    CTRL --> ORCH
    ORCH --> DIAG & PLAN & TUTOR & ASSESS
    DIAG & PLAN & TUTOR & ASSESS --> LLM
    LLM -.->|"未配置 key 走 Mock"| LLM
    LLM -->|"配置 key"| EXT
    ORCH --> REPO --> DB
```

详见 [ARCHITECTURE.md](ARCHITECTURE.md)。

---

## 快速开始

### 后端（端口 8080）

```bash
cd backend

# 模式 A：零配置 Mock（离线即可跑通全流程）
mvn spring-boot:run

# 模式 B：接真实模型（OpenAI 兼容）
export LLM_API_KEY=sk-xxxx
export LLM_BASE_URL=https://api.openai.com/v1   # 或 DeepSeek / 通义等兼容地址
export LLM_MODEL=gpt-4o-mini
mvn spring-boot:run
```

### 前端（端口 5173）

```bash
cd frontend
npm install
npm run dev
```

打开 http://localhost:5173 即可使用；前端通过 Vite 代理把 `/api` 转发到后端 8080。

---

## 界面演示（真实 e2e 截图）

下列截图由 Playwright headless 浏览器真实点击产出，完整走查见 [DEMO.md](DEMO.md)。

| 步骤 | 截图 |
|------|------|
| 1 输入与诊断 | ![intake](scripts/e2e-shots/02-intake-ready.png) |
| 2 大纲确认 | ![outline](scripts/e2e-shots/03-outline.png) |
| 3 逐页学习（SSE） | ![learning](scripts/e2e-shots/04-learning-page.png) |
| 3 苏格拉底答疑 | ![chat](scripts/e2e-shots/05-learning-chat.png) |
| 4 测验与分析 | ![assessment](scripts/e2e-shots/07-assessment-result.png) |

---

## 技术栈

| 层 | 选型 | 说明 |
|----|------|------|
| 后端 | Java 17+ / Spring Boot 3.3 | 仅 web + data-jpa + h2 + lombok |
| 数据库 | H2 内嵌内存库 | 零安装；单用户 MVP |
| LLM 接入 | OpenAI 兼容 `/chat/completions` | JDK `HttpClient` + Jackson 自封装，无 SDK |
| 流式 | Server-Sent Events | `SseEmitter`（后端）/ fetch ReadableStream（前端） |
| 前端 | React 18 + Vite + TS | Markdown 用 react-markdown + remark-gfm |
| 测试 | Python 脚本 + Playwright | 接口自测 + 浏览器 e2e |

选型理由与权衡见 [TECH-DECISIONS.md](TECH-DECISIONS.md)。

---

## 目录结构

```
learn-agent/
├── backend/                       # Spring Boot
│   └── src/main/java/com/learnagent/
│       ├── agent/                 # 诊断/规划/辅导/评估 四 Agent
│       ├── llm/                   # OpenAI 兼容客户端 + Mock + 任务枚举
│       ├── domain/ repository/    # JPA 实体与仓储
│       ├── service/               # LearningOrchestrator 编排
│       ├── web/ config/ dto/ util/
│       └── LearnAgentApplication.java
├── frontend/                      # React + Vite
│   └── src/
│       ├── components/            # Intake/Outline/Learning/Assessment
│       ├── api.ts                 # REST + SSE 客户端
│       └── App.tsx
├── scripts/                       # 自测脚本 + e2e 截图证据
│   ├── selftest.py
│   ├── e2e_browser.mjs
│   └── e2e-shots/*.png
├── docs/ deploy/                  # 阿里云部署文档与脚本
├── ARCHITECTURE.md FEATURES.md TECH-DECISIONS.md DEMO.md
└── README.md
```

---

## API 一览

| 方法 | 路径 | 说明 |
|------|------|------|
| POST | `/api/sessions` | 创建会话 + 诊断 |
| POST | `/api/sessions/{id}/clarify` | 多轮澄清（≤3 轮） |
| POST | `/api/sessions/{id}/outline` | 生成大纲 |
| PATCH | `/api/sessions/{id}/outline` | 编辑/确认大纲 |
| GET | `/api/sessions/{id}/pages/{nodeId}` | 流式生成学习页 (SSE) |
| PATCH | `/api/sessions/{id}/pages/{pageId}` | 标记页面状态 |
| POST | `/api/sessions/{id}/pages/{pageId}/chat` | 苏格拉底答疑 (SSE) |
| GET | `/api/sessions/{id}/pages/{pageId}/chat` | 答疑历史 |
| POST | `/api/sessions/{id}/assessment` | 生成测验 |
| POST | `/api/sessions/{id}/assessment/{aid}/submit` | 提交评分 + 薄弱分析 |
| GET | `/api/sessions/{id}` | 会话快照（刷新恢复） |

H2 控制台：http://localhost:8080/h2-console （JDBC URL `jdbc:h2:mem:learnagent`，用户 `sa`）

---

## 配置项（环境变量）

| 变量 | 默认值 | 说明 |
|------|--------|------|
| `LLM_API_KEY` | 空 | 为空时启用 Mock 模式 |
| `LLM_BASE_URL` | `https://api.openai.com/v1` | OpenAI 兼容服务地址 |
| `LLM_MODEL` | `gpt-4o-mini` | 模型名 |
| `LLM_TIMEOUT` | `60` | 单次调用超时(秒) |
| `LLM_MAX_TOKENS` | `4096` | 最大输出 token |
| `LLM_MOCK` | `true` | 无 key 时是否启用 Mock |

> 密钥只通过环境变量注入，**不写入代码库**。

---

## 自测与 e2e 复跑

### 接口端到端自测（无需浏览器）

```bash
# 先启动后端，再运行
python3 scripts/selftest.py
```

逐接口校验主链路 13 项（创建/澄清/大纲/SSE 学习页与缓存/答疑/测验/画像回写/快照恢复）。

### 浏览器 e2e（Playwright，headless）

```bash
# 首次安装浏览器内核
cd frontend && npm install && npx playwright install chromium

# 启动后端(8080) + 前端(5173) 后，在项目根运行
node scripts/e2e_browser.mjs
```

真实点击走完四步，关键步骤截图输出到 `scripts/e2e-shots/`。

---

## MVP 完成度与已知限制

**完成度约 92%**：主链路全部实测通过（接口自测 13/13 + 浏览器 e2e 全绿），前后端契约对齐，前端构建通过。

已知限制（诚实）：

- **Mock 限制**：苏格拉底「不直接给答案」、测验题量 3–5 题等 Prompt 行为需配置真实 `LLM_API_KEY` 才能严格验证（Mock 为固定占位）。
- **H2 内存库**：进程重启数据清空（单用户 MVP 取舍）；可改 `jdbc:h2:file:./data/...` 或 SQLite 持久化。
- **无 JUnit 单测**：当前以端到端脚本 + 浏览器 e2e 覆盖。
- 内容准确性依赖 LLM，MVP 未接 RAG grounding（V2 规划）。

能力分级（MVP / V2 / V3）与竞品对照见 [FEATURES.md](FEATURES.md)。

---

## License

仅用于学习与演示。
