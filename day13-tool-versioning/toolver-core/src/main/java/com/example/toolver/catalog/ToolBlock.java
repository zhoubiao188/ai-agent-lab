package com.example.toolver.catalog;

import com.example.toolver.cache.Seg;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * 一个已发布的工具块:版本号 + 排布好的段序列。
 *
 * <p>这个对象是"发布物"。它一旦发出去,字节就不能再变 —— 变一个字,
 * 所有钉在它上面的会话下次请求就全部重建。所以它是不可变的,要改就发新版本。
 *
 * <p>块内分三段:{@code frozen} 冻结点(所有会话共用,承诺不改)、{@code middle}
 * 活动工具(会话各自的子集从这里挑)、{@code tail} 弃用区(要删但还留着的壳)。
 *
 * <p>{@code frozenDigest} 是这里最微妙的一处:冻结点段的缓存 key 不能只写
 * "f:core",要带上它自己的内容指纹。不然一旦有人偷偷改了某个冻结工具,
 * key 不变、内容变了,缓存会拿旧字节去比对新请求 —— 那是比不命中更糟的事。
 */
public record ToolBlock(
        int version,
        Layout layout,
        boolean byName,
        List<ToolDef> frozen,
        List<ToolDef> middle,
        List<ToolDef> tail) {

    public int tokens() {
        int sum = 0;
        for (ToolDef t : frozen) {
            sum += t.tokens();
        }
        for (ToolDef t : middle) {
            sum += t.tokens();
        }
        for (ToolDef t : tail) {
            sum += t.tokens();
        }
        return sum + 4;
    }

    /** 冻结点占的 token:版本化能成立,靠的就是这一段在所有版本里字节相同。 */
    public int frozenTokens() {
        return frozen.stream().mapToInt(ToolDef::tokens).sum();
    }

    public List<String> ids() {
        List<String> out = new ArrayList<>(frozen.size() + middle.size() + tail.size());
        for (ToolDef t : frozen) {
            out.add(t.id());
        }
        for (ToolDef t : middle) {
            out.add(t.id());
        }
        for (ToolDef t : tail) {
            out.add(t.id());
        }
        return out;
    }

    /** 还能不能被调用:弃用区里的也能调,只是会告警。 */
    public boolean callable(String id) {
        return find(frozen, id) != null || find(middle, id) != null || find(tail, id) != null;
    }

    /** 还"活着"的工具(不含弃用)。判断墓碑有没有生效,用这个。 */
    public boolean has(String id) {
        ToolDef t = find(middle, id);
        return t != null && !t.deprecated();
    }

    public ToolDef find(String id) {
        ToolDef t = find(frozen, id);
        if (t == null) {
            t = find(middle, id);
        }
        if (t == null) {
            t = find(tail, id);
        }
        return t;
    }

    private static ToolDef find(List<ToolDef> xs, String id) {
        for (ToolDef t : xs) {
            if (t.id().equals(id)) {
                return t;
            }
        }
        return null;
    }

    /** 冻结点段的内容指纹。它变了,说明"不许改"的纪律被破了。 */
    public String frozenDigest() {
        long h = 17;
        for (ToolDef t : frozen) {
            h = h * 31 + t.segKey().hashCode();
        }
        return Long.toHexString(h);
    }

    /** 一个工具子集的内容指纹:同一个会话换了版本、或者子集里有个工具被改了,它都会变。 */
    public static String digestOf(List<ToolDef> tools) {
        long h = 19;
        for (ToolDef t : tools) {
            h = h * 31 + t.segKey().hashCode();
        }
        return Long.toHexString(h);
    }

    /**
     * 把一个会话的工具 id 列表解析成当前版本里的定义。
     *
     * <p>找不到的直接丢掉 —— 这一条很重要:被删的工具在下一轮就该从工具块里消失,
     * 而不是拿老定义继续占位置。它一消失,子集里它后面的工具全部前移一位,
     * 缓存就断在它原来的位置。这就是"删除在中间挖了个洞"在字节层面的样子。
     */
    public List<ToolDef> resolve(List<String> subsetIds, List<ToolDef> fallback) {
        List<ToolDef> out = new ArrayList<>(subsetIds.size());
        for (ToolDef f : fallback) {
            ToolDef t = find(f.id());
            if (t != null) {
                out.add(t);
            }
        }
        // 按当前版本的顺序重排:一次"重排"变更就是在这里体现的。
        out.sort(byName ? Comparator.comparing(ToolDef::name) : Comparator.comparing(ToolDef::id));
        return out;
    }

    /**
     * 会话级工具子集:从活动工具里挑 k 个,按 id 排。
     *
     * <p>这就是 Day 12 那个"粘性工具集" —— 一个会话从头到尾用同一批工具。
     * 它带来一个这里必须面对的后果:<b>工具块不再是全局共享的一段</b>,
     * 每个会话都有自己的版本。于是在一次发布面前,要重建的不是"一份工具块",
     * 是活着的每一个会话那一份。
     */
    public List<ToolDef> subset(long seed, int k) {
        List<ToolDef> pool = new ArrayList<>();
        for (ToolDef t : middle) {
            if (!t.deprecated()) {
                pool.add(t);
            }
        }
        List<ToolDef> out = new ArrayList<>(k);
        for (int i = 0; i < k && !pool.isEmpty(); i++) {
            long r = com.example.toolver.util.Rng.mix(seed * 31L + i * 977L + version);
            int idx = (int) Math.floorMod(r, pool.size());
            out.add(pool.remove(idx));
        }
        out.sort(byName ? Comparator.comparing(ToolDef::name) : Comparator.comparing(ToolDef::id));
        return out;
    }

    /** 一个会话实际发出去的头部段序列。冻结点永远在最前,它是全局共用的那一段。 */
    public List<Seg> head(List<ToolDef> sessionSubset) {
        List<Seg> out = new ArrayList<>(frozen.size() + sessionSubset.size() + 2);
        if (layout.versionAtFront()) {
            out.add(versionSeg());
        }
        for (ToolDef t : frozen) {
            out.add(new Seg(t.segKey(), t.tokens()));
        }
        for (ToolDef t : sessionSubset) {
            out.add(new Seg(t.segKey(), t.tokens()));
        }
        if (!layout.versionAtFront()) {
            out.add(versionSeg());
        }
        return out;
    }

    public Seg versionSeg() {
        return new Seg("ver:v" + version, 4);
    }
}
