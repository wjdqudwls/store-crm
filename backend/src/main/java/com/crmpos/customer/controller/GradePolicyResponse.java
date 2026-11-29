package com.crmpos.customer.controller;

import com.crmpos.common.type.GradeCode;
import com.crmpos.customer.domain.GradeRules;
import java.time.LocalDate;
import java.util.List;

/** 등급 기준 (03-api.md 4.12). {@code next}는 예약된 다음 기준(없으면 null). */
public record GradePolicyResponse(int version, LocalDate appliesFrom, int periodMonths,
        List<GradeRules.Band> amountRules, List<GradeRules.Band> ticketRules, List<Cut> gradeCuts,
        List<DiscountItem> discounts, Next next) {

    public record Cut(GradeCode grade, int minScore) {
    }

    public record Next(int version, LocalDate appliesFrom) {
    }
}
