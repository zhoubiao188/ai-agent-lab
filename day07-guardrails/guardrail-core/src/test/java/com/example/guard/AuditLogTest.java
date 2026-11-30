package com.example.guard;

import com.example.guard.audit.AuditEntry;
import com.example.guard.audit.AuditLog;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AuditLogTest {

    private AuditLog sample() {
        AuditLog log = new AuditLog();
        log.append("POLICY", "agent", "refundOrder", Map.of("verdict", "REQUIRE_APPROVAL", "rule", "P4"));
        log.append("APPROVAL", "alice", "AP-0001", Map.of("decision", "APPROVED", "note", "已核对"));
        log.append("EXECUTE", "agent", "refundOrder", Map.of("amount", "299", "result", "OK"));
        return log;
    }

    @Test
    @DisplayName("正常链条校验通过,序号与 prevHash 首尾相连")
    void chainVerifies() {
        AuditLog log = sample();
        assertEquals(3, log.size());
        assertTrue(log.verify());
        List<AuditEntry> entries = log.all();
        assertEquals(AuditLog.GENESIS, entries.get(0).prevHash());
        assertEquals(entries.get(0).hash(), entries.get(1).prevHash());
        assertFalse(entries.get(2).hash().isBlank());
    }

    @Test
    @DisplayName("改一条记录的金额,链立刻断")
    void tamperIsDetected() {
        AuditLog log = sample();
        List<AuditEntry> tampered = new ArrayList<>(log.all());
        AuditEntry original = tampered.get(2);
        tampered.set(2, new AuditEntry(original.seq(), original.at(), original.type(), original.actor(),
                original.subject(), Map.of("amount", "29900", "result", "OK"),
                original.prevHash(), original.hash()));
        assertFalse(AuditLog.verify(tampered));
    }

    @Test
    @DisplayName("删掉中间一条,后面的 prevHash 对不上")
    void deletionIsDetected() {
        AuditLog log = sample();
        List<AuditEntry> withDeleted = new ArrayList<>(log.all());
        withDeleted.remove(1);
        assertFalse(AuditLog.verify(withDeleted));
    }

    @Test
    @DisplayName("整条链被重算也能发现:只要 head 在别处留过底")
    void rewrittenChainIsDetectedWithKnownHead() {
        AuditLog log = sample();
        String knownHead = log.head().hash();

        // 攻击者改完内容,把整条链重算一遍 —— 单独 verify 是过的
        AuditLog forged = new AuditLog();
        forged.append("POLICY", "agent", "refundOrder", Map.of("verdict", "REQUIRE_APPROVAL", "rule", "P4"));
        forged.append("APPROVAL", "alice", "AP-0001", Map.of("decision", "APPROVED", "note", "已核对"));
        forged.append("EXECUTE", "agent", "refundOrder", Map.of("amount", "29900", "result", "OK"));
        assertTrue(forged.verify());

        // 但和留底的 head 一比就露了
        assertFalse(AuditLog.verifyAgainstHead(forged.all(), knownHead));
    }
}
