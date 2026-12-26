package com.example.reconcile.bench;

/** 表 2 的一行:一种超时策略在四档查询超时率下的不良事件数(重复 / 丢单 / 挂起)。 */
public record QueryRow(String code, String label, String shape, double[] rates, int[][] bad) {

    public int total(int qIdx) {
        return bad[qIdx][0] + bad[qIdx][1] + bad[qIdx][2];
    }
}
