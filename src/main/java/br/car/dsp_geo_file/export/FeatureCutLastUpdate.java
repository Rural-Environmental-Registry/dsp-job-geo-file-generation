package br.car.dsp_geo_file.export;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.sql.Date;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Optional;

/**
 * Latest {@code updated_at} in a territorial cut — the same value the backend reads from WFS
 * as {@code lastUpdate} when the pre-generated file is not in the bucket yet.
 *
 * <p>The job stores it as user-metadata {@code data-updated-at} so a later search can answer
 * from the object alone.
 */
@Component
public class FeatureCutLastUpdate {

    /** Column the migration writes and the WFS exposes as the business update date. */
    static final String COLUMN = "updated_at";

    private static final DateTimeFormatter UTC_SECONDS = DateTimeFormatter
            .ofPattern("yyyy-MM-dd'T'HH:mm:ss'Z'")
            .withZone(ZoneOffset.UTC);

    private final JdbcTemplate geoTargetJdbcTemplate;

    public FeatureCutLastUpdate(@Qualifier("geoTargetJdbcTemplate") JdbcTemplate geoTargetJdbcTemplate) {
        this.geoTargetJdbcTemplate = geoTargetJdbcTemplate;
    }

    /**
     * @return empty when the table has no {@code updated_at} or every value in the cut is null
     */
    public Optional<String> find(FeatureTable table, FeatureFilter filter) {
        FeatureTable.FeatureColumn column = updatedAtColumn(table);
        if (column == null) {
            return Optional.empty();
        }
        String sql = "SELECT MAX(" + TerritoryFeatureFilterBuilder.quoteIdentifier(column.name())
                + ") FROM " + table.qualifiedName()
                + " WHERE " + filter.sql();
        Object value = geoTargetJdbcTemplate.query(
                sql,
                rs -> rs.next() ? rs.getObject(1) : null,
                filter.argsArray());
        return Optional.ofNullable(format(value, column)).filter(text -> !text.isBlank());
    }

    private static FeatureTable.FeatureColumn updatedAtColumn(FeatureTable table) {
        if (table.columns() == null) {
            return null;
        }
        for (FeatureTable.FeatureColumn column : table.columns()) {
            if (column.name() != null && COLUMN.equalsIgnoreCase(column.name())) {
                return column;
            }
        }
        return null;
    }

    static String format(Object value, FeatureTable.FeatureColumn column) {
        if (value == null) {
            return null;
        }
        if (isDateOnly(column)) {
            return formatDate(value);
        }
        return formatInstant(value);
    }

    private static boolean isDateOnly(FeatureTable.FeatureColumn column) {
        return column.udtName() != null && "date".equalsIgnoreCase(column.udtName());
    }

    private static String formatDate(Object value) {
        if (value instanceof LocalDate localDate) {
            return localDate.toString();
        }
        if (value instanceof Date sqlDate) {
            return sqlDate.toLocalDate().toString();
        }
        String text = value.toString().trim();
        return text.length() >= 10 ? text.substring(0, 10) : text;
    }

    private static String formatInstant(Object value) {
        if (value instanceof OffsetDateTime offsetDateTime) {
            return UTC_SECONDS.format(offsetDateTime.toInstant());
        }
        if (value instanceof Instant instant) {
            return UTC_SECONDS.format(instant);
        }
        if (value instanceof LocalDateTime localDateTime) {
            return UTC_SECONDS.format(localDateTime.toInstant(ZoneOffset.UTC));
        }
        if (value instanceof Timestamp timestamp) {
            return UTC_SECONDS.format(timestamp.toInstant());
        }
        if (value instanceof java.util.Date date) {
            return UTC_SECONDS.format(date.toInstant());
        }
        String text = value.toString().trim();
        return text.isEmpty() ? null : text;
    }
}
