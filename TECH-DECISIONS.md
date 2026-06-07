# 关键技术选型与权衡 · TECH-DECISIONS

> 返回 [README](README.md) · 相关 [ARCHITECTURE](ARCHITECTURE.md)

以 ADR（Architecture Decision Record）风格记录关键决策，每条含「背景 / 决策 / 理由 / 取舍与演进」。

---

## ADR-1 不引入 LLM SDK，自封装 JDK HttpClient

- **背景**：调用 OpenAI 兼容接口可选官方/三方 SDK（langchain4j、openai-java 等）。
- **决策**：仅用 JDK 17 内置 `HttpClient` + Jackson 自封装 `LlmClient`，支持同步 completion 与 SSE 流式。
- **理由**：
  - OpenAI `/chat/completions` 协议稳定且简单，封装成本低；
  - 零额外依赖 → 构建快、攻击面小、版本冲突少、面试可读性强（核心逻辑全在一个类里看得见）；
  - 流式解析、JSON mode、Mock 回退都需定制，SDK 反而增加适配成本。
- **取舍/演进**：放弃 SDK 的重试/限流/函数调用等开箱能力；V2 若需工具调用与多模型路由，可在 `LlmClient` 内部增强或届时再评估引入 SDK。

---

## ADR-2 H2 内嵌 + Mock 优先，而非重依赖

- **背景**：需要数据库与 LLM 才能跑通；但 MVP 目标是「本机零配置可演示」。
- **决策**：数据库用 H2 内存库；LLM 在无 `LLM_API_KEY` 时自动回退到本地 Mock 响应。
- **理由**：
  - 评审者 `git clone` 后 `mvn spring-boot:run` + `npm run dev` 即可跑通**全链路**，无需 Docker/Mysql/付费 key；
  - Mock 覆盖每个 Agent 任务的结构化输出，保证状态机与前端契约可离线验证；
  - 显著降低体验门槛与协作成本。
- **取舍/演进**：H2 内存库重启即清空、Mock 不能验证 Prompt 质量。配置 key 即切真实模型；持久化可换 `jdbc:h2:file` 或 Postgres，仅改配置。

---

## ADR-3 SSE 流式 + 前端打字机，而非一次性返回

- **背景**：讲解/答疑内容长，整段等待体验差。
- **决策**：学习页与答疑用 SSE 流式；后端 `SseEmitter` + 独立线程池，前端 `fetch + ReadableStream` 自解析。
- **理由**：
  - 首字时延低、有「正在生成」反馈，体验贴近主流 AI 产品；
  - 不用 `EventSource` 是因为答疑是 POST 且需自定义头，`fetch` 流可统一 GET/POST 两类流式；
  - 已缓存的页按块回放，保持一致的打字机观感同时省 LLM 调用。
- **取舍/演进**：流式实现与错误处理更复杂（半包、心跳、并发切页重复）。已通过「JSON 包裹增量 + `loadToken` 请求守卫」解决换行破帧与内容重复问题（后者在浏览器 e2e 中被发现并修复）。

---

## ADR-4 多 Agent 用「同 LLM 不同 Prompt」，而非多进程/多服务

- **背景**：四个角色（诊断/规划/辅导/评估）职责不同。
- **决策**：MVP 中四 Agent 是同一 `LlmClient` + 各自 System Prompt 的 Java 组件，由 `LearningOrchestrator` 顺序编排。
- **理由**：
  - 单用户顺序闭环没有真正的并发/隔离诉求，多进程徒增部署与通信复杂度；
  - 「角色 = Prompt + 上下文裁剪」已能体现多 Agent 的分工本质，且易于调试与替换；
  - 用 `LlmTask` 枚举区分任务（决定 JSON mode 与 temperature），让同一客户端服务不同角色。
- **取舍/演进**：无法独立伸缩/异步并行。V3 若要并行（如边学边预生成下一页）可拆为独立服务 + 消息总线。

---

## ADR-5 苏格拉底「Telling 控制」——默认不直接给答案

- **背景**：直接给答案会削弱学习效果，但一味追问会让卡住的学员沮丧。
- **决策**：辅导 Prompt 约束「先追问引导」，仅当学员连续表达困惑/请求时分级给提示，最后才给完整解答。
- **理由**：对齐 Khanmigo 的核心教育理念，平衡引导性与可用性。
- **取舍/演进**：该行为依赖真实 LLM 遵循 Prompt，Mock 下只能验证链路与持久化，无法严格验证「不剧透」。V2 可加规则后置校验或对话轮次门控强化约束。

---

## ADR-6 闭环画像回写设计

- **背景**：个性化的关键是「学了/测了之后系统更懂你」。
- **决策**：把画像存为会话级 `profile_json`，测验提交后由评估 Agent 产出 `profileUpdates`（掌握点/薄弱点/分数）合并回写，后续 Tutor/Planner 调用都读最新画像。
- **理由**：JSON 画像作为统一「记忆载体」在 Agent 间传递，闭环简单且可解释；半结构化便于 Prompt 演进。
- **取舍/演进**：会话级而非用户级，跨会话不累积；字段级查询缺失。V2 升级为用户级长期画像 + 结构化字段。

---

## ADR-7 React + Vite + TypeScript 前端

- **背景**：需要一个交互清晰的四步态学习页。
- **决策**：React 18 + Vite + TS，Markdown 用 react-markdown + remark-gfm，状态用组件本地 state + localStorage 存 sessionId。
- **理由**：Vite 启动/HMR 快；TS 与后端 DTO 对齐降低契约 bug；MVP 单页四步无需引入 Redux/路由库，保持轻量。
- **取舍/演进**：未上状态管理库与路由，复杂度上升后可引入；曾因 `React.StrictMode` 双调用导致 SSE 内容重复，已移除 StrictMode 并加请求守卫解决。

---

## 决策一览

| ADR | 决策 | 一句话理由 |
|-----|------|-----------|
| 1 | 自封装 HttpClient 调 LLM | 协议简单、零依赖、可读 |
| 2 | H2 + Mock 优先 | 零配置全链路可跑 |
| 3 | SSE 流式打字机 | 低首字时延、贴近主流体验 |
| 4 | 同 LLM 不同 Prompt 的多 Agent | 顺序闭环无需多进程 |
| 5 | 苏格拉底 Telling 控制 | 平衡引导与可用 |
| 6 | JSON 画像闭环回写 | 统一记忆载体、可解释 |
| 7 | React+Vite+TS | 快、契约安全、轻量 |
