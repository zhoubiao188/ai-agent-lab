package com.example.toolrag.retrieve;

import com.example.toolrag.catalog.ToolCatalog;
import com.example.toolrag.catalog.ToolSpec;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 工具检索:BM25 + 中日韩字符 uni/bi-gram 切分,零依赖、零训练。
 *
 * <p>为什么不上向量检索:工具描述的语义重复度极高(同一个对象的四个动作描述
 * 只差一个动词),向量模型会把它们挤在一起,反而不如字面匹配好用。工具检索
 * 的关键指标不是"语义相似",是<b>那一个工具有没有进候选</b>。
 */
public final class Bm25 {

    private static final double K1 = 1.2;
    private static final double B = 0.75;

    private final List<ToolSpec> tools;
    private final List<Map<String, Integer>> tfs;
    private final Map<String, Integer> df;
    private final double avgLen;

    public Bm25(List<ToolSpec> tools) {
        this.tools = List.copyOf(tools);
        this.tfs = new ArrayList<>(tools.size());
        this.df = new HashMap<>();
        long totalLen = 0;
        for (ToolSpec t : this.tools) {
            List<String> toks = docTokens(t);
            totalLen += toks.size();
            Map<String, Integer> tf = new HashMap<>();
            for (String tok : toks) {
                tf.merge(tok, 1, Integer::sum);
            }
            tfs.add(tf);
            for (String tok : tf.keySet()) {
                df.merge(tok, 1, Integer::sum);
            }
        }
        this.avgLen = tools.isEmpty() ? 1 : totalLen / (double) tools.size();
    }

    public static Bm25 of(ToolCatalog catalog) {
        return new Bm25(catalog.tools());
    }

    /** 文档侧:名称多算一遍(名称命中比描述命中更值钱),再加描述 + 对象名 + 域标签。 */
    private static List<String> docTokens(ToolSpec t) {
        List<String> out = new ArrayList<>();
        out.addAll(tokenize(t.name()));
        out.addAll(tokenize(t.name()));
        out.addAll(tokenize(t.objectLabel()));
        out.addAll(tokenize(t.desc()));
        out.addAll(tokenize(t.domainLabel()));
        return out;
    }

    /**
     * 切词:拉丁/数字按词,中文按"单字 + 相邻二字"。
     *
     * <p>不做分词是刻意的:业务词表天天变,维护词典的成本比这点召回损失高得多。
     * 单字会把"的""了"这类高频字带进来,BM25 的 idf 会把它们的权重压到接近 0。
     */
    public static List<String> tokenize(String text) {
        List<String> out = new ArrayList<>();
        if (text == null || text.isEmpty()) {
            return out;
        }
        StringBuilder latin = new StringBuilder();
        List<Integer> cjk = new ArrayList<>();
        for (int i = 0; i < text.length(); ) {
            int cp = text.codePointAt(i);
            i += Character.charCount(cp);
            if (Character.isLetterOrDigit(cp) && cp < 128) {
                flushCjk(cjk, out);
                latin.appendCodePoint(Character.toLowerCase(cp));
            } else if (isCjk(cp)) {
                flushLatin(latin, out);
                cjk.add(cp);
            } else {
                flushLatin(latin, out);
                flushCjk(cjk, out);
            }
        }
        flushLatin(latin, out);
        flushCjk(cjk, out);
        return out;
    }

    private static boolean isCjk(int cp) {
        Character.UnicodeScript s = Character.UnicodeScript.of(cp);
        return s == Character.UnicodeScript.HAN
                || s == Character.UnicodeScript.HIRAGANA
                || s == Character.UnicodeScript.KATAKANA
                || s == Character.UnicodeScript.HANGUL;
    }

    private static void flushLatin(StringBuilder latin, List<String> out) {
        if (latin.length() > 0) {
            out.add(latin.toString());
            latin.setLength(0);
        }
    }

    private static void flushCjk(List<Integer> cjk, List<String> out) {
        for (int i = 0; i < cjk.size(); i++) {
            out.add(new String(Character.toChars(cjk.get(i))));
            if (i + 1 < cjk.size()) {
                out.add(new String(Character.toChars(cjk.get(i))) + new String(Character.toChars(cjk.get(i + 1))));
            }
        }
        cjk.clear();
    }

    /** 每个工具对这条 query 的分数,按工具 id 索引。检索不出东西时全为 0。 */
    public Map<String, Double> scores(String query) {
        List<String> q = tokenize(query);
        int n = tools.size();
        Map<String, Double> out = new LinkedHashMap<>();
        if (q.isEmpty()) {
            for (ToolSpec t : tools) {
                out.put(t.id(), 0.0);
            }
            return out;
        }
        for (int i = 0; i < n; i++) {
            Map<String, Integer> tf = tfs.get(i);
            double len = tf.values().stream().mapToInt(Integer::intValue).sum();
            double score = 0;
            for (String term : q) {
                Integer f = tf.get(term);
                if (f == null) {
                    continue;
                }
                int d = df.getOrDefault(term, 0);
                double idf = Math.log(1 + (n - d + 0.5) / (d + 0.5));
                double denom = f + K1 * (1 - B + B * len / avgLen);
                score += idf * f * (K1 + 1) / denom;
            }
            out.put(tools.get(i).id(), score);
        }
        return out;
    }

    public List<Scored> rank(String query, int limit) {
        Map<String, Double> sc = scores(query);
        List<Scored> list = new ArrayList<>(tools.size());
        for (ToolSpec t : tools) {
            list.add(new Scored(t, sc.getOrDefault(t.id(), 0.0)));
        }
        list.sort(null);
        return limit >= list.size() ? list : list.subList(0, limit);
    }
}
