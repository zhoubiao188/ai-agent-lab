package com.example.settle.reconcile;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 对账器:拿内部记录和外部流水逐条比对。
 *
 * <p>它不信任任何一方的"状态字段",只信任金额和幂等键。
 * 状态是会写错的,钱不会。
 */
public final class Reconciler {

    private final Set<String> moneyAppliedStatuses;

    public Reconciler(Set<String> moneyAppliedStatuses) {
        this.moneyAppliedStatuses = Set.copyOf(moneyAppliedStatuses);
    }

    public ReconciliationReport reconcile(List<InternalRecord> internals,
                                          List<StatementLine> statements,
                                          Map<String, String> orderStatusBySagaId) {
        Map<String, List<StatementLine>> byKey = new HashMap<>();
        for (StatementLine line : statements) {
            byKey.computeIfAbsent(line.key(), k -> new ArrayList<>()).add(line);
        }

        List<DiffItem> items = new ArrayList<>();
        Map<String, InternalRecord> internalByKey = new LinkedHashMap<>();
        for (InternalRecord record : internals) {
            internalByKey.put(record.key(), record);
            items.addAll(checkOne(record, byKey.getOrDefault(record.key(), List.of())));
        }

        // 外部有、内部连意图都没有:最彻底的"系统不知道"
        for (StatementLine line : statements) {
            if (line.status() != StatementLine.StatementStatus.SUCCESS) {
                continue;
            }
            if (!internalByKey.containsKey(line.key())) {
                items.add(new DiffItem(DiffType.GHOST_ENTRY, line.key(), "-", "-",
                        BigDecimal.ZERO, line.amount(),
                        "外部流水 " + line.statementId() + " 无任何内部记录"));
            }
        }

        // 账实核对:钱扣了,订单状态还停在 PENDING
        for (Map.Entry<String, InternalRecord> e : internalByKey.entrySet()) {
            InternalRecord record = e.getValue();
            if (record.amount().signum() >= 0) {
                continue;
            }
            boolean moneyLanded = byKey.getOrDefault(e.getKey(), List.of()).stream()
                    .anyMatch(l -> l.status() == StatementLine.StatementStatus.SUCCESS);
            if (!moneyLanded) {
                continue;
            }
            String status = orderStatusBySagaId.get(record.sagaId());
            if (status != null && !moneyAppliedStatuses.contains(status)) {
                items.add(new DiffItem(DiffType.STATE_DRIFT, record.key(), record.sagaId(),
                        record.stepId(), record.amount(), record.amount(),
                        "钱已扣,订单状态仍为 " + status));
            }
        }

        Map<DiffType, Integer> counts = new EnumMap<>(DiffType.class);
        for (DiffItem item : items) {
            counts.merge(item.type(), 1, Integer::sum);
        }

        BigDecimal internalTotal = internals.stream()
                .filter(r -> r.status() == InternalRecord.Status.SUCCEEDED)
                .map(InternalRecord::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal externalTotal = statements.stream()
                .map(StatementLine::signedAmount).reduce(BigDecimal.ZERO, BigDecimal::add);

        return new ReconciliationReport(items, counts, internalTotal, externalTotal);
    }

    private List<DiffItem> checkOne(InternalRecord record, List<StatementLine> lines) {
        List<DiffItem> out = new ArrayList<>();
        List<StatementLine> success = lines.stream()
                .filter(l -> l.status() == StatementLine.StatementStatus.SUCCESS).toList();

        if (record.status() == InternalRecord.Status.ABSENT) {
            if (success.isEmpty()) {
                out.add(new DiffItem(DiffType.ORPHAN_INTENT, record.key(), record.sagaId(),
                        record.stepId(), record.amount(), BigDecimal.ZERO, "只有意图没有结果"));
            } else {
                out.add(new DiffItem(DiffType.GHOST_ENTRY, record.key(), record.sagaId(),
                        record.stepId(), record.amount(), success.get(0).amount(),
                        "内部只有意图,外部已成功"));
            }
            return out;
        }

        if (record.status() == InternalRecord.Status.UNCERTAIN) {
            if (!success.isEmpty()) {
                out.add(new DiffItem(DiffType.GHOST_ENTRY, record.key(), record.sagaId(),
                        record.stepId(), record.amount(), success.get(0).amount(),
                        "内部记不确定,外部实际成功"));
            }
            return out;
        }

        if (record.status() == InternalRecord.Status.FAILED) {
            if (!success.isEmpty()) {
                out.add(new DiffItem(DiffType.GHOST_ENTRY, record.key(), record.sagaId(),
                        record.stepId(), record.amount(), success.get(0).amount(),
                        "内部记失败,外部实际成功"));
            }
            return out;
        }

        // SUCCEEDED
        if (success.isEmpty()) {
            out.add(new DiffItem(DiffType.LOST_ENTRY, record.key(), record.sagaId(),
                    record.stepId(), record.amount(), BigDecimal.ZERO, "内部记成功,外部查无此笔"));
            return out;
        }
        if (success.size() > 1) {
            out.add(new DiffItem(DiffType.DUPLICATE_ENTRY, record.key(), record.sagaId(),
                    record.stepId(), record.amount(), success.get(0).amount(),
                    "同一幂等键出现 " + success.size() + " 笔"));
        }
        for (StatementLine line : success) {
            if (line.amount().compareTo(record.amount().abs()) != 0) {
                out.add(new DiffItem(DiffType.AMOUNT_MISMATCH, record.key(), record.sagaId(),
                        record.stepId(), record.amount(), line.amount(),
                        "内部 " + record.amount() + " 外部 " + line.amount()));
                break;
            }
        }
        return out;
    }
}
