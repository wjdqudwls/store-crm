package com.crmpos.customer.controller;

import com.crmpos.common.type.GradeCode;
import java.util.List;

/** 새 등급 기준 본문 (03-api.md 4.12 모양에서 구간·컷만). */
public record GradePolicyRequest(List<Band> amountRules, List<Band> ticketRules, List<Cut> gradeCuts) {

    public record Band(Long minValue, Integer score) {
    }

    public record Cut(GradeCode grade, Integer minScore) {
    }
}
