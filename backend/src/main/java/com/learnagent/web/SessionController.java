package com.learnagent.web;

import com.learnagent.domain.ChatMessage;
import com.learnagent.domain.LessonPage;
import com.learnagent.dto.Requests;
import com.learnagent.service.LearningOrchestrator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.function.Consumer;

@RestController
@RequestMapping("/api/sessions")
public class SessionController {

    private static final Logger log = LoggerFactory.getLogger(SessionController.class);

    private final LearningOrchestrator orchestrator;
    private final ExecutorService sseExecutor;

    public SessionController(LearningOrchestrator orchestrator, ExecutorService sseExecutor) {
        this.orchestrator = orchestrator;
        this.sseExecutor = sseExecutor;
    }

    // Step 1
    @PostMapping
    public Map<String, Object> create(@RequestBody Requests.CreateSession req) {
        return orchestrator.createSession(req);
    }

    @PostMapping("/{id}/clarify")
    public Map<String, Object> clarify(@PathVariable String id, @RequestBody Requests.Clarify req) {
        return orchestrator.clarify(id, req);
    }

    // Step 2
    @PostMapping("/{id}/outline")
    public Map<String, Object> generateOutline(@PathVariable String id) {
        return orchestrator.generateOutline(id);
    }

    @PatchMapping("/{id}/outline")
    public Map<String, Object> patchOutline(@PathVariable String id, @RequestBody Requests.OutlinePatch req) {
        return orchestrator.patchOutline(id, req);
    }

    // Step 3 - 学习页（SSE 流式生成）
    @GetMapping("/{id}/pages/{nodeId}")
    public SseEmitter getPage(@PathVariable String id, @PathVariable String nodeId) {
        SseEmitter emitter = new SseEmitter(120_000L);
        sseExecutor.submit(() -> {
            try {
                LessonPage page = orchestrator.streamPage(id, nodeId, chunkSender(emitter));
                emitter.send(SseEmitter.event().name("done").data(Map.of(
                        "pageId", page.getId(),
                        "outlineNodeId", page.getOutlineNodeId(),
                        "title", page.getTitle(),
                        "status", page.getStatus()
                )));
                emitter.complete();
            } catch (Exception e) {
                completeWithError(emitter, e);
            }
        });
        return emitter;
    }

    @PatchMapping("/{id}/pages/{pageId}")
    public Map<String, Object> updatePageStatus(@PathVariable String id,
                                                @PathVariable String pageId,
                                                @RequestBody Requests.PageStatus req) {
        LessonPage page = orchestrator.updatePageStatus(id, pageId, req);
        return Map.of("pageId", page.getId(), "status", page.getStatus());
    }

    // Step 3 - 答疑（SSE 流式）
    @PostMapping("/{id}/pages/{pageId}/chat")
    public SseEmitter chat(@PathVariable String id,
                           @PathVariable String pageId,
                           @RequestBody Requests.Chat req) {
        SseEmitter emitter = new SseEmitter(120_000L);
        sseExecutor.submit(() -> {
            try {
                orchestrator.streamChat(id, pageId, req.message(), chunkSender(emitter));
                emitter.send(SseEmitter.event().name("done").data(Map.of("ok", true)));
                emitter.complete();
            } catch (Exception e) {
                completeWithError(emitter, e);
            }
        });
        return emitter;
    }

    @GetMapping("/{id}/pages/{pageId}/chat")
    public List<ChatMessage> chatHistory(@PathVariable String id, @PathVariable String pageId) {
        return orchestrator.pageChatHistory(id, pageId);
    }

    // Step 4 - 测验
    @PostMapping("/{id}/assessment")
    public Map<String, Object> createAssessment(@PathVariable String id) {
        return orchestrator.createAssessment(id);
    }

    @PostMapping("/{id}/assessment/{aid}/submit")
    public Map<String, Object> submitAssessment(@PathVariable String id,
                                                @PathVariable String aid,
                                                @RequestBody Requests.SubmitAssessment req) {
        return orchestrator.submitAssessment(id, aid, req);
    }

    // 会话快照（刷新恢复）
    @GetMapping("/{id}")
    public Map<String, Object> snapshot(@PathVariable String id) {
        return orchestrator.sessionSnapshot(id);
    }

    // ---------- SSE 工具 ----------

    private Consumer<String> chunkSender(SseEmitter emitter) {
        return chunk -> {
            try {
                emitter.send(SseEmitter.event().name("chunk").data(Map.of("text", chunk)));
            } catch (IOException e) {
                throw new RuntimeException("SSE 发送失败", e);
            }
        };
    }

    private void completeWithError(SseEmitter emitter, Exception e) {
        log.warn("SSE 流式处理出错: {}", e.getMessage());
        try {
            emitter.send(SseEmitter.event().name("error").data(Map.of("message",
                    e.getMessage() == null ? "生成失败" : e.getMessage())));
        } catch (IOException ignore) {
            // ignore
        }
        emitter.complete();
    }
}
