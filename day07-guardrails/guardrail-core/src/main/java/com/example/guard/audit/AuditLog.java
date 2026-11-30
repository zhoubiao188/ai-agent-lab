package com.example.guard.audit;

import com.example.guard.util.Hashes;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 追加式审计日志 + 哈希链。
 *
 * <p>必须说清它的边界:<b>哈希链只能证明"从我手上这份记录看,中间没被改过"</b>。
 * 如果攻击者能改库,他也能把整条链重算一遍。要真正防篡改,
 * 还得把 {@link #head()} 定期写到人改不了的地方(对象存储 WORM、另一个账号、纸质导出)。
 * 但即使不做到那一步,"改一条就要重算后面所有条"也已经把随手改日志的门槛抬高了很多。
 */
public final class AuditLog {

    public static final String GENESIS = "0000000000000000000000000000000000000000000000000000000000000000";

    private final List<AuditEntry> entries = new ArrayList<>();
    private final Clock clock;
    private String lastHash = GENESIS;
    private long seq = 0;

    public AuditLog() {
        this(Clock.systemUTC());
    }

    public AuditLog(Clock clock) {
        this.clock = clock;
    }

    public synchronized AuditEntry append(String type, String actor, String subject, Map<String, Object> detail) {
        Map<String, Object> safeDetail = detail == null ? Map.of() : detail;
        seq++;
        Instant at = clock.instant();
        String hash = hashOf(seq, at, type, actor, subject, safeDetail, lastHash);
        AuditEntry entry = new AuditEntry(seq, at, type, actor, subject, Map.copyOf(safeDetail), lastHash, hash);
        entries.add(entry);
        lastHash = hash;
        return entry;
    }

    public synchronized List<AuditEntry> all() {
        return List.copyOf(entries);
    }

    public synchronized AuditEntry head() {
        return entries.isEmpty() ? null : entries.get(entries.size() - 1);
    }

    public synchronized int size() {
        return entries.size();
    }

    public synchronized boolean verify() {
        return verify(entries);
    }

    /** 校验任意一份记录序列。分成静态方法是为了让测试能构造"被改过的副本"。 */
    public static boolean verify(List<AuditEntry> chain) {
        String prev = GENESIS;
        long expectedSeq = 1;
        for (AuditEntry entry : chain) {
            if (entry.seq() != expectedSeq || !prev.equals(entry.prevHash())) {
                return false;
            }
            String expected = hashOf(entry.seq(), entry.at(), entry.type(), entry.actor(),
                    entry.subject(), entry.detail(), entry.prevHash());
            if (!expected.equals(entry.hash())) {
                return false;
            }
            prev = entry.hash();
            expectedSeq++;
        }
        return true;
    }

    /** 只校验到某个已知的 head,用来发现"整段被替换"。 */
    public static boolean verifyAgainstHead(List<AuditEntry> chain, String knownHead) {
        if (!verify(chain)) {
            return false;
        }
        String actualHead = chain.isEmpty() ? GENESIS : chain.get(chain.size() - 1).hash();
        return actualHead.equals(knownHead);
    }

    public static String hashOf(long seq, Instant at, String type, String actor, String subject,
                                Map<String, Object> detail, String prevHash) {
        String material = prevHash + "|" + seq + "|" + at.toEpochMilli() + "|" + type + "|"
                + actor + "|" + subject + "|" + Hashes.canonical(detail);
        return Hashes.sha256(material);
    }
}
