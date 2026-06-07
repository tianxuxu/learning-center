package com.learnagent.llm;

/**
 * 未配置 LLM_API_KEY 时的本地 mock 返回，保证整条学习流程可以离线跑通。
 * 配置真实 key 后这些内容会被真实模型输出替换。
 */
final class MockResponses {

    private MockResponses() {
    }

    static String forTask(LlmTask task, String userContent) {
        return switch (task) {
            case DIAGNOSE -> diagnose();
            case OUTLINE -> outline();
            case ASSESSMENT_CREATE -> assessmentCreate();
            case ASSESSMENT_GRADE -> assessmentGrade();
            case TUTOR_PAGE -> tutorPage();
            case TUTOR_CHAT -> tutorChat();
        };
    }

    private static String diagnose() {
        return """
                {
                  "needsClarification": false,
                  "questions": [],
                  "profile": {
                    "topic": "(mock 主题)",
                    "level": "BEGINNER",
                    "goal": "快速入门并能动手实践",
                    "knownBackground": [],
                    "knowledgeGaps": ["核心概念", "实践应用"],
                    "preferences": { "style": "example-first", "pace": "normal" },
                    "timeBudgetMinutes": 300
                  },
                  "summary": "[Mock 模式] 已根据你的输入生成学习画像。配置 LLM_API_KEY 后可获得真实诊断与个性化大纲。"
                }
                """;
    }

    private static String outline() {
        return """
                {
                  "title": "[Mock] 学习大纲",
                  "totalMinutes": 90,
                  "nodes": [
                    { "id": "n1", "title": "基础概念与术语", "estimatedMinutes": 20, "order": 1 },
                    { "id": "n2", "title": "核心原理", "estimatedMinutes": 25, "order": 2 },
                    { "id": "n3", "title": "动手实践", "estimatedMinutes": 25, "order": 3 },
                    { "id": "n4", "title": "常见问题与进阶", "estimatedMinutes": 20, "order": 4 }
                  ]
                }
                """;
    }

    private static String assessmentCreate() {
        return """
                {
                  "questions": [
                    {
                      "id": "q1",
                      "type": "single_choice",
                      "stem": "[Mock] 下列关于本主题基础概念的说法，哪一项最准确？",
                      "options": ["选项 A", "选项 B", "选项 C", "选项 D"],
                      "knowledgePoint": "n1",
                      "difficulty": "easy"
                    },
                    {
                      "id": "q2",
                      "type": "short_answer",
                      "stem": "[Mock] 用一两句话概括你学到的核心原理。",
                      "knowledgePoint": "n2",
                      "difficulty": "medium"
                    }
                  ]
                }
                """;
    }

    private static String assessmentGrade() {
        return """
                {
                  "score": 80,
                  "maxScore": 100,
                  "questionResults": [
                    { "questionId": "q1", "correct": true, "feedback": "[Mock] 回答正确，基础概念掌握良好。" },
                    { "questionId": "q2", "correct": true, "feedback": "[Mock] 概括基本到位，可再补充一个例子。" }
                  ],
                  "weaknesses": [
                    { "knowledgePoint": "n2", "title": "核心原理", "severity": "medium", "reason": "[Mock] 建议加强对原理细节的理解。" }
                  ],
                  "profileUpdates": { "mastered": ["n1"], "weak": ["n2"] },
                  "nextSteps": ["[Mock] 复习核心原理章节", "尝试更多实践练习"]
                }
                """;
    }

    private static String tutorPage() {
        return """
                # 本节学习内容（Mock 模式）

                > 当前未配置 `LLM_API_KEY`，以下为占位讲解。配置真实模型后，这里会生成针对你画像的个性化内容。

                ## 一句话定义
                这是该知识点的核心定义示例。

                ## 为什么要学
                - 它是后续内容的基础
                - 在实际工作中应用广泛

                ## 核心讲解
                这里会分段讲解知识点的原理、关键术语与易混淆点。

                ## 举个例子
                通过一个贴近生活的类比帮助你理解抽象概念。

                ## 本节小结
                - 要点一
                - 要点二
                - 要点三

                ## 思考题
                你能用自己的话解释这个概念吗？（先别看答案，试着说说看）
                """;
    }

    private static String tutorChat() {
        return "（Mock 模式）这是一个很好的问题！在我直接解释之前，先想一想：" +
                "你觉得这个概念和你已经知道的哪个知识点最相似？说说你的初步理解，我再顺着你的思路引导。" +
                "（配置 LLM_API_KEY 后可获得真实的苏格拉底式答疑）";
    }
}
