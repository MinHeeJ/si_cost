package com.sicost.assignments;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sicost.assignmentsops.*;
import com.sicost.codegroups.*;
import com.sicost.permission.PermissionTaskContext;
import com.sicost.common.api.*;
import com.sicost.common.assignments.*;
import com.sicost.common.concurrent.*;
import com.sicost.common.context.*;
import com.sicost.common.history.*;
import com.sicost.common.installation.PostgreSqlDatabase;
import com.sicost.common.persistence.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import javax.sql.DataSource;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.mybatis.spring.SqlSessionFactoryBean;
import org.mybatis.spring.SqlSessionTemplate;
import org.springframework.context.annotation.*;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@EnabledIfEnvironmentVariable(named="SICOST_TEST_DB_URL",matches=".+")
class AssignmentDatabaseTest {
    AnnotationConfigApplicationContext context;
    JdbcTemplate sql;MockMvc mvc;ObjectMapper json;
    String project,developer,part;
    @Configuration @EnableTransactionManagement
    static class Transactions {@Bean PlatformTransactionManager transactionManager(DataSource source){return new DataSourceTransactionManager(source);}}
    @BeforeEach void install() throws Exception {
        PostgreSqlDatabase db=new PostgreSqlDatabase();db.install();sql=db.sql;
        SqlSessionFactoryBean factory=PostgreSqlDatabase.mapperFactory();factory.setDataSource(db.source);
        var configuration=new org.apache.ibatis.session.Configuration();configuration.addMapper(AggregateLockMapper.class);configuration.setArgNameBasedConstructorAutoMapping(true);configuration.setMapUnderscoreToCamelCase(true);configuration.addInterceptor(new PersistenceBoundary());factory.setConfiguration(configuration);
        factory.setMapperLocations(new PathMatchingResourcePatternResolver().getResources("classpath*:mappers/**/*.xml"));var session=new SqlSessionTemplate(factory.getObject());
        context=new AnnotationConfigApplicationContext();context.registerBean(DataSource.class,()->db.source);json=JsonMapper.builder().findAndAddModules().build();context.registerBean(ObjectMapper.class,()->json);
        context.registerBean(com.sicost.projects.ProjectMapper.class,()->session.getMapper(com.sicost.projects.ProjectMapper.class));
        context.registerBean(Clock.class,()->Clock.fixed(Instant.parse("2080-07-15T00:00:00Z"),ZoneId.of("Asia/Seoul")));
        context.registerBean(AssignmentActionsMapper.class,()->session.getMapper(AssignmentActionsMapper.class));context.registerBean(AssignmentMapper.class,()->session.getMapper(AssignmentMapper.class));context.registerBean(AssignmentMonthlyMapper.class,()->session.getMapper(AssignmentMonthlyMapper.class));
        context.registerBean(AggregateLockMapper.class,()->session.getMapper(AggregateLockMapper.class));context.registerBean(CurrentUserMapper.class,()->session.getMapper(CurrentUserMapper.class));context.registerBean(ChangeHistoryMapper.class,()->session.getMapper(ChangeHistoryMapper.class));context.registerBean(MasterIdMapper.class,()->session.getMapper(MasterIdMapper.class));
        context.registerBean(CodeGroupMapper.class, () -> session.getMapper(CodeGroupMapper.class));
        context.registerBean(SettlementSourceLockMapper.class, () -> session.getMapper(SettlementSourceLockMapper.class));
        context.register(CodeReferenceGuard.class, CodeGroupValidator.class, CodeGroupService.class, SettlementSourceLocks.class);
        context.register(Transactions.class,CurrentUserProvider.class,ChangeHistoryWriter.class,RevisionService.class,CommitInvalidation.class,MasterIdService.class,AssignmentMonthlyService.class,AssignmentActionsRepository.class,AssignmentActionsService.class,AssignmentRepository.class,AssignmentService.class);context.register(com.sicost.common.LegacyBusinessPolicyFixtures.class);context.refresh();
        mvc=MockMvcBuilders.standaloneSetup(new AssignmentController(context.getBean(AssignmentService.class))).setControllerAdvice(new ApiExceptionHandler()).addFilters(new RequestIdFilter()).build();
        String key=UUID.randomUUID().toString().replace("-","").substring(0,12);project="P-"+key;developer="D-"+key;part="T-"+key;
        sql.update("INSERT INTO tb_bs_part(part_id,part_nm,reg_user_id) VALUES (?,?,'admin')",part,part);
        sql.update("INSERT INTO tb_pj_proj(proj_id,proj_nm,ctrt_type_cd,proj_stat_cd,ctrt_bgn_dt,ctrt_end_dt,ctrt_amt,bdgt_amt,team_exps_amt,proj_exps_amt,reg_user_id) VALUES (?,?,'MO','ING','2080-01-01','2081-12-31',100,100,0,0,'admin')",project,project);
        sql.update("INSERT INTO tb_hr_dev(dev_id,mng_no,dev_nm,emp_type_cd,job_cd,drct_cls_cd,part_id,work_stat_cd,reg_user_id) VALUES (?,?,?,'FT','BE','DRCT',?,'IDLE','admin')",developer,developer,"Ab_% "+developer,part);
    }
    @AfterEach void close(){if(context!=null)context.close();}
    ObjectNode create(){return json.createObjectNode().put("year",2080).put("projectId",project).put("developerId",developer).put("jobCode","BE").put("startDate","2080-07-01").put("endDate","2080-08-31").put("contractMm","1.00").put("billingUnitPrice","101");}
    String save(ObjectNode body) throws Exception {var result=mvc.perform(post("/api/assignments").contentType("application/json").content(body.toString())).andExpect(status().isCreated()).andReturn();return json.readTree(result.getResponse().getContentAsString()).path("data").path("assignment").path("id").asText();}
    List<Map<String,Object>> all(String table){return sql.queryForList("SELECT * FROM "+table);}
    @Test void createReadbackKeepsSourceInputMonthlyIdentityAndOtherSourcesUntouched() throws Exception {
        var developers=all("tb_hr_dev");var prices=all("tb_hr_dev_prc");var states=all("tb_hr_dev_stat");var parts=all("tb_pj_proj_part");var distribution=all("tb_pj_tk_dstrb");
        String id=save(create());assertThat(id).startsWith("A-").hasSizeLessThanOrEqualTo(20);
        mvc.perform(get("/api/assignments/"+id).param("year","2080")).andExpect(status().isOk()).andExpect(jsonPath("$.data.yearMm").value("2.00")).andExpect(jsonPath("$.data.revision").isNotEmpty());
        assertThat(sql.queryForObject("SELECT reg_user_id FROM tb_pj_asgn WHERE asgn_id=?",String.class,id)).isEqualTo("admin");
        assertThat(sql.queryForObject("SELECT count(*) FROM tb_pj_asgn_hist WHERE asgn_id=? AND asgn_chg_type_cd='INPUT' AND hist_sn=1 AND new_uprc=101 AND new_ctrt_mm=1",Integer.class,id)).isEqualTo(1);
        assertThat(sql.queryForObject("SELECT count(*) FROM tb_pj_asgn_mon WHERE asgn_id=? AND dev_id=? AND proj_id=? AND mon_mm=1 AND sales_amt=101",Integer.class,id,developer,project)).isEqualTo(2);
        assertThat(all("tb_hr_dev")).isEqualTo(developers);assertThat(all("tb_hr_dev_prc")).isEqualTo(prices);assertThat(all("tb_hr_dev_stat")).isEqualTo(states);assertThat(all("tb_pj_proj_part")).isEqualTo(parts);assertThat(all("tb_pj_tk_dstrb")).isEqualTo(distribution);
        for(String table:List.of("tb_bl_bill","tb_bl_rcpt","tb_co_prev_adj","tb_sl_tent_asgn","tb_sl_rcmd_log"))assertThat(all(table)).isEmpty();
    }
    @Test void dailyOverrideOnRegistrationAppliesOnlyToSelectedMonth() throws Exception {
        sql.update("UPDATE tb_pj_proj SET bill_calc_cd='DAY' WHERE proj_id=?",project);
        var input=create();
        input.putObject("dailyUnitPrices").put("2080-07","7");
        String id=save(input);
        assertThat(sql.queryForObject("SELECT new_uprc::text FROM tb_pj_asgn_hist WHERE asgn_id=? AND asgn_chg_type_cd='DUPRC'",String.class,id)).isEqualTo("7");
        assertThat(sql.queryForObject("SELECT (sales_amt=7*input_day_cnt AND mon_mm=1) FROM tb_pj_asgn_mon WHERE asgn_id=? AND input_ym='208007'",Boolean.class,id)).isTrue();
        assertThat(sql.queryForObject("SELECT sales_amt::text FROM tb_pj_asgn_mon WHERE asgn_id=? AND input_ym='208008'",String.class,id)).isEqualTo("101");
    }
    @Test void holidaySyncRecalculatesOpenWorkingDaysAndPreservesOverridesAndProtectedMonths() throws Exception {
        sql.update("UPDATE tb_pj_proj SET bill_calc_cd='DAY' WHERE proj_id=?", project);
        String id = save(create().put("startDate", "2080-07-16").put("endDate", "2080-09-20"));
        sql.update("UPDATE tb_pj_asgn_mon SET fix_yn='Y' WHERE asgn_id=? AND input_ym='208008'", id);
        int julyDays = sql.queryForObject("SELECT input_day_cnt FROM tb_pj_asgn_mon WHERE asgn_id=? AND input_ym='208007'", Integer.class, id);
        var august = sql.queryForMap("SELECT * FROM tb_pj_asgn_mon WHERE asgn_id=? AND input_ym='208008'", id);
        var september = sql.queryForMap("SELECT * FROM tb_pj_asgn_mon WHERE asgn_id=? AND input_ym='208009'", id);
        sql.update("INSERT INTO tb_cl_close(close_ym,close_stat_cd,reg_user_id) VALUES ('208009','CLOSE','admin')");
        sql.update("""
            INSERT INTO tb_sy_code(code_grp_id,code,code_nm,sort_ord,use_yn,del_yn,reg_user_id) VALUES
            ('BILL_HOL','20800708','수동 지정',1,'Y','N','admin'),
            ('BILL_HOL','20800723','수동 사용 중지',2,'N','N','admin'),
            ('BILL_HOL','20800724','수동 삭제',3,'Y','Y','admin'),
            ('BILL_HOL','20791225','지난해 공휴일',4,'Y','N','admin'),
            ('BILL_HOL','20810101','내년 공휴일',5,'Y','N','admin')
            """);
        var feed = Map.of(LocalDate.of(2080, 7, 8), "다른 명칭", LocalDate.of(2080, 7, 22), "7월 공휴일",
            LocalDate.of(2080, 7, 23), "사용 중지된 날짜", LocalDate.of(2080, 7, 24), "삭제된 날짜",
            LocalDate.of(2080, 8, 12), "8월 공휴일", LocalDate.of(2080, 9, 9), "9월 공휴일");
        var service = context.getBean(CodeGroupService.class);
        var caller = context.getBean(CurrentUserProvider.class);
        org.mockito.Mockito.when(caller.userId()).thenAnswer(call -> PermissionTaskContext.systemCommand() ? "SYSTEM" : "admin");
        java.util.function.Supplier<Integer> sync = () -> PermissionTaskContext.system(
            PermissionTaskContext.Command.BILLING_HOLIDAY_SYNC, () -> service.addMissingBillingHolidays(feed));
        assertThat(CompletableFuture.supplyAsync(sync).get(20, TimeUnit.SECONDS)).isEqualTo(3);
        assertThat(CompletableFuture.supplyAsync(sync).get(20, TimeUnit.SECONDS)).isZero();

        assertThat(sql.queryForList("SELECT code_nm FROM tb_sy_code WHERE code_grp_id='BILL_HOL' ORDER BY code", String.class))
            .containsExactly("지난해 공휴일", "수동 지정", "7월 공휴일", "수동 사용 중지", "수동 삭제", "8월 공휴일", "9월 공휴일", "내년 공휴일");
        assertThat(service.groups().items().stream().filter(group -> group.groupId().equals("BILL_HOL")))
            .singleElement().satisfies(group -> assertThat(group.codeCount()).isEqualTo(5));
        assertThat(service.page("BILL_HOL", 1, 20).items()).extracting(code -> code.name())
            .containsExactly("수동 지정", "수동 사용 중지", "7월 공휴일", "8월 공휴일", "9월 공휴일");
        assertThat(sql.queryForObject("SELECT input_day_cnt FROM tb_pj_asgn_mon WHERE asgn_id=? AND input_ym='208007'", Integer.class, id))
            .isEqualTo(julyDays - 1);
        assertThat(sql.queryForMap("SELECT * FROM tb_pj_asgn_mon WHERE asgn_id=? AND input_ym='208008'", id)).isEqualTo(august);
        assertThat(sql.queryForMap("SELECT * FROM tb_pj_asgn_mon WHERE asgn_id=? AND input_ym='208009'", id)).isEqualTo(september);
        assertThat(sql.queryForObject("SELECT count(*) FROM tb_sy_chg_hist WHERE trgt_tbl_nm='TB_SY_CODE' AND trgt_key LIKE 'BILL_HOL:%' AND reg_user_id='SYSTEM'", Integer.class))
            .isEqualTo(3);
    }

    @Test void listLiteralSearchFilteringCountAndReadOnlySnapshotsAreConsistent() throws Exception {
        String id=save(create());var source=all("tb_pj_asgn");var history=all("tb_pj_asgn_hist");var monthly=all("tb_pj_asgn_mon");var audit=all("tb_sy_chg_hist");
        mvc.perform(get("/api/assignments").param("year","2080").param("projectId",project).param("q"," aB_% ")).andExpect(status().isOk()).andExpect(jsonPath("$.data.total").value(1)).andExpect(jsonPath("$.data.items[0].id").value(id));
        mvc.perform(get("/api/assignments").param("year","2080").param("q","not-present")).andExpect(jsonPath("$.data.total").value(0)).andExpect(jsonPath("$.data.items").isEmpty());
        mvc.perform(get("/api/assignments/"+id).param("year","2080")).andExpect(status().isOk());
        assertThat(all("tb_pj_asgn")).isEqualTo(source);assertThat(all("tb_pj_asgn_hist")).isEqualTo(history);assertThat(all("tb_pj_asgn_mon")).isEqualTo(monthly);assertThat(all("tb_sy_chg_hist")).isEqualTo(audit);
    }
    @Test void duplicateAndHistoricalPostLeaveEveryRowUnchanged() throws Exception {
        save(create());var source=all("tb_pj_asgn");var history=all("tb_pj_asgn_hist");var monthly=all("tb_pj_asgn_mon");var audit=all("tb_sy_chg_hist");
        mvc.perform(post("/api/assignments").contentType("application/json").content(create().toString())).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("DUPLICATE_ASSIGNMENT"));
        mvc.perform(post("/api/assignments").contentType("application/json").content(create().put("year",2079).toString())).andExpect(status().isConflict());
        assertThat(all("tb_pj_asgn")).isEqualTo(source);assertThat(all("tb_pj_asgn_hist")).isEqualTo(history);assertThat(all("tb_pj_asgn_mon")).isEqualTo(monthly);assertThat(all("tb_sy_chg_hist")).isEqualTo(audit);
    }
    @Test void requiredHistoryFailureRollsBackEntireNewAssignment() throws Exception {
        sql.execute("ALTER TABLE tb_pj_asgn_hist ADD CONSTRAINT reject_input CHECK(asgn_chg_type_cd <> 'INPUT')");
        mvc.perform(post("/api/assignments").contentType("application/json").content(create().toString())).andExpect(status().isInternalServerError());
        assertThat(all("tb_pj_asgn")).isEmpty();assertThat(all("tb_pj_asgn_hist")).isEmpty();assertThat(all("tb_pj_asgn_mon")).isEmpty();assertThat(all("tb_sy_chg_hist")).isEmpty();
    }
    @Test void requiredAuditFailureRollsBackSourceInputAndMonths() throws Exception {
        sql.execute("ALTER TABLE tb_sy_chg_hist ADD CONSTRAINT reject_assignment CHECK(trgt_tbl_nm <> 'TB_PJ_ASGN')");
        mvc.perform(post("/api/assignments").contentType("application/json").content(create().toString())).andExpect(status().isInternalServerError());
        assertThat(all("tb_pj_asgn")).isEmpty();assertThat(all("tb_pj_asgn_hist")).isEmpty();assertThat(all("tb_pj_asgn_mon")).isEmpty();
    }
    @Test void sameNewAssignmentRaceOnlyOneCommits() throws Exception {
        ExecutorService pool=Executors.newFixedThreadPool(2);CountDownLatch start=new CountDownLatch(1);
        try {
            Callable<Integer> work=()->{start.await();return mvc.perform(post("/api/assignments").contentType("application/json").content(create().toString())).andReturn().getResponse().getStatus();};
            Future<Integer> a=pool.submit(work),b=pool.submit(work);start.countDown();assertThat(List.of(a.get(20,TimeUnit.SECONDS),b.get(20,TimeUnit.SECONDS))).containsExactlyInAnyOrder(201,409);
            assertThat(all("tb_pj_asgn")).hasSize(1);assertThat(all("tb_pj_asgn_hist")).hasSize(1);assertThat(all("tb_pj_asgn_mon")).hasSize(2);
        } finally {pool.shutdownNow();}
    }
}
