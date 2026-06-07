import type {
  AssessmentResult,
  DiagnoseResult,
  GradeResult,
  OutlineResult,
} from "./types";

const BASE = "/api/sessions";

async function jsonFetch<T>(url: string, options?: RequestInit): Promise<T> {
  const resp = await fetch(url, {
    headers: { "Content-Type": "application/json" },
    ...options,
  });
  if (!resp.ok) {
    let message = `请求失败 (${resp.status})`;
    try {
      const body = await resp.json();
      message = body.message || message;
    } catch {
      // ignore
    }
    throw new Error(message);
  }
  return resp.json() as Promise<T>;
}

export const api = {
  createSession: (body: {
    topic: string;
    level: string;
    period: string;
    dailyMinutes: number;
  }) =>
    jsonFetch<DiagnoseResult>(BASE, {
      method: "POST",
      body: JSON.stringify(body),
    }),

  clarify: (id: string, answer: string) =>
    jsonFetch<DiagnoseResult>(`${BASE}/${id}/clarify`, {
      method: "POST",
      body: JSON.stringify({ answer }),
    }),

  generateOutline: (id: string) =>
    jsonFetch<OutlineResult>(`${BASE}/${id}/outline`, { method: "POST" }),

  patchOutline: (
    id: string,
    body: { confirmed?: boolean; structure?: unknown }
  ) =>
    jsonFetch<OutlineResult>(`${BASE}/${id}/outline`, {
      method: "PATCH",
      body: JSON.stringify(body),
    }),

  updatePageStatus: (id: string, pageId: string, status: string) =>
    jsonFetch<{ pageId: string; status: string }>(
      `${BASE}/${id}/pages/${pageId}`,
      { method: "PATCH", body: JSON.stringify({ status }) }
    ),

  createAssessment: (id: string) =>
    jsonFetch<AssessmentResult>(`${BASE}/${id}/assessment`, { method: "POST" }),

  submitAssessment: (
    id: string,
    aid: string,
    answers: { questionId: string; value: string }[]
  ) =>
    jsonFetch<GradeResult>(`${BASE}/${id}/assessment/${aid}/submit`, {
      method: "POST",
      body: JSON.stringify({ answers }),
    }),

  snapshot: (id: string) =>
    jsonFetch<Record<string, unknown>>(`${BASE}/${id}`),
};

export interface SseHandlers {
  onChunk: (text: string) => void;
  onDone?: (data: unknown) => void;
  onError?: (message: string) => void;
}

/**
 * 通过 fetch + ReadableStream 消费 SSE（GET 与 POST 通用）。
 */
export async function streamSSE(
  url: string,
  init: RequestInit,
  handlers: SseHandlers
): Promise<void> {
  const resp = await fetch(url, init);
  if (!resp.ok || !resp.body) {
    handlers.onError?.(`连接失败 (${resp.status})`);
    return;
  }
  const reader = resp.body.getReader();
  const decoder = new TextDecoder();
  let buffer = "";

  for (;;) {
    const { value, done } = await reader.read();
    if (done) break;
    buffer += decoder.decode(value, { stream: true });

    let sep: number;
    while ((sep = buffer.indexOf("\n\n")) >= 0) {
      const rawEvent = buffer.slice(0, sep);
      buffer = buffer.slice(sep + 2);
      dispatchEvent(rawEvent, handlers);
    }
  }
}

function dispatchEvent(rawEvent: string, handlers: SseHandlers) {
  let event = "message";
  const dataLines: string[] = [];
  for (const line of rawEvent.split("\n")) {
    if (line.startsWith("event:")) {
      event = line.slice(6).trim();
    } else if (line.startsWith("data:")) {
      dataLines.push(line.slice(5).trim());
    }
  }
  if (dataLines.length === 0) return;
  const dataStr = dataLines.join("\n");
  let data: any = dataStr;
  try {
    data = JSON.parse(dataStr);
  } catch {
    // keep as string
  }
  if (event === "chunk") {
    handlers.onChunk(typeof data === "string" ? data : data.text ?? "");
  } else if (event === "done") {
    handlers.onDone?.(data);
  } else if (event === "error") {
    handlers.onError?.(typeof data === "string" ? data : data.message ?? "出错了");
  }
}
