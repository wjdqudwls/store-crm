package com.crmpos.customer.domain;

import com.crmpos.common.type.GradeCode;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 고객당 1행의 조회용 요약. 등급은 3개 컬럼으로 둔다 (ADR-004).
 * 키는 고객 ID를 그대로 쓴다.
 */
@Entity
@Table(name = "customer_summary")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class CustomerSummary {

    @Id
    private Long customerId;

    /** 이번 시즌(6월 1일 0시부터) 누적. */
    @Column(nullable = false)
    private int seasonTicketCount;

    @Column(nullable = false)
    private int seasonQty;

    @Column(nullable = false)
    private long seasonNetAmount;

    @Column(nullable = false)
    private long lifetimeAmount;

    @Column
    private LocalDateTime firstVisitAt;

    @Column
    private LocalDateTime lastVisitAt;

    @Column(nullable = false)
    private int ticketScore;

    @Column(nullable = false)
    private int amountScore;

    @Column(nullable = false)
    private int totalScore;

    /** 지금 실적 기준 등급. */
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private GradeCode computedGrade;

    /** 지금 적용 중인 등급. */
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private GradeCode currentGrade;

    /** 마지막 정기 산정에서 확정된 등급. */
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private GradeCode confirmedGrade;

    @Column(nullable = false)
    private int policyVersion;

    @Column(nullable = false)
    private LocalDateTime calculatedAt;

    /** 고객을 등록할 때 같이 만든다: NORMAL 등급, 0점·0원 (02-erd.md 3.4). */
    public static CustomerSummary initial(Long customerId, int policyVersion, LocalDateTime now) {
        CustomerSummary summary = new CustomerSummary();
        summary.customerId = customerId;
        summary.computedGrade = GradeCode.NORMAL;
        summary.currentGrade = GradeCode.NORMAL;
        summary.confirmedGrade = GradeCode.NORMAL;
        summary.policyVersion = policyVersion;
        summary.calculatedAt = now;
        return summary;
    }

    /** 구매 기록에서 다시 계산한 첫·마지막 방문일. 방문이 없으면 둘 다 null (BR-09). */
    public void updateVisits(LocalDateTime firstVisitAt, LocalDateTime lastVisitAt) {
        this.firstVisitAt = firstVisitAt;
        this.lastVisitAt = lastVisitAt;
    }

    /** 구매 기록에서 다시 계산한 이번 시즌 실적과 누적 금액을 담는다 (GRD-01·03). 적용 등급은 {@link #applyCurrentGrade}가 바꾼다. */
    public void updatePerformance(GradeResult season, int seasonQty, long lifetimeAmount, int policyVersion,
            LocalDateTime now) {
        this.seasonTicketCount = season.ticketCount();
        this.seasonQty = seasonQty;
        this.seasonNetAmount = season.netAmount();
        this.lifetimeAmount = lifetimeAmount;
        this.ticketScore = season.ticketScore();
        this.amountScore = season.amountScore();
        this.totalScore = season.totalScore();
        this.computedGrade = season.grade();
        this.policyVersion = policyVersion;
        this.calculatedAt = now;
    }

    public void applyCurrentGrade(GradeCode grade) {
        this.currentGrade = grade;
    }

    /** 정기 산정(6월 임시 재계산 포함)의 결과 (BR-05). */
    public void confirm(GradeCode grade) {
        this.confirmedGrade = grade;
    }
}
