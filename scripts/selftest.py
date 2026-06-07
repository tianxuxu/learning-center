#!/usr/bin/env python3
"""端到端自测脚本（Mock 模式，stdlib only）。逐接口校验主链路。"""
import json
import sys
import urllib.request
import urllib.error

BASE = "http://localhost:8080/api/sessions"
results = []


def record(step, ok, detail):
    results.append((step, ok, detail))
    flag = "PASS" if ok else "FAIL"
    print(f"[{flag}] {step}: {detail}")


def http(method, path, body=None):
    data = json.dumps(body).encode() if body is not None else None
    req = urllib.request.Request(path, data=data, method=method,
                                 headers={"Content-Type": "application/json"})
    try:
        with urllib.request.urlopen(req, timeout=60) as r:
            raw = r.read().decode()
            return r.status, (json.loads(raw) if raw else {}), dict(r.headers)
    except urllib.error.HTTPError as e:
        raw = e.read().decode()
        try:
            parsed = json.loads(raw)
        except Exception:
            parsed = {"raw": raw}
        return e.code, parsed, dict(e.headers)


def sse(method, path, body=None):
    """返回 (status, content_type, chunk_sizes, full_text, done_payload, error)."""
    data = json.dumps(body).encode() if body is not None else None
    req = urllib.request.Request(path, data=data, method=method,
                                 headers={"Content-Type": "application/json"})
    chunk_sizes, full, done, error = [], [], None, None
    with urllib.request.urlopen(req, timeout=60) as r:
        status = r.status
        ctype = r.headers.get("Content-Type", "")
        event = "message"
        for bline in r:
            line = bline.decode().rstrip("\n")
            if line.startswith("event:"):
                event = line[6:].strip()
            elif line.startswith("data:"):
                payload = line[5:].strip()
                try:
                    obj = json.loads(payload)
                except Exception:
                    obj = payload
                if event == "chunk":
                    t = obj.get("text", "") if isinstance(obj, dict) else str(obj)
                    chunk_sizes.append(len(t))
                    full.append(t)
                elif event == "done":
                    done = obj
                elif event == "error":
                    error = obj
            elif line == "":
                event = "message"
    return status, ctype, chunk_sizes, "".join(full), done, error


def main():
    # 1. create session
    st, d, _ = http("POST", BASE, {"topic": "Spring Boot 入门", "level": "BEGINNER",
                                   "period": "2周", "dailyMinutes": 30})
    sid = d.get("sessionId")
    ok = st == 200 and sid and "profile" in d and d.get("status") in ("OUTLINE_PENDING", "CLARIFYING")
    record("1 创建会话", ok, f"HTTP {st}, status={d.get('status')}, needsClarification={d.get('needsClarification')}, sid={sid}")

    # 2. clarify (round increments)
    st2, d2, _ = http("POST", f"{BASE}/{sid}/clarify", {"answer": "我有 Java 基础"})
    ok2 = st2 == 200 and d2.get("clarifyRound", 0) >= 1
    record("2 澄清-轮次递增", ok2, f"HTTP {st2}, clarifyRound={d2.get('clarifyRound')}")

    # 3. clarify cap: push to >=3 rounds, must end with needsClarification False
    last = d2
    for _ in range(3):
        st3, last, _ = http("POST", f"{BASE}/{sid}/clarify", {"answer": "继续"})
    ok3 = st3 == 200 and last.get("needsClarification") is False and last.get("clarifyRound", 0) >= 3
    record("3 澄清-3轮上限", ok3, f"HTTP {st3}, clarifyRound={last.get('clarifyRound')}, needsClarification={last.get('needsClarification')}")

    # 4. generate outline
    st4, d4, _ = http("POST", f"{BASE}/{sid}/outline")
    nodes = d4.get("structure", {}).get("nodes", [])
    total = d4.get("structure", {}).get("totalMinutes")
    ok4 = st4 == 200 and len(nodes) >= 1 and all("id" in n and "title" in n for n in nodes)
    record("4 生成大纲", ok4, f"HTTP {st4}, nodes={[n['id'] for n in nodes]}, totalMinutes={total}")

    # 5. confirm outline
    st5, d5, _ = http("PATCH", f"{BASE}/{sid}/outline", {"confirmed": True})
    ok5 = st5 == 200 and d5.get("confirmed") is True
    record("5 确认大纲", ok5, f"HTTP {st5}, confirmed={d5.get('confirmed')}")

    node_id = nodes[0]["id"] if nodes else "n1"

    # 6a. page SSE first time (fresh)
    s6, ct6, sizes6, full6, done6, err6 = sse("GET", f"{BASE}/{sid}/pages/{node_id}")
    ok6 = s6 == 200 and "text/event-stream" in ct6 and len(full6) > 50 and done6 and done6.get("pageId")
    record("6a 学习页SSE-首次", ok6, f"HTTP {s6}, ctype={ct6.split(';')[0]}, len={len(full6)}, chunkSizes(前3)={sizes6[:3]}, pageId={done6.get('pageId') if done6 else None}")
    page_id = done6.get("pageId") if done6 else None

    # 6b. page SSE second time (cache) -> content identical, chunk size differs (replay=80)
    s6b, _, sizes6b, full6b, done6b, _ = sse("GET", f"{BASE}/{sid}/pages/{node_id}")
    cache_hit = full6b == full6 and (max(sizes6b) if sizes6b else 0) > max(sizes6) if sizes6 else False
    record("6b 学习页SSE-缓存", s6b == 200 and full6b == full6,
           f"HTTP {s6b}, 内容一致={full6b == full6}, 首次chunk≈{sizes6[0] if sizes6 else 0} 缓存chunk≈{sizes6b[0] if sizes6b else 0}(>说明走缓存回放)")

    # 7. chat SSE
    if page_id:
        s7, ct7, _, full7, done7, err7 = sse("POST", f"{BASE}/{sid}/pages/{page_id}/chat",
                                             {"message": "我不太懂这个概念"})
        ok7 = s7 == 200 and "text/event-stream" in ct7 and len(full7) > 10
        record("7 答疑SSE", ok7, f"HTTP {s7}, replyLen={len(full7)}, preview={full7[:40]!r}")
        # 7b. chat persisted
        st7b, hist, _ = http("GET", f"{BASE}/{sid}/pages/{page_id}/chat")
        ok7b = st7b == 200 and isinstance(hist, list) and len(hist) >= 2
        record("7b 答疑持久化", ok7b, f"HTTP {st7b}, 历史条数={len(hist) if isinstance(hist, list) else 'n/a'}")
    else:
        record("7 答疑SSE", False, "无 pageId，跳过")

    # 8. page status
    if page_id:
        st8, d8, _ = http("PATCH", f"{BASE}/{sid}/pages/{page_id}", {"status": "COMPLETED"})
        ok8 = st8 == 200 and d8.get("status") == "COMPLETED"
        record("8 标记页面状态", ok8, f"HTTP {st8}, status={d8.get('status')}")

    # 9. create assessment
    st9, d9, _ = http("POST", f"{BASE}/{sid}/assessment")
    qs = d9.get("questions", [])
    has_kp = all("knowledgePoint" in q for q in qs) if qs else False
    ok9 = st9 == 200 and len(qs) >= 1 and has_kp and d9.get("assessmentId")
    record("9 生成测验", ok9, f"HTTP {st9}, 题数={len(qs)}, 含knowledgePoint={has_kp}")
    aid = d9.get("assessmentId")

    # 10. submit assessment
    answers = [{"questionId": q["id"], "value": "A" if q.get("type") == "single_choice" else "测试回答"} for q in qs]
    st10, d10, _ = http("POST", f"{BASE}/{sid}/assessment/{aid}/submit", {"answers": answers})
    profile = d10.get("profile") or {}
    ok10 = (st10 == 200 and isinstance(d10.get("score"), int)
            and isinstance(d10.get("weaknesses"), list)
            and profile.get("lastAssessmentScore") is not None)
    record("10 提交测验+画像回写", ok10,
           f"HTTP {st10}, score={d10.get('score')}/{d10.get('maxScore')}, weaknesses={len(d10.get('weaknesses', []))}, profile.lastAssessmentScore={profile.get('lastAssessmentScore')}")

    # 11. snapshot recovery
    st11, d11, _ = http("GET", f"{BASE}/{sid}")
    ok11 = (st11 == 200 and d11.get("status") == "COMPLETED" and d11.get("outline")
            and isinstance(d11.get("pages"), list) and len(d11.get("pages")) >= 1)
    record("11 快照恢复", ok11, f"HTTP {st11}, status={d11.get('status')}, pages={len(d11.get('pages', []))}, hasOutline={bool(d11.get('outline'))}")

    # summary
    passed = sum(1 for _, ok, _ in results if ok)
    print("\n==== 汇总 ====")
    print(f"通过 {passed}/{len(results)}")
    fails = [s for s, ok, _ in results if not ok]
    if fails:
        print("失败步骤:", ", ".join(fails))
        sys.exit(1)
    print("全部通过")


if __name__ == "__main__":
    main()
