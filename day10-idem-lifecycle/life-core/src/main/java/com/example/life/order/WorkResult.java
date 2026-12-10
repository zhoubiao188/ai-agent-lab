package com.example.life.order;

import java.util.Map;

/**
 * 业务结果。`applied` 是全文另一个高频词,含义必须钉死:
 *
 * <p>**applied = true 表示"这次调用真的让世界发生了变化"**,而不是"这次调用成功了"。
 *
 * <p>重放的成功调用 applied 是 false。通知、发券、加积分、写事件,全部挂在这个位上。
 * 挂错了,12 次重试就发 12 条短信 —— 而这跟幂等键活多久没有半点关系。
 */
public record WorkResult(boolean applied, Map<String, Object> body) {

    public static WorkResult applied(Map<String, Object> body) {
        return new WorkResult(true, body);
    }

    public static WorkResult alreadyDone(Map<String, Object> body) {
        return new WorkResult(false, body);
    }
}
