package pl.tijo.exchange.web;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import pl.tijo.exchange.domain.Company;
import pl.tijo.exchange.domain.Money;
import pl.tijo.exchange.domain.Trader;
import pl.tijo.exchange.repository.CompanyRepository;
import pl.tijo.exchange.repository.TraderRepository;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "app.seed-data=false")
@AutoConfigureMockMvc
@Transactional
class PageControllerIntegrationTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private CompanyRepository companies;
    @Autowired
    private TraderRepository traders;

    private MockHttpSession session;

    @BeforeEach
    void setUp() {
        companies.save(new Company("WEB", "Web Test S.A.", Money.of("10.00")));
        Trader trader = traders.save(new Trader("Tester", Money.of("1000.00")));
        session = new MockHttpSession();
        session.setAttribute(PageController.TRADER_SESSION_KEY, trader.getId());
    }

    @Test
    @DisplayName("Strona główna wyświetla notowania spółek")
    void shouldRenderMarketPage() throws Exception {
        // when / then
        mockMvc.perform(get("/").session(session))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Web Test S.A.")));
    }

    @Test
    @DisplayName("Złożenie poprawnego zlecenia z formularza przekierowuje z komunikatem sukcesu")
    void shouldPlaceOrderFromForm() throws Exception {
        // when / then
        mockMvc.perform(post("/orders").session(session)
                        .param("ticker", "WEB")
                        .param("side", "BUY")
                        .param("type", "LIMIT")
                        .param("quantity", "5")
                        .param("limitPrice", "9.50"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/companies/WEB"))
                .andExpect(flash().attribute("success", containsString("czeka w arkuszu")));
    }

    @Test
    @DisplayName("Zlecenie bez pokrycia z formularza wraca z komunikatem błędu")
    void shouldShowErrorForOrderWithoutCoverage() throws Exception {
        // when / then
        mockMvc.perform(post("/orders").session(session)
                        .param("ticker", "WEB")
                        .param("side", "BUY")
                        .param("type", "LIMIT")
                        .param("quantity", "500")
                        .param("limitPrice", "10.00"))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attribute("error", containsString("Za mało wolnych środków")));
    }

    @Test
    @DisplayName("Strona nieistniejącej spółki zwraca 404")
    void shouldReturnNotFoundPageForUnknownCompany() throws Exception {
        // when / then
        mockMvc.perform(get("/companies/NOPE").session(session))
                .andExpect(status().isNotFound())
                .andExpect(content().string(containsString("Nie ma spółki NOPE")));
    }
}
