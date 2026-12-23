package com.example.lifecycle;

import com.example.lifecycle.registry.VersionLifecycleRegistry;
import com.example.lifecycle.registry.VersionLifecycleRegistry.Decision;
import com.example.lifecycle.registry.VersionLifecycleRegistry.Status;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 网关侧登记表的 10 个用例:版本什么时候能回收,请求什么时候该被 409 / 410。
 */
class VersionRegistryTest {

    private static VersionLifecycleRegistry reg() {
        // 宽限 24h、回滚窗口 24h、租约 24h
        VersionLifecycleRegistry r = new VersionLifecycleRegistry(24, 24, 24, 0);
        r.release(1, 0);
        r.release(2, 24);
        r.release(3, 48);
        return r;
    }

    @Test
    @DisplayName("1、会话第一次出现:钉住声明的版本,租约 = now + 24")
    void firstRequestPins() {
        VersionLifecycleRegistry r = reg();
        Decision d = r.admit("s1", 3, 60);
        assertTrue(d.ok());
        assertEquals(Status.OK, d.status());
        assertEquals(3, d.pinnedVersion());
        assertEquals(84, d.leaseExpireAt());
    }

    @Test
    @DisplayName("2、会话钉住之后报别的版本:409,不改写、不静默迁移")
    void pinnedSessionCannotSwitchVersion() {
        VersionLifecycleRegistry r = reg();
        r.admit("s1", 2, 30);
        Decision d = r.admit("s1", 3, 31);
        assertEquals(Status.PINNED_TO_OTHER, d.status());
        assertEquals(409, d.httpStatus());
        assertEquals(2, d.pinnedVersion());
        assertEquals("session-pinned-to-v2", d.message());
    }

    @Test
    @DisplayName("3、还没发布的版本号:409 version-not-released")
    void unknownVersionRejected() {
        VersionLifecycleRegistry r = reg();
        Decision d = r.admit("s1", 4, 30);
        assertEquals(Status.VERSION_NOT_RELEASED, d.status());
        assertEquals(409, d.httpStatus());
    }

    @Test
    @DisplayName("4、回滚窗口内不回收:新版发布后 24h 内,v2 必须留着给回滚")
    void rollbackWindowProtectsPreviousVersion() {
        VersionLifecycleRegistry r = reg();
        // v3 在 48 发布,回滚窗口到 72。v2 在 24 之后就没有任何会话了。
        r.gc(60);
        assertTrue(r.isAlive(2), "回滚窗口内不能回收 v2");
        assertTrue(r.isAlive(1), "v1 在 48 之前受回滚窗口保护");
        // 过了 72(v2 已出回滚窗口),再过 24h 宽限 → 96 之后 v2 才能回收
        assertTrue(r.gc(73).isEmpty(), "刚出回滚窗口,一天宽限期还没走完");
        r.gc(97);
        assertFalse(r.isAlive(2), "v2 应已回收");
        assertFalse(r.isAlive(1), "v1 更早出窗口,也应已回收");
    }

    @Test
    @DisplayName("5、最新版本永不回收:它还是当前版本")
    void newestVersionIsNeverReclaimed() {
        VersionLifecycleRegistry r = reg();
        r.admit("s1", 3, 60);
        r.advanceTo(500);
        assertTrue(r.gc(500).isEmpty());
        assertTrue(r.isAlive(3));
    }

    @Test
    @DisplayName("6、版本被回收后,持老版本号的请求返回 410 并给出迁移目标")
    void reclaimedVersionYields410() {
        VersionLifecycleRegistry r = reg();
        r.admit("s1", 2, 30);
        // s1 在 30 之后就不再出现,租约在 54 过期;81 起算宽限,105 可回收
        assertTrue(r.gc(81).isEmpty(), "租约刚过期,宽限期才开始");
        assertTrue(r.gc(106).contains(2), "v2 应已回收");
        Decision d = r.admit("s1", 2, 110);
        assertEquals(Status.RECLAIMED, d.status());
        assertEquals(410, d.httpStatus());
        assertTrue(d.message().contains("migrate-to-v3"));
    }

    @Test
    @DisplayName("7、在途请求挡住回收:beginRequest 到 endRequest 之间 gc 不动它")
    void inFlightBlocksReclaim() {
        VersionLifecycleRegistry r = reg();
        r.admit("s1", 2, 30);
        r.beginRequest("s1", 2);
        // 租约已过期,但请求还在跑
        r.advanceTo(120);
        assertTrue(r.gc(120).isEmpty(), "有在途请求不能回收");
        r.endRequest("s1", 2);
        assertTrue(r.gc(121).isEmpty(), "刚空出来,宽限期从 121 起算");
        assertTrue(r.gc(145).contains(2), "宽限 24h 后 v2 可回收");
        assertFalse(r.isAlive(2));
    }

    @Test
    @DisplayName("8、续租的会话保护版本:只要它每 24h 内露一面,v2 就活着")
    void renewedLeaseKeepsVersionAlive() {
        VersionLifecycleRegistry r = reg();
        r.admit("s1", 2, 30);
        for (long t = 40; t <= 200; t += 20) {
            assertTrue(r.admit("s1", 2, t).ok());
            assertFalse(r.gc(t).contains(2), "t=" + t + " 时 v2 还有有效租约");
        }
        assertTrue(r.isAlive(2));
    }

    @Test
    @DisplayName("9、会话显式 rebind 到新版本之后,后续请求按新版本放行")
    void rebindMigratesSession() {
        VersionLifecycleRegistry r = reg();
        r.admit("s1", 2, 30);
        assertTrue(r.rebind("s1", 3, 100));
        Decision d = r.admit("s1", 3, 101);
        assertTrue(d.ok());
        assertEquals(3, d.pinnedVersion());
    }

    @Test
    @DisplayName("10、版本号必须递增;重复发布同号直接拒绝")
    void releaseMustIncrease() {
        VersionLifecycleRegistry r = reg();
        assertThrows(IllegalArgumentException.class, () -> r.release(2, 100));
        assertEquals(3, r.latest());
    }
}
