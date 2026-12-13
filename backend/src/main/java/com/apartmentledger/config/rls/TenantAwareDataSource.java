package com.apartmentledger.config.rls;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.UUID;
import javax.sql.DataSource;
import org.springframework.jdbc.datasource.DelegatingDataSource;

/**
 * Stamps the current {@link TenantContext} onto each connection as it leaves the pool, as the
 * session settings {@code app.current_society_id} and {@code app.rls_bypass} that the
 * row-level-security policies read. Both are written on every checkout, so a connection never
 * carries the previous borrower's scope. If they cannot be written the connection is closed and
 * the failure propagates: a connection with an unknown scope is never handed out.
 */
public class TenantAwareDataSource extends DelegatingDataSource {

    private static final String STAMP_SQL =
            "SELECT set_config('app.current_society_id', ?, false), set_config('app.rls_bypass', ?, false)";

    public TenantAwareDataSource(DataSource target) {
        super(target);
    }

    @Override
    public Connection getConnection() throws SQLException {
        return stamp(super.getConnection());
    }

    @Override
    public Connection getConnection(String username, String password) throws SQLException {
        return stamp(super.getConnection(username, password));
    }

    private static Connection stamp(Connection connection) throws SQLException {
        try {
            UUID tenant = TenantContext.tenantId();
            try (PreparedStatement statement = connection.prepareStatement(STAMP_SQL)) {
                statement.setString(1, tenant == null ? "" : tenant.toString());
                statement.setString(2, TenantContext.isSystemScope() ? "on" : "off");
                statement.execute();
            }
            return connection;
        } catch (SQLException | RuntimeException e) {
            try {
                connection.close();
            } catch (SQLException closeFailure) {
                e.addSuppressed(closeFailure);
            }
            throw e;
        }
    }
}
