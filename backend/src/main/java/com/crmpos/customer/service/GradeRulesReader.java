package com.crmpos.customer.service;

import com.crmpos.customer.domain.GradePolicy;
import com.crmpos.customer.domain.GradeRule;
import com.crmpos.customer.domain.GradeRuleKind;
import com.crmpos.customer.domain.GradeRules;
import com.crmpos.customer.repository.GradePolicyRepository;
import com.crmpos.customer.repository.GradeRuleRepository;
import java.time.LocalDate;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** 저장된 기준(grade_policy·grade_rule)을 계산기가 읽는 {@link GradeRules}로 바꾼다. */
@Component
@RequiredArgsConstructor
public class GradeRulesReader {

    private final GradePolicyRepository policyRepository;
    private final GradeRuleRepository ruleRepository;

    /** 그 날짜에 적용 중인 기준 (적용 시작일이 지난 것 중 가장 최근 버전, ADR-027). */
    public GradePolicy current(LocalDate date) {
        return policyRepository.findFirstByAppliesFromLessThanEqualOrderByVersionDesc(date)
                .orElseThrow(() -> new IllegalStateException("적용 중인 등급 기준이 없다"));
    }

    public GradeRules rulesOf(GradePolicy policy) {
        List<GradeRule> rules = ruleRepository.findByPolicyIdOrderByMinValueAsc(policy.getId());
        return new GradeRules(bands(rules, GradeRuleKind.AMOUNT), bands(rules, GradeRuleKind.TICKET),
                rules.stream().filter(r -> r.getKind() == GradeRuleKind.GRADE)
                        .map(r -> new GradeRules.Cut(r.getGradeCode(), (int) r.getMinValue())).toList());
    }

    private static List<GradeRules.Band> bands(List<GradeRule> rules, GradeRuleKind kind) {
        return rules.stream().filter(r -> r.getKind() == kind)
                .map(r -> new GradeRules.Band(r.getMinValue(), r.getScore())).toList();
    }
}
