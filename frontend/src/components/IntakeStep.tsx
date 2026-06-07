import { useState } from "react";
import { api } from "../api";
import type { DiagnoseResult } from "../types";

interface Props {
  sessionId: string | null;
  diagnose: DiagnoseResult | null;
  onSession: (r: DiagnoseResult) => void;
  onReady: () => void;
}

const LEVELS = [
  { value: "BEGINNER", label: "零基础" },
  { value: "INTERMEDIATE", label: "有基础" },
  { value: "ADVANCED", label: "进阶" },
];

export default function IntakeStep({ sessionId, diagnose, onSession, onReady }: Props) {
  const [topic, setTopic] = useState("");
  const [level, setLevel] = useState("BEGINNER");
  const [period, setPeriod] = useState("2周");
  const [dailyMinutes, setDailyMinutes] = useState(30);
  const [answer, setAnswer] = useState("");
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState("");

  async function submitIntake() {
    if (!topic.trim()) {
      setError("请填写学习话题");
      return;
    }
    setError("");
    setLoading(true);
    try {
      const r = await api.createSession({ topic, level, period, dailyMinutes });
      onSession(r);
    } catch (e: any) {
      setError(e.message);
    } finally {
      setLoading(false);
    }
  }

  async function submitClarify() {
    if (!sessionId || !answer.trim()) return;
    setLoading(true);
    setError("");
    try {
      const r = await api.clarify(sessionId, answer);
      setAnswer("");
      onSession(r);
    } catch (e: any) {
      setError(e.message);
    } finally {
      setLoading(false);
    }
  }

  const clarifying = diagnose?.needsClarification && diagnose.questions.length > 0;
  const ready = diagnose && !diagnose.needsClarification;

  return (
    <div className="grid two">
      <div className="card">
        <h2>告诉我你想学什么</h2>
        <label className="field">
          <span>学习话题</span>
          <input
            value={topic}
            onChange={(e) => setTopic(e.target.value)}
            placeholder="例如：Spring Boot 入门 / 高数极限 / 量子计算科普"
            disabled={!!sessionId}
          />
        </label>
        <label className="field">
          <span>当前程度</span>
          <div className="segmented">
            {LEVELS.map((l) => (
              <button
                key={l.value}
                className={level === l.value ? "active" : ""}
                onClick={() => setLevel(l.value)}
                disabled={!!sessionId}
              >
                {l.label}
              </button>
            ))}
          </div>
        </label>
        <div className="row">
          <label className="field">
            <span>学习周期</span>
            <input
              value={period}
              onChange={(e) => setPeriod(e.target.value)}
              placeholder="2周"
              disabled={!!sessionId}
            />
          </label>
          <label className="field">
            <span>每日时间(分钟)</span>
            <input
              type="number"
              min={10}
              max={480}
              value={dailyMinutes}
              onChange={(e) => setDailyMinutes(Number(e.target.value))}
              disabled={!!sessionId}
            />
          </label>
        </div>
        {!sessionId && (
          <button className="primary" onClick={submitIntake} disabled={loading}>
            {loading ? "诊断中…" : "开始诊断"}
          </button>
        )}
        {error && <div className="error">{error}</div>}
      </div>

      <div className="card">
        <h2>诊断对话</h2>
        {!diagnose && <p className="muted">提交左侧信息后，我会先了解你的情况。</p>}

        {diagnose?.profileSummary && (
          <div className="callout">{diagnose.profileSummary}</div>
        )}

        {clarifying && (
          <div className="clarify">
            <p className="muted">为了更好地定制，请回答：</p>
            <ul>
              {diagnose!.questions.map((q, i) => (
                <li key={i}>{q}</li>
              ))}
            </ul>
            <textarea
              value={answer}
              onChange={(e) => setAnswer(e.target.value)}
              placeholder="在这里作答…"
              rows={4}
            />
            <button className="primary" onClick={submitClarify} disabled={loading}>
              {loading ? "处理中…" : `提交回答（第 ${diagnose!.clarifyRound + 1} 轮）`}
            </button>
          </div>
        )}

        {ready && (
          <div className="ready">
            <div className="badge ok">画像已就绪</div>
            {diagnose?.profile && (
              <pre className="profile">
                {JSON.stringify(diagnose.profile, null, 2)}
              </pre>
            )}
            <button className="primary" onClick={onReady}>
              下一步：生成学习大纲 →
            </button>
          </div>
        )}
      </div>
    </div>
  );
}
