package com.example.ctx.llm;

import com.example.ctx.ctx.ContextItem;
import com.example.ctx.ctx.Kind;

import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;

/**
 * 确定性的任务语料生成器。
 *
 * <p>为什么自己是造语料而不是抓真实的会话:因为要回答的问题不是"我们的线上上下文长什么样",
 * 而是"<b>同一批上下文,换装配策略,结果会不会不一样</b>"。要回答这个,必须让上下文本身在
 * 各组实验里逐字节一致 —— 真实语料做不到,固定 seed 的合成语料可以。
 *
 * <p>语料的形状照着真实 Agent 的上下文来:系统提示词(约 700 token)+ 每个工具约 100 token 的
 * Schema + 记忆摘要 + 10~20 条检索片段 + 10~18 轮历史 + 当前问题。总量落在 6k~11k,
 * 刚好跨过"大模型有效注意力"那条线,这样"全量直塞"的失败模式才看得见。
 */
public final class TaskCorpus {

    private static final String[] QUESTION_TEMPLATES = {
            "昨天 14:00 之后订单服务的 5xx 为什么涨了?",
            "把过去 7 天的对账差异按商户归一下类。",
            "这个 SKU 的退款率比同类高,可能是什么原因?",
            "帮我查一下 KB-4021 这个工单最后是怎么处理的。",
            "为什么重试之后金额还是不对?",
            "对比一下两版优惠券规则对 GMV 的影响。",
            "用户 8811 的登录失败是风控拦截还是密码错误?",
            "把这批库存告警按仓库合并,给出优先级。",
            "上一次灰度发布之后哪几个接口的 P99 变差了?",
            "这些日志里有没有出现重复扣款的痕迹?"
    };

    private TaskCorpus() {
    }

    public static List<Task> generate(int count, long seed) {
        SplittableRandom rnd = new SplittableRandom(seed);
        List<Task> tasks = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            String id = "T" + String.format("%04d", i + 1);
            // 难度分布 55% / 30% / 15%,贴近真实流量里"多少请求其实不需要大模型"
            int roll = rnd.nextInt(100);
            int difficulty = roll < 55 ? 1 : (roll < 85 ? 2 : 3);

            // 特征与难度"相关但不决定":难的题往往工具更多、召回更多、历史更长。
            // 这层相关性正是路由能工作的原因,也是它一定会错的原因。
            int tools = switch (difficulty) {
                case 1 -> 2 + rnd.nextInt(3);
                case 2 -> 4 + rnd.nextInt(4);
                default -> 7 + rnd.nextInt(4);
            };
            int turnIndex = switch (difficulty) {
                case 1 -> 8 + rnd.nextInt(5);
                case 2 -> 12 + rnd.nextInt(5);
                default -> 16 + rnd.nextInt(7);
            };
            int retrievalCount = switch (difficulty) {
                case 1 -> 8 + rnd.nextInt(5);
                case 2 -> 12 + rnd.nextInt(5);
                default -> 16 + rnd.nextInt(7);
            };

            List<ContextItem> items = new ArrayList<>();
            items.add(new ContextItem("sys", Kind.SYSTEM,
                    "你是订单域运维助手。只依据给定片段回答,数字必须带来源编号。",
                    680 + rnd.nextInt(240), 0));
            for (int t = 1; t <= tools; t++) {
                items.add(new ContextItem(String.format("tool:%02d", t), Kind.TOOL_SCHEMA,
                        "工具 t" + t + " 的 JSON Schema(参数、约束、示例)", 84 + rnd.nextInt(46), 0));
            }
            items.add(new ContextItem("mem", Kind.MEMORY,
                    "记忆摘要:该商户上月有一次对账差异,原因是汇率取整。",
                    240 + rnd.nextInt(200), 0));

            List<String> retrievalIds = new ArrayList<>();
            // 顺序按最佳实践排:稳定头 → 记忆 → 历史 → 检索 → 问题。
            // 检索紧贴问题放,是为了让"尾部截断"这类朴素实现至少还能保住证据 ——
            // 如果检索排在历史前面,截断会把证据整段砍掉,那是布局的锅,不是策略的锅。
            for (int k = 1; k <= turnIndex; k++) {
                items.add(new ContextItem("turn:" + String.format("%02d", k), Kind.TURN,
                        "历史第 " + k + " 轮:用户提问与助手回答(含一次工具调用结果)",
                        150 + rnd.nextInt(230), turnIndex - k));
            }
            for (int r = 0; r < retrievalCount; r++) {
                String rid = "KB-" + (1200 + i * 31 + r);
                retrievalIds.add(rid);
                items.add(new ContextItem(rid, Kind.RETRIEVAL,
                        "知识片段 " + rid + ":与订单/对账/告警相关的业务描述与统计口径。",
                        110 + rnd.nextInt(170), r));
            }
            String question = QUESTION_TEMPLATES[i % QUESTION_TEMPLATES.length];
            items.add(new ContextItem("q", Kind.QUESTION, question, 38 + rnd.nextInt(30), 0));

            // 关键证据 = 重排后的前 6 条里的 2~3 条。
            // 这个约束照抄真实 RAG:证据之所以叫证据,是因为它排在前几名,
            // 而不是因为它在知识库里"恰好存在"。
            int pool = Math.min(6, retrievalIds.size());
            int need = 2 + rnd.nextInt(2);
            List<String> evidence = new ArrayList<>();
            while (evidence.size() < need) {
                String pick = retrievalIds.get(rnd.nextInt(pool));
                if (!evidence.contains(pick)) {
                    evidence.add(pick);
                }
            }

            // 约 18% 的任务需要"上次说过的那件事"——这类任务丢了记忆摘要就答不了
            boolean needsMemory = rnd.nextInt(100) < 18;
            tasks.add(new Task(id, question, items, evidence, difficulty, tools, turnIndex,
                    needsMemory, 180 + rnd.nextInt(220)));
        }
        return tasks;
    }
}
