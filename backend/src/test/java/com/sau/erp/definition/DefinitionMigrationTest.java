package com.sau.erp.definition;

import com.sau.erp.support.IntegrationTestBase;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import static org.assertj.core.api.Assertions.assertThat;

/** V20: önceden kesilmiş belgeler, güncelleme anındaki şirket bilgisine bağlanır. */
class DefinitionMigrationTest extends IntegrationTestBase {

    @Test
    void eski_faturalar_gecis_sirasinda_bugunku_sirket_bilgisine_baglanir() {
        new JdbcTemplate(source("")).execute("create database v20_gecis");
        DriverManagerDataSource source = source("v20_gecis");
        Flyway.configure().dataSource(source).target("19").load().migrate();
        JdbcTemplate old = new JdbcTemplate(source);
        long party = old.queryForObject("""
                insert into party (code, party_role, legal_type, title, tax_id)
                values ('V20', 'BOTH', 'CORPORATE', 'Eski Müşteri', '1111111114') returning id
                """, Long.class);
        String invoice = """
                insert into invoice (direction, status, party_id, issue_date, invoice_no, ettn)
                values (?, ?, ?, date '2026-05-01', ?, ?::uuid) returning id
                """;
        long issued = old.queryForObject(invoice, Long.class, "SALES", "SENT", party, "ERP2026000000001",
                "00000000-0000-0000-0000-000000000001");
        long draft = old.queryForObject(invoice, Long.class, "SALES", "DRAFT", party, null, null);
        long purchase = old.queryForObject(invoice, Long.class, "PURCHASE", "REGISTERED", party, "TED1",
                "00000000-0000-0000-0000-000000000002");

        Flyway.configure().dataSource(source).load().migrate();

        Long company = old.queryForObject("select id from company", Long.class);
        assertThat(companyOf(old, issued)).isEqualTo(company);
        assertThat(companyOf(old, draft)).isNull();
        assertThat(companyOf(old, purchase)).isNull();
    }

    private static Long companyOf(JdbcTemplate jdbc, long invoice) {
        return jdbc.queryForObject("select company_id from invoice where id = ?", Long.class, invoice);
    }

    private static DriverManagerDataSource source(String database) {
        String url = POSTGRES.getJdbcUrl();
        if (!database.isEmpty()) {
            url = url.replace("/" + POSTGRES.getDatabaseName(), "/" + database);
        }
        return new DriverManagerDataSource(url, POSTGRES.getUsername(), POSTGRES.getPassword());
    }
}
