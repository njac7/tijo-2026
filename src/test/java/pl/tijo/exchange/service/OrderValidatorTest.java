package pl.tijo.exchange.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import pl.tijo.exchange.domain.OrderSide;
import pl.tijo.exchange.domain.OrderType;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OrderValidatorTest {

    private final OrderValidator validator = new OrderValidator();

    @ParameterizedTest
    @ValueSource(longs = {0, -5})
    @DisplayName("Liczba akcji musi być większa od zera")
    void shouldRejectNonPositiveQuantity(long quantity) {
        // given
        PlaceOrderCommand command = limitBuy(quantity, "50.00");

        // when / then
        assertThatThrownBy(() -> validator.validate(command))
                .isInstanceOf(ExchangeException.class)
                .hasMessageContaining("większa od zera");
    }

    @Test
    @DisplayName("Zlecenie nie może przekraczać maksymalnej liczby akcji")
    void shouldRejectQuantityAboveLimit() {
        // given
        PlaceOrderCommand command = limitBuy(OrderValidator.MAX_QUANTITY + 1, "50.00");

        // when / then
        assertThatThrownBy(() -> validator.validate(command))
                .isInstanceOf(ExchangeException.class)
                .hasMessageContaining("najwyżej");
    }

    @Test
    @DisplayName("Cena może mieć najwyżej 2 miejsca po przecinku")
    void shouldRejectPriceWithMoreThanTwoDecimals() {
        // given
        PlaceOrderCommand command = limitBuy(10, "50.123");

        // when / then
        assertThatThrownBy(() -> validator.validate(command))
                .isInstanceOf(ExchangeException.class)
                .hasMessageContaining("2 miejsca po przecinku");
    }

    @Test
    @DisplayName("Zlecenie z limitem wymaga podania ceny")
    void shouldRejectLimitOrderWithoutPrice() {
        // given
        PlaceOrderCommand command = new PlaceOrderCommand(1L, "ALFA", OrderSide.BUY, OrderType.LIMIT, 10L, null);

        // when / then
        assertThatThrownBy(() -> validator.validate(command))
                .isInstanceOf(ExchangeException.class)
                .hasMessageContaining("wymaga podania ceny");
    }

    @Test
    @DisplayName("Cena musi być dodatnia")
    void shouldRejectZeroPrice() {
        // given
        PlaceOrderCommand command = limitBuy(10, "0.00");

        // when / then
        assertThatThrownBy(() -> validator.validate(command))
                .isInstanceOf(ExchangeException.class)
                .hasMessageContaining("większa od zera");
    }

    @Test
    @DisplayName("Zlecenie PKC nie wymaga ceny")
    void shouldAcceptMarketOrderWithoutPrice() {
        // given
        PlaceOrderCommand command = new PlaceOrderCommand(1L, "ALFA", OrderSide.SELL, OrderType.MARKET, 10L, null);

        // when / then
        assertThatCode(() -> validator.validate(command)).doesNotThrowAnyException();
    }

    private PlaceOrderCommand limitBuy(long quantity, String price) {
        return new PlaceOrderCommand(1L, "ALFA", OrderSide.BUY, OrderType.LIMIT, quantity, new BigDecimal(price));
    }
}
