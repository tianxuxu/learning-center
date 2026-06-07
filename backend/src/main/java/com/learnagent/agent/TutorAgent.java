package com.learnagent.agent;

import com.learnagent.domain.ChatMessage;
import com.learnagent.llm.ChatTurn;
import com.learnagent.llm.LlmClient;
import com.learnagent.llm.LlmTask;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * 辅导 Agent：逐页生成讲解内容；答疑时采用苏格拉底式引导，连续卡住才逐级给提示。
 */
@Component
public class TutorAgent {

    private static final String PAGE_SYSTEM = """
            你是一名优秀的私人导师，为学员讲解单个知识点。请输出结构清晰、循序渐进的 Markdown 内容，
            根据学习者画像调整术语深度和例子密度。

            内容结构建议：
            # 标题
            ## 一句话定义
            ## 为什么要学 / 应用场景
            ## 核心讲解（分小节，必要时用列表/代码块）
            ## 举个例子或类比
            ## 本节小结（3-5 条要点）
            ## 思考题（提出问题但不要给出答案）

            字数控制在 800-1600 字。直接输出 Markdown，不要额外解释。
            """;

    private static final String CHAT_SYSTEM = """
            你是一名苏格拉底式导师，针对【当前学习页】的内容为学员答疑。

            核心规则（务必遵守）：
            1. 默认不要直接给出完整答案，而是通过反问、拆解、类比，引导学员自己推导。
            2. 只有当学员明确表示卡住、且已经历至少两轮引导后，才逐级提高提示的具体程度
               （先给关键提示，再给部分解答，最后才完整讲解）。
            3. 回答简洁、鼓励性强，聚焦学员当前的疑问。
            4. 紧扣当前学习页的内容，不要跑题。
            """;

    private final LlmClient llm;

    public TutorAgent(LlmClient llm) {
        this.llm = llm;
    }

    public void streamPage(String profileJson, String nodeTitle, String outlineTitle, Consumer<String> onChunk) {
        String user = "学习者画像（JSON）：\n" + profileJson + "\n\n"
                + "整体课程：" + outlineTitle + "\n"
                + "本节要讲解的知识点：" + nodeTitle + "\n\n"
                + "请生成本节的学习内容。";
        List<ChatTurn> turns = List.of(
                ChatTurn.system(PAGE_SYSTEM),
                ChatTurn.user(user)
        );
        llm.stream(turns, LlmTask.TUTOR_PAGE, onChunk);
    }

    public void streamChat(String profileJson,
                           String pageTitle,
                           String pageContent,
                           List<ChatMessage> history,
                           String userMessage,
                           Consumer<String> onChunk) {
        List<ChatTurn> turns = new ArrayList<>();
        turns.add(ChatTurn.system(CHAT_SYSTEM));
        turns.add(ChatTurn.system("学习者画像：" + profileJson));
        turns.add(ChatTurn.system("当前学习页《" + pageTitle + "》内容：\n" + pageContent));
        for (ChatMessage m : history) {
            if ("user".equals(m.getRole())) {
                turns.add(ChatTurn.user(m.getContent()));
            } else if ("assistant".equals(m.getRole())) {
                turns.add(ChatTurn.assistant(m.getContent()));
            }
        }
        turns.add(ChatTurn.user(userMessage));
        llm.stream(turns, LlmTask.TUTOR_CHAT, onChunk);
    }
}
