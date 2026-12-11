package com.example.ctx.router;

import com.example.ctx.ctx.Kind;
import com.example.ctx.llm.Task;

/**
 * 路由特征。
 *
 * <p>只放"调用模型之前就能算出来"的量。任何需要先问一次大模型才知道的东西(比如语义难度评分)
 * 都不算特征 —— 那等于先付一次大模型的钱,再决定要不要用大模型。
 *
 * @param toolCount      本轮可见工具数
 * @param retrievalCount 本轮召回的片段数
 * @param turnIndex      会话轮次
 * @param questionChars  问题长度
 * @param hasComplexCue  问题里是否有"为什么/对比/归因/分类/合并/影响"这类多步推理线索
 */
public record RouterFeatures(int toolCount, int retrievalCount, int turnIndex,
                             int questionChars, boolean hasComplexCue) {

    private static final String[] CUES = {"为什么", "对比", "归因", "分类", "合并", "影响", "优先级", "排查"};

    public static RouterFeatures of(Task task) {
        int retrieval = (int) task.items().stream().filter(i -> i.kind() == Kind.RETRIEVAL).count();
        String q = task.question();
        boolean cue = false;
        for (String c : CUES) {
            if (q.contains(c)) {
                cue = true;
                break;
            }
        }
        return new RouterFeatures(task.toolCount(), retrieval, task.turnIndex(), q.length(), cue);
    }
}
