import { useEffect, useState } from "react";
import { api } from "./api";
import IntakeStep from "./components/IntakeStep";
import OutlineStep from "./components/OutlineStep";
import LearningStep from "./components/LearningStep";
import AssessmentStep from "./components/AssessmentStep";
import type { DiagnoseResult, OutlineResult, SessionStatus } from "./types";

type Step = 1 | 2 | 3 | 4;

const STEPS: { id: Step; label: string }[] = [
  { id: 1, label: "1 · 输入" },
  { id: 2, label: "2 · 大纲" },
  { id: 3, label: "3 · 学习" },
  { id: 4, label: "4 · 测验" },
];

function stepForStatus(status: SessionStatus): Step {
  switch (status) {
    case "INTAKE":
    case "CLARIFYING":
      return 1;
    case "OUTLINE_PENDING":
      return 2;
    case "OUTLINE_CONFIRMED":
    case "LEARNING":
      return 3;
    case "ASSESSMENT":
    case "COMPLETED":
      return 4;
    default:
      return 1;
  }
}

export default function App() {
  const [sessionId, setSessionId] = useState<string | null>(
    () => localStorage.getItem("sessionId")
  );
  const [step, setStep] = useState<Step>(1);
  const [diagnose, setDiagnose] = useState<DiagnoseResult | null>(null);
  const [outline, setOutline] = useState<OutlineResult | null>(null);
  const [restoring, setRestoring] = useState<boolean>(!!sessionId);

  useEffect(() => {
    if (!sessionId) {
      setRestoring(false);
      return;
    }
    api
      .snapshot(sessionId)
      .then((snap: any) => {
        const status = snap.status as SessionStatus;
        setStep(stepForStatus(status));
        if (snap.outline) setOutline(snap.outline as OutlineResult);
        setDiagnose({
          sessionId,
          status,
          needsClarification: false,
          questions: [],
          profileSummary: "",
          profile: snap.profile ?? null,
          clarifyRound: snap.clarifyRound ?? 0,
        });
      })
      .catch(() => {
        localStorage.removeItem("sessionId");
        setSessionId(null);
      })
      .finally(() => setRestoring(false));
  }, []);

  function startNew() {
    localStorage.removeItem("sessionId");
    setSessionId(null);
    setDiagnose(null);
    setOutline(null);
    setStep(1);
  }

  function onSession(result: DiagnoseResult) {
    setSessionId(result.sessionId);
    localStorage.setItem("sessionId", result.sessionId);
    setDiagnose(result);
    // 画像就绪后停留在第 1 步，展示画像摘要，由用户点击「下一步」进入大纲（见 IntakeStep 的 ready 分支）
  }

  return (
    <div className="app">
      <header className="topbar">
        <div className="brand">
          <span className="logo">◆</span> LearnAgent
          <span className="tagline">AI 个性化学习 Agent</span>
        </div>
        <nav className="steps">
          {STEPS.map((s) => (
            <button
              key={s.id}
              className={`step ${step === s.id ? "active" : ""} ${
                step > s.id ? "done" : ""
              }`}
              onClick={() => sessionId && setStep(s.id)}
              disabled={!sessionId && s.id !== 1}
            >
              {s.label}
            </button>
          ))}
        </nav>
        <button className="ghost" onClick={startNew}>
          新建学习
        </button>
      </header>

      <main className="content">
        {restoring ? (
          <div className="card center muted">正在恢复上次的学习会话…</div>
        ) : (
          <>
            {step === 1 && (
              <IntakeStep
                sessionId={sessionId}
                diagnose={diagnose}
                onSession={onSession}
                onReady={() => setStep(2)}
              />
            )}
            {step === 2 && sessionId && (
              <OutlineStep
                sessionId={sessionId}
                outline={outline}
                setOutline={setOutline}
                onConfirmed={() => setStep(3)}
              />
            )}
            {step === 3 && sessionId && outline && (
              <LearningStep
                sessionId={sessionId}
                outline={outline}
                onAssess={() => setStep(4)}
              />
            )}
            {step === 4 && sessionId && (
              <AssessmentStep sessionId={sessionId} onRestart={startNew} />
            )}
            {step >= 2 && !sessionId && (
              <div className="card center muted">请先在第 1 步创建学习会话。</div>
            )}
          </>
        )}
      </main>

      <footer className="footer muted">
        MVP · 单页四步学习闭环 · 未配置 LLM_API_KEY 时使用本地 Mock 内容
      </footer>
    </div>
  );
}
