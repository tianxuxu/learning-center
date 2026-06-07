import { useEffect, useRef, useState } from "react";
import ReactMarkdown from "react-markdown";
import remarkGfm from "remark-gfm";
import { api, streamSSE } from "../api";
import type { OutlineResult } from "../types";

interface Props {
  sessionId: string;
  outline: OutlineResult;
  onAssess: () => void;
}

interface ChatMsg {
  role: "user" | "assistant";
  content: string;
}

export default function LearningStep({ sessionId, outline, onAssess }: Props) {
  const nodes = outline.structure.nodes;
  const [idx, setIdx] = useState(0);
  const [content, setContent] = useState("");
  const [pageId, setPageId] = useState<string | null>(null);
  const [generating, setGenerating] = useState(false);
  const [done, setDone] = useState<Record<string, boolean>>({});
  const [error, setError] = useState("");

  const [chat, setChat] = useState<ChatMsg[]>([]);
  const [chatInput, setChatInput] = useState("");
  const [chatting, setChatting] = useState(false);
  const chatEndRef = useRef<HTMLDivElement>(null);
  // 仅应用「最新一次」loadPage 的流式结果，防止快速切章时多个 SSE 交叉写入导致内容重复
  const loadToken = useRef(0);

  const node = nodes[idx];

  useEffect(() => {
    loadPage(idx);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [idx]);

  useEffect(() => {
    chatEndRef.current?.scrollIntoView({ behavior: "smooth" });
  }, [chat]);

  async function loadPage(i: number) {
    const n = nodes[i];
    if (!n) return;
    const token = ++loadToken.current;
    const fresh = () => loadToken.current === token;
    setContent("");
    setPageId(null);
    setChat([]);
    setError("");
    setGenerating(true);
    await streamSSE(
      `/api/sessions/${sessionId}/pages/${n.id}`,
      { method: "GET" },
      {
        onChunk: (t) => {
          if (fresh()) setContent((c) => c + t);
        },
        onDone: (d: any) => {
          if (!fresh()) return;
          setPageId(d?.pageId ?? null);
          setGenerating(false);
        },
        onError: (m) => {
          if (!fresh()) return;
          setError(m);
          setGenerating(false);
        },
      }
    );
  }

  async function markDone() {
    if (pageId) {
      try {
        await api.updatePageStatus(sessionId, pageId, "COMPLETED");
      } catch {
        // ignore
      }
    }
    setDone((d) => ({ ...d, [node.id]: true }));
    if (idx < nodes.length - 1) {
      setIdx(idx + 1);
    }
  }

  async function sendChat() {
    if (!chatInput.trim() || !pageId || chatting) return;
    const userMsg = chatInput.trim();
    setChatInput("");
    setChat((c) => [...c, { role: "user", content: userMsg }, { role: "assistant", content: "" }]);
    setChatting(true);
    await streamSSE(
      `/api/sessions/${sessionId}/pages/${pageId}/chat`,
      {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ message: userMsg }),
      },
      {
        onChunk: (t) =>
          setChat((c) => {
            const copy = [...c];
            copy[copy.length - 1] = {
              role: "assistant",
              content: copy[copy.length - 1].content + t,
            };
            return copy;
          }),
        onDone: () => setChatting(false),
        onError: (m) => {
          setError(m);
          setChatting(false);
        },
      }
    );
  }

  const allDone = nodes.every((n) => done[n.id]);

  return (
    <div className="learning">
      <aside className="nav">
        <h3>大纲</h3>
        <ol>
          {nodes.map((n, i) => (
            <li
              key={n.id}
              className={`${i === idx ? "active" : ""} ${done[n.id] ? "done" : ""}`}
              onClick={() => setIdx(i)}
            >
              <span className="dot" />
              {n.title}
            </li>
          ))}
        </ol>
        <button className="primary block" onClick={onAssess}>
          {allDone ? "去测验 →" : "直接去测验 →"}
        </button>
      </aside>

      <section className="page">
        <div className="card-head">
          <h2>{node?.title}</h2>
          <span className="muted">
            第 {idx + 1} / {nodes.length} 节
          </span>
        </div>
        {error && <div className="error">{error}</div>}
        <article className="markdown">
          {content ? (
            <ReactMarkdown remarkPlugins={[remarkGfm]}>{content}</ReactMarkdown>
          ) : (
            <p className="muted">{generating ? "正在生成本节内容…" : "暂无内容"}</p>
          )}
          {generating && content && <span className="cursor">▍</span>}
        </article>
        <div className="page-actions">
          <button
            className="primary"
            onClick={markDone}
            disabled={generating}
          >
            {idx < nodes.length - 1 ? "学明白了，下一节 →" : "学明白了 ✓"}
          </button>
        </div>
      </section>

      <aside className="chat">
        <h3>有疑问？苏格拉底式答疑</h3>
        <div className="chat-body">
          {chat.length === 0 && (
            <p className="muted small">
              针对本节内容提问，我会引导你自己想明白，而不是直接给答案。
            </p>
          )}
          {chat.map((m, i) => (
            <div key={i} className={`bubble ${m.role}`}>
              {m.role === "assistant" ? (
                <ReactMarkdown remarkPlugins={[remarkGfm]}>
                  {m.content || "…"}
                </ReactMarkdown>
              ) : (
                m.content
              )}
            </div>
          ))}
          <div ref={chatEndRef} />
        </div>
        <div className="chat-input">
          <textarea
            value={chatInput}
            onChange={(e) => setChatInput(e.target.value)}
            placeholder={pageId ? "输入你的疑问…" : "等待本节内容加载…"}
            disabled={!pageId || chatting}
            rows={2}
            onKeyDown={(e) => {
              if (e.key === "Enter" && !e.shiftKey) {
                e.preventDefault();
                sendChat();
              }
            }}
          />
          <button
            className="primary"
            onClick={sendChat}
            disabled={!pageId || chatting || !chatInput.trim()}
          >
            {chatting ? "…" : "发送"}
          </button>
        </div>
      </aside>
    </div>
  );
}
