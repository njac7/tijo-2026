package pl.tijo.exchange.engine;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import pl.tijo.exchange.domain.Company;
import pl.tijo.exchange.domain.Money;
import pl.tijo.exchange.domain.Order;
import pl.tijo.exchange.domain.OrderSide;
import pl.tijo.exchange.domain.OrderType;
import pl.tijo.exchange.domain.Trader;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class MatchingEngineTest {

    private static final Instant START = Instant.parse("2026-12-01T10:00:00Z");

    private final MatchingEngine engine = new MatchingEngine();
    private final Company company = new Company("ALFA", "Alfa Energia S.A.", Money.of("50.00"));
    private final Trader buyer = new Trader("Buyer", Money.of("100000.00"));
    private final Trader seller = new Trader("Seller", Money.of("100000.00"));
    private final Trader otherSeller = new Trader("Other seller", Money.of("100000.00"));

    @Test
    @DisplayName("Kupno z limitem paruje się najpierw z najtańszą ofertą sprzedaży")
    void shouldMatchBuyOrderWithCheapestAskFirst() {
        // given
        Order expensiveAsk = limit(seller, OrderSide.SELL, "52.00", 10, 0);
        Order cheapAsk = limit(otherSeller, OrderSide.SELL, "51.00", 10, 1);
        Order incoming = limit(buyer, OrderSide.BUY, "53.00", 5, 2);

        // when
        List<Fill> fills = engine.match(incoming, List.of(expensiveAsk, cheapAsk), null);

        // then
        assertThat(fills).hasSize(1);
        assertThat(fills.getFirst().restingOrder()).isSameAs(cheapAsk);
    }

    @Test
    @DisplayName("Przy tej samej cenie pierwszeństwo ma zlecenie złożone wcześniej")
    void shouldPreferEarlierOrderAtTheSamePrice() {
        // given
        Order laterAsk = limit(seller, OrderSide.SELL, "51.00", 10, 5);
        Order earlierAsk = limit(otherSeller, OrderSide.SELL, "51.00", 10, 1);
        Order incoming = limit(buyer, OrderSide.BUY, "51.00", 10, 6);

        // when
        List<Fill> fills = engine.match(incoming, List.of(laterAsk, earlierAsk), null);

        // then
        assertThat(fills).extracting(Fill::restingOrder).containsExactly(earlierAsk);
    }

    @Test
    @DisplayName("Transakcja zawierana jest po cenie zlecenia czekającego w arkuszu")
    void shouldExecuteAtRestingOrderPrice() {
        // given
        Order ask = limit(seller, OrderSide.SELL, "50.50", 10, 0);
        Order incoming = limit(buyer, OrderSide.BUY, "55.00", 10, 1);

        // when
        List<Fill> fills = engine.match(incoming, List.of(ask), null);

        // then
        assertThat(fills.getFirst().price()).isEqualByComparingTo("50.50");
    }

    @Test
    @DisplayName("Duże zlecenie wykonuje się częściowo na kilku poziomach cenowych")
    void shouldSplitLargeOrderAcrossPriceLevels() {
        // given
        Order firstAsk = limit(seller, OrderSide.SELL, "51.00", 40, 0);
        Order secondAsk = limit(otherSeller, OrderSide.SELL, "51.50", 100, 1);
        Order incoming = limit(buyer, OrderSide.BUY, "52.00", 100, 2);

        // when
        List<Fill> fills = engine.match(incoming, List.of(firstAsk, secondAsk), null);

        // then
        assertThat(fills).extracting(Fill::quantity).containsExactly(40L, 60L);
        assertThat(fills).extracting(Fill::price)
                .usingElementComparator(BigDecimal::compareTo)
                .containsExactly(new BigDecimal("51.00"), new BigDecimal("51.50"));
    }

    @Test
    @DisplayName("Kupno z limitem nie paruje się z ofertą powyżej limitu")
    void shouldNotMatchAskAboveBuyLimit() {
        // given
        Order ask = limit(seller, OrderSide.SELL, "51.01", 10, 0);
        Order incoming = limit(buyer, OrderSide.BUY, "51.00", 10, 1);

        // when
        List<Fill> fills = engine.match(incoming, List.of(ask), null);

        // then
        assertThat(fills).isEmpty();
    }

    @Test
    @DisplayName("Sprzedaż z limitem nie paruje się z ofertą kupna poniżej limitu")
    void shouldNotMatchBidBelowSellLimit() {
        // given
        Order bid = limit(buyer, OrderSide.BUY, "49.99", 10, 0);
        Order incoming = limit(seller, OrderSide.SELL, "50.00", 10, 1);

        // when
        List<Fill> fills = engine.match(incoming, List.of(bid), null);

        // then
        assertThat(fills).isEmpty();
    }

    @Test
    @DisplayName("Silnik pomija zlecenia tego samego inwestora")
    void shouldSkipOrdersOfTheSameTrader() {
        // given
        Order ownAsk = limit(buyer, OrderSide.SELL, "50.00", 10, 0);
        Order foreignAsk = limit(seller, OrderSide.SELL, "50.50", 10, 1);
        Order incoming = limit(buyer, OrderSide.BUY, "51.00", 10, 2);

        // when
        List<Fill> fills = engine.match(incoming, List.of(ownAsk, foreignAsk), null);

        // then
        assertThat(fills).extracting(Fill::restingOrder).containsExactly(foreignAsk);
    }

    @Test
    @DisplayName("Kupno PKC kupuje tylko tyle akcji, na ile wystarcza budżet")
    void shouldLimitMarketBuyByBudget() {
        // given
        Order ask = limit(seller, OrderSide.SELL, "40.00", 100, 0);
        Order incoming = market(buyer, OrderSide.BUY, 100, 1);

        // when
        List<Fill> fills = engine.match(incoming, List.of(ask), Money.of("1000.00"));

        // then
        assertThat(fills).extracting(Fill::quantity).containsExactly(25L);
    }

    @Test
    @DisplayName("Sprzedaż PKC paruje się z najwyższymi ofertami kupna")
    void shouldMatchMarketSellWithHighestBids() {
        // given
        Order lowBid = limit(buyer, OrderSide.BUY, "49.00", 10, 0);
        Order highBid = limit(otherSeller, OrderSide.BUY, "49.50", 10, 1);
        Order incoming = market(seller, OrderSide.SELL, 15, 2);

        // when
        List<Fill> fills = engine.match(incoming, List.of(lowBid, highBid), null);

        // then
        assertThat(fills).extracting(Fill::restingOrder).containsExactly(highBid, lowBid);
        assertThat(fills).extracting(Fill::quantity).containsExactly(10L, 5L);
    }

    @Test
    @DisplayName("Pusty arkusz nie daje żadnej transakcji")
    void shouldReturnNoFillsForEmptyBook() {
        // given
        Order incoming = market(buyer, OrderSide.BUY, 10, 0);

        // when
        List<Fill> fills = engine.match(incoming, List.of(), Money.of("1000.00"));

        // then
        assertThat(fills).isEmpty();
    }

    private Order limit(Trader trader, OrderSide side, String price, long quantity, int secondsAfterStart) {
        return new Order(trader, company, side, OrderType.LIMIT, Money.of(price), quantity,
                START.plusSeconds(secondsAfterStart));
    }

    private Order market(Trader trader, OrderSide side, long quantity, int secondsAfterStart) {
        return new Order(trader, company, side, OrderType.MARKET, null, quantity,
                START.plusSeconds(secondsAfterStart));
    }
}
