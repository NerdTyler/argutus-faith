package com.argutus.faith.logic;

import com.argutus.faith.store.FaithData;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** 1.2.20 route-all-sinks: endowment purse + reparations refund/queue. */
class RouteAllSinksTest {
    private static final UUID WIN = UUID.fromString("bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb");
    private static final UUID LOS = UUID.fromString("cccccccc-cccc-cccc-cccc-cccccccccccc");
    private static final UUID DEAD = UUID.fromString("dddddddd-dddd-dddd-dddd-dddddddddddd");

    @Test void endowmentAndQueueCodecRoundTrip() {
        FaithData d = new FaithData();
        d.creditEndowment("faithA", 500);
        d.creditEndowment("faithA", 300);
        d.creditEndowment("", 999);
        d.queuePayout("PRIEST", WIN.toString(), 50, "purse failed", 123L);
        FaithData back = FaithData.fromMap(d.toMap());
        assertEquals(800, back.endowmentOf("faithA"));
        assertEquals(1, back.pendingPayouts.size());
        assertTrue(back.pendingPayouts.get(0).startsWith("PRIEST|" + WIN + "|50.0|"));
    }

    static final class Treasury implements SettlementLogic.Treasury {
        final Map<UUID, Double> bal = new HashMap<>();
        boolean failDead = true, failAllDeposits = false;
        public double balance(UUID f) { return bal.getOrDefault(f, 0.0); }
        public boolean withdraw(UUID f, double a) { if (balance(f) < a) return false; bal.put(f, balance(f) - a); return true; }
        public boolean deposit(UUID f, double a) {
            if (failAllDeposits || (failDead && DEAD.equals(f))) return false;
            bal.put(f, balance(f) + a); return true;
        }
    }

    private FaithData reparationsData() {
        FaithData d = new FaithData();
        d.settlements.put(WIN, new com.argutus.faith.model.FactionSettlement(WIN));
        d.settlements.put(LOS, new com.argutus.faith.model.FactionSettlement(LOS));
        d.settlements.put(DEAD, new com.argutus.faith.model.FactionSettlement(DEAD));
        d.settlement(WIN).setStateFaith("faithA");
        d.settlement(DEAD).setStateFaith("faithA");
        return d;
    }

    @Test void reparationsShareToDeletedFactionRefundedToLoser() {
        FaithData d = reparationsData();
        Treasury t = new Treasury(); t.bal.put(LOS, 1000.0);
        String r = SettlementLogic.apply("REPARATIONS", WIN, LOS, "faithA", d, t, null,
                new SettlementLogic.Cfg(30, 10), 1000L);
        // due 100 split WIN/DEAD 50/50; DEAD share refunds to loser: debit==credit
        assertEquals(50, t.balance(WIN));
        assertEquals(950, t.balance(LOS));
        assertTrue(r.contains("refunded"), r);
        assertTrue(d.pendingPayouts.isEmpty());
    }

    @Test void reparationsRefundFailureQueuedLoud() {
        FaithData d = reparationsData();
        Treasury t = new Treasury(); t.bal.put(LOS, 1000.0); t.failAllDeposits = true;
        String r = SettlementLogic.apply("REPARATIONS", WIN, LOS, "faithA", d, t, null,
                new SettlementLogic.Cfg(30, 10), 1000L);
        assertEquals(900, t.balance(LOS));
        assertEquals(2, d.pendingPayouts.size()); // both shares queued as loser refunds
        assertTrue(r.contains("QUEUED"), r);
    }
}
