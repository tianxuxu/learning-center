import { useEffect, useState } from "react";
import { api } from "../api";
import type { AssessmentResult, GradeResult } from "../types";

interface Props {
  sessionId: string;
  onRestart: () => void;
}

export default function AssessmentStep({ sessionId, onRestart }: Props) {
  const [assessment, setAssessment] = useState<AssessmentResult | null>(null);
  const [answers, setAnswers] = useState<Record<string, string>>({});
  const [result, setResult] = useState<GradeResult | null>(null);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState("");

  useEffect(() => {
    generate();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  async function generate() {
    setLoading(true);
    setError("");
    setResult(null);
    try {
      const r = await api.createAssessment(sessionId);
      setAssessment(r);
      setAnswers({});
    } catch (e: any) {
      setError(e.message);
    } finally {
      setLoading(false);
    }
  }

  async function submit() {
    if (!assessment) return;
    setLoading(true);
    setError("");
    try {
      const payload = assessment.questions.map((q) => ({
        questionId: q.id,
        value: answers[q.id] ?? "",
      }));
      const r = await api.submitAssessment(sessionId, assessment.assessmentId, payload);
      setResult(r);
    } catch (e: any) {
      setError(e.message);
    } finally {
      setLoading(false);
    }
  }

  if (result) {
    return (
      <div className="card wide">
        <div className="card-head">
          <h2>测验结果</h2>
          <div className="score">
            {result.score} <span className="muted">/ {result.maxScore}</span>
          </div>
        </div>

        <h3>逐题反馈</h3>
        <ul className="results">
          {result.questionResults?.map((r) => (
            <li key={r.questionId} className={r.correct ? "ok" : "bad"}>
              <span className="tag">{r.correct ? "正确" : "待加强"}</span>
              {r.feedback}
            </li>
          ))}
        </ul>

        <h3>薄弱知识点</h3>
        {result.weaknesses?.length ? (
          <ul className="weakness">
            {result.weaknesses.map((w, i) => (
              <li key={i}>
                <span className={`sev ${w.severity}`}>{w.severity}</span>
                <strong>{w.title}</strong> — {w.reason}
              </li>
            ))}
          </ul>
        ) : (
          <p className="muted">没有明显薄弱点，做得不错！</p>
        )}

        <h3>下一步建议</h3>
        <ul className="next">
          {result.nextSteps?.map((s, i) => (
            <li key={i}>{s}</li>
          ))}
        </ul>

        <div className="actions">
          <button className="ghost" onClick={generate}>
            再测一次
          </button>
          <button className="primary" onClick={onRestart}>
            开始新的学习
          </button>
        </div>
      </div>
    );
  }

  return (
    <div className="card wide">
      <div className="card-head">
        <h2>成果检验</h2>
        <button className="ghost" onClick={generate} disabled={loading}>
          {loading ? "出题中…" : "重新出题"}
        </button>
      </div>
      {error && <div className="error">{error}</div>}
      {loading && !assessment && <p className="muted">正在根据你学过的内容出题…</p>}

      {assessment?.questions.map((q, i) => (
        <div key={q.id} className="question">
          <p className="stem">
            <strong>{i + 1}.</strong> {q.stem}
            {q.difficulty && <span className="diff">{q.difficulty}</span>}
          </p>
          {q.type === "single_choice" && q.options ? (
            <div className="options">
              {q.options.map((opt, j) => {
                const letter = String.fromCharCode(65 + j);
                return (
                  <label key={j} className="option">
                    <input
                      type="radio"
                      name={q.id}
                      checked={answers[q.id] === letter}
                      onChange={() =>
                        setAnswers((a) => ({ ...a, [q.id]: letter }))
                      }
                    />
                    <span>
                      {letter}. {opt}
                    </span>
                  </label>
                );
              })}
            </div>
          ) : (
            <textarea
              rows={3}
              value={answers[q.id] ?? ""}
              onChange={(e) =>
                setAnswers((a) => ({ ...a, [q.id]: e.target.value }))
              }
              placeholder="作答…"
            />
          )}
        </div>
      ))}

      {assessment && (
        <button className="primary" onClick={submit} disabled={loading}>
          {loading ? "批改中…" : "提交并查看分析"}
        </button>
      )}
    </div>
  );
}
