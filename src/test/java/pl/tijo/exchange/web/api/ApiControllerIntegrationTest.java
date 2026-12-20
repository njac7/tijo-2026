package pl.tijo.exchange.web.api;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import pl.tijo.exchange.domain.Company;
import pl.tijo.exchange.domain.Holding;
import pl.tijo.exchange.domain.Money;
import pl.tijo.exchange.domain.Trader;
import pl.tijo.exchange.repository.CompanyRepository;
import pl.tijo.exchange.repository.HoldingRepository;
import pl.tijo.exchange.repository.TraderRepository;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "app.seed-data=false")
@AutoConfigureMockMvc
@Transactional
class ApiControllerIntegrationTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private CompanyRepository companies;
    @Autowired
    private TraderRepository traders;
    @Autowired
    private HoldingRepository holdings;

    private Trader buyer;
    private Trader seller;

    @BeforeEach
    void setUp() {
        Company company = companies.save(new Company("API", "Api Test S.A.", Money.of("20.00")));
        buyer = traders.save(new Trader("Buyer", Money.of("5000.00")));
        seller = traders.save(new Trader("Seller", Money.of("0.00")));
        holdings.save(new Holding(seller, company, 50));
    }

    @Test
    @DisplayName("GET /api/companies zwraca spółki z kursem")
    void shouldListCompanies() throws Exception {
        // when / then
        mockMvc.perform(get("/api/companies"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.ticker == 'API')].lastPrice").value(20.00));
    }

    @Test
    @DisplayName("POST /api/orders tworzy zlecenie i zwraca 201")
    void shouldCreateOrder() throws Exception {
        // given
        String body = orderJson(seller, "SELL", 10, "21.00");

        // when / then
        mockMvc.perform(post("/api/orders").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("NEW"))
                .andExpect(jsonPath("$.remainingQuantity").value(10));
    }

    @Test
    @DisplayName("Arkusz zleceń pokazuje oczekujące zlecenie sprzedaży")
    void shouldShowRestingOrderInOrderBook() throws Exception {
        // given
        mockMvc.perform(post("/api/orders").contentType(MediaType.APPLICATION_JSON)
                .content(orderJson(seller, "SELL", 15, "22.50")));

        // when / then
        mockMvc.perform(get("/api/companies/API/orderbook"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.asks", hasSize(1)))
                .andExpect(jsonPath("$.asks[0].price").value(22.50))
                .andExpect(jsonPath("$.asks[0].quantity").value(15))
                .andExpect(jsonPath("$.bids", hasSize(0)));
    }

    @Test
    @DisplayName("Kupno po cenie oferty sprzedaży tworzy transakcję widoczną w API")
    void shouldCreateTradeWhenOrdersMatch() throws Exception {
        // given
        mockMvc.perform(post("/api/orders").contentType(MediaType.APPLICATION_JSON)
                .content(orderJson(seller, "SELL", 10, "21.00")));

        // when
        mockMvc.perform(post("/api/orders").contentType(MediaType.APPLICATION_JSON)
                        .content(orderJson(buyer, "BUY", 10, "21.00")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("FILLED"));

        // then
        mockMvc.perform(get("/api/companies/API/trades"))
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].price").value(21.00))
                .andExpect(jsonPath("$[0].quantity").value(10));
    }

    @Test
    @DisplayName("Portfel kupującego pokazuje akcje i pomniejszoną gotówkę po transakcji")
    void shouldUpdatePortfolioAfterTrade() throws Exception {
        // given
        mockMvc.perform(post("/api/orders").contentType(MediaType.APPLICATION_JSON)
                .content(orderJson(seller, "SELL", 10, "21.00")));
        mockMvc.perform(post("/api/orders").contentType(MediaType.APPLICATION_JSON)
                .content(orderJson(buyer, "BUY", 10, "21.00")));

        // when / then
        mockMvc.perform(get("/api/traders/{id}/portfolio", buyer.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.trader.cash").value(4790.00))
                .andExpect(jsonPath("$.holdings[0].ticker").value("API"))
                .andExpect(jsonPath("$.holdings[0].quantity").value(10));
    }

    @Test
    @DisplayName("Niepoprawna cena zwraca 400 z opisem błędu")
    void shouldReturnBadRequestForInvalidPrice() throws Exception {
        // given
        String body = orderJson(buyer, "BUY", 10, "20.555");

        // when / then
        mockMvc.perform(post("/api/orders").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail", containsString("2 miejsca po przecinku")));
    }

    @Test
    @DisplayName("Nieistniejąca spółka zwraca 404")
    void shouldReturnNotFoundForUnknownTicker() throws Exception {
        // when / then
        mockMvc.perform(get("/api/companies/NOPE/orderbook"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail", containsString("NOPE")));
    }

    @Test
    @DisplayName("DELETE /api/orders/{id} anuluje własne zlecenie")
    void shouldCancelOwnOrder() throws Exception {
        // given
        String response = mockMvc.perform(post("/api/orders").contentType(MediaType.APPLICATION_JSON)
                        .content(orderJson(buyer, "BUY", 10, "19.00")))
                .andReturn().getResponse().getContentAsString();
        String orderId = response.replaceAll(".*\"id\":(\\d+).*", "$1");

        // when / then
        mockMvc.perform(delete("/api/orders/{id}", orderId).param("traderId", buyer.getId().toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));
    }

    private String orderJson(Trader trader, String side, long quantity, String price) {
        return """
                {"traderId": %d, "ticker": "API", "side": "%s", "type": "LIMIT", "quantity": %d, "limitPrice": %s}
                """.formatted(trader.getId(), side, quantity, price);
    }
}
