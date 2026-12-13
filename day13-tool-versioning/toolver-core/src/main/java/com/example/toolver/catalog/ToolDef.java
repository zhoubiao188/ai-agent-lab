package com.example.toolver.catalog;

/**
 * 一个工具在工具块里的最小形态。
 *
 * <p><b>{@code rev} 是这篇文章里最关键的一个字段。</b>它不是"工具版本号",是
 * "这个东西序列化之后有没有变"的指纹:描述改一个字、参数加一个、枚举加一项,
 * {@code rev} 就变。缓存是按字节比对的,所以判断"这次变更会不会打破缓存",
 * 等价于判断"这一段 key 变没变"。
 *
 * <p>{@code core} 标记的是"冻结点":这 12 个入口的 description、参数、rev 都
 * 承诺在一个大版本周期内不动,它们会被排在整个工具块的最前面,成为所有会话
 * 共用的那段前缀。冻结点是版本化能成立的前提 —— 没有冻结点,每一次发布都是
 * 一次全量失效。
 *
 * <p>{@code tokens} 按 {@code 32 + 描述字符数 + 参数个数 × 16 + 8} 估,不追求
 * 精确,只追求相对大小可信。
 */
public record ToolDef(
        String id,
        String name,
        String desc,
        int params,
        int tokens,
        String rev,
        boolean core,
        boolean deprecated) {

    /** 工具块里的一段:key 带 rev,rev 变则这段以及它后面的全部缓存失效。 */
    public String segKey() {
        return "t:" + id + "@" + rev + (deprecated ? "-dep" : "");
    }

    /** 改 schema:rev 递增,描述追加变更说明。真实系统里这里应该是 JSON Schema 的 diff。 */
    public ToolDef withRev(String newRev, String note) {
        String d = desc + "。" + note;
        return new ToolDef(id, name, d, params, tokens(desc(d, params), params), newRev, core, deprecated);
    }

    /** 标弃用但不移除:这是"墓碑"策略的落地形态。 */
    public ToolDef asDeprecated() {
        String d = "【已弃用,将于下一版本移除,请改用同类新工具】" + desc;
        return new ToolDef(id, name, d, params, tokens(desc(d, params), params), rev, core, true);
    }

    public static int tokens(String desc, int params) {
        return 32 + desc.length() + params * 16 + 8;
    }

    private static String desc(String d, int params) {
        return d;
    }
}
