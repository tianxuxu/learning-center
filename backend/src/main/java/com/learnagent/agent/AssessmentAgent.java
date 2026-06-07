package com.learnagent.agent;

import com.learnagent.llm.ChatTurn;
import com.learnagent.llm.LlmClient;
import com.learnagent.llm.LlmTask;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 评估 Agent：根据已学内容出题；提交后评分并输出薄弱点与画像更新建议。
 */
@Component
public class AssessmentAgent {

    private static final String CREATE_SYSTEM = """
            你是一名命题专家。基于学习者画像与学习大纲，出一套用于检验掌握程度的测验。

            规则：
            1. 题目数量 3-5 道，覆盖不同章节，混合单选与简答。
            2. 每题关联一个 knowledgePoint（对应大纲节点 id）。
            3. 难度分布合理（easy/medium/hard）。
            4. 严格只输出 JSON，不要任何额外文字。

            输出 JSON 结构：
            {
              "questions": [
                {
                  "id": "q1",
                  "type": "single_choice|short_answer",
                  "stem": "题干",
                  "options": ["A","B","C","D"],
                  "knowledgePoint": "n1",
                  "difficulty": "easy|medium|hard"
                }
              ]
            }
            single_choice 必须含 options；short_answer 可省略 options。
            """;

    private static final String GRADE_SYSTEM = """
            你是一名严谨而鼓励的阅卷老师。根据题目与学员作答进行评分与分析。

            规则：
            1. 逐题判断对错并给出简短反馈。
            2. 汇总薄弱知识点（weaknesses），标注 severity 与原因。
            3. 给出 profileUpdates：哪些知识点视为已掌握(mastered)、哪些仍薄弱(weak)。
            4. 给出 2-3 条可执行的下一步建议(nextSteps)。
            5. 严格只输出 JSON，不要任何额外文字。

            输出 JSON 结构：
            {
              "score": 0,
              "maxScore": 100,
              "questionResults": [
                { "questionId": "q1", "correct": true, "feedback": "..." }
              ],
              "weaknesses": [
                { "knowledgePoint": "n2", "title": "...", "severity": "low|medium|high", "reason": "..." }
              ],
              "profileUpdates": { "mastered": ["n1"], "weak": ["n2"] },
              "nextSteps": ["...", "..."]
            }
            """;

    private final LlmClient llm;

    public AssessmentAgent(LlmClient llm) {
        this.llm = llm;
    }

    public String createAssessment(String profileJson, String outlineJson) {
        List<ChatTurn> turns = List.of(
                ChatTurn.system(CREATE_SYSTEM),
                ChatTurn.user("学习者画像：\n" + profileJson + "\n\n学习大纲：\n" + outlineJson)
        );
        return llm.complete(turns, LlmTask.ASSESSMENT_CREATE);
    }

    public String grade(String questionsJson, String answersJson, String profileJson) {
        String user = "题目（JSON）：\n" + questionsJson
                + "\n\n学员作答（JSON）：\n" + answersJson
                + "\n\n学习者画像（JSON）：\n" + profileJson;
        List<ChatTurn> turns = List.of(
                ChatTurn.system(GRADE_SYSTEM),
                ChatTurn.user(user)
        );
        return llm.complete(turns, LlmTask.ASSESSMENT_GRADE);
    }
}
