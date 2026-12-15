package br.car.dsp_geo_file.export;

import org.springframework.jdbc.core.ArgumentPreparedStatementSetter;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.PreparedStatementCreator;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import javax.sql.DataSource;

/**
 * Reads feature rows through a server cursor. The PostgreSQL driver ignores
 * {@code fetchSize} while auto-commit is on and then keeps the whole result in memory.
 */
final class GeoFeatureCursor {

    static final int FETCH_SIZE = 1000;

    private GeoFeatureCursor() {
    }

    static void query(JdbcTemplate jdbc, String sql, RowCallbackHandler handler, Object[] args) {
        DataSource dataSource = jdbc.getDataSource();
        if (dataSource == null) {
            jdbc.query(sql, handler, args);
            return;
        }
        TransactionTemplate transaction = new TransactionTemplate(new DataSourceTransactionManager(dataSource));
        transaction.setReadOnly(true);
        transaction.executeWithoutResult(status ->
                jdbc.query(statement(sql, args), handler));
    }

    private static PreparedStatementCreator statement(String sql, Object[] args) {
        return connection -> {
            var prepared = connection.prepareStatement(sql);
            prepared.setFetchSize(FETCH_SIZE);
            new ArgumentPreparedStatementSetter(args).setValues(prepared);
            return prepared;
        };
    }
}
