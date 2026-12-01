package com.sicost.b12;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.sicost.b7.ExcelImportService;
import com.sicost.bills.BillMapper;
import com.sicost.bills.BillRepository;
import com.sicost.common.api.ApiException;
import com.sicost.common.concurrent.*;
import com.sicost.common.context.*;
import com.sicost.common.history.*;
import com.sicost.common.installation.PostgreSqlDatabase;
import com.sicost.common.persistence.PersistenceBoundary;
import com.sicost.receipts.ReceiptMapper;
import com.sicost.receipts.ReceiptRepository;
import com.sicost.shared.SharedQueriesMapper;
import java.time.*;
import java.util.*;
import javax.sql.DataSource;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.mybatis.spring.SqlSessionFactoryBean;
import org.mybatis.spring.SqlSessionTemplate;
import org.springframework.context.annotation.*;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import static org.assertj.core.api.Assertions.*;

/** B12 SQL을 실제 PostgreSQL(전체 마이그레이션)에서 확인: 검사는 업무 0, 반영은 청구·입금·캐시·이력·결과, 재요청은 최초 결과, 재검사 오류는 업무 0. */
@EnabledIfEnvironmentVariable(named="SICOST_TEST_DB_URL",matches=".+")
class BillImportDatabaseTest {
    AnnotationConfigApplicationContext context;
    JdbcTemplate sql;
    B12Service service;
    String suffix;
    @Configuration @EnableTransactionManagement
    static class Transactions {@Bean PlatformTransactionManager transactionManager(DataSource source) {return new DataSourceTransactionManager(source);}}
    @BeforeEach void install() throws Exception {
        PostgreSqlDatabase db=new PostgreSqlDatabase();db.install();sql=db.sql;
        SqlSessionFactoryBean factory=new SqlSessionFactoryBean();factory.setDataSource(db.source);
        var configuration=new org.apache.ibatis.session.Configuration();configuration.addMapper(AggregateLockMapper.class);configuration.setArgNameBasedConstructorAutoMapping(true);configuration.setMapUnderscoreToCamelCase(true);configuration.addInterceptor(new PersistenceBoundary());factory.setConfiguration(configuration);
        factory.setMapperLocations(new PathMatchingResourcePatternResolver().getResources("classpath*:mappers/**/*.xml"));var session=new SqlSessionTemplate(factory.getObject());
        context=new AnnotationConfigApplicationContext();context.registerBean(DataSource.class,()->db.source);ObjectMapper json=JsonMapper.builder().findAndAddModules().build();context.registerBean(ObjectMapper.class,()->json);
        context.registerBean(Clock.class,()->Clock.fixed(Instant.parse("2080-07-15T00:00:00Z"),ZoneId.of("Asia/Seoul")));
        context.registerBean(B12Mapper.class,()->session.getMapper(B12Mapper.class));context.registerBean(BillMapper.class,()->session.getMapper(BillMapper.class));
        context.registerBean(ReceiptMapper.class,()->session.getMapper(ReceiptMapper.class));context.registerBean(SharedQueriesMapper.class,()->session.getMapper(SharedQueriesMapper.class));
        context.registerBean(AggregateLockMapper.class,()->session.getMapper(AggregateLockMapper.class));context.registerBean(CurrentUserMapper.class,()->session.getMapper(CurrentUserMapper.class));
        context.registerBean(ChangeHistoryMapper.class,()->session.getMapper(ChangeHistoryMapper.class));
        context.register(Transactions.class,CurrentUserProvider.class,ChangeHistoryWriter.class,RevisionService.class,WriteCoordinator.class,CommitInvalidation.class,
            BillRepository.class,ReceiptRepository.class,ExcelImportService.class,B12ImportDefinition.class,B12Repository.class,B12Service.class);
        context.register(com.sicost.common.LegacyBusinessPolicyFixtures.class);context.refresh();service=context.getBean(B12Service.class);
        suffix=UUID.randomUUID().toString().replace("-","").substring(0,8);
        sql.update("INSERT INTO tb_bs_clnt(clnt_id,clnt_nm,clnt_type_cd,biz_reg_no,use_yn,reg_user_id) VALUES (?,?,'CUST',?,'Y','admin')","C-B12A"+suffix,"고객A"+suffix,String.format("9%09d",Math.abs(suffix.hashCode()%1000000000)));
        sql.update("INSERT INTO tb_bs_clnt(clnt_id,clnt_nm,clnt_type_cd,biz_reg_no,use_yn,reg_user_id) VALUES (?,?,'BOTH',?,'Y','admin')","C-B12B"+suffix,"청구처B"+suffix,String.format("8%09d",Math.abs(suffix.hashCode()%1000000000)));
        sql.update("INSERT INTO tb_pj_proj(proj_id,proj_nm,cust_clnt_id,ctrt_type_cd,proj_stat_cd,ctrt_bgn_dt,ctrt_end_dt,ctrt_amt,bdgt_amt,team_exps_amt,proj_exps_amt,reg_user_id) VALUES (?,?,?,'MO','ING','2079-01-01','2081-12-31',1,0,0,0,'admin')",
            "B12P"+suffix,"업로드 시험 "+suffix,"C-B12A"+suffix);
    }
    @AfterEach void close() {if(context!=null)context.close();}

    MockMultipartFile workbook(List<Map<String,String>> rows) throws Exception {return BillImportContractTest.workbook(rows);}
    Map<String,String> bill(String customer,String month,String date,String supply,String... extra) {
        return BillImportContractTest.bill(customer,"업로드 시험 "+suffix,month,date,supply,extra);
    }
    List<Map<String,Object>> bills() {return sql.queryForList("SELECT * FROM tb_bl_bill WHERE proj_id=? ORDER BY bill_id","B12P"+suffix);}

    @Test void validateWritesOnlyUploadRecordsThenApplyStoresBillsReceiptsCacheAuditAndResult() throws Exception {
        var file=workbook(List.of(
            bill("고객A"+suffix,"2080-06","2080-06-30","1000000","입금일","2080-07-10","비고","6월분 PO-1"),
            bill("청구처B"+suffix,"2080-05","2080-05-31","500","입금 예정일","2080-07-31")));
        var checked=service.validate(file,2080);
        assertThat(checked.canApply()).isTrue();assertThat(bills()).isEmpty();
        assertThat(sql.queryForObject("SELECT form_type_cd||'/'||scrn_id||'/'||upld_stat_cd FROM tb_sy_upld WHERE upld_id=?",String.class,checked.uploadId())).isEqualTo("B12/UI-13/CHECKED");
        assertThat(sql.queryForObject("SELECT count(*) FROM tb_sy_code WHERE code_grp_id='FORM_TYPE' AND code='B12'",Integer.class)).isEqualTo(1);

        var result=service.apply(file,checked.uploadId(),2080);
        assertThat(result.status()).isEqualTo("APPLIED");
        assertThat(result.results()).extracting(r->r.rowNumber()+"="+r.id()).containsExactly("2=B-208006-001","3=B-208005-001");
        var rows=bills();
        assertThat(rows).extracting(r->r.get("bill_id")+":"+r.get("bill_ord")+":"+r.get("bill_clnt_id")+":"+r.get("bill_memo"))
            .containsExactly("B-208005-001:1:C-B12B"+suffix+":null","B-208006-001:2:null:6월분 PO-1");
        var june=rows.get(1);
        assertThat(new java.math.BigDecimal(june.get("tot_amt").toString())).isEqualByComparingTo("1100000");
        assertThat(new java.math.BigDecimal(june.get("rcpt_sum_amt").toString())).isEqualByComparingTo("1100000");
        assertThat(new java.math.BigDecimal(june.get("unpaid_amt").toString())).isEqualByComparingTo("0");
        assertThat(june.get("pay_due_dt").toString()).isEqualTo("2080-07-25");
        assertThat(sql.queryForObject("SELECT count(*) FROM tb_bl_rcpt WHERE bill_id='B-208006-001' AND rcpt_amt=1100000 AND cncl_yn='N'",Integer.class)).isEqualTo(1);
        assertThat(sql.queryForObject("SELECT count(*) FROM tb_sy_chg_hist WHERE trgt_tbl_nm='TB_BL_BILL' AND trgt_key='B-208005-001' AND chg_item_nm='BILL_CLNT_ID' AND chg_rsn=?",Integer.class,"B12 업로드:"+checked.uploadId()+";행:3")).isEqualTo(1);
        assertThat(sql.queryForObject("SELECT upld_stat_cd FROM tb_sy_upld WHERE upld_id=?",String.class,checked.uploadId())).isEqualTo("APPLIED");

        var again=service.apply(file,checked.uploadId(),2080);
        assertThat(again.results()).isEqualTo(result.results());assertThat(bills()).hasSize(2);
        assertThat(service.result(checked.uploadId())).isEqualTo(again);

        var receipt=workbook(List.of(Map.of("입금 대상 청구번호","B-208005-001","입금일","2080-07-14")));
        var receiptCheck=service.validate(receipt,2080);assertThat(receiptCheck.canApply()).isTrue();
        service.apply(receipt,receiptCheck.uploadId(),2080);
        assertThat(new java.math.BigDecimal(bills().get(0).get("unpaid_amt").toString())).isEqualByComparingTo("0");
        assertThat(sql.queryForObject("SELECT sum(rcpt_amt) FROM tb_bl_rcpt WHERE bill_id='B-208005-001'",java.math.BigDecimal.class)).isEqualByComparingTo("550");
    }

    @Test void monthClosedAfterCheckFailsApplyWithoutBusinessWrites() throws Exception {
        var file=workbook(List.of(bill("고객A"+suffix,"2080-06","2080-06-30","100")));
        var checked=service.validate(file,2080);assertThat(checked.canApply()).isTrue();
        sql.update("INSERT INTO tb_cl_close(close_ym,close_stat_cd,reg_user_id) VALUES ('208006','CLOSE','admin')");
        assertThatThrownBy(()->service.apply(file,checked.uploadId(),2080)).isInstanceOf(ApiException.class)
            .satisfies(e->assertThat(((ApiException)e).status()).isEqualTo(422));
        assertThat(bills()).isEmpty();
        assertThat(sql.queryForObject("SELECT upld_stat_cd||'/'||err_cnt FROM tb_sy_upld WHERE upld_id=?",String.class,checked.uploadId())).isEqualTo("CHECKED/1");
    }
}
