package com.example.ctx.bench;

/**
 * 一行路由实验的结果。
 *
 * @param misrouteUnder 路由判小了的任务数(能力不足)
 * @param misrouteOver  路由判大了的任务数(多花钱)
 * @param escalated     升级重试次数
 * @param costVsLarge   相对"全用大模型"的成本指数,100 = 持平
 */
public record RouterRow(String strategy,
                        int tasks,
                        int success,
                        double successRate,
                        int misrouteUnder,
                        int misrouteOver,
                        int escalated,
                        int escalateSuccess,
                        int capFail,
                        int distractFail,
                        int evidenceLost,
                        double avgCostPer1k,
                        double costVsLarge,
                        double avgMs,
                        double p95Ms) {
}
