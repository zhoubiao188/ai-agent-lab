package com.example.ctx.bench;

/**
 * 一轮对话的成本点。
 *
 * @param cumulativeRaw      不计预算时,到这一轮为止的累计成本(元)
 * @param cumulativeBudgeted 预算 + 缓存后,到这一轮为止的累计成本(元)
 */
public record CurveRow(int turn,
                       int rawTokens,
                       int budgetedTokens,
                       double rawCost,
                       double budgetedCost,
                       double cumulativeRaw,
                       double cumulativeBudgeted,
                       boolean cacheHit,
                       int droppedItems) {
}
