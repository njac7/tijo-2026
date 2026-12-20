package pl.tijo.exchange.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;
import pl.tijo.exchange.domain.Company;
import pl.tijo.exchange.domain.Holding;
import pl.tijo.exchange.domain.Money;
import pl.tijo.exchange.domain.Order;
import pl.tijo.exchange.domain.OrderSide;
import pl.tijo.exchange.domain.OrderStatus;
import pl.tijo.exchange.domain.OrderType;
import pl.tijo.exchange.domain.Trader;
import pl.tijo.exchange.repository.CompanyRepository;
import pl.tijo.exchange.repository.HoldingRepository;
import pl.tijo.exchange.repository.OrderRepository;
import pl.tijo.exchange.repository.TradeRepository;
import pl.tijo.exchange.repository.TraderRepository;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest(properties = "app.seed-data=false")
@Transactional
class OrderServiceIntegrationTest {

    @Autowired
    private OrderService orderService;
    @Autowired
    private CompanyRepository companies;
    @Autowired
    private TraderRepository traders;
    @Autowired
    private HoldingRepository holdings;
    @Autowired
    private OrderRepository orders;
    @Autowired
    private TradeRepository trades;

    private Company company;
    private Trader buyer;
    private Trader seller;

    @BeforeEach
    void setUp() {
        company = companies.save(new Company("TEST", "Test S.A.", Money.of("50.00")));
        buyer = traders.save(new Trader("Buyer", Money.of("10000.00")));
        seller = traders.save(new Trader("Seller", Money.of("0.00")));
        holdings.save(new Holding(seller, company, 100));
    }

    @Test
    @DisplayName("Sparowane zlecenia przenoszą akcje i gotówkę między kontami")
    void shouldSettleMatchedOrders() {
        // given
        place(seller, OrderSide.SELL, OrderType.LIMIT, 10, "50.00");

        // when
        Order buyOrder = place(buyer, OrderSide.BUY, OrderType.LIMIT, 10, "50.00");

        // then
        assertThat(buyOrder.getStatus()).isEqualTo(OrderStatus.FILLED);
        assertThat(buyer.getCash()).isEqualByComparingTo("9500.00");
        assertThat(seller.getCash()).isEqualByComparingTo("500.00");
        assertThat(holdingOf(buyer).getQuantity()).isEqualTo(10);
        assertThat(holdingOf(seller).getQuantity()).isEqualTo(90);
        assertThat(company.getLastPrice()).isEqualByComparingTo("50.00");
        assertThat(trades.count()).isEqualTo(1);
    }

    @Test
    @DisplayName("Kupno poniżej limitu zwraca różnicę do wolnych środków")
    void shouldReleaseDifferenceWhenBoughtBelowLimit() {
        // given
        place(seller, OrderSide.SELL, OrderType.LIMIT, 10, "48.00");

        // when
        place(buyer, OrderSide.BUY, OrderType.LIMIT, 10, "50.00");

        // then
        assertThat(buyer.getCash()).isEqualByComparingTo("9520.00");
        assertThat(buyer.getReservedCash()).isEqualByComparingTo("0.00");
    }

    @Test
    @DisplayName("Niewykonana część zlecenia czeka w arkuszu z zablokowanymi środkami")
    void shouldKeepRemainingQuantityInBookWithReservedCash() {
        // given
        place(seller, OrderSide.SELL, OrderType.LIMIT, 4, "50.00");

        // when
        Order buyOrder = place(buyer, OrderSide.BUY, OrderType.LIMIT, 10, "50.00");

        // then
        assertThat(buyOrder.getStatus()).isEqualTo(OrderStatus.PARTIALLY_FILLED);
        assertThat(buyOrder.getRemainingQuantity()).isEqualTo(6);
        assertThat(buyer.getReservedCash()).isEqualByComparingTo("300.00");
    }

    @Test
    @DisplayName("Zlecenie bez pokrycia w gotówce jest odrzucane i nie trafia do bazy")
    void shouldRejectBuyOrderWithoutEnoughCash() {
        // given
        long ordersBefore = orders.count();

        // when / then
        assertThatThrownBy(() -> place(buyer, OrderSide.BUY, OrderType.LIMIT, 1000, "50.00"))
                .isInstanceOf(ExchangeException.class)
                .hasMessageContaining("Za mało wolnych środków");
        assertThat(orders.count()).isEqualTo(ordersBefore);
        assertThat(buyer.getReservedCash()).isEqualByComparingTo("0.00");
    }

    @Test
    @DisplayName("Nie można sprzedać więcej akcji, niż ma się wolnych")
    void shouldRejectSellOrderWithoutEnoughShares() {
        // given
        place(seller, OrderSide.SELL, OrderType.LIMIT, 80, "55.00");

        // when / then
        assertThatThrownBy(() -> place(seller, OrderSide.SELL, OrderType.LIMIT, 30, "55.00"))
                .isInstanceOf(ExchangeException.class)
                .hasMessageContaining("Nie masz tylu wolnych akcji");
    }

    @Test
    @DisplayName("Anulowanie zlecenia sprzedaży zwalnia zablokowane akcje")
    void shouldReleaseSharesWhenSellOrderIsCancelled() {
        // given
        Order sellOrder = place(seller, OrderSide.SELL, OrderType.LIMIT, 30, "55.00");

        // when
        Order cancelled = orderService.cancelOrder(sellOrder.getId(), seller.getId());

        // then
        assertThat(cancelled.getStatus()).isEqualTo(OrderStatus.CANCELLED);
        assertThat(holdingOf(seller).getReservedQuantity()).isZero();
        assertThat(holdingOf(seller).getAvailableQuantity()).isEqualTo(100);
    }

    @Test
    @DisplayName("Nie można anulować cudzego zlecenia")
    void shouldNotCancelOrderOfAnotherTrader() {
        // given
        Order sellOrder = place(seller, OrderSide.SELL, OrderType.LIMIT, 30, "55.00");

        // when / then
        assertThatThrownBy(() -> orderService.cancelOrder(sellOrder.getId(), buyer.getId()))
                .isInstanceOf(ExchangeException.class)
                .hasMessageContaining("tylko własne");
    }

    @Test
    @DisplayName("Zlecenie PKC przy pustym arkuszu zostaje anulowane bez zmian w portfelu")
    void shouldCancelMarketOrderWhenBookIsEmpty() {
        // when
        Order marketOrder = place(buyer, OrderSide.BUY, OrderType.MARKET, 10, null);

        // then
        assertThat(marketOrder.getStatus()).isEqualTo(OrderStatus.CANCELLED);
        assertThat(marketOrder.getFilledQuantity()).isZero();
        assertThat(buyer.getCash()).isEqualByComparingTo("10000.00");
    }

    private Order place(Trader trader, OrderSide side, OrderType type, long quantity, String price) {
        BigDecimal limitPrice = price == null ? null : new BigDecimal(price);
        return orderService.placeOrder(new PlaceOrderCommand(trader.getId(), company.getTicker(), side, type,
                quantity, limitPrice));
    }

    private Holding holdingOf(Trader trader) {
        return holdings.findByTraderAndCompany(trader, company).orElseThrow();
    }
}
