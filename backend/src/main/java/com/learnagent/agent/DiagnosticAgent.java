package com.learnagent.agent;

import com.learnagent.domain.LearningSession;
import com.learnagent.llm.ChatTurn;
import com.learnagent.llm.LlmClient;
import com.learnagent.llm.LlmTask;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * 诊断 Agent：判断输入是否充分，必要时反问 1-3 个高价值问题，并输出结构化学习者画像。
 */
@Component
public class DiagnosticAgent {

    private static final String SYSTEM = """
            你是一名资深的学习规划诊断师。根据学员提供的【话题/当前程度/学习周期/每日可用时间】以及多轮澄清记录，
            判断信息是否足以制定个性化学习计划。

            规则：
            1. 若信息已足够，needsClarification 设为 false，questions 为空数组。
            2. 若信息不足，提出 1-3 个最有价值的问题（questions），避免过度提问。
            3. 无论是否需要澄清，都要基于已知信息尽力填充 profile。
            4. timeBudgetMinutes = 周期内的总可用分钟数（按周期与每日时间估算）。
            5. 严格只输出 JSON，不要任何额外文字。

            输出 JSON 结构：
            {
              "needsClarification": true/false,
              "questions": ["问题1", "问题2"],
              "profile": {
                "topic": "",
                "level": "BEGINNER|INTERMEDIATE|ADVANCED",
                "goal": "",
                "knownBackground": [],
                "knowledgeGaps": [],
                "preferences": { "style": "example-first|theory-first", "pace": "slow|normal|fast" },
                "timeBudgetMinutes": 0
              },
              "summary": "用一两句话向学员复述你理解的学习目标"
            }
            """;

    private final LlmClient llm;

    public DiagnosticAgent(LlmClient llm) {
        this.llm = llm;
    }

    public String diagnose(LearningSession session, List<ChatTurn> clarifyHistory, boolean forceComplete) {
        List<ChatTurn> turns = new ArrayList<>();
        turns.add(ChatTurn.system(SYSTEM));

        StringBuilder intake = new StringBuilder();
        intake.append("学习话题：").append(session.getTopic()).append("\n");
        intake.append("当前程度：").append(session.getLevel()).append("\n");
        intake.append("学习周期：").append(session.getPeriod()).append("\n");
        intake.append("每日可用时间(分钟)：").append(session.getDailyMinutes()).append("\n");
        if (forceComplete) {
            intake.append("\n注意：澄清轮次已达上限，请直接 needsClarification=false 并基于现有信息合成画像。");
        }
        turns.add(ChatTurn.user(intake.toString()));
        turns.addAll(clarifyHistory);

        return llm.complete(turns, LlmTask.DIAGNOSE);
    }
}
