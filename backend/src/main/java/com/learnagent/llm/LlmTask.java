package com.learnagent.llm;

/**
 * 区分不同 Agent 调用场景：决定是否要求 JSON 输出，以及无 key 时 mock 返回什么。
 */
public enum LlmTask {
    DIAGNOSE(true, 0.3),
    OUTLINE(true, 0.4),
    ASSESSMENT_CREATE(true, 0.5),
    ASSESSMENT_GRADE(true, 0.3),
    TUTOR_PAGE(false, 0.7),
    TUTOR_CHAT(false, 0.6);

    private final boolean jsonMode;
    private final double temperature;

    LlmTask(boolean jsonMode, double temperature) {
        this.jsonMode = jsonMode;
        this.temperature = temperature;
    }

    public boolean isJsonMode() {
        return jsonMode;
    }

    public double getTemperature() {
        return temperature;
    }
}
