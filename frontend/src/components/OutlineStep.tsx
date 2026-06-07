import { useEffect, useState } from "react";
import { api } from "../api";
import type { OutlineResult, OutlineStructure } from "../types";

interface Props {
  sessionId: string;
  outline: OutlineResult | null;
  setOutline: (o: OutlineResult) => void;
  onConfirmed: () => void;
}

export default function OutlineStep({ sessionId, outline, setOutline, onConfirmed }: Props) {
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState("");
  const [structure, setStructure] = useState<OutlineStructure | null>(
    outline?.structure ?? null
  );

  useEffect(() => {
    if (!outline) {
      generate();
    } else {
      setStructure(outline.structure);
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  async function generate() {
    setLoading(true);
    setError("");
    try {
      const r = await api.generateOutline(sessionId);
      setOutline(r);
      setStructure(r.structure);
    } catch (e: any) {
      setError(e.message);
    } finally {
      setLoading(false);
    }
  }

  function editTitle(idx: number, value: string) {
    if (!structure) return;
    const nodes = structure.nodes.map((n, i) =>
      i === idx ? { ...n, title: value } : n
    );
    setStructure({ ...structure, nodes });
  }

  function removeNode(idx: number) {
    if (!structure) return;
    const nodes = structure.nodes.filter((_, i) => i !== idx);
    setStructure({ ...structure, nodes });
  }

  async function confirm() {
    if (!structure) return;
    setLoading(true);
    setError("");
    try {
      const r = await api.patchOutline(sessionId, {
        confirmed: true,
        structure,
      });
      setOutline(r);
      onConfirmed();
    } catch (e: any) {
      setError(e.message);
    } finally {
      setLoading(false);
    }
  }

  return (
    <div className="card wide">
      <div className="card-head">
        <h2>学习大纲{structure?.title ? `：${structure.title}` : ""}</h2>
        <div className="actions">
          <button className="ghost" onClick={generate} disabled={loading}>
            {loading ? "生成中…" : "重新生成"}
          </button>
          <button className="primary" onClick={confirm} disabled={loading || !structure}>
            确认大纲并开始学习 →
          </button>
        </div>
      </div>
      {structure?.totalMinutes != null && (
        <p className="muted">预计总时长约 {structure.totalMinutes} 分钟，可编辑或删除章节。</p>
      )}
      {error && <div className="error">{error}</div>}
      {loading && !structure && <div className="muted">正在为你规划学习路径…</div>}

      <ol className="outline-list">
        {structure?.nodes.map((n, i) => (
          <li key={n.id} className="outline-item">
            <span className="order">{i + 1}</span>
            <input
              value={n.title}
              onChange={(e) => editTitle(i, e.target.value)}
            />
            {n.estimatedMinutes != null && (
              <span className="mins">{n.estimatedMinutes}min</span>
            )}
            <button className="icon" onClick={() => removeNode(i)} title="删除">
              ×
            </button>
          </li>
        ))}
      </ol>
    </div>
  );
}
