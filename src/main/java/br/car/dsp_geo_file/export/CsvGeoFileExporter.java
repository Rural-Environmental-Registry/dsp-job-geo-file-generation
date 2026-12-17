package br.car.dsp_geo_file.export;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.io.BufferedWriter;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Calendar;
import java.util.StringJoiner;
import java.util.TimeZone;
import java.util.concurrent.atomic.AtomicLong;

/**
 * CSV in the same shape the GeoServer WFS returns: an {@code FID} column built from the layer
 * name and the primary key, then every attribute in table order, geometry rendered as WKT.
 *
 * <p>That shape is the contract: the endpoint falls back to the WFS when the object is missing,
 * and a citizen must not be able to tell which of the two answered.
 *
 * <p>Timestamp cells are UTC ISO-8601 with a literal {@code Z} and whole seconds
 * ({@code 2026-08-18T18:43:48Z}), matching GeoServer Download {@code csvDateFormat}.
 */
@Slf4j
@Component
public class CsvGeoFileExporter implements GeoFileExporter {

    public static final String FORMAT = "csv";

    private static final String FID_HEADER = "FID";
    private static final String LINE_SEPARATOR = "\r\n";
    private static final DateTimeFormatter CSV_UTC = DateTimeFormatter
            .ofPattern("yyyy-MM-dd'T'HH:mm:ss'Z'")
            .withZone(ZoneOffset.UTC);

    @Override
    public boolean supports(String format) {
        return FORMAT.equalsIgnoreCase(format == null ? null : format.trim());
    }

    @Override
    public String contentType() {
        return "text/csv;charset=UTF-8";
    }

    @Override
    public String fileExtension() {
        return FORMAT;
    }

    @Override
    public GeneratedGeoFile generate(GeoFileExportContext context) {
        Path temp = null;
        try {
            temp = Files.createTempFile("dsp-", ".csv");
            GeneratedGeoFile written = writeToFile(context, temp);
            if (written.isEmpty()) {
                return written;
            }
            return new GeneratedGeoFile(Files.readAllBytes(temp), written.featureCount());
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to generate CSV", ex);
        } finally {
            if (temp != null) {
                try {
                    Files.deleteIfExists(temp);
                } catch (IOException ignored) {
                    log.warn("Could not delete temporary CSV {}", temp);
                }
            }
        }
    }

    /**
     * Writes the CSV at {@code target}. {@code content} stays empty: each row is appended as the
     * query returns it, and the publisher uploads the file from disk.
     */
    @Override
    public GeneratedGeoFile writeToFile(GeoFileExportContext context, Path target) throws IOException {
        FeatureTable table = context.featureTable();
        String featureIdPrefix = FeatureTableResolver.featureIdPrefix(context.theme().typeName());
        if (target.getParent() != null) {
            Files.createDirectories(target.getParent());
        }

        AtomicLong featureCount = new AtomicLong();
        try (BufferedWriter csv = Files.newBufferedWriter(target, StandardCharsets.UTF_8)) {
            csv.write(header(table));
            csv.write(LINE_SEPARATOR);
            GeoFeatureCursor.query(
                    context.geoTargetJdbcTemplate(),
                    selectSql(table, context.filter()),
                    resultSet -> {
                        try {
                            csv.write(row(table, featureIdPrefix, resultSet));
                            csv.write(LINE_SEPARATOR);
                        } catch (IOException ex) {
                            throw new UncheckedIOException(ex);
                        }
                        featureCount.incrementAndGet();
                    },
                    context.filter().argsArray());
        } catch (RuntimeException ex) {
            Files.deleteIfExists(target);
            if (ex instanceof UncheckedIOException unchecked) {
                throw unchecked.getCause();
            }
            throw ex;
        }

        if (featureCount.get() == 0L) {
            Files.deleteIfExists(target);
            return GeneratedGeoFile.empty();
        }

        log.debug("Generated CSV for territory={} theme={} features={}",
                context.territory().id(), context.theme().code(), featureCount.get());
        return new GeneratedGeoFile(new byte[0], featureCount.get());
    }

    private static String row(FeatureTable table, String featureIdPrefix, ResultSet resultSet) throws SQLException {
        StringJoiner line = new StringJoiner(",");
        line.add(escape(featureIdPrefix + "." + resultSet.getString(table.primaryKeyColumn())));
        for (FeatureTable.FeatureColumn column : table.columns()) {
            line.add(cell(column, resultSet));
        }
        return line.toString();
    }

    private static String header(FeatureTable table) {
        StringJoiner header = new StringJoiner(",");
        header.add(FID_HEADER);
        for (FeatureTable.FeatureColumn column : table.columns()) {
            header.add(escape(column.name()));
        }
        return header.toString();
    }

    private static String selectSql(FeatureTable table, FeatureFilter filter) {
        StringJoiner columns = new StringJoiner(", ");
        for (FeatureTable.FeatureColumn column : table.columns()) {
            String quoted = TerritoryFeatureFilterBuilder.quoteIdentifier(column.name());
            columns.add(column.geometry() ? "ST_AsText(" + quoted + ") AS " + quoted : quoted);
        }
        return "SELECT " + columns + " FROM " + table.qualifiedName() + " WHERE " + filter.sql();
    }

    private static String cell(FeatureTable.FeatureColumn column, ResultSet resultSet) throws SQLException {
        if (!column.timestamp()) {
            return escape(resultSet.getString(column.name()));
        }
        return escape(formatUtc(resultSet, column.name()));
    }

    private static String formatUtc(ResultSet resultSet, String column) throws SQLException {
        OffsetDateTime offsetDateTime = readOffsetDateTime(resultSet, column);
        if (offsetDateTime != null) {
            return CSV_UTC.format(offsetDateTime.toInstant());
        }
        Timestamp timestamp = resultSet.getTimestamp(
                column, Calendar.getInstance(TimeZone.getTimeZone("UTC")));
        if (timestamp == null) {
            return "";
        }
        return CSV_UTC.format(timestamp.toInstant());
    }

    private static OffsetDateTime readOffsetDateTime(ResultSet resultSet, String column) {
        try {
            return resultSet.getObject(column, OffsetDateTime.class);
        } catch (SQLException ignored) {
            return null;
        }
    }

    private static String escape(String value) {
        if (value == null) {
            return "";
        }
        if (value.indexOf(',') < 0 && value.indexOf('"') < 0
                && value.indexOf('\n') < 0 && value.indexOf('\r') < 0) {
            return value;
        }
        return "\"" + value.replace("\"", "\"\"") + "\"";
    }
}
