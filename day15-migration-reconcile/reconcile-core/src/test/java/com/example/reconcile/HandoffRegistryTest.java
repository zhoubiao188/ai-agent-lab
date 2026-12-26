package com.example.reconcile;

import com.example.reconcile.handoff.HandoffRegistry;
import com.example.reconcile.handoff.HandoffRegistry.Begin;
import com.example.reconcile.handoff.HandoffRegistry.Claim;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HandoffRegistryTest {

    @Test
    @DisplayName("干净会话直接改钉版本,epoch + 1")
    void cleanSessionMigrates() {
        HandoffRegistry reg = new HandoffRegistry();
        reg.register("s1", 1, 0);
        Begin b = reg.beginMigration("s1", 1, 2);
        assertTrue(b.ok());
        assertFalse(b.handoffRequired());
        assertEquals(1, b.epoch());
        assertEquals(2, reg.view("s1").pinnedVersion());
    }

    @Test
    @DisplayName("有在途操作的会话:409 交班单,钉住的版本先不动")
    void dirtySessionRequiresHandoff() {
        HandoffRegistry reg = new HandoffRegistry();
        reg.register("s1", 1, 1);
        Begin b = reg.beginMigration("s1", 1, 2);
        assertFalse(b.ok());
        assertTrue(b.handoffRequired());
        assertEquals(409, b.httpStatus());
        assertEquals(1, b.epoch());
        assertTrue(b.handoffId().startsWith("s1:e1:v1->v2"));
        assertEquals(1, reg.view("s1").pinnedVersion());
        assertEquals("dirty", reg.view("s1").state());
    }

    @Test
    @DisplayName("认领交班单成功:钉到 v2,owner 占位")
    void claimSucceeds() {
        HandoffRegistry reg = new HandoffRegistry();
        reg.register("s1", 1, 2);
        Begin b = reg.beginMigration("s1", 1, 2);
        Claim c = reg.claim("s1", b.epoch(), 2, "worker-A");
        assertTrue(c.ok());
        assertEquals(1, c.epoch());
        assertEquals(2, reg.view("s1").pinnedVersion());
        assertEquals("worker-A", reg.view("s1").owner());
    }

    @Test
    @DisplayName("第二个恢复者拿同一个 epoch 来认领:409 fenced(S7 的栅栏)")
    void secondClaimFenced() {
        HandoffRegistry reg = new HandoffRegistry();
        reg.register("s7", 1, 1);
        Begin b = reg.beginMigration("s7", 1, 2);
        assertTrue(reg.claim("s7", b.epoch(), 2, "worker-A").ok());
        Claim second = reg.claim("s7", b.epoch(), 2, "worker-B");
        assertFalse(second.ok());
        assertEquals(409, second.httpStatus());
        assertTrue(second.reason().contains("fenced"));
        assertEquals("worker-A", reg.view("s7").owner());
    }

    @Test
    @DisplayName("同一个恢复者超时重试:幂等成功,不产生第二个 owner")
    void sameOwnerIdempotent() {
        HandoffRegistry reg = new HandoffRegistry();
        reg.register("s1", 1, 1);
        Begin b = reg.beginMigration("s1", 1, 2);
        reg.claim("s1", b.epoch(), 2, "worker-A");
        Claim again = reg.claim("s1", b.epoch(), 2, "worker-A");
        assertTrue(again.ok());
        assertEquals("already-owned-by-you", again.reason());
    }

    @Test
    @DisplayName("老实例拿着过期 epoch 来认领:即使 owner 空着也被挡")
    void staleEpochFenced() {
        HandoffRegistry reg = new HandoffRegistry();
        reg.register("s1", 1, 1);
        reg.beginMigration("s1", 1, 2);
        assertTrue(reg.claim("s1", 1, 2, "worker-A").ok());
        assertTrue(reg.complete("s1", "worker-A").ok());
        // epoch 已经走到 1,再拿 epoch=0 来抢
        Claim stale = reg.claim("s1", 0, 2, "old-instance");
        assertFalse(stale.ok());
        assertTrue(stale.reason().contains("stale-epoch"));
    }

    @Test
    @DisplayName("跳号 epoch 不认:只能比当前大 1")
    void badEpochRejected() {
        HandoffRegistry reg = new HandoffRegistry();
        reg.register("s1", 1, 1);
        Claim c = reg.claim("s1", 5, 2, "worker-A");
        assertFalse(c.ok());
        assertTrue(c.reason().startsWith("bad-epoch"));
    }

    @Test
    @DisplayName("完成交班:在途清零、释放 owner;非 owner 完成被拒")
    void complete() {
        HandoffRegistry reg = new HandoffRegistry();
        reg.register("s1", 1, 1);
        reg.beginMigration("s1", 1, 2);
        reg.claim("s1", 1, 2, "worker-A");
        assertFalse(reg.complete("s1", "worker-B").ok());
        assertTrue(reg.complete("s1", "worker-A").ok());
        assertEquals(0, reg.view("s1").pendingOps());
        assertEquals("clean", reg.view("s1").state());
    }
}
