package com.sicost.common.persistence;

import com.sicost.common.BusinessTimestamp;
import java.sql.CallableStatement;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import org.apache.ibatis.type.BaseTypeHandler;
import org.apache.ibatis.type.JdbcType;
import org.apache.ibatis.type.MappedTypes;

/** Maps the existing Seoul business clock to PostgreSQL absolute timestamps. */
@MappedTypes(LocalDateTime.class)
public final class BusinessTimestampTypeHandler extends BaseTypeHandler<LocalDateTime> {
    @Override
    public void setNonNullParameter(PreparedStatement statement, int index, LocalDateTime value,
                                    JdbcType jdbcType) throws SQLException {
        statement.setObject(index, BusinessTimestamp.instant(value).atOffset(ZoneOffset.UTC));
    }

    @Override
    public LocalDateTime getNullableResult(ResultSet result, String column) throws SQLException {
        return seoul(result.getObject(column, OffsetDateTime.class));
    }

    @Override
    public LocalDateTime getNullableResult(ResultSet result, int column) throws SQLException {
        return seoul(result.getObject(column, OffsetDateTime.class));
    }

    @Override
    public LocalDateTime getNullableResult(CallableStatement statement, int column) throws SQLException {
        return seoul(statement.getObject(column, OffsetDateTime.class));
    }

    private LocalDateTime seoul(OffsetDateTime value) {
        return value == null ? null : BusinessTimestamp.seoul(value.toInstant());
    }
}
