package com.example.lifecycle.workload;

/**
 * 版本目录:每个版本只关心一件事 —— 它的<b>冻结点指纹</b>。
 *
 * <p>Day 13 的结论是 12 个入口工具的 description / schema 在一个大版本周期内
 * 不许改。这里把这个"大版本周期"定成 10 个版本:每 10 天做一次冻结区评审,
 * 评审之后的第一个版本换冻结区指纹。迁移落在同一个冻结周期里,
 * 冻结点那 1,460 token 还能命中;跨越冻结周期,连它也要重建。
 */
public final class VersionCatalog {

    public static final int FROZEN_EPOCH_VERSIONS = 10;

    private VersionCatalog() {
    }

    public static String frozenDigest(int version) {
        return "f" + ((version - 1) / FROZEN_EPOCH_VERSIONS);
    }
}
