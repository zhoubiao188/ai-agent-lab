package com.example.reconcile;

import com.example.reconcile.handoff.HandoffManifest;
import com.example.reconcile.handoff.PendingOp;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HandoffManifestTest {

    private static HandoffManifest base() {
        return new HandoffManifest("s1", 1, 2, 1,
                List.of(new PendingOp("op-1", "charge", "O-1", 1200, "pay-v1:op-1", "DISPATCHED", "fp-v1")),
                List.of("O-1"), "fp-v1");
    }

    @Test
    @DisplayName("同一份交班单摘要稳定,sha256 64 位十六进制")
    void digestStable() {
        String d1 = base().digest();
        String d2 = base().digest();
        assertEquals(d1, d2);
        assertEquals(64, d1.length());
        assertTrue(d1.matches("[0-9a-f]{64}"));
    }

    @Test
    @DisplayName("改一个金额,摘要就变:认领时 verify 失败")
    void tamperAmount() {
        HandoffManifest m = base();
        HandoffManifest tampered = new HandoffManifest("s1", 1, 2, 1,
                List.of(new PendingOp("op-1", "charge", "O-1", 120000, "pay-v1:op-1", "DISPATCHED", "fp-v1")),
                List.of("O-1"), "fp-v1");
        assertTrue(m.verify(m.digest()));
        assertFalse(m.verify(tampered.digest()));
        assertNotEquals(m.digest(), tampered.digest());
    }

    @Test
    @DisplayName("资源水线也算进摘要:偷偷往水线里加一张单会被发现")
    void tamperTouchedResources() {
        HandoffManifest m = base();
        HandoffManifest wider = new HandoffManifest("s1", 1, 2, 1, m.pendingOps(),
                List.of("O-1", "O-2"), "fp-v1");
        assertNotEquals(m.digest(), wider.digest());
        assertFalse(m.verify(wider.digest()));
    }

    @Test
    @DisplayName("契约指纹变了摘要也变:6 位前缀就能看出来")
    void contractFpInDigest() {
        HandoffManifest m = base();
        HandoffManifest v2 = new HandoffManifest("s1", 1, 2, 1, m.pendingOps(), m.touchedResources(), "fp-v2");
        assertNotEquals(m.digest(), v2.digest());
    }
}
