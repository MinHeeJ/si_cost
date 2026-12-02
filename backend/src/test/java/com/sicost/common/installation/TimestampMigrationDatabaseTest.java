package com.sicost.common.installation;

import com.sicost.common.persistence.BusinessTimestampTypeHandler;
import com.sicost.shared.SharedQueriesMapper;
import com.sicost.shared.SharedQueryDtos.HistoryQuery;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import org.flywaydb.core.Flyway;
import org.apache.ibatis.transaction.jdbc.JdbcTransactionFactory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.core.io.ClassPathResource;

import static org.assertj.core.api.Assertions.assertThat;

@EnabledIfEnvironmentVariable(named = "SICOST_TEST_DB_URL", matches = ".+")
class TimestampMigrationDatabaseTest {
    @Test
    void migratesSeoulWallTimeAndBindsNewWritesAsUtc() throws Exception {
        PostgreSqlDatabase db = new PostgreSqlDatabase();
        Flyway.configure().dataSource(db.source).schemas(db.schema).defaultSchema(db.schema)
                .locations("classpath:db/migration").target("20").group(true).load().migrate();
        db.sql.update("""
            UPDATE tb_sy_code
            SET reg_dttm = TIMESTAMP '2026-12-02 00:15:00.123456'
            WHERE code_grp_id = 'FORM_TYPE' AND code = 'B12'
            """);

        assertThat(db.flyway().migrate().migrationsExecuted).isEqualTo(1);
        assertThat(db.sql.queryForObject("""
            SELECT count(*) FROM information_schema.columns
            WHERE table_schema = ? AND table_name LIKE 'tb_%' AND data_type = 'timestamp with time zone'
            """, Long.class, db.schema)).isEqualTo(153L);
        assertThat(db.sql.queryForObject("""
            SELECT count(*) FROM information_schema.columns
            WHERE table_schema = ? AND table_name LIKE 'tb_%' AND data_type = 'date'
            """, Long.class, db.schema)).isEqualTo(35L);

        var seoul = LocalDateTime.parse("2026-12-02T00:15:00.123456");
        var handler = new BusinessTimestampTypeHandler();
        try (var connection = db.source.getConnection(); var sql = connection.createStatement()) {
            sql.execute("SET TIME ZONE 'UTC'");
            try (var query = connection.prepareStatement("""
                UPDATE tb_sy_code SET mod_dttm = ?
                WHERE code_grp_id = 'FORM_TYPE' AND code = 'B12'
                RETURNING reg_dttm, mod_dttm
                """)) {
                handler.setNonNullParameter(query, 1, seoul, null);
                try (var result = query.executeQuery()) {
                    assertThat(result.next()).isTrue();
                    var utc = OffsetDateTime.parse("2026-12-01T15:15:00.123456Z");
                    assertThat(result.getObject("reg_dttm", OffsetDateTime.class)).isEqualTo(utc);
                    assertThat(result.getObject("mod_dttm", OffsetDateTime.class)).isEqualTo(utc);
                    assertThat(handler.getNullableResult(result, "mod_dttm")).isEqualTo(seoul);
                }
            }
            sql.executeUpdate("""
                INSERT INTO tb_sy_chg_hist(trgt_tbl_nm, trgt_key, chg_type_cd, reg_user_id, reg_dttm)
                VALUES ('TB_SY_CODE', 'FORM_TYPE:B12', 'EDIT', 'admin', '2026-12-01T15:15:00.123456Z')
                """);
            var factory = PostgreSqlDatabase.mapperFactory();
            factory.setDataSource(db.source);
            factory.setTransactionFactory(new JdbcTransactionFactory());
            var configuration = new org.apache.ibatis.session.Configuration();
            configuration.setArgNameBasedConstructorAutoMapping(true);
            factory.setConfiguration(configuration);
            factory.setMapperLocations(new ClassPathResource("mappers/shared/SharedQueriesMapper.xml"));
            try (var session = factory.getObject().openSession(connection)) {
                var history = session.getMapper(SharedQueriesMapper.class)
                    .history(new HistoryQuery(null, "FORM_TYPE", 10, 0));
                assertThat(history).anySatisfy(row -> {
                    assertThat(row.entityKey()).isEqualTo("FORM_TYPE:B12");
                    assertThat(row.occurredAt()).isEqualTo(OffsetDateTime.parse("2026-12-01T15:15:00.123456Z"));
                });
            }
        }
    }
}
