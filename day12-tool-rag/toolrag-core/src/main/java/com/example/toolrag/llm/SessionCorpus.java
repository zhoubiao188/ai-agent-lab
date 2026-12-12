package com.example.toolrag.llm;

import com.example.toolrag.catalog.Domain;
import com.example.toolrag.catalog.ToolCatalog;
import com.example.toolrag.catalog.ToolSpec;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * 会话语料:60 个会话 × 4 轮 = 240 轮。
 *
 * <p>三类 query 按比例混合,这不是为了"难",而是因为线上就长这样:
 * <ul>
 *   <li>明确指令(约 62%):带对象词,检索应该有把握;</li>
 *   <li>模糊追问(约 18%):"还是刚才那个",检索基本无信号;</li>
 *   <li>中途换域(约 20%):前三轮聊退款,第四轮突然问运单 —— 粘性策略的坟场。</li>
 * </ul>
 */
public final class SessionCorpus {

    public static final int SESSIONS = 60;
    public static final int TURNS_PER_SESSION = 4;

    private static final String[] VAGUE = {
            "刚才那个继续处理一下",
            "上一件事弄完了吗",
            "还是刚才那个,再弄一下",
            "嗯,接着来",
            "这个再确认一下",
    };

    private static final String[] NOISE = {
            "", "客户在催", "急", "别搞错了", "走流程就行", "顺便记一下",
    };

    private SessionCorpus() {
    }

    public static List<Session> generate(int sessions, long seed) {
        return generate(sessions, seed, 0.18);
    }

    /**
     * @param vagueRate 模糊追问占比。线上这个比例决定了"核心集"值不值得:
     *                  比例低时核心集只是一堆干扰项,比例高时它是唯一的兜底。
     */
    public static List<Session> generate(int sessions, long seed, double vagueRate) {
        ToolCatalog catalog = ToolCatalog.standard();
        Random rnd = new Random(seed);
        List<Session> out = new ArrayList<>(sessions);
        Domain[] domains = Domain.values();

        for (int s = 0; s < sessions; s++) {
            Domain domain = domains[rnd.nextInt(domains.length)];
            List<Turn> turns = new ArrayList<>(TURNS_PER_SESSION);
            List<String> previous = List.of();
            String topic = domain.label();

            for (int t = 0; t < TURNS_PER_SESSION; t++) {
                boolean switchDomain = t > 0 && rnd.nextDouble() < 0.20;
                if (switchDomain) {
                    Domain next = domains[rnd.nextInt(domains.length)];
                    if (next != domain) {
                        domain = next;
                        topic = domain.label() + "→" + next.label();
                    }
                }
                boolean vague = t > 0 && rnd.nextDouble() < vagueRate;
                List<String> required = pickRequired(catalog, domain, rnd, previous);

                String query;
                if (vague) {
                    query = VAGUE[rnd.nextInt(VAGUE.length)];
                    required = previous.isEmpty() ? required : previous;
                } else {
                    ToolSpec primary = catalog.require(required.get(0));
                    String base = primary.triggers().get(rnd.nextInt(primary.triggers().size()));
                    String noise = NOISE[rnd.nextInt(NOISE.length)];
                    query = noise.isEmpty() ? base : base + "," + noise;
                }

                turns.add(new Turn(t, query, required, vague));
                previous = required;
            }
            out.add(new Session("s%02d".formatted(s), topic, List.copyOf(turns)));
        }
        return out;
    }

    /** 主工具 + 25% 概率追加一个同族的第二个动作(先查后改是线上最常见的组合)。 */
    private static List<String> pickRequired(ToolCatalog catalog, Domain domain, Random rnd, List<String> previous) {
        if (!previous.isEmpty() && rnd.nextDouble() < 0.25) {
            return previous;
        }
        int obj = rnd.nextInt(domain.objectKeys().size());
        int verb = rnd.nextInt(4);
        String objKey = domain.objectKeys().get(obj);
        String id = domain.key() + "." + objKey + "." + verbKey(verb);
        if (rnd.nextDouble() < 0.25) {
            int second = (verb + 1 + rnd.nextInt(3)) % 4;
            List<String> pair = List.of(id, domain.key() + "." + objKey + "." + verbKey(second));
            return pair;
        }
        return List.of(catalog.require(id).id());
    }

    private static String verbKey(int i) {
        return switch (i) {
            case 0 -> "create";
            case 1 -> "query";
            case 2 -> "update";
            default -> "cancel";
        };
    }
}
