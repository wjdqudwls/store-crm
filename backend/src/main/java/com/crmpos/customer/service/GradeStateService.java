package com.crmpos.customer.service;

import com.crmpos.common.type.GradeCode;
import com.crmpos.common.web.KstTime;
import com.crmpos.customer.domain.Customer;
import com.crmpos.customer.domain.CustomerPurchase;
import com.crmpos.customer.domain.CustomerSummary;
import com.crmpos.customer.domain.GradeCalculator;
import com.crmpos.customer.domain.GradeChangeReason;
import com.crmpos.customer.domain.GradeHistory;
import com.crmpos.customer.domain.GradePolicy;
import com.crmpos.customer.domain.GradeResult;
import com.crmpos.customer.domain.GradeRules;
import com.crmpos.customer.domain.PurchaseLine;
import com.crmpos.customer.domain.Season;
import com.crmpos.customer.repository.CustomerPurchaseRepository;
import com.crmpos.customer.repository.CustomerSummaryRepository;
import com.crmpos.customer.repository.GradeHistoryRepository;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * 판매·반품 이벤트를 반영한 뒤 고객의 시즌 실적과 적용 등급을 맞춘다 (B3-3, GRD-02·03·06, BR-05, ADR-004·021).
 * <ul>
 *   <li>실적은 구매 기록 전체에서 다시 계산한다(늘리고 빼는 값을 쌓지 않아 어긋나지 않는다).</li>
 *   <li>구매는 올리기만 한다(즉시 승급). 줄어드는 변화는 {@code max(실적 등급, 확정 등급)}까지 내린다(승급 취소).</li>
 *   <li>6월에 지난 시즌 판매가 줄면, 지난 시즌 정기 산정 이력이 있는 고객은 지난 시즌을 다시 계산해 임시 등급을 고친다.
 *       정기 산정(B3-4)이 없으면 임시 등급도 없으므로 아무것도 안 한다.</li>
 * </ul>
 * 등급의 높고 낮음은 지금 기준의 컷 점수로 정한다. 발행기의 전달 트랜잭션에 참여한다.
 */
@Service
@RequiredArgsConstructor
public class GradeStateService {

    /** 이번 변화가 구매(늘기)인지, 반품·교환·정정·기록 취소(줄 수 있음)인지. */
    public enum Change {
        PURCHASE, REDUCTION
    }

    private static final Set<GradeChangeReason> BASIS_REASONS =
            EnumSet.of(GradeChangeReason.PERIODIC, GradeChangeReason.PROVISIONAL_RECALC);

    private final CustomerSummaryRepository summaryRepository;
    private final CustomerPurchaseRepository purchaseRepository;
    private final GradeHistoryRepository historyRepository;
    private final GradeRulesReader rulesReader;

    /** @param touchedCountedAts 이번 이벤트가 바꾼 구매의 실적 시각 (6월 재계산 판단) */
    public void refresh(Customer customer, Change change, List<LocalDateTime> touchedCountedAts) {
        refresh(customer, change, touchedCountedAts, LocalDateTime.now(KstTime.ZONE).truncatedTo(ChronoUnit.MICROS));
    }

    void refresh(Customer customer, Change change, List<LocalDateTime> touchedCountedAts, LocalDateTime now) {
        CustomerSummary summary = summaryRepository.findById(customer.getId())
                .orElseThrow(() -> new IllegalStateException("고객 요약이 없다 customerId=" + customer.getId()));
        GradePolicy policy = rulesReader.current(now.toLocalDate());
        GradeRules rules = rulesReader.rulesOf(policy);
        List<CustomerPurchase> purchases = purchaseRepository.findByCustomerId(customer.getId());
        List<PurchaseLine> lines = purchases.stream().map(GradeStateService::line).toList();

        LocalDateTime seasonStart = Season.startOf(now);
        LocalDateTime seasonEnd = Season.endOf(now);
        GradeResult season = GradeCalculator.calculate(lines, seasonStart, seasonEnd, rules);
        int seasonQty = lines.stream()
                .filter(l -> !l.countedAt().isBefore(seasonStart) && l.countedAt().isBefore(seasonEnd))
                .mapToInt(l -> l.qty() - l.returnedQty()).sum();
        long lifetime = lines.stream().mapToLong(l -> l.amount() - l.returnedAmount()).sum();
        summary.updatePerformance(season, seasonQty, lifetime, policy.getVersion(), now);

        GradeCode before = summary.getCurrentGrade();
        boolean pastSeasonTouched = touchedCountedAts.stream().anyMatch(at -> at.isBefore(seasonStart));
        if (change == Change.REDUCTION && Season.isProvisional(now.toLocalDate()) && pastSeasonTouched
                && recalculateProvisional(customer, summary, policy, rules, lines, seasonStart, season, before, now)) {
            return;
        }
        GradeCode confirmed = summary.getConfirmedGrade();
        GradeCode target;
        if (change == Change.PURCHASE) {
            target = higher(rules, season.grade(), before);
        } else {
            target = higher(rules, season.grade(), confirmed);
        }
        if (target != before) {
            summary.applyCurrentGrade(target);
            GradeChangeReason reason = rank(rules, target) > rank(rules, before)
                    ? GradeChangeReason.PROMOTION : GradeChangeReason.REVOKE;
            historyRepository.save(GradeHistory.of(customer, before, target, reason, Season.label(now.toLocalDate()),
                    season, policy.getVersion(), now));
        }
    }

    /**
     * 지난 시즌 정기 산정(임시 재계산 포함) 이력이 있으면 지난 시즌을 다시 계산해 임시 등급을 고친다. 이력이 있으면 true.
     * 마지막 행과 등급·점수·기준 버전이 같으면 새 이력은 남기지 않는다 (GRD-06).
     */
    private boolean recalculateProvisional(Customer customer, CustomerSummary summary, GradePolicy policy,
            GradeRules rules, List<PurchaseLine> lines, LocalDateTime seasonStart, GradeResult season,
            GradeCode before, LocalDateTime now) {
        LocalDateTime lastSeasonStart = seasonStart.minusYears(1);
        String label = Season.label(lastSeasonStart.toLocalDate());
        Optional<GradeHistory> basis = historyRepository
                .findFirstByCustomerIdAndSeasonAndReasonInOrderByCreatedAtDescIdDesc(customer.getId(), label, BASIS_REASONS);
        if (basis.isEmpty()) {
            return false;
        }
        GradeResult last = GradeCalculator.calculate(lines, lastSeasonStart, seasonStart, rules);
        summary.confirm(last.grade());
        GradeCode target = higher(rules, season.grade(), last.grade());
        summary.applyCurrentGrade(target);
        GradeHistory previous = basis.get();
        boolean same = previous.getToGrade() == target && previous.getTotalScore() == last.totalScore()
                && previous.getPolicyVersion() == policy.getVersion();
        if (!same) {
            historyRepository.save(GradeHistory.of(customer, before, target, GradeChangeReason.PROVISIONAL_RECALC,
                    label, last, policy.getVersion(), now));
        }
        return true;
    }

    /** 컷 점수가 높은 등급이 높은 등급이다. 기준에 없는 등급은 가장 낮게 본다. */
    private static int rank(GradeRules rules, GradeCode grade) {
        return rules.gradeCuts().stream().filter(c -> c.grade() == grade).mapToInt(GradeRules.Cut::minScore)
                .findFirst().orElse(0);
    }

    private static GradeCode higher(GradeRules rules, GradeCode a, GradeCode b) {
        return rank(rules, a) >= rank(rules, b) ? a : b;
    }

    private static PurchaseLine line(CustomerPurchase p) {
        return new PurchaseLine(p.getPurchaseGroupId(), p.getCountedAt(), p.getQty(), p.getReturnedQty(),
                p.getVoidedQty(), p.getAmount(), p.getReturnedAmount());
    }
}
