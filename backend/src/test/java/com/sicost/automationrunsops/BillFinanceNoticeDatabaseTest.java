package com.sicost.automationrunsops;

import com.sicost.common.installation.PostgreSqlDatabase;
import com.sicost.common.persistence.PersistenceBoundary;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.mybatis.spring.*;
import org.springframework.core.io.ClassPathResource;
import static org.assertj.core.api.Assertions.*;

/** 2026-11-27 회의 2번: 09시 재무 알림(INVC_MISS / RCPT_MISS) 대상 SQL을 실제 Postgres로 확인한다. */
@EnabledIfEnvironmentVariable(named="SICOST_TEST_DB_URL",matches=".+")
class BillFinanceNoticeDatabaseTest {
    PostgreSqlDatabase db;
    DailyAutomationMapper mapper;
    String user;
    final LocalDate today=LocalDate.of(2026,7,15);
    @BeforeEach void install() throws Exception {
        db=new PostgreSqlDatabase();db.install();
        var factory=PostgreSqlDatabase.mapperFactory();factory.setDataSource(db.source);
        var configuration=new org.apache.ibatis.session.Configuration();configuration.setArgNameBasedConstructorAutoMapping(true);configuration.setMapUnderscoreToCamelCase(true);
        factory.setConfiguration(configuration);factory.setPlugins(new PersistenceBoundary());
        factory.setMapperLocations(new ClassPathResource("mappers/automationrunsops/DailyAutomationMapper.xml"));
        mapper=new SqlSessionTemplate(factory.getObject()).getMapper(DailyAutomationMapper.class);
        user=db.sql.queryForObject("SELECT user_id FROM tb_sy_user ORDER BY user_id LIMIT 1",String.class);
        // 적용일 = 코드 등록일. 시험에서는 2026-07-01로 고정한다.
        db.sql.update("UPDATE tb_sy_code SET reg_dttm='2026-07-01 10:00' WHERE code_grp_id='NOTI_TYPE' AND code IN ('INVC_MISS','RCPT_MISS')");
        db.sql.update("INSERT INTO tb_pj_proj(proj_id,proj_nm,ctrt_type_cd,proj_stat_cd,ctrt_bgn_dt,ctrt_end_dt,ctrt_amt,bdgt_amt,team_exps_amt,proj_exps_amt,reg_user_id) VALUES ('P-NOTICE','알림 시험 프로젝트','MO','ING','2026-01-01','2026-12-31',1,1,0,0,?)",user);
    }
    @AfterEach void cleanup() {
        if(db!=null) {
            String schema=db.sql.queryForObject("SELECT current_schema()",String.class);
            if(schema==null||!schema.matches("sicost_test_[a-f0-9]{32}"))throw new IllegalStateException("시험 스키마만 정리합니다.");
            db.sql.execute("DROP SCHEMA "+schema+" CASCADE");
        }
    }
    void bill(String id,String billingDate,String dueDate,String invoice,boolean cancelled) {
        db.sql.update("INSERT INTO tb_bl_bill(bill_id,proj_id,bill_ord,bill_ym,bill_dt,sply_amt,vat_rt,vat_amt,tot_amt,rcpt_sum_amt,unpaid_amt,pay_due_dt,tax_invc_no,cncl_yn,reg_user_id) "
            +"VALUES (?,'P-NOTICE',?,'202607',CAST(? AS date),1000,10,100,1100,0,1100,CAST(? AS date),?,?,?)",
            id,Integer.parseInt(id.substring(id.length()-3)),billingDate,dueDate,invoice,cancelled?"Y":"N",user);
    }
    void receipt(String bill,long amount,boolean cancelled) {
        db.sql.update("INSERT INTO tb_bl_rcpt(bill_id,rcpt_dt,rcpt_amt,cncl_yn,reg_user_id) VALUES (?,DATE '2026-07-10',?,?,?)",bill,amount,cancelled?"Y":"N",user);
    }
    void sent(String key,String type) {
        db.sql.update("INSERT INTO tb_sy_delivery_task(task_id,event_key,rcvr_user_id,rcvr_nm,channel_cd,state_cd,noti_type_cd,noti_cn,reg_user_id,reg_dttm) "
            +"VALUES (?,?,?,'재무','SYS','SENT',?,'보냄','SYSTEM',now())",UUID.randomUUID(),key,user,type);
    }

    @Test void invoiceNoticeTargetsOnlyActiveUnnumberedBillsWhoseBillingDatePassedSinceTheApplyDateAndNotYetSent() {
        bill("B-202607-001","2026-07-10","2026-08-25",null,false);     // 대상
        bill("B-202607-002","2026-07-10","2026-08-25","   ",false);    // 공백 번호도 미발행
        bill("B-202607-003","2026-07-10","2026-08-25","T-1",false);    // 번호 있음
        bill("B-202607-004","2026-07-15","2026-08-25",null,false);     // 청구일 당일: 다음 날 대상
        bill("B-202607-005","2026-06-30","2026-08-25",null,false);     // 적용일 이전 청구일
        bill("B-202607-006","2026-07-10","2026-08-25",null,true);      // 취소
        bill("B-202607-007","2026-07-01","2026-08-25",null,false);     // 적용일 당일 청구일: 대상
        assertThat(mapper.invoiceMissingIds(today)).containsExactly("B-202607-001","B-202607-002","B-202607-007");
        var row=mapper.invoiceMissing("B-202607-001",today);
        assertThat(row.projectName()).isEqualTo("알림 시험 프로젝트");assertThat(row.billingDate()).isEqualTo(LocalDate.of(2026,7,10));
        assertThat(row.amount()).isEqualByComparingTo(new BigDecimal("1000"));
        assertThat(mapper.invoiceMissing("B-202607-003",today)).isNull();

        sent("INVC:B-202607-001:2026-07-10","INVC_MISS");
        assertThat(mapper.invoiceMissingIds(today)).containsExactly("B-202607-002","B-202607-007");
        assertThat(mapper.invoiceMissing("B-202607-001",today)).isNull();
        // 청구일을 바꾸면 새 청구일 기준으로 다시 1회 대상이 된다.
        db.sql.update("UPDATE tb_bl_bill SET bill_dt=DATE '2026-07-12' WHERE bill_id='B-202607-001'");
        assertThat(mapper.invoiceMissingIds(today)).contains("B-202607-001");
        // 다음 날이면 청구일 당일 건도 대상이 된다.
        assertThat(mapper.invoiceMissingIds(today.plusDays(1))).contains("B-202607-004");
    }
    @Test void receiptNoticeTargetsIssuedBillsWithUnpaidBalanceAfterTheDueDateOnlyOnce() {
        bill("B-202607-011","2026-07-01","2026-07-14","T-11",false);   // 대상: 미수 1100
        bill("B-202607-012","2026-07-01","2026-07-14","T-12",false);   // 완납 → 제외
        receipt("B-202607-012",1100,false);
        bill("B-202607-013","2026-07-01","2026-07-14","T-13",false);   // 부분 입금 + 취소 입금 → 미수 600
        receipt("B-202607-013",500,false);receipt("B-202607-013",600,true);
        bill("B-202607-014","2026-07-01","2026-07-14",null,false);     // 세금계산서 미발행 → 입금 미확인 알림 제외
        bill("B-202607-015","2026-07-01","2026-07-15","T-15",false);   // 예정일 당일 → 아직 아님
        bill("B-202607-016","2026-06-01","2026-06-30","T-16",false);   // 적용일 이전 예정일
        bill("B-202607-017","2026-07-01","2026-07-14","T-17",true);    // 취소
        assertThat(mapper.receiptMissingIds(today)).containsExactly("B-202607-011","B-202607-013");
        assertThat(mapper.receiptMissing("B-202607-013",today).amount()).isEqualByComparingTo(new BigDecimal("600"));
        assertThat(mapper.receiptMissing("B-202607-013",today).dueDate()).isEqualTo(LocalDate.of(2026,7,14));
        assertThat(mapper.receiptMissing("B-202607-014",today)).isNull();

        sent("RCPT:B-202607-011:2026-07-14","RCPT_MISS");
        assertThat(mapper.receiptMissingIds(today)).containsExactly("B-202607-013");
        // 입금 예정일을 미루면 새 예정일이 지난 다음 날 다시 1회 대상이 된다.
        db.sql.update("UPDATE tb_bl_bill SET pay_due_dt=DATE '2026-07-20' WHERE bill_id='B-202607-011'");
        assertThat(mapper.receiptMissingIds(today)).doesNotContain("B-202607-011");
        assertThat(mapper.receiptMissingIds(LocalDate.of(2026,7,21))).contains("B-202607-011");
        // 미발행 건에 번호를 넣으면 그때부터 입금 미확인 대상이다.
        db.sql.update("UPDATE tb_bl_bill SET tax_invc_no='T-14' WHERE bill_id='B-202607-014'");
        assertThat(mapper.receiptMissingIds(today)).contains("B-202607-014");
    }
    @Test void disabledNotificationCodeStopsThatNoticeOnly() {
        bill("B-202607-021","2026-07-10","2026-07-14",null,false);
        bill("B-202607-022","2026-07-01","2026-07-14","T-22",false);
        db.sql.update("UPDATE tb_sy_code SET use_yn='N' WHERE code_grp_id='NOTI_TYPE' AND code='RCPT_MISS'");
        assertThat(mapper.receiptMissingIds(today)).isEmpty();
        assertThat(mapper.invoiceMissingIds(today)).containsExactly("B-202607-021");
    }
    @Test void deliveryTaskAcceptsTheTwoNewNotificationTypes() {
        sent("INVC:B-202607-031:2026-07-10","INVC_MISS");sent("RCPT:B-202607-031:2026-07-14","RCPT_MISS");
        assertThat(db.sql.queryForObject("SELECT count(*) FROM tb_sy_delivery_task WHERE noti_type_cd IN ('INVC_MISS','RCPT_MISS')",Long.class)).isEqualTo(2L);
        assertThatThrownBy(()->sent("X:1","UNKNOWN")).isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
    }
}
