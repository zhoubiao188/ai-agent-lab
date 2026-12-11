package com.example.ctx.llm;

import com.example.ctx.ctx.ContextItem;
import com.example.ctx.ctx.Kind;

import java.util.ArrayList;
import java.util.List;

/**
 * 一个待执行的任务。
 *
 * <p>{@code requiredEvidence} 是这个任务"必须看到才能答对"的检索片段 id。
 * 有了它,"上下文压缩有没有把关键信息压没"才是一个<b>可测量</b>的问题,
 * 否则只能靠人肉看回答,样本量永远是 10 条。
 *
 * @param id            任务 id,同时是确定性随机源(同一个任务必须每次都跑出同样结果)
 * @param question      用户问题
 * @param items         这一轮可用的全部上下文片段(按自然顺序:系统/工具/记忆/检索/历史/问题)
 * @param requiredEvidence 必须保留的检索片段 id
 * @param difficulty    真实难度,1=小模型够用,2=要中模型,3=只有大模型能答对
 * @param toolCount     本轮可见的工具数,路由特征之一
 * @param turnIndex     当前是第几轮
 * @param needsMemory   这个任务是否依赖记忆摘要(跨轮指代/上次结论),丢了就答不了
 * @param outputTokens  预期输出 token
 */
public record Task(String id,
                   String question,
                   List<ContextItem> items,
                   List<String> requiredEvidence,
                   int difficulty,
                   int toolCount,
                   int turnIndex,
                   boolean needsMemory,
                   int outputTokens) {

    public Task {
        items = List.copyOf(items);
        requiredEvidence = List.copyOf(requiredEvidence);
    }

    public ContextItem questionItem() {
        return items.stream().filter(i -> i.kind() == Kind.QUESTION).findFirst()
                .orElseThrow(() -> new IllegalStateException("任务没有 QUESTION 片段: " + id));
    }

    /** 把系统提示词改成带一次性随机串的版本 —— 用来复现"我们自己把缓存弄坏了"这个事故。 */
    public Task withPrefixNonce(String nonce) {
        List<ContextItem> mutated = new ArrayList<>(items.size());
        for (ContextItem it : items) {
            if (it.kind() == Kind.SYSTEM) {
                mutated.add(new ContextItem(it.id(), it.kind(),
                        it.text() + " 请求追踪号:" + nonce, it.tokens() + 12, it.age()));
            } else {
                mutated.add(it);
            }
        }
        return new Task(id, question, mutated, requiredEvidence, difficulty, toolCount, turnIndex,
                needsMemory, outputTokens);
    }

    public Task withQuestion(String q) {
        List<ContextItem> mutated = new ArrayList<>(items);
        ContextItem old = questionItem();
        mutated.set(mutated.indexOf(old), new ContextItem(old.id(), old.kind(), q, old.tokens(), 0));
        return new Task(id, q, mutated, requiredEvidence, difficulty, toolCount, turnIndex,
                needsMemory, outputTokens);
    }
}
