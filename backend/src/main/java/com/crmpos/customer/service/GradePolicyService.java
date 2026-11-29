package com.crmpos.customer.service;

import com.crmpos.common.domain.StaffRole;
import com.crmpos.common.error.BusinessException;
import com.crmpos.common.error.ErrorCode;
import com.crmpos.common.error.FieldError;
import com.crmpos.common.error.ValidationFailedException;
import com.crmpos.common.security.CurrentAccount;
import com.crmpos.common.type.GradeCode;
import com.crmpos.common.web.KstTime;
import com.crmpos.common.web.PageResponse;
import com.crmpos.customer.controller.DiscountItem;
import com.crmpos.customer.controller.GradeHistoryItem;
import com.crmpos.customer.controller.GradePolicyRequest;
import com.crmpos.customer.controller.GradePolicyResponse;
import com.crmpos.customer.domain.GradeDiscount;
import com.crmpos.customer.domain.GradePolicy;
import com.crmpos.customer.domain.GradeRule;
import com.crmpos.customer.domain.GradeRuleKind;
import com.crmpos.customer.domain.GradeRules;
import com.crmpos.customer.repository.CustomerRepository;
import com.crmpos.customer.repository.GradeDiscountRepository;
import com.crmpos.customer.repository.GradeHistoryRepository;
import com.crmpos.customer.repository.GradePolicyRepository;
import com.crmpos.customer.repository.GradeRuleRepository;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 등급 기준·할인율·이력 (GRD-04·06, ADR-027). 기준은 고치지 않고 새 버전을 만든다: 7월 1일~5월 31일에 저장하면 다음
 * 6월 1일부터, 6월에 저장하면 저장한 날부터 적용한다(정기 산정 B3-4가 없어 재실행은 하지 않는다, 2026-11-29 사용자 결정).
 * 시즌 중 전체 재계산은 없고 고객은 다음 판매·반품 때 적용 중인 기준으로 계산한다. 할인율은 바로 적용한다.
 */
@Service
@RequiredArgsConstructor
public class GradePolicyService {

    private static final StaffRole[] CAN_READ = {StaffRole.HQ, StaffRole.STORE, StaffRole.MANAGER,
            StaffRole.SENIOR, StaffRole.JUNIOR, StaffRole.STAFF};

    private final GradePolicyRepository policyRepository;
    private final GradeRuleRepository ruleRepository;
    private final GradeDiscountRepository discountRepository;
    private final GradeHistoryRepository historyRepository;
    private final CustomerRepository customerRepository;
    private final GradeRulesReader rulesReader;

    @Transactional(readOnly = true)
    public GradePolicyResponse get(CurrentAccount account) {
        account.requireRole(CAN_READ);
        LocalDate today = LocalDate.now(KstTime.ZONE);
        GradePolicy current = rulesReader.current(today);
        GradePolicyResponse.Next next = policyRepository.findFirstByAppliesFromGreaterThanOrderByVersionDesc(today)
                .map(p -> new GradePolicyResponse.Next(p.getVersion(), p.getAppliesFrom())).orElse(null);
        return response(current, next);
    }

    @Transactional(readOnly = true)
    public List<GradePolicyResponse.Next> versions(CurrentAccount account) {
        account.requireRole(StaffRole.HQ);
        return policyRepository.findAllByOrderByVersionDesc().stream()
                .map(p -> new GradePolicyResponse.Next(p.getVersion(), p.getAppliesFrom())).toList();
    }

    @Transactional
    public GradePolicyResponse create(GradePolicyRequest request, CurrentAccount account) {
        account.requireRole(StaffRole.HQ);
        check(request);
        LocalDate today = LocalDate.now(KstTime.ZONE);
        int version = policyRepository.findAllByOrderByVersionDesc().stream()
                .mapToInt(GradePolicy::getVersion).max().orElse(0) + 1;
        GradePolicy policy = policyRepository.saveAndFlush(
                GradePolicy.create(version, appliesFrom(today), account.id(), now()));
        List<GradeRule> rules = new ArrayList<>();
        request.amountRules().forEach(r -> rules.add(GradeRule.band(policy, GradeRuleKind.AMOUNT, r.minValue(), r.score())));
        request.ticketRules().forEach(r -> rules.add(GradeRule.band(policy, GradeRuleKind.TICKET, r.minValue(), r.score())));
        request.gradeCuts().forEach(c -> rules.add(GradeRule.cut(policy, c.grade(), c.minScore())));
        ruleRepository.saveAllAndFlush(rules);
        return response(policy, null);
    }

    /** 6월이면 오늘, 그 밖에는 다음 6월 1일 (ADR-027). */
    static LocalDate appliesFrom(LocalDate today) {
        if (today.getMonthValue() == 6) {
            return today;
        }
        int year = today.getMonthValue() < 6 ? today.getYear() : today.getYear() + 1;
        return LocalDate.of(year, 6, 1);
    }

    @Transactional
    public void saveDiscounts(List<DiscountItem> items, CurrentAccount account) {
        account.requireRole(StaffRole.HQ);
        List<FieldError> errors = new ArrayList<>();
        Set<GradeCode> seen = EnumSet.noneOf(GradeCode.class);
        if (items == null || items.isEmpty()) {
            throw new ValidationFailedException(List.of(new FieldError("discounts", "할인율 목록이 필요합니다.")));
        }
        for (int i = 0; i < items.size(); i++) {
            DiscountItem item = items.get(i);
            if (item == null || item.grade() == null || !seen.add(item.grade())) {
                errors.add(new FieldError("[" + i + "].grade", "등급을 한 번씩 골라 주세요."));
            } else if (item.rate() == null || item.rate() < 0 || item.rate() > 100) {
                errors.add(new FieldError("[" + i + "].rate", "할인율은 0~100 정수입니다."));
            }
        }
        if (!errors.isEmpty()) {
            throw new ValidationFailedException(errors);
        }
        LocalDateTime now = now();
        for (DiscountItem item : items) {
            GradeDiscount discount = discountRepository.findById(item.grade())
                    .orElseThrow(() -> new IllegalStateException("할인율 행이 없다"));
            discount.change(item.rate(), account.id(), now);
        }
    }

    @Transactional(readOnly = true)
    public PageResponse<GradeHistoryItem> history(Long customerId, int page, int size, CurrentAccount account) {
        account.requireRole(CAN_READ);
        if (!customerRepository.existsById(customerId)) {
            throw new BusinessException(ErrorCode.CUSTOMER_NOT_FOUND);
        }
        Page<com.crmpos.customer.domain.GradeHistory> result = historyRepository
                .findByCustomerIdOrderByCreatedAtDescIdDesc(customerId, PageRequest.of(page, size));
        return PageResponse.of(result.getContent().stream().map(GradeHistoryItem::from).toList(), page, size,
                result.getTotalElements());
    }

    /** 구간·컷은 비어 있지 않고, 0 이상이며, 위에서 아래로 커져야 한다. 컷의 등급은 한 번씩만 쓴다. */
    private static void check(GradePolicyRequest request) {
        List<FieldError> errors = new ArrayList<>();
        checkBands("amountRules", request.amountRules(), errors);
        checkBands("ticketRules", request.ticketRules(), errors);
        List<GradePolicyRequest.Cut> cuts = request.gradeCuts();
        if (cuts == null || cuts.isEmpty()) {
            errors.add(new FieldError("gradeCuts", "등급 컷이 필요합니다."));
        } else {
            Set<GradeCode> seen = EnumSet.noneOf(GradeCode.class);
            int previous = -1;
            for (int i = 0; i < cuts.size(); i++) {
                GradePolicyRequest.Cut cut = cuts.get(i);
                if (cut == null || cut.grade() == null || cut.minScore() == null || cut.minScore() < 0
                        || cut.minScore() <= previous || !seen.add(cut.grade())) {
                    errors.add(new FieldError("gradeCuts[" + i + "]", "컷은 0 이상이고 위에서 아래로 커지며 등급은 한 번씩입니다."));
                    break;
                }
                previous = cut.minScore();
            }
        }
        if (!errors.isEmpty()) {
            throw new ValidationFailedException(errors);
        }
    }

    private static void checkBands(String field, List<GradePolicyRequest.Band> bands, List<FieldError> errors) {
        if (bands == null || bands.isEmpty()) {
            errors.add(new FieldError(field, "구간이 필요합니다."));
            return;
        }
        long previous = -1;
        for (int i = 0; i < bands.size(); i++) {
            GradePolicyRequest.Band band = bands.get(i);
            if (band == null || band.minValue() == null || band.score() == null || band.minValue() < 0
                    || band.score() < 0 || band.minValue() <= previous) {
                errors.add(new FieldError(field + "[" + i + "]", "구간은 0 이상 정수이고 위에서 아래로 커져야 합니다."));
                return;
            }
            previous = band.minValue();
        }
    }

    private GradePolicyResponse response(GradePolicy policy, GradePolicyResponse.Next next) {
        GradeRules rules = rulesReader.rulesOf(policy);
        List<DiscountItem> discounts = discountRepository.findAll().stream()
                .map(d -> new DiscountItem(d.getGradeCode(), d.getRate()))
                .sorted(Comparator.comparing((DiscountItem d) -> d.grade()).reversed()).toList();
        return new GradePolicyResponse(policy.getVersion(), policy.getAppliesFrom(), policy.getPeriodMonths(),
                rules.amountBands(), rules.ticketBands(),
                rules.gradeCuts().stream().map(c -> new GradePolicyResponse.Cut(c.grade(), c.minScore())).toList(),
                discounts, next);
    }

    private static LocalDateTime now() {
        return LocalDateTime.now(KstTime.ZONE).truncatedTo(ChronoUnit.MICROS);
    }
}
