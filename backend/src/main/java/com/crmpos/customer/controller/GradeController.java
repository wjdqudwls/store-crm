package com.crmpos.customer.controller;

import com.crmpos.common.security.CurrentAccount;
import com.crmpos.common.web.PageResponse;
import com.crmpos.customer.service.GradePolicyService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** 등급 기준·할인율·이력 (GRD-04·06). */
@Tag(name = "등급")
@RestController
@RequiredArgsConstructor
public class GradeController {

    private final GradePolicyService service;

    @Operation(summary = "등급 기준 조회", description = "키오스크를 뺀 로그인한 누구나. 지금 적용 중인 구간·점수·등급 컷과 할인율, 예약된 다음 기준(next).")
    @GetMapping("/grade-policy")
    public GradePolicyResponse get(CurrentAccount account) {
        return service.get(account);
    }

    @Operation(summary = "등급 기준 버전 목록", description = "본사만. 버전과 적용 시작일, 최신순.")
    @GetMapping("/grade-policy/versions")
    public List<GradePolicyResponse.Next> versions(CurrentAccount account) {
        return service.versions(account);
    }

    @Operation(summary = "새 등급 기준 저장", description = "본사만. 구간·컷은 0 이상 정수이고 위에서 아래로 커져야 한다(400). 7월~5월에 저장하면 다음 6월 1일부터, 6월이면 저장한 날부터 적용한다. 성공하면 201.")
    @PostMapping("/grade-policy")
    @ResponseStatus(HttpStatus.CREATED)
    public GradePolicyResponse create(CurrentAccount account, @RequestBody GradePolicyRequest request) {
        return service.create(request, account);
    }

    @Operation(summary = "등급별 할인율 저장", description = "본사만. [{grade, rate(0~100)}], 바로 적용한다. 성공하면 204.")
    @PutMapping("/grade-discounts")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void saveDiscounts(CurrentAccount account, @RequestBody List<DiscountItem> items) {
        service.saveDiscounts(items, account);
    }

    @Operation(summary = "고객 등급 이력", description = "키오스크를 뺀 로그인한 누구나. 최신순 목록. 없는 고객은 CUSTOMER_NOT_FOUND 404.")
    @GetMapping("/customers/{customerId}/grade-history")
    public PageResponse<GradeHistoryItem> history(CurrentAccount account, @PathVariable Long customerId,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "50") @Min(1) @Max(100) int size) {
        return service.history(customerId, page, size, account);
    }
}
