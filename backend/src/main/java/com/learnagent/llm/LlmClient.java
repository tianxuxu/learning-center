package com.learnagent.llm;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.learnagent.config.LlmProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.function.Consumer;
import java.util.stream.Stream;

/**
 * OpenAI 兼容的 Chat Completions 客户端，仅依赖 JDK HttpClient + Jackson。
 * 支持同步返回与 SSE 流式返回；未配置 api-key 时回退到本地 mock。
 */
@Component
public class LlmClient {

    private static final Logger log = LoggerFactory.getLogger(LlmClient.class);

    private final LlmProperties props;
    private final ObjectMapper mapper = new ObjectMapper();
    private final HttpClient http;

    public LlmClient(LlmProperties props) {
        this.props = props;
        this.http = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(15))
                .build();
    }

    /**
     * 同步调用，返回模型输出文本（JSON 任务时为 JSON 字符串）。
     */
    public String complete(List<ChatTurn> turns, LlmTask task) {
        if (props.useMock()) {
            log.info("[LLM mock] task={} 返回本地占位内容", task);
            return MockResponses.forTask(task, lastUser(turns));
        }
        try {
            String body = buildRequestBody(turns, task, false);
            HttpRequest request = baseRequest()
                    .POST(HttpRequest.BodyPublishers.ofString(body))
                    .build();
            HttpResponse<String> resp = http.send(request, HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() / 100 != 2) {
                throw new LlmException("LLM 返回 " + resp.statusCode() + ": " + resp.body());
            }
            JsonNode root = mapper.readTree(resp.body());
            return root.path("choices").path(0).path("message").path("content").asText("");
        } catch (LlmException e) {
            throw e;
        } catch (Exception e) {
            throw new LlmException("调用 LLM 失败: " + e.getMessage(), e);
        }
    }

    /**
     * 流式调用，逐段把内容增量推给 onChunk。
     */
    public void stream(List<ChatTurn> turns, LlmTask task, Consumer<String> onChunk) {
        if (props.useMock()) {
            String mock = MockResponses.forTask(task, lastUser(turns));
            streamMock(mock, onChunk);
            return;
        }
        try {
            String body = buildRequestBody(turns, task, true);
            HttpRequest request = baseRequest()
                    .POST(HttpRequest.BodyPublishers.ofString(body))
                    .build();
            HttpResponse<Stream<String>> resp = http.send(request, HttpResponse.BodyHandlers.ofLines());
            if (resp.statusCode() / 100 != 2) {
                String err = resp.body().reduce("", (a, b) -> a + b);
                throw new LlmException("LLM 流式返回 " + resp.statusCode() + ": " + err);
            }
            try (Stream<String> lines = resp.body()) {
                lines.forEach(line -> handleSseLine(line, onChunk));
            }
        } catch (LlmException e) {
            throw e;
        } catch (Exception e) {
            throw new LlmException("调用 LLM 流式接口失败: " + e.getMessage(), e);
        }
    }

    private void handleSseLine(String line, Consumer<String> onChunk) {
        if (line == null || line.isBlank()) {
            return;
        }
        String data = line.startsWith("data:") ? line.substring(5).trim() : line.trim();
        if (data.equals("[DONE]")) {
            return;
        }
        try {
            JsonNode node = mapper.readTree(data);
            String delta = node.path("choices").path(0).path("delta").path("content").asText("");
            if (!delta.isEmpty()) {
                onChunk.accept(delta);
            }
        } catch (Exception ignore) {
            // 非 JSON 行（注释/心跳）直接忽略
        }
    }

    private void streamMock(String text, Consumer<String> onChunk) {
        int step = 24;
        for (int i = 0; i < text.length(); i += step) {
            onChunk.accept(text.substring(i, Math.min(text.length(), i + step)));
            try {
                Thread.sleep(20);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
        }
    }

    private HttpRequest.Builder baseRequest() {
        return HttpRequest.newBuilder()
                .uri(URI.create(trimSlash(props.getBaseUrl()) + "/chat/completions"))
                .timeout(Duration.ofSeconds(props.getTimeoutSeconds()))
                .header("Content-Type", "application/json")
                .header("Authorization", "Bearer " + props.getApiKey());
    }

    private String buildRequestBody(List<ChatTurn> turns, LlmTask task, boolean stream) {
        ObjectNode root = mapper.createObjectNode();
        root.put("model", props.getModel());
        root.put("temperature", task.getTemperature());
        root.put("max_tokens", props.getMaxTokens());
        root.put("stream", stream);
        if (task.isJsonMode()) {
            ObjectNode rf = root.putObject("response_format");
            rf.put("type", "json_object");
        }
        ArrayNode messages = root.putArray("messages");
        for (ChatTurn t : turns) {
            ObjectNode m = messages.addObject();
            m.put("role", t.role());
            m.put("content", t.content());
        }
        return root.toString();
    }

    private String lastUser(List<ChatTurn> turns) {
        for (int i = turns.size() - 1; i >= 0; i--) {
            if ("user".equals(turns.get(i).role())) {
                return turns.get(i).content();
            }
        }
        return "";
    }

    private String trimSlash(String s) {
        return s.endsWith("/") ? s.substring(0, s.length() - 1) : s;
    }
}
