# 演示走查 · DEMO

> 返回 [README](README.md) · 相关 [ARCHITECTURE](ARCHITECTURE.md) · [FEATURES](FEATURES.md)

下列截图由 Playwright（headless Chromium）真实点击产出，复跑见 [README · 自测与 e2e](README.md#自测与-e2e-复跑)。无需运行代码即可看懂完整链路。

---

## 步骤 1 · 输入与诊断（DiagnosticAgent）

学员填写「话题 / 程度 / 周期 / 每日时间」后提交，`DiagnosticAgent` 进行意图澄清并合成学习者画像。

**填写表单：**

![intake-form](scripts/e2e-shots/01-intake-form.png)

**画像就绪：**

![intake-ready](scripts/e2e-shots/02-intake-ready.png)

- 对应 Agent：**DiagnosticAgent**（`LlmTask.DIAGNOSE`，JSON mode）
- 关键返回：`profile`（程度/目标/偏好/已知薄弱）+ `profileSummary`；多轮澄清 ≤3 轮后强制收敛。
- 状态流转：`INTAKE → (CLARIFYING) → OUTLINE_PENDING`

---

## 步骤 2 · 大纲确认（PlannerAgent）

基于画像生成可调整的章节树，学员确认后开始学习。

![outline](scripts/e2e-shots/03-outline.png)

- 对应 Agent：**PlannerAgent**（`LlmTask.OUTLINE`）
- 关键返回：章节树 `{ id, title, estimatedMinutes, order }` + `totalMinutes`（时间预算与每日时间对齐）。
- 交互：支持改标题/删节点/重生成；点击「确认并开始学习」→ `OUTLINE_CONFIRMED`。

---

## 步骤 3 · 逐页学习（TutorAgent · SSE）

打开知识点，`TutorAgent` 以打字机式流式输出 Markdown 讲解。

![learning-page](scripts/e2e-shots/04-learning-page.png)

- 对应 Agent：**TutorAgent**（`LlmTask.TUTOR_PAGE`，SSE 流式）
- 关键机制：内容流式渲染并落 `lesson_page`；二次访问命中缓存按块回放，不重复调用 LLM。
- 状态：`LEARNING`

### 苏格拉底答疑

在答疑面板提问，`TutorAgent` 以页级上下文流式回复，默认引导而非直接给答案。

![learning-chat](scripts/e2e-shots/05-learning-chat.png)

- 对应 Agent：**TutorAgent**（`LlmTask.TUTOR_CHAT`，SSE 流式）
- 关键机制：答疑绑定 `page_id` 做页级上下文隔离；对话历史持久化到 `chat_message`。

---

## 步骤 4 · 测验与薄弱分析（AssessmentAgent）

生成测验并作答，提交后得到评分、薄弱点与下一步建议，并回写画像。

**作答中：**

![assessment-questions](scripts/e2e-shots/06-assessment-questions.png)

**评分结果：**

![assessment-result](scripts/e2e-shots/07-assessment-result.png)

- 对应 Agent：**AssessmentAgent**（`LlmTask.ASSESSMENT_CREATE` / `ASSESSMENT_GRADE`）
- 关键返回：`score` + `weaknesses` + `nextSteps` + `profileUpdates`（回写 `profile_json` 形成闭环）。
- 状态：`ASSESSMENT → COMPLETED`

---

## 全链路一句话总结

> Intake →（多轮澄清）→ 画像 → 大纲（可调）→ 逐页流式学习 + 苏格拉底答疑 → 测验评分与薄弱分析 → 画像回写闭环。

四步态在浏览器中真实点击全绿，刷新可从 H2 快照恢复会话。能力分级见 [FEATURES](FEATURES.md)，实现细节见 [ARCHITECTURE](ARCHITECTURE.md)。
