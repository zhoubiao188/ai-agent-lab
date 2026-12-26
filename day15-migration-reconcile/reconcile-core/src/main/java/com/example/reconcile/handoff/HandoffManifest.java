package com.example.reconcile.handoff;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.List;

/**
 * 交班单:会话从 v{from} 搬到 v{to} 时,随摘要一起交给新版本的那张纸。
 *
 * <p>摘要只带得走"说过什么",带不走"做到一半的调用"。交班单带三样东西:
 * <ul>
 *   <li>{@code pendingOps}:在途操作清单(操作号、工具、业务单号、原始幂等键、原始参数指纹);</li>
 *   <li>{@code touchedResources}:这一轮检查点以来碰过的业务单号(资源水线)—— 台账记录丢了,
 *       还能拿业务单号回查支付通道;</li>
 *   <li>{@code contractFp}:发起这些调用时的工具契约指纹,到岸后用来判断要不要适配。</li>
 * </ul>
 *
 * <p>摘要(sha256)随移交消息一起走,认领时必须校验:交班单被改过一个字段就会露馅。
 */
public record HandoffManifest(
        String sessionId,
        int fromVersion,
        int toVersion,
        long epoch,
        List<PendingOp> pendingOps,
        List<String> touchedResources,
        String contractFp) {

    /** 规范化文本:字段顺序固定,用来算摘要。 */
    public String canonical() {
        StringBuilder sb = new StringBuilder();
        sb.append("s=").append(sessionId)
                .append("|v=").append(fromVersion).append("->").append(toVersion)
                .append("|e=").append(epoch)
                .append("|fp=").append(contractFp);
        for (PendingOp op : pendingOps) {
            sb.append("|op:").append(op.opId()).append(',')
                    .append(op.tool()).append(',')
                    .append(op.orderId()).append(',')
                    .append(op.amountCents()).append(',')
                    .append(op.originalKey()).append(',')
                    .append(op.state()).append(',')
                    .append(op.contractFp());
        }
        for (String r : touchedResources) {
            sb.append("|res:").append(r);
        }
        return sb.toString();
    }

    public String digest() {
        return sha256(canonical());
    }

    /** 认领方拿到的摘要必须和按当前字段重算的一致。 */
    public boolean verify(String claimedDigest) {
        return claimedDigest != null && claimedDigest.equals(digest());
    }

    public static String sha256(String text) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] out = md.digest(text.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(out.length * 2);
            for (byte b : out) {
                sb.append(Character.forDigit((b >> 4) & 0xF, 16)).append(Character.forDigit(b & 0xF, 16));
            }
            return sb.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
