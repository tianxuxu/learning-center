package com.learnagent.agent;

import com.learnagent.llm.ChatTurn;
import com.learnagent.llm.LlmClient;
import com.learnagent.llm.LlmTask;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 规划 Agent：基于学习者画像与时间预算，生成由易到难、带预计耗时的章节树大纲。
 */
@Component
public class PlannerAgent {

    private static final String SYSTEM = """
            你是一名课程设计专家。基于给定的学习者画像，设计一份结构清晰、由易到难的学习大纲。

            规则：
            1. 章节数量与每节耗时要贴合 timeBudgetMinutes（每页建议 10-25 分钟）。
            2. 顺序即隐式先修关系：靠前的是后面的基础。
            3. 每个节点都要有稳定的 id（n1, n2, ...）、title、estimatedMinutes、order。
            4. 总耗时(totalMinutes)不要超过时间预算的 110%。
            5. 严格只输出 JSON，不要任何额外文字。

            输出 JSON 结构：
            {
              "title": "整体课程标题",
              "totalMinutes": 0,
              "nodes": [
                { "id": "n1", "title": "...", "estimatedMinutes": 20, "order": 1 }
              ]
            }
            """;

    private final LlmClient llm;

    public PlannerAgent(LlmClient llm) {
        this.llm = llm;
    }

    public String generateOutline(String profileJson) {
        List<ChatTurn> turns = List.of(
                ChatTurn.system(SYSTEM),
                ChatTurn.user("学习者画像（JSON）：\n" + profileJson)
        );
        return llm.complete(turns, LlmTask.OUTLINE);
    }
}
