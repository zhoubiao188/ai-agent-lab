package com.example.guard.approval;

/**
 * 提交审批单的结果。reused=true 表示命中了幂等键,复用了同一张单。
 *
 * <p>幂等键必须带参数 hash。Day05 在这上面踩过一次:
 * 只用 taskId:stepId 做幂等,重规划后金额已经改对,却被第一次的错误请求挡回去,
 * 表面上"幂等生效",实际上钱还是错的。
 */
public record SubmitResult(ApprovalTicket ticket, boolean reused) {
}
