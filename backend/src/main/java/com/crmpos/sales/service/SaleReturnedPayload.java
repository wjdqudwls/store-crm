package com.crmpos.sales.service;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

/** outbox에 남기는 SALE_RETURNED v1 (03-api.md 6장). {@code replacementCustomerId}는 정정으로 취소할 때 정정 판매의 고객이다. */
public record SaleReturnedPayload(String eventId, String eventType, int version, String occurredAt, Long saleId,
        Long returnId, String kind, Long customerId, List<Line> lines,
        @JsonInclude(JsonInclude.Include.NON_NULL) Long replacementCustomerId) {

    public record Line(Long saleLineId, int qty, long amount) {
    }
}
