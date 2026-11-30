package com.example.guard.approval;

/**
 * 审批单状态机。
 *
 * <pre>
 * PENDING ──approve──▶ APPROVED ──consume──▶ CONSUMED
 *    │                    │
 *    ├──reject──▶ REJECTED│
 *    └──timeout─▶ EXPIRED │
 * </pre>
 *
 * <p>刻意把 APPROVED 和 CONSUMED 分开:审批通过不等于执行完成。
 * 中间那一步(参数绑定校验)如果失败,审批单仍然是 APPROVED,
 * 但永远不会变成 CONSUMED —— 审计里一眼能看出"批了但没执行"。
 */
public enum ApprovalStatus {
    PENDING,
    APPROVED,
    REJECTED,
    EXPIRED,
    CONSUMED
}
