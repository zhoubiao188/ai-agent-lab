package com.example.toolver.catalog;

import com.example.toolver.util.Rng;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 版本剧本文档:80 个工具、60 天、60 次变更、61 个工具块版本。
 *
 * <p>为什么用剧本而不是让人手工点:版本化这个问题的所有账,都取决于
 * "你多久改一次工具"和"你改的时候动的是哪个位置"。这两件事在真实团队里
 * 是随机分布的 —— 有人加字段,有人改描述,有人顺手重排。剧本把这份随机
 * 固定下来,于是任何一次评测都能复现,任何一行数字都能对着代码查。
 *
 * <p>变更分布:追加 40% / 改 schema 30% / 删 20% / 重排 10%;其中改和删有 12%
 * 的概率落在<b>冻结的那 12 个入口</b>上 —— 这个比例不高,但它的破坏面是全体会话,
 * 因为那 1,460 token 是所有人共用的。这也是"冻结纪律"这一节的全部由来。
 */
public final class VersionScript {

    public static final int DAYS = 60;
    public static final long SEED = 20261213L;
    /** 变更落在冻结入口上的概率。真实的"手滑"比例大概就是这样:不常发生,但一定会发生。 */
    private static final double CORE_TARGET_RATE = 0.12;

    private static final String[][] DOMAINS = {
            {"order", "订单", "收货地址", "订单备注", "发票抬头"},
            {"refund", "退款", "退款单", "退款凭证", "退款进度"},
            {"stock", "库存", "仓库", "库存锁定", "调拨单"},
            {"ship", "物流", "运单", "配送路线", "物流异常"},
            {"pay", "支付", "支付单", "支付渠道", "对账单"},
            {"user", "用户", "用户档案", "会员等级", "登录设备"},
            {"ticket", "工单", "派单", "工单回复", "SLA 计时"},
            {"report", "报表", "日报", "漏斗报表", "导出任务"},
            {"file", "文件", "上传任务", "签名链接", "归档包"},
            {"notify", "通知", "短信", "推送任务", "通知模板"},
            {"cal", "日程", "会议室", "邀请", "重复规则"},
            {"search", "检索", "索引", "联想词", "排序策略"},
    };

    private final List<ToolDef> base;
    private final List<Change> changes;
    private final Map<String, List<ToolBlock>> seriesCache = new HashMap<>();
    private final Map<String, Integer> deferredCache = new HashMap<>();

    private VersionScript(List<ToolDef> base, List<Change> changes) {
        this.base = List.copyOf(base);
        this.changes = List.copyOf(changes);
    }

    public static VersionScript standard() {
        return Holder.INSTANCE;
    }

    private static final class Holder {
        private static final VersionScript INSTANCE = build(SEED);
    }

    public static VersionScript build(long seed) {
        List<ToolDef> base = baseCatalog();
        return new VersionScript(base, script(base, seed));
    }

    public List<ToolDef> base() {
        return base;
    }

    public List<Change> changes() {
        return changes;
    }

    public int versions() {
        return changes.size();
    }

    /** 某个版本的工具块。同一个 (layout, tombstone) 只建一次,61 个版本常驻内存。 */
    public ToolBlock block(int version, Layout layout, boolean tombstone) {
        List<ToolBlock> series = seriesCache.computeIfAbsent(key(layout, tombstone), k -> series(layout, tombstone));
        return series.get(Math.max(0, Math.min(version, series.size() - 1)));
    }

    /** 被冻结纪律挡下来的变更数:它不是"没做",而是"改成加新工具了"。 */
    public int deferred(Layout layout, boolean tombstone) {
        Integer v = deferredCache.get(key(layout, tombstone));
        if (v != null) {
            return v;
        }
        block(versions(), layout, tombstone);
        return deferredCache.getOrDefault(key(layout, tombstone), 0);
    }

    private static String key(Layout layout, boolean tombstone) {
        return layout.name() + (tombstone ? "+t" : "");
    }

    /**
     * 把剧本走一遍,得到 61 个块。
     *
     * <p>顺序是重点:{@code middle} 段必须按"确定性"排序(id 或名称),不能按
     * 任何打分排。按分数排等于每轮重排一次,缓存永远是冷的 —— 这是 Day 12
     * 量过的结论,这里只是把它当成前置条件。
     */
    private List<ToolBlock> series(Layout layout, boolean tombstone) {
        List<ToolBlock> out = new ArrayList<>(changes.size() + 1);
        List<ToolDef> state = new ArrayList<>(base);
        boolean byName = false;
        int deferred = 0;
        out.add(block(state, 0, layout, byName));

        for (int i = 0; i < changes.size(); i++) {
            Change c = changes.get(i);
            boolean isCore = isCore(c.targetId());
            if (isCore && layout.frozenContract()
                    && (c.type() == ChangeType.EDIT || c.type() == ChangeType.DELETE)) {
                deferred++;
            } else {
                state = apply(state, c, tombstone, i + 1);
            }
            if (c.type() == ChangeType.REORDER) {
                byName = !byName;
            }
            out.add(block(state, i + 1, layout, byName));
        }
        deferredCache.put(key(layout, tombstone), deferred);
        return out;
    }

    private List<ToolDef> apply(List<ToolDef> state, Change c, boolean tombstone, int version) {
        List<ToolDef> out = new ArrayList<>(state);
        for (int i = 0; i < out.size(); i++) {
            ToolDef t = out.get(i);
            if (!t.id().equals(c.targetId())) {
                continue;
            }
            switch (c.type()) {
                case EDIT -> out.set(i, t.withRev("r" + version, "本次变更:补充了幂等键约束"));
                case DELETE -> {
                    if (tombstone) {
                        out.set(i, t.asDeprecated());
                    } else {
                        out.remove(i);
                    }
                }
                default -> {
                }
            }
            return out;
        }
        if (c.type() == ChangeType.APPEND) {
            out.add(appended(version));
        }
        return out;
    }

    private static ToolDef appended(int version) {
        String desc = "新增入口:处理跨域补偿请求,需要业务主键、幂等键与操作人,失败进入死信";
        int params = 3;
        return new ToolDef("x.extra." + version, "补偿任务" + version, desc, params,
                ToolDef.tokens(desc, params), "a0", false, false);
    }

    private static ToolBlock block(List<ToolDef> state, int version, Layout layout, boolean byName) {
        List<ToolDef> frozen = new ArrayList<>();
        List<ToolDef> middle = new ArrayList<>();
        List<ToolDef> tail = new ArrayList<>();

        for (ToolDef t : state) {
            if (t.core()) {
                frozen.add(t);
            } else if (t.deprecated() && layout.deprecatedTail()) {
                tail.add(t);
            } else {
                middle.add(t);
            }
        }
        Comparator<ToolDef> cmp = byName
                ? Comparator.comparing(ToolDef::name)
                : Comparator.comparing(ToolDef::id);
        frozen.sort(Comparator.comparing(ToolDef::id));
        middle.sort(cmp);
        tail.sort(cmp);
        return new ToolBlock(version, layout, byName, List.copyOf(frozen), List.copyOf(middle), List.copyOf(tail));
    }

    private static boolean isCore(String id) {
        return id != null && id.endsWith(".query") && !id.startsWith("x.");
    }

    /**
     * 底座目录:12 个冻结点 + 68 个业务工具。
     *
     * <p>12 个冻结点就是"每个域一个查询入口"。它们的 description 措辞刻意
     * 保守(不带数量、不带时间、不带任何会过期的词),因为任何一处改动都会
     * 让全体会话那 1,460 token 的前缀一起失效。
     */
    private static List<ToolDef> baseCatalog() {
        List<ToolDef> out = new ArrayList<>(80);
        for (String[] d : DOMAINS) {
            String desc = "按编号或条件查询" + d[1] + ",支持分页与状态过滤";
            out.add(new ToolDef(d[0] + ".query", d[1] + "查询", desc, 2,
                    ToolDef.tokens(desc, 2), "c0", true, false));
        }
        int n = 0;
        for (String[] d : DOMAINS) {
            for (int i = 1; i < d.length && n < 68; i++) {
                for (int v = 0; v < 2 && n < 68; v++) {
                    String verb = v == 0 ? "create" : "update";
                    String label = v == 0 ? "创建" : "修改";
                    String desc = label + d[i] + ":需要业务主键、幂等键与操作人,提交前校验状态机";
                    out.add(new ToolDef(d[0] + "." + verb + "." + i, label + d[i], desc, 3,
                            ToolDef.tokens(desc, 3), "a0", false, false));
                    n++;
                }
            }
        }
        return out;
    }

    /**
     * 60 天的变更剧本。
     *
     * <p>目标是"一天一个改动"这种最常见的团队节奏 —— 不是为了极端,而是因为
     * 它就是默认值:代码天天合,CI 天天绿,发布按钮天天能点。真正的问题不是
     * "有人乱发",是"没人觉得一天一版有什么问题"。
     */
    private static List<Change> script(List<ToolDef> base, long seed) {
        List<Change> out = new ArrayList<>(DAYS);
        List<ToolDef> state = new ArrayList<>(base);
        int appended = 0;

        for (int day = 1; day <= DAYS; day++) {
            double r = Rng.of(seed, day, 1);
            List<String> mutable = new ArrayList<>();
            List<String> coreIds = new ArrayList<>();
            for (ToolDef t : state) {
                if (t.core()) {
                    coreIds.add(t.id());
                } else if (!t.deprecated()) {
                    mutable.add(t.id());
                }
            }
            if (mutable.isEmpty()) {
                break;
            }
            ChangeType type;
            if (r < 0.40) {
                type = ChangeType.APPEND;
            } else if (r < 0.70) {
                type = ChangeType.EDIT;
            } else if (r < 0.90) {
                type = ChangeType.DELETE;
            } else {
                type = ChangeType.REORDER;
            }
            boolean hitCore = type != ChangeType.APPEND && type != ChangeType.REORDER
                    && Rng.of(seed, day, 9) < CORE_TARGET_RATE && !coreIds.isEmpty();
            String target = hitCore
                    ? coreIds.get(Rng.pick(seed, coreIds.size(), day, 10))
                    : mutable.get(Rng.pick(seed, mutable.size(), day, 2));
            if (type == ChangeType.APPEND) {
                target = "x.extra." + (appended + 1);
            }
            out.add(new Change(day, type, target));

            // 剧本自己也要往前走,否则后面的删除会碰到不存在的工具。
            state = new ArrayList<>(state);
            switch (type) {
                case APPEND -> {
                    appended++;
                    state.add(appended(appended));
                }
                case EDIT -> {
                    for (int i = 0; i < state.size(); i++) {
                        if (state.get(i).id().equals(target)) {
                            state.set(i, state.get(i).withRev("r" + day, "本次变更:补充了幂等键约束"));
                        }
                    }
                }
                case DELETE -> {
                    String doomed = target;
                    state.removeIf(t -> t.id().equals(doomed));
                }
                default -> {
                }
            }
        }
        return out;
    }
}
