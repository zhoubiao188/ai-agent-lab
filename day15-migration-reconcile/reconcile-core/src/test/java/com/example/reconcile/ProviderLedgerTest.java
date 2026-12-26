package com.example.reconcile;

import com.example.reconcile.provider.Charge;
import com.example.reconcile.provider.ProviderLedger;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

class ProviderLedgerTest {

    @Test
    @DisplayName("同一个幂等键扣两次,只落一笔,第二次返回第一笔")
    void sameKeyDedupes() {
        ProviderLedger ledger = new ProviderLedger();
        Charge a = ledger.charge("O-1", 1200, "pay-v1:op-1", true, "v2");
        Charge b = ledger.charge("O-1", 1200, "pay-v1:op-1", true, "v2");
        assertSame(a, b);
        assertEquals(1, ledger.all().size());
        assertEquals(1200, ledger.totalCents());
    }

    @Test
    @DisplayName("不同键就是两笔:账本只认键,不认'看起来像同一笔'")
    void differentKeyChargesTwice() {
        ProviderLedger ledger = new ProviderLedger();
        ledger.charge("O-1", 1200, "pay-v1:op-1", true, "v1");
        ledger.charge("O-1", 1200, "v2-intent:op-1", true, "v2");
        assertEquals(2, ledger.all().size());
        assertEquals(2400, ledger.totalCents());
    }

    @Test
    @DisplayName("老接口不支持幂等键:同一个键打两次就是两笔")
    void nonIdempotentIgnoresKey() {
        ProviderLedger ledger = new ProviderLedger();
        ledger.charge("O-7", 1200, "pay-v1:op-7", false, "drain-v1");
        ledger.charge("O-7", 1200, "pay-v1:op-7", false, "drain-v1");
        assertEquals(2, ledger.all().size());
    }

    @Test
    @DisplayName("按幂等键、按业务单号都能回查;预置扣款进键表")
    void lookup() {
        ProviderLedger ledger = new ProviderLedger();
        ledger.seedApplied("O-9", 1200, "pay-v1:op-9", "v1");
        assertEquals(1200, ledger.lookupByKey("pay-v1:op-9").amountCents());
        assertEquals(1, ledger.lookupByOrder("O-9").size());
        assertNull(ledger.lookupByKey("nope"));
    }
}
