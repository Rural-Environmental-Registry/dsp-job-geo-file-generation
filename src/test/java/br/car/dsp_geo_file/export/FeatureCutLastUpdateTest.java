package br.car.dsp_geo_file.export;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.ResultSetExtractor;

import java.sql.Date;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class FeatureCutLastUpdateTest {

    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final FeatureCutLastUpdate lastUpdate = new FeatureCutLastUpdate(jdbc);

    private final FeatureFilter filter = new FeatureFilter("\"territory_level_3_id\" = ?", List.of("35"));

    @Test
    void find_FormatsTheLatestTimestampInUtcWithoutFractionalSeconds() {
        when(jdbc.query(anyString(), any(ResultSetExtractor.class), any(Object[].class)))
                .thenReturn(OffsetDateTime.parse("2026-08-18T18:43:48.987Z"));

        Optional<String> value = lastUpdate.find(table("timestamptz"), filter);

        assertEquals(Optional.of("2026-08-18T18:43:48Z"), value);
    }

    @Test
    void find_KeepsADateColumnAsACalendarDay() {
        when(jdbc.query(anyString(), any(ResultSetExtractor.class), any(Object[].class)))
                .thenReturn(Date.valueOf("2026-08-18"));

        Optional<String> value = lastUpdate.find(table("date"), filter);

        assertEquals(Optional.of("2026-08-18"), value);
    }

    @Test
    void find_IsEmptyWhenEveryUpdatedAtIsNull() {
        when(jdbc.query(anyString(), any(ResultSetExtractor.class), any(Object[].class)))
                .thenReturn(null);

        assertTrue(lastUpdate.find(table("timestamptz"), filter).isEmpty());
    }

    @Test
    void find_DoesNotQueryWhenTheTableHasNoUpdatedAt() {
        assertTrue(lastUpdate.find(new FeatureTable(
                "dsp.area_of_interest",
                "id",
                List.of(new FeatureTable.FeatureColumn("id", "varchar"))), filter).isEmpty());

        verify(jdbc, never()).query(anyString(), any(ResultSetExtractor.class), any(Object[].class));
    }

    @Test
    void find_SelectsTheMaxOfTheCut() {
        when(jdbc.query(anyString(), any(ResultSetExtractor.class), any(Object[].class)))
                .thenReturn(OffsetDateTime.parse("2026-08-18T18:43:48Z"));

        lastUpdate.find(table("timestamptz"), filter);

        verify(jdbc).query(
                org.mockito.ArgumentMatchers.eq(
                        "SELECT MAX(\"updated_at\") FROM dsp.area_of_interest WHERE \"territory_level_3_id\" = ?"),
                any(ResultSetExtractor.class),
                any(Object[].class));
    }

    private static FeatureTable table(String udtName) {
        return new FeatureTable(
                "dsp.area_of_interest",
                "id",
                List.of(
                        new FeatureTable.FeatureColumn("id", "varchar"),
                        new FeatureTable.FeatureColumn("updated_at", udtName)));
    }
}
