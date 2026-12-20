package pl.tijo.exchange.domain;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AccountTest {

    private final Company company = new Company("ALFA", "Alfa Energia S.A.", Money.of("50.00"));

    @Test
    @DisplayName("Blokada gotówki zmniejsza wolne środki, ale nie gotówkę całkowitą")
    void shouldReduceAvailableCashWhenReserving() {
        // given
        Trader trader = new Trader("Anna", Money.of("1000.00"));

        // when
        trader.reserveCash(Money.of("300.00"));

        // then
        assertThat(trader.getCash()).isEqualByComparingTo("1000.00");
        assertThat(trader.getAvailableCash()).isEqualByComparingTo("700.00");
    }

    @Test
    @DisplayName("Nie można zablokować więcej gotówki, niż jest wolnej")
    void shouldNotReserveMoreCashThanAvailable() {
        // given
        Trader trader = new Trader("Anna", Money.of("100.00"));

        // when / then
        assertThatThrownBy(() -> trader.reserveCash(Money.of("100.01")))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    @DisplayName("Sprzedaż zablokowanych akcji zmniejsza ich liczbę i zwalnia blokadę")
    void shouldRemoveReservedSharesAfterSale() {
        // given
        Holding holding = new Holding(new Trader("Jan", Money.ZERO), company, 100);
        holding.reserve(40);

        // when
        holding.removeReserved(40);

        // then
        assertThat(holding.getQuantity()).isEqualTo(60);
        assertThat(holding.getReservedQuantity()).isZero();
        assertThat(holding.getAvailableQuantity()).isEqualTo(60);
    }

    @Test
    @DisplayName("Częściowe wykonanie zmienia status na częściowo wykonane, pełne na wykonane")
    void shouldUpdateStatusWhenOrderIsFilled() {
        // given
        Order order = new Order(new Trader("Anna", Money.ZERO), company, OrderSide.BUY, OrderType.LIMIT,
                Money.of("50.00"), 100, Instant.parse("2026-12-01T10:00:00Z"));

        // when
        order.fill(30);
        OrderStatus afterPartialFill = order.getStatus();
        order.fill(70);

        // then
        assertThat(afterPartialFill).isEqualTo(OrderStatus.PARTIALLY_FILLED);
        assertThat(order.getStatus()).isEqualTo(OrderStatus.FILLED);
        assertThat(order.getRemainingQuantity()).isZero();
    }

    @Test
    @DisplayName("Nie można anulować zlecenia, które zostało już wykonane")
    void shouldNotCancelFilledOrder() {
        // given
        Order order = new Order(new Trader("Anna", Money.ZERO), company, OrderSide.SELL, OrderType.LIMIT,
                Money.of("50.00"), 10, Instant.parse("2026-12-01T10:00:00Z"));
        order.fill(10);

        // when / then
        assertThatThrownBy(order::cancel).isInstanceOf(IllegalStateException.class);
    }
}
