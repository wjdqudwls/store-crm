package com.crmpos.customer.controller;

import com.crmpos.common.type.GradeCode;
import com.crmpos.common.web.KstTime;
import com.crmpos.customer.domain.GradeChangeReason;
import com.crmpos.customer.domain.GradeHistory;
import java.time.OffsetDateTime;

/** 등급 이력 항목 (03-api.md 4.12). */
public record GradeHistoryItem(Long id, GradeCode fromGrade, GradeCode toGrade, GradeChangeReason reason, String season,
        int ticketCount, long netAmount, int totalScore, int policyVersion, OffsetDateTime createdAt) {

    public static GradeHistoryItem from(GradeHistory h) {
        return new GradeHistoryItem(h.getId(), h.getFromGrade(), h.getToGrade(), h.getReason(), h.getSeason(),
                h.getTicketCount(), h.getNetAmount(), h.getTotalScore(), h.getPolicyVersion(),
                KstTime.toOffset(h.getCreatedAt()));
    }
}
