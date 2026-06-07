// 浏览器端到端点击验证（Playwright + headless chromium，Mock 模式）。
// 复跑：先启动后端(8080)与前端(5173)，再 `node scripts/e2e_browser.mjs`
import { createRequire } from "module";
import { fileURLToPath } from "url";
import { dirname, join } from "path";

const __dirname = dirname(fileURLToPath(import.meta.url));
// playwright 装在 frontend/node_modules 下，从 frontend 的 package.json 解析
const require = createRequire(join(__dirname, "..", "frontend", "package.json"));
const { chromium } = require("playwright");
const SHOTS = join(__dirname, "e2e-shots");
const BASE = process.env.E2E_URL || "http://localhost:5173";

const consoleErrors = [];

function step(msg) {
  console.log(`\n=== ${msg} ===`);
}

async function shot(page, name) {
  const p = join(SHOTS, name);
  await page.screenshot({ path: p, fullPage: true });
  console.log(`  📸 ${p}`);
}

async function main() {
  const browser = await chromium.launch({ headless: true });
  const page = await browser.newPage({ viewport: { width: 1440, height: 960 } });

  page.on("console", (m) => {
    if (m.type() === "error") consoleErrors.push(m.text());
  });
  page.on("pageerror", (e) => consoleErrors.push("PAGEERROR: " + e.message));

  try {
    // ---------- Step 1: Intake ----------
    step("Step1 Intake 输入与诊断");
    await page.goto(BASE, { waitUntil: "networkidle" });
    await page.getByRole("heading", { name: "告诉我你想学什么" }).waitFor();

    await page.locator(".field input").first().fill("Spring Boot 入门");
    await page.locator(".segmented button", { hasText: "有基础" }).click();
    await page.locator('input[placeholder="2周"]').fill("2周");
    await page.locator('input[type="number"]').fill("30");
    await shot(page, "01-intake-form.png");

    await page.getByRole("button", { name: "开始诊断" }).click();

    // Mock 下无需澄清，直接到画像就绪；若出现澄清则作答一轮兜底
    const nextBtn = page.getByRole("button", { name: /下一步：生成学习大纲/ });
    try {
      await nextBtn.waitFor({ timeout: 8000 });
    } catch {
      const clarifyBtn = page.getByRole("button", { name: /提交回答/ });
      if (await clarifyBtn.isVisible()) {
        await page.locator(".clarify textarea").fill("我有 Java 基础，没接触过 Spring");
        await clarifyBtn.click();
        await nextBtn.waitFor({ timeout: 8000 });
      }
    }
    if (!(await page.locator(".badge.ok").isVisible())) {
      throw new Error("画像就绪标记未出现");
    }
    await shot(page, "02-intake-ready.png");
    await nextBtn.click();

    // ---------- Step 2: Outline ----------
    step("Step2 Outline 大纲确认");
    await page.locator(".outline-item").first().waitFor({ timeout: 15000 });
    const nodeCount = await page.locator(".outline-item").count();
    console.log(`  大纲节点数: ${nodeCount}`);
    if (nodeCount < 1) throw new Error("大纲未渲染任何章节");
    await shot(page, "03-outline.png");
    await page.getByRole("button", { name: /确认大纲并开始学习/ }).click();

    // ---------- Step 3: Learning ----------
    step("Step3 Learning 逐页学习 + 答疑");
    await page.locator(".learning").waitFor({ timeout: 15000 });
    // 等待学习页 SSE 内容渲染
    await page.waitForFunction(
      () => {
        const el = document.querySelector(".markdown");
        return el && el.innerText.trim().length > 40;
      },
      { timeout: 20000 }
    );
    const navItems = await page.locator(".nav ol li").count();
    console.log(`  侧栏章节数: ${navItems}`);
    // 等待 SSE 流式完成（生成中按钮被禁用，完成后可点），再截图，保证证据完整
    await page.waitForFunction(
      () => {
        const b = document.querySelector(".page-actions button");
        return b && !b.disabled;
      },
      { timeout: 20000 }
    );
    await shot(page, "04-learning-page.png");

    // 答疑：等待输入框可用（pageId 就绪），发送一条
    const chatBox = page.locator(".chat-input textarea");
    await page.waitForFunction(
      () => {
        const t = document.querySelector(".chat-input textarea");
        return t && !t.disabled;
      },
      { timeout: 20000 }
    );
    await chatBox.fill("我不太懂这个概念，可以引导我吗？");
    await page.getByRole("button", { name: "发送" }).click();
    await page.waitForFunction(
      () => {
        const a = document.querySelector(".bubble.assistant");
        return a && a.innerText.trim().length > 5;
      },
      { timeout: 20000 }
    );
    console.log("  答疑收到流式回复 ✓");
    await shot(page, "05-learning-chat.png");

    // 学明白了，下一节
    const doneBtn = page.getByRole("button", { name: /学明白了/ });
    await doneBtn.waitFor();
    await doneBtn.click();

    // 进入测验
    await page.getByRole("button", { name: /去测验/ }).click();

    // ---------- Step 4: Assessment ----------
    step("Step4 Assessment 测验与分析");
    await page.locator(".question").first().waitFor({ timeout: 20000 });
    const qCount = await page.locator(".question").count();
    console.log(`  题目数: ${qCount}`);
    await shot(page, "06-assessment-questions.png");

    // 作答
    const questions = page.locator(".question");
    for (let i = 0; i < qCount; i++) {
      const q = questions.nth(i);
      const radios = q.locator('input[type="radio"]');
      if ((await radios.count()) > 0) {
        await radios.first().check();
      } else {
        const ta = q.locator("textarea");
        if ((await ta.count()) > 0) await ta.fill("这是我的简答作答示例。");
      }
    }
    await page.getByRole("button", { name: /提交并查看分析/ }).click();

    // 结果
    await page.locator(".score").waitFor({ timeout: 20000 });
    const score = (await page.locator(".score").innerText()).replace(/\s+/g, " ");
    console.log(`  分数: ${score}`);
    await page.getByRole("heading", { name: "薄弱知识点" }).waitFor();
    await page.getByRole("heading", { name: "下一步建议" }).waitFor();
    await shot(page, "07-assessment-result.png");

    // ---------- 控制台错误检查 ----------
    const severe = consoleErrors.filter(
      (e) => !/favicon|404 \(Not Found\)/i.test(e)
    );
    if (severe.length > 0) {
      throw new Error("浏览器控制台存在错误:\n" + severe.join("\n"));
    }

    console.log("\n✅ E2E 全链路通过：Intake → Outline → Learning(含SSE学习页+答疑) → Assessment");
    await browser.close();
    process.exit(0);
  } catch (e) {
    console.error("\n❌ E2E 失败:", e.message);
    try {
      await shot(page, "99-failure.png");
    } catch {}
    await browser.close();
    process.exit(1);
  }
}

main();
