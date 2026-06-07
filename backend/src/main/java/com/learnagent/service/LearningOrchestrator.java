package com.learnagent.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.learnagent.agent.AssessmentAgent;
import com.learnagent.agent.DiagnosticAgent;
import com.learnagent.agent.PlannerAgent;
import com.learnagent.agent.TutorAgent;
import com.learnagent.domain.Assessment;
import com.learnagent.domain.ChatMessage;
import com.learnagent.domain.LearningSession;
import com.learnagent.domain.LessonPage;
import com.learnagent.domain.Outline;
import com.learnagent.domain.SessionStatus;
import com.learnagent.dto.Requests;
import com.learnagent.llm.ChatTurn;
import com.learnagent.repository.AssessmentRepository;
import com.learnagent.repository.ChatMessageRepository;
import com.learnagent.repository.LearningSessionRepository;
import com.learnagent.repository.LessonPageRepository;
import com.learnagent.repository.OutlineRepository;
import com.learnagent.util.Json;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * 学习编排服务：串联诊断 / 规划 / 辅导 / 评估四个 Agent，并负责状态流转与持久化。
 */
@Service
public class LearningOrchestrator {

    private static final int MAX_CLARIFY_ROUND = 3;

    private final DiagnosticAgent diagnosticAgent;
    private final PlannerAgent plannerAgent;
    private final TutorAgent tutorAgent;
    private final AssessmentAgent assessmentAgent;

    private final LearningSessionRepository sessionRepo;
    private final OutlineRepository outlineRepo;
    private final LessonPageRepository pageRepo;
    private final ChatMessageRepository chatRepo;
    private final AssessmentRepository assessmentRepo;

    public LearningOrchestrator(DiagnosticAgent diagnosticAgent,
                                PlannerAgent plannerAgent,
                                TutorAgent tutorAgent,
                                AssessmentAgent assessmentAgent,
                                LearningSessionRepository sessionRepo,
                                OutlineRepository outlineRepo,
                                LessonPageRepository pageRepo,
                                ChatMessageRepository chatRepo,
                                AssessmentRepository assessmentRepo) {
        this.diagnosticAgent = diagnosticAgent;
        this.plannerAgent = plannerAgent;
        this.tutorAgent = tutorAgent;
        this.assessmentAgent = assessmentAgent;
        this.sessionRepo = sessionRepo;
        this.outlineRepo = outlineRepo;
        this.pageRepo = pageRepo;
        this.chatRepo = chatRepo;
        this.assessmentRepo = assessmentRepo;
    }

    // ---------- Step 1: 创建会话 + 诊断 ----------

    public Map<String, Object> createSession(Requests.CreateSession req) {
        LearningSession s = new LearningSession();
        s.setId(uuid());
        s.setTopic(safe(req.topic()));
        s.setLevel(req.level() == null ? "BEGINNER" : req.level());
        s.setPeriod(safe(req.period()));
        s.setDailyMinutes(req.dailyMinutes() == null ? 30 : req.dailyMinutes());
        s.setStatus(SessionStatus.INTAKE);
        touch(s);
        sessionRepo.save(s);

        return runDiagnosis(s);
    }

    public Map<String, Object> clarify(String sessionId, Requests.Clarify req) {
        LearningSession s = mustSession(sessionId);
        saveChat(sessionId, null, "user", safe(req.answer()));
        s.setClarifyRound(s.getClarifyRound() + 1);
        sessionRepo.save(s);
        return runDiagnosis(s);
    }

    private Map<String, Object> runDiagnosis(LearningSession s) {
        List<ChatTurn> history = clarifyHistory(s.getId());
        boolean force = s.getClarifyRound() >= MAX_CLARIFY_ROUND;
        String raw = diagnosticAgent.diagnose(s, history, force);
        JsonNode node = Json.parse(raw);

        boolean needsClarification = node.path("needsClarification").asBoolean(false) && !force;
        JsonNode profile = node.path("profile");
        if (profile != null && !profile.isMissingNode()) {
            s.setProfileJson(profile.toString());
        }
        String summary = node.path("summary").asText("");

        List<String> questions = new ArrayList<>();
        node.path("questions").forEach(q -> questions.add(q.asText()));

        if (needsClarification && !questions.isEmpty()) {
            s.setStatus(SessionStatus.CLARIFYING);
            saveChat(s.getId(), null, "assistant", String.join("\n", questions));
        } else {
            s.setStatus(SessionStatus.OUTLINE_PENDING);
        }
        touch(s);
        sessionRepo.save(s);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("sessionId", s.getId());
        result.put("status", s.getStatus());
        result.put("needsClarification", needsClarification);
        result.put("questions", questions);
        result.put("profileSummary", summary);
        result.put("profile", s.getProfileJson() == null ? null : Json.parse(s.getProfileJson()));
        result.put("clarifyRound", s.getClarifyRound());
        return result;
    }

    // ---------- Step 2: 大纲 ----------

    public Map<String, Object> generateOutline(String sessionId) {
        LearningSession s = mustSession(sessionId);
        if (s.getProfileJson() == null) {
            throw new IllegalStateException("学习者画像尚未就绪，无法生成大纲");
        }
        String raw = plannerAgent.generateOutline(s.getProfileJson());
        JsonNode structure = Json.parse(raw);

        int nextVersion = outlineRepo.findFirstBySessionIdOrderByVersionDesc(sessionId)
                .map(o -> o.getVersion() + 1).orElse(1);

        Outline o = new Outline();
        o.setId(uuid());
        o.setSessionId(sessionId);
        o.setVersion(nextVersion);
        o.setStructureJson(structure.toString());
        o.setConfirmed(false);
        outlineRepo.save(o);

        s.setStatus(SessionStatus.OUTLINE_PENDING);
        touch(s);
        sessionRepo.save(s);

        return outlineView(o);
    }

    public Map<String, Object> patchOutline(String sessionId, Requests.OutlinePatch req) {
        LearningSession s = mustSession(sessionId);
        Outline o = outlineRepo.findFirstBySessionIdOrderByVersionDesc(sessionId)
                .orElseThrow(() -> new IllegalStateException("尚未生成大纲"));

        if (req.structure() != null && !req.structure().isNull()) {
            o.setStructureJson(req.structure().toString());
        }
        if (Boolean.TRUE.equals(req.confirmed())) {
            o.setConfirmed(true);
            s.setStatus(SessionStatus.OUTLINE_CONFIRMED);
            touch(s);
            sessionRepo.save(s);
        }
        outlineRepo.save(o);
        return outlineView(o);
    }

    // ---------- Step 3: 学习页 ----------

    /**
     * 流式生成或读取缓存的学习页。完成后保存并返回页面。
     */
    public LessonPage streamPage(String sessionId, String nodeId, Consumer<String> onChunk) {
        LearningSession s = mustSession(sessionId);
        Outline o = outlineRepo.findFirstBySessionIdOrderByVersionDesc(sessionId)
                .orElseThrow(() -> new IllegalStateException("尚未生成大纲"));
        JsonNode node = findNode(o.getStructureJson(), nodeId);
        if (node == null) {
            throw new IllegalArgumentException("大纲中不存在该知识点: " + nodeId);
        }
        String nodeTitle = node.path("title").asText(nodeId);
        int order = node.path("order").asInt(0);
        String outlineTitle = Json.parse(o.getStructureJson()).path("title").asText("");

        LessonPage existing = pageRepo.findBySessionIdAndOutlineNodeId(sessionId, nodeId).orElse(null);
        if (existing != null && existing.getContentMd() != null && !existing.getContentMd().isBlank()) {
            // 命中缓存：直接把已有内容分块回放，避免重复调用 LLM
            replay(existing.getContentMd(), onChunk);
            return existing;
        }

        s.setStatus(SessionStatus.LEARNING);
        touch(s);
        sessionRepo.save(s);

        StringBuilder buffer = new StringBuilder();
        tutorAgent.streamPage(s.getProfileJson(), nodeTitle, outlineTitle, chunk -> {
            buffer.append(chunk);
            onChunk.accept(chunk);
        });

        LessonPage page = existing != null ? existing : new LessonPage();
        if (page.getId() == null) {
            page.setId(uuid());
        }
        page.setSessionId(sessionId);
        page.setOutlineNodeId(nodeId);
        page.setTitle(nodeTitle);
        page.setContentMd(buffer.toString());
        page.setOrderIndex(order);
        page.setStatus("READY");
        pageRepo.save(page);
        return page;
    }

    public LessonPage updatePageStatus(String sessionId, String pageId, Requests.PageStatus req) {
        LessonPage page = pageRepo.findById(pageId)
                .orElseThrow(() -> new IllegalArgumentException("页面不存在: " + pageId));
        if (!page.getSessionId().equals(sessionId)) {
            throw new IllegalArgumentException("页面不属于该会话");
        }
        page.setStatus(req.status());
        pageRepo.save(page);
        return page;
    }

    // ---------- Step 3: 苏格拉底答疑 ----------

    public void streamChat(String sessionId, String pageId, String message, Consumer<String> onChunk) {
        LearningSession s = mustSession(sessionId);
        LessonPage page = pageRepo.findById(pageId)
                .orElseThrow(() -> new IllegalArgumentException("页面不存在: " + pageId));

        saveChat(sessionId, pageId, "user", message);
        List<ChatMessage> history = chatRepo.findBySessionIdAndPageIdOrderByCreatedAtAsc(sessionId, pageId);
        // 去掉刚保存的这条 user（它作为单独的 userMessage 传入）
        if (!history.isEmpty()) {
            history = history.subList(0, history.size() - 1);
        }

        StringBuilder buffer = new StringBuilder();
        tutorAgent.streamChat(s.getProfileJson(), page.getTitle(), page.getContentMd(),
                history, message, chunk -> {
                    buffer.append(chunk);
                    onChunk.accept(chunk);
                });
        saveChat(sessionId, pageId, "assistant", buffer.toString());
    }

    public List<ChatMessage> pageChatHistory(String sessionId, String pageId) {
        return chatRepo.findBySessionIdAndPageIdOrderByCreatedAtAsc(sessionId, pageId);
    }

    // ---------- Step 4: 测验 ----------

    public Map<String, Object> createAssessment(String sessionId) {
        LearningSession s = mustSession(sessionId);
        Outline o = outlineRepo.findFirstBySessionIdOrderByVersionDesc(sessionId)
                .orElseThrow(() -> new IllegalStateException("尚未生成大纲"));

        String raw = assessmentAgent.createAssessment(s.getProfileJson(), o.getStructureJson());
        JsonNode parsed = Json.parse(raw);

        Assessment a = new Assessment();
        a.setId(uuid());
        a.setSessionId(sessionId);
        a.setQuestionsJson(parsed.path("questions").toString());
        assessmentRepo.save(a);

        s.setStatus(SessionStatus.ASSESSMENT);
        touch(s);
        sessionRepo.save(s);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("assessmentId", a.getId());
        result.put("questions", Json.parse(a.getQuestionsJson()));
        return result;
    }

    public Map<String, Object> submitAssessment(String sessionId, String assessmentId, Requests.SubmitAssessment req) {
        LearningSession s = mustSession(sessionId);
        Assessment a = assessmentRepo.findById(assessmentId)
                .orElseThrow(() -> new IllegalArgumentException("测验不存在: " + assessmentId));

        String answersJson = Json.write(req.answers() == null ? List.of() : req.answers());
        a.setAnswersJson(answersJson);

        String raw = assessmentAgent.grade(a.getQuestionsJson(), answersJson, s.getProfileJson());
        JsonNode result = Json.parse(raw);

        a.setScore(result.path("score").asInt(0));
        a.setWeaknessJson(result.path("weaknesses").toString());
        assessmentRepo.save(a);

        // 回写画像
        mergeProfile(s, result.path("profileUpdates"), result.path("score").asInt(0));
        s.setStatus(SessionStatus.COMPLETED);
        touch(s);
        sessionRepo.save(s);

        Map<String, Object> view = new LinkedHashMap<>();
        view.put("assessmentId", a.getId());
        view.put("score", a.getScore());
        view.put("maxScore", result.path("maxScore").asInt(100));
        view.put("questionResults", result.path("questionResults"));
        view.put("weaknesses", result.path("weaknesses"));
        view.put("nextSteps", result.path("nextSteps"));
        view.put("profile", s.getProfileJson() == null ? null : Json.parse(s.getProfileJson()));
        return view;
    }

    // ---------- 会话快照（供前端恢复）----------

    public Map<String, Object> sessionSnapshot(String sessionId) {
        LearningSession s = mustSession(sessionId);
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("sessionId", s.getId());
        view.put("topic", s.getTopic());
        view.put("level", s.getLevel());
        view.put("period", s.getPeriod());
        view.put("dailyMinutes", s.getDailyMinutes());
        view.put("status", s.getStatus());
        view.put("clarifyRound", s.getClarifyRound());
        view.put("profile", s.getProfileJson() == null ? null : Json.parse(s.getProfileJson()));
        outlineRepo.findFirstBySessionIdOrderByVersionDesc(sessionId)
                .ifPresent(o -> view.put("outline", outlineView(o)));
        List<Map<String, Object>> pages = new ArrayList<>();
        for (LessonPage p : pageRepo.findBySessionIdOrderByOrderIndexAsc(sessionId)) {
            Map<String, Object> pv = new LinkedHashMap<>();
            pv.put("pageId", p.getId());
            pv.put("outlineNodeId", p.getOutlineNodeId());
            pv.put("title", p.getTitle());
            pv.put("status", p.getStatus());
            pages.add(pv);
        }
        view.put("pages", pages);
        return view;
    }

    // ---------- 内部工具 ----------

    private void mergeProfile(LearningSession s, JsonNode updates, int score) {
        ObjectNode profile = s.getProfileJson() == null
                ? Json.mapper().createObjectNode()
                : (ObjectNode) Json.parse(s.getProfileJson());
        if (updates != null && updates.isObject()) {
            if (updates.has("mastered")) {
                profile.set("mastered", updates.get("mastered"));
            }
            if (updates.has("weak")) {
                profile.set("weak", updates.get("weak"));
            }
        }
        profile.put("lastAssessmentScore", score);
        profile.put("updatedAt", Instant.now().toString());
        s.setProfileJson(profile.toString());
    }

    private Map<String, Object> outlineView(Outline o) {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("outlineId", o.getId());
        view.put("version", o.getVersion());
        view.put("confirmed", o.isConfirmed());
        view.put("structure", Json.parse(o.getStructureJson()));
        return view;
    }

    private JsonNode findNode(String structureJson, String nodeId) {
        JsonNode nodes = Json.parse(structureJson).path("nodes");
        for (JsonNode n : nodes) {
            if (nodeId.equals(n.path("id").asText())) {
                return n;
            }
        }
        return null;
    }

    private List<ChatTurn> clarifyHistory(String sessionId) {
        List<ChatTurn> turns = new ArrayList<>();
        for (ChatMessage m : chatRepo.findBySessionIdAndPageIdIsNullOrderByCreatedAtAsc(sessionId)) {
            if ("assistant".equals(m.getRole())) {
                turns.add(ChatTurn.assistant("我之前问你：" + m.getContent()));
            } else if ("user".equals(m.getRole())) {
                turns.add(ChatTurn.user(m.getContent()));
            }
        }
        return turns;
    }

    private void replay(String content, Consumer<String> onChunk) {
        int step = 80;
        for (int i = 0; i < content.length(); i += step) {
            onChunk.accept(content.substring(i, Math.min(content.length(), i + step)));
        }
    }

    private void saveChat(String sessionId, String pageId, String role, String content) {
        ChatMessage m = new ChatMessage();
        m.setId(uuid());
        m.setSessionId(sessionId);
        m.setPageId(pageId);
        m.setRole(role);
        m.setContent(content);
        chatRepo.save(m);
    }

    private LearningSession mustSession(String id) {
        return sessionRepo.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("会话不存在: " + id));
    }

    private void touch(LearningSession s) {
        s.setUpdatedAt(Instant.now());
    }

    private String uuid() {
        return UUID.randomUUID().toString();
    }

    private String safe(String s) {
        return s == null ? "" : s.trim();
    }
}
