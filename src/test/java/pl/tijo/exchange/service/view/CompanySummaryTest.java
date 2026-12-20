package pl.tijo.exchange.service.view;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class CompanySummaryTest {

    @Test
    @DisplayName("Zmiana procentowa liczona jest względem kursu odniesienia")
    void shouldCalculateChangePercentAgainstReferencePrice() {
        // given
        CompanySummary summary = summary("50.00", "51.00", List.of());

        // when
        BigDecimal changePercent = summary.changePercent();

        // then
        assertThat(changePercent).isEqualByComparingTo("2.00");
        assertThat(summary.trend()).isEqualTo("up");
    }

    @Test
    @DisplayName("Minimum i maksimum wyznaczane są z historii cen")
    void shouldFindLowAndHighInPriceHistory() {
        // given
        List<BigDecimal> history = List.of(new BigDecimal("50.00"), new BigDecimal("48.20"),
                new BigDecimal("53.10"), new BigDecimal("49.00"));
        CompanySummary summary = summary("50.00", "49.00", history);

        // when
        BigDecimal low = summary.low();
        BigDecimal high = summary.high();

        // then
        assertThat(low).isEqualByComparingTo("48.20");
        assertThat(high).isEqualByComparingTo("53.10");
        assertThat(summary.trend()).isEqualTo("down");
    }

    private CompanySummary summary(String reference, String last, List<BigDecimal> history) {
        return new CompanySummary("ALFA", "Alfa Energia S.A.", new BigDecimal(reference), new BigDecimal(last),
                null, null, 0, history);
    }
}
