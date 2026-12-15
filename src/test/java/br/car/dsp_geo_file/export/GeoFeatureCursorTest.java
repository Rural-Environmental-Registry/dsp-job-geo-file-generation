package br.car.dsp_geo_file.export;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class GeoFeatureCursorTest {

    @Test
    void query_UsesReadOnlyTransactionAndFetchSize() throws Exception {
        Connection connection = mock(Connection.class);
        PreparedStatement statement = mock(PreparedStatement.class);
        ResultSet resultSet = mock(ResultSet.class);
        when(connection.getAutoCommit()).thenReturn(true);
        when(connection.prepareStatement(anyString())).thenReturn(statement);
        when(statement.executeQuery()).thenReturn(resultSet);
        when(resultSet.next()).thenReturn(false);
        DataSource dataSource = mock(DataSource.class);
        when(dataSource.getConnection()).thenReturn(connection);

        GeoFeatureCursor.query(
                new JdbcTemplate(dataSource),
                "SELECT id FROM dsp.area_of_interest WHERE territory_level_3_id = ?",
                ignored -> {
                },
                new Object[]{"1600204"});

        verify(connection).setAutoCommit(false);
        verify(connection).setReadOnly(true);
        verify(statement).setFetchSize(GeoFeatureCursor.FETCH_SIZE);
        verify(statement).setString(1, "1600204");
    }
}
