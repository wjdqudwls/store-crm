package com.crmpos.customer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.crmpos.common.domain.StaffRole;
import com.crmpos.common.repository.StaffRepository;
import com.crmpos.support.TestAuth;
import com.crmpos.customer.domain.Season;
import com.crmpos.customer.domain.Customer;
import com.crmpos.customer.domain.CustomerDraft;
import com.crmpos.customer.domain.CustomerSource;
import com.crmpos.customer.domain.CustomerSummary;
import com.crmpos.customer.domain.Nationality;
import com.crmpos.customer.repository.CustomerRepository;
import com.crmpos.customer.repository.CustomerSummaryRepository;
import com.crmpos.support.IntegrationTest;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

/** 컨트롤러부터 DB까지: 등록 → 검색 → 상세 → 수정 (CUS-01·02·04). 가상 데이터다. */
@IntegrationTest
@AutoConfigureMockMvc
@Transactional
class CustomerSearchDetailUpdateIntegrationTest {

    private static final String REGISTER = """
            {"name":"통합 김하늘","phone":"010-0000-4821","nationality":"DOMESTIC",
             "agreements":{"privacy":true,"age14":true,"marketingSms":true,"marketingKakao":false},
             "birthYear":1991,"birthMd":"0314",
             "address":{"sido":"서울","gu":"강남구","detail":"테헤란로 123 401호"},"gender":"F",
             "preferredItemTypes":["OUTER"],
             "sizes":{"top":"M","outer":"90","bottom":"26","shoes":"240"},"contactChannel":"KAKAO"}""";

    @Autowired
    MockMvc mockMvc;
    @Autowired
    StaffRepository staffRepository;
    @Autowired
    CustomerRepository customerRepository;
    @Autowired
    CustomerSummaryRepository summaryRepository;

    private long registerAndGetId(String body) throws Exception {
        String json = mockMvc.perform(post("/api/v1/customers").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return Long.parseLong(json.replaceAll(".*\"id\":(\\d+).*", "$1"));
    }

    private ResultActions update(long id, String body) throws Exception {
        return mockMvc.perform(patch("/api/v1/customers/" + id).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    @Test
    @DisplayName("등록한 고객을 이름 일부로 찾으면 뒷자리 4개만 보이고, 상세에서 전체 번호·등급·가입매장을 본다")
    void should_searchThenShowDetail() throws Exception {
        long id = registerAndGetId(REGISTER);

        mockMvc.perform(get("/api/v1/customers").param("name", "통합 김"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].id").value(id))
                .andExpect(jsonPath("$.content[0].phoneMasked").value("****-4821"))
                .andExpect(jsonPath("$.content[0].grade").value("NORMAL"))
                .andExpect(jsonPath("$.content[0].staffName").value((Object) null))
                .andExpect(jsonPath("$.totalElements").value(1));

        mockMvc.perform(get("/api/v1/customers/" + id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("통합 김하늘"))
                .andExpect(jsonPath("$.phone").value("010-0000-4821"))
                .andExpect(jsonPath("$.homeStore.name").value("강남점"))
                .andExpect(jsonPath("$.staff").value((Object) null))
                .andExpect(jsonPath("$.grade.current").value("NORMAL"))
                .andExpect(jsonPath("$.grade.season").value(Season.label(LocalDate.now())))
                .andExpect(jsonPath("$.grade.confirmedStatus").value(Season.isProvisional(LocalDate.now())
                        ? "PROVISIONAL" : "CONFIRMED"))
                .andExpect(jsonPath("$.grade.discountRate").value(0))
                .andExpect(jsonPath("$.grade.confirmedBasis").value((Object) null))
                .andExpect(jsonPath("$.stats.lastVisitAt").value((Object) null))
                .andExpect(jsonPath("$.profile.sizes.outer").value("90"))
                .andExpect(jsonPath("$.profile.preferredItemTypes[0]").value("OUTER"))
                .andExpect(jsonPath("$.marketing.sms").value(true))
                .andExpect(jsonPath("$.marketing.kakao").value(false))
                .andExpect(jsonPath("$.addressDetail").doesNotExist());
    }

    @Test
    @DisplayName("상세주소는 include=address일 때만 복호화해서 준다")
    void should_returnAddressOnlyWhenAsked() throws Exception {
        long id = registerAndGetId(REGISTER);

        mockMvc.perform(get("/api/v1/customers/" + id).param("include", "address"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.addressDetail").value("테헤란로 123 401호"));
    }

    @Test
    @DisplayName("없는 이름은 빈 목록, 없는 고객 상세는 404")
    void should_returnEmptyOrNotFound() throws Exception {
        mockMvc.perform(get("/api/v1/customers").param("name", "아무도없는이름"))
                .andExpect(jsonPath("$.content.length()").value(0));
        mockMvc.perform(get("/api/v1/customers/999999"))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("CUSTOMER_NOT_FOUND"));
    }

    private long storeIdOf(String loginId) {
        return staffRepository.findByLoginId(loginId).orElseThrow().getStore().getId();
    }

    private long saveCustomer(String name, int seq, Long homeStoreId, LocalDateTime lastVisit) {
        CustomerDraft draft = CustomerDraft.builder().name(name).nationality(Nationality.DOMESTIC)
                .phoneEnc(new byte[] {1}).phoneHash(String.format("%064d", 7000 + seq)).phoneLast4("0000")
                .privacyAgreed(true).age14Confirmed(true).homeStoreId(homeStoreId).source(CustomerSource.STORE).build();
        LocalDateTime now = LocalDateTime.of(2026, 12, 1, 9, 0);
        Customer customer = customerRepository.saveAndFlush(Customer.register(draft, now));
        CustomerSummary summary = CustomerSummary.initial(customer.getId(), 1, now);
        if (lastVisit != null) {
            summary.updateVisits(lastVisit, lastVisit);
        }
        summaryRepository.saveAndFlush(summary);
        return customer.getId();
    }

    private ResultActions listAs(String loginId, String name) throws Exception {
        var request = get("/api/v1/customers").param("size", "100");
        if (name != null) {
            request.param("name", name);
        }
        if (loginId != null) {
            request.header(HttpHeaders.AUTHORIZATION, TestAuth.bearer(staffRepository.findByLoginId(loginId).orElseThrow().getId()));
        }
        return mockMvc.perform(request);
    }

    @Test
    @DisplayName("이름이 비면 매장 계정·직원은 자기 매장 고객만 최근 방문순으로, 본사는 전체를 받는다")
    void should_listByRole_when_nameBlank() throws Exception {
        long gn = storeIdOf("store-gn01");
        long hd = storeIdOf("store-hd01");
        long gnOld = saveCustomer("목록테스트 강남오래", 1, gn, LocalDateTime.of(2026, 10, 1, 10, 0));
        long gnNew = saveCustomer("목록테스트 강남최근", 2, gn, LocalDateTime.of(2026, 12, 5, 10, 0));
        long gnNone = saveCustomer("목록테스트 강남무방문", 3, gn, null);
        long hdOne = saveCustomer("목록테스트 홍대", 4, hd, LocalDateTime.of(2026, 12, 9, 10, 0));

        // 매장 계정(강남): 강남 고객만, 최근순 → 기록 없음은 맨 뒤
        String store = listAs(null, null).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        List<Long> storeIds = ids(store);
        assertThat(storeIds).containsExactly(gnNew, gnOld, gnNone);

        // 직원(강남 주니어): 같은 목록, 빈 이름(공백)도 같다
        assertThat(ids(listAs("gn01-junior", "   ").andExpect(status().isOk()).andReturn().getResponse()
                .getContentAsString())).containsExactly(gnNew, gnOld, gnNone);

        // 홍대 매장 계정: 홍대 고객만
        assertThat(ids(listAs("store-hd01", null).andReturn().getResponse().getContentAsString()))
                .containsExactly(hdOne);

        // 본사: 두 매장 모두, 최근 방문 순서
        List<Long> hq = ids(listAs("hq", null).andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        assertThat(hq).contains(gnNew, gnOld, gnNone, hdOne);
        assertThat(hq.indexOf(hdOne)).isLessThan(hq.indexOf(gnNew));
        assertThat(hq.indexOf(gnNew)).isLessThan(hq.indexOf(gnOld));
        assertThat(hq.indexOf(gnOld)).isLessThan(hq.indexOf(gnNone));
    }

    @Test
    @DisplayName("이름을 주면 다른 매장 고객도 찾고, 키오스크는 이름이 비어도 403")
    void should_searchAcrossStores_andRejectKiosk() throws Exception {
        long hdOne = saveCustomer("목록테스트 타매장고객", 5, storeIdOf("store-hd01"), null);

        assertThat(ids(listAs(null, "타매장고객").andExpect(status().isOk()).andReturn().getResponse()
                .getContentAsString())).containsExactly(hdOne);
        listAs("gn01-kiosk", null).andExpect(status().isForbidden());
    }

    private static List<Long> ids(String json) {
        List<Long> ids = new java.util.ArrayList<>();
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("\"id\":(\\d+)").matcher(json);
        while (m.find()) {
            ids.add(Long.parseLong(m.group(1)));
        }
        return ids;
    }

    @Test
    @DisplayName("수정하면 프로필·담당 직원·마케팅 수신이 바뀌고 상세 모양으로 돌려준다")
    void should_updateProfile() throws Exception {
        long id = registerAndGetId(REGISTER);
        Long staffId = staffRepository.findAll().stream()
                .filter(s -> s.getLoginId().equals("gn01-senior")).findFirst().orElseThrow().getId();

        update(id, """
                {"name":"통합 김하나","phone":"010-0000-4821","nationality":"DOMESTIC","gender":"F",
                 "address":{"sido":"서울","gu":"서초구","detail":"서초대로 1"},
                 "sizes":{"outer":"95"},"contactChannel":"SMS","staffId":%d,
                 "marketing":{"sms":false,"kakao":true}}""".formatted(staffId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("통합 김하나"))
                .andExpect(jsonPath("$.staff.name").value("강남 시니어"))
                .andExpect(jsonPath("$.profile.regionGu").value("서초구"))
                .andExpect(jsonPath("$.profile.sizes.outer").value("95"))
                .andExpect(jsonPath("$.profile.sizes.top").value((Object) null))
                .andExpect(jsonPath("$.marketing.sms").value(false))
                .andExpect(jsonPath("$.marketing.kakao").value(true))
                .andExpect(jsonPath("$.homeStore.name").value("강남점"));

        mockMvc.perform(get("/api/v1/customers").param("name", "통합 김하나"))
                .andExpect(jsonPath("$.content[0].staffName").value("강남 시니어"));
        mockMvc.perform(get("/api/v1/customers/" + id).param("include", "address"))
                .andExpect(jsonPath("$.addressDetail").value("서초대로 1"));
    }

    @Test
    @DisplayName("번호를 바꾸면 뒷자리가 바뀌고, 다른 고객의 번호로 바꾸면 409로 막힌다")
    void should_changePhoneOrReject() throws Exception {
        long first = registerAndGetId(REGISTER);
        long second = registerAndGetId(REGISTER.replace("010-0000-4821", "010-0000-0937").replace("통합 김하늘", "통합 박도윤"));
        String body = """
                {"name":"통합 김하늘","phone":"%s","nationality":"DOMESTIC","marketing":{"sms":true,"kakao":false}}""";

        update(first, body.formatted("010-0000-7777")).andExpect(status().isOk())
                .andExpect(jsonPath("$.phone").value("010-0000-7777"));
        mockMvc.perform(get("/api/v1/customers").param("name", "통합 김하늘"))
                .andExpect(jsonPath("$.content[0].phoneMasked").value("****-7777"));

        update(first, body.formatted("+82 10 0000 0937")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CUSTOMER_PHONE_DUPLICATED"))
                .andExpect(jsonPath("$.details.customerId").value(second))
                .andExpect(jsonPath("$.details.name").value("통합 박도윤"));
        // 막힌 뒤에도 원래 번호가 그대로다
        mockMvc.perform(get("/api/v1/customers/" + first)).andExpect(jsonPath("$.phone").value("010-0000-7777"));
    }

    @Test
    @DisplayName("직원 직급 계정은 볼 수는 있지만 수정은 403")
    void should_allowReadButNotUpdate_forStaffRank() throws Exception {
        long id = registerAndGetId(REGISTER);
        Long staffAccount = staffRepository.findAll().stream().filter(s -> s.getRole() == StaffRole.STAFF)
                .findFirst().orElseThrow().getId();

        mockMvc.perform(get("/api/v1/customers/" + id).header(HttpHeaders.AUTHORIZATION, TestAuth.bearer(staffAccount)))
                .andExpect(status().isOk());
        mockMvc.perform(patch("/api/v1/customers/" + id).header(HttpHeaders.AUTHORIZATION, TestAuth.bearer(staffAccount))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"x","phone":"010-0000-4821","marketing":{"sms":false,"kakao":false}}"""))
                .andExpect(status().isForbidden());
        assertThat(customerRepository.findById(id).orElseThrow().getName()).isEqualTo("통합 김하늘");
    }
}
