package com.example.idem.order;

import java.util.Map;

/**
 * 一次业务执行的结果。除了响应体,它还多带一个 `applied`。
 *
 * <p>`applied` 回答的是"这件事是我做的吗",而不是"这次成功了吗"。两者在一人一次的场景里
 * 永远相等,所以几乎没人会把它分开;一旦有并发、有重试、有重放,它们立刻分道扬镳。
 *
 * <p>它决定了副作用该不该发生:12 个请求都收到 200,但只有 1 个应该给用户发短信。
 * 靠返回值判断做不到这件事 —— 得靠写入时的条件。
 */
public record WorkResult(Map<String, Object> body, boolean applied) {

    public static WorkResult of(Map<String, Object> body, boolean applied) {
        return new WorkResult(body, applied);
    }
}
