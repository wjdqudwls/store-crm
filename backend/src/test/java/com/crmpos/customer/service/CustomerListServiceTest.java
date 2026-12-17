package com.crmpos.customer.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.crmpos.common.domain.StaffRole;
import com.crmpos.common.security.CurrentAccount;
import com.crmpos.common.type.GradeCode;
import com.crmpos.common.web.PageResponse;
import com.crmpos.customer.controller.CustomerListItem;
import com.crmpos.customer.repository.CustomerListRow;
import com.crmpos.customer.repository.CustomerQueryMapper;
import com.crmpos.common.repository.StaffRepository;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** 고객 목록: 이름이 있으면 브랜드 전체 검색, 비면 내 매장(본사는 전체)의 최근 방문순 (CUS-01). DB 없이 확인한다. */
@ExtendWith(MockitoExtension.class)
class CustomerListServiceTest {

    private static final CurrentAccount STORE = new CurrentAccount(2L, StaffRole.STORE, 3L);
    private static final CurrentAccount STAFF = new CurrentAccount(5L, StaffRole.JUNIOR, 3L);
    private static final CurrentAccount HQ = new CurrentAccount(1L, StaffRole.HQ, null);

    @Mock
    CustomerQueryMapper queryMapper;
    @Mock
    StaffRepository staffRepository;
    @InjectMocks
    CustomerQueryService service;

    private static CustomerListRow row(long id) {
        return new CustomerListRow(id, "김하늘", "4821", GradeCode.B, LocalDateTime.of(2026, 12, 1, 10, 0), null);
    }

    @Test
    @DisplayName("이름이 비면 매장 계정은 자기 매장 고객 목록을 받는다")
    void should_listMyStore_when_nameBlank_andStoreAccount() {
        given(queryMapper.listByStore(3L, 20, 0)).willReturn(List.of(row(10L), row(11L)));
        given(queryMapper.countByStore(3L)).willReturn(2L);

        PageResponse<CustomerListItem> page = service.search(null, 0, 20, STORE);

        assertThat(page.content()).extracting(CustomerListItem::id).containsExactly(10L, 11L);
        assertThat(page.totalElements()).isEqualTo(2);
        verify(queryMapper, never()).searchByName(any(), eq(20), eq(0));
    }

    @Test
    @DisplayName("공백만 있어도 빈 이름으로 보고, 직원 계정도 자기 매장 목록을 받는다")
    void should_treatWhitespaceAsBlank_forEmployee() {
        given(queryMapper.listByStore(3L, 20, 40)).willReturn(List.of(row(10L)));
        given(queryMapper.countByStore(3L)).willReturn(41L);

        PageResponse<CustomerListItem> page = service.search("   ", 2, 20, STAFF);

        assertThat(page.content()).hasSize(1);
        assertThat(page.page()).isEqualTo(2);
        assertThat(page.totalElements()).isEqualTo(41);
    }

    @Test
    @DisplayName("본사 계정은 이름이 비면 매장 구분 없이(매장 ID 없이) 전체를 읽는다")
    void should_listAll_when_nameBlank_andHq() {
        given(queryMapper.listByStore(null, 20, 0)).willReturn(List.of(row(10L)));
        given(queryMapper.countByStore(null)).willReturn(5000L);

        PageResponse<CustomerListItem> page = service.search("", 0, 20, HQ);

        assertThat(page.totalElements()).isEqualTo(5000);
        verify(queryMapper).listByStore(null, 20, 0);
    }

    @Test
    @DisplayName("이름이 있으면 매장과 상관없이 브랜드 전체에서 부분 일치로 찾는다")
    void should_searchBrandWide_when_nameGiven() {
        given(queryMapper.searchByName("김하", 20, 0)).willReturn(List.of(row(10L)));
        given(queryMapper.countByName("김하")).willReturn(1L);

        PageResponse<CustomerListItem> page = service.search(" 김하 ", 0, 20, STORE);

        assertThat(page.content()).hasSize(1);
        verify(queryMapper, never()).listByStore(any(), eq(20), eq(0));
    }

    @Test
    @DisplayName("매장 ID가 없는 매장·직원 계정은 전체를 내보내지 않고 빈 목록이다")
    void should_returnEmpty_when_nonHqWithoutStore() {
        PageResponse<CustomerListItem> page = service.search(null, 0, 20, new CurrentAccount(9L, StaffRole.STORE, null));

        assertThat(page.content()).isEmpty();
        assertThat(page.totalElements()).isZero();
        verify(queryMapper, never()).listByStore(any(), eq(20), eq(0));
    }
}
