package com.sicost.monthclosesops;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sicost.common.CostManagementApplication;
import com.sicost.common.history.AccessLogWriter;
import com.sicost.common.installation.PostgreSqlDatabase;
import java.time.YearMonth;
import java.util.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.SpyBean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.doThrow;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Full HTTP -> calculation -> guarded MyBatis -> PostgreSQL path, in a fresh schema per test. */
@EnabledIfEnvironmentVariable(named="SICOST_TEST_DB_URL",matches=".+")
@SpringBootTest(classes=CostManagementApplication.class)
@AutoConfigureMockMvc
@DirtiesContext(classMode=DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class MonthCloseDatabaseTest {
    static PostgreSqlDatabase database;
    @DynamicPropertySource static void database(DynamicPropertyRegistry registry)throws Exception {
        database=new PostgreSqlDatabase();
        registry.add("spring.datasource.url",database.source::getUrl);
        registry.add("spring.datasource.username",()->System.getenv("SICOST_TEST_DB_USER"));
        registry.add("spring.datasource.password",()->System.getenv("SICOST_TEST_DB_PASSWORD"));
    }
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate sql;
    @SpyBean AccessLogWriter access;
    @SpyBean MonthCloseRepository repository;
    @SpyBean com.sicost.profitability.MonthlyCostService costs;
    @org.springframework.boot.test.mock.mockito.MockBean com.sicost.authentication.AuthenticationMailService authenticationMail;
    String month,dbMonth,part;
    org.springframework.mock.web.MockHttpSession loginSession;
    String csrfHeader,csrfToken;
    void login() throws Exception {
        // Reopen requires ADMIN. Exercise password + MFA and real session/CSRF
        // filters; only the SMTP transport is replaced by an in-memory collector.
        org.springframework.security.core.context.SecurityContextHolder.clearContext();
        String user="close"+UUID.randomUUID().toString().replace("-","").substring(0,15);
        String password="Aa1!"+UUID.randomUUID();
        sql.update("INSERT INTO tb_sy_user(user_id,user_nm,email_addr,pwd_hash,pwd_chg_dttm,temp_pwd_yn,pwd_err_cnt,user_stat_cd,mfa_use_yn,mfa_err_cnt,reg_user_id) VALUES (?,?,?, ?,CURRENT_TIMESTAMP,'N',0,'USE','N',0,'SYSTEM')",user,"월마감 시험",user+"@example.test",new org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder(10).encode(password));
        sql.update("INSERT INTO tb_sy_user_role(user_id,role_id,reg_user_id) VALUES (?,'ADMIN','SYSTEM')",user);
        var receivedCode=new java.util.concurrent.atomic.AtomicReference<String>();
        org.mockito.Mockito.when(authenticationMail.send(anyString(),anyString(),anyString())).thenAnswer(call->{
            var matcher=java.util.regex.Pattern.compile("[0-9]{6}").matcher((String)call.getArgument(2));
            if(!matcher.find())throw new AssertionError("MFA mail must contain a generated code");
            receivedCode.set(matcher.group());return "ACCEPTED";
        });
        refreshCsrf();
        var logged=mvc.perform(post("/api/auth/login").session(loginSession).header(csrfHeader,csrfToken).contentType("application/json").content(json.writeValueAsBytes(Map.of("userId",user,"password",password))))
            .andExpect(status().isOk()).andExpect(jsonPath("$.data.nextStep").value("MFA")).andReturn();
        loginSession=(org.springframework.mock.web.MockHttpSession)logged.getRequest().getSession(false);
        refreshCsrf();
        assertThat(receivedCode.get()).isNotNull();
        var verified=mvc.perform(post("/api/auth/mfa/verify").session(loginSession).header(csrfHeader,csrfToken).contentType("application/json").content(json.writeValueAsBytes(Map.of("code",receivedCode.get()))))
            .andExpect(status().isOk()).andExpect(jsonPath("$.data.nextStep").value("AUTHENTICATED")).andReturn();
        receivedCode.set(null);
        loginSession=(org.springframework.mock.web.MockHttpSession)verified.getRequest().getSession(false);
        refreshCsrf();
    }
    void refreshCsrf() throws Exception {
        var request=get("/api/auth/csrf");if(loginSession!=null)request.session(loginSession);
        var response=mvc.perform(request).andExpect(status().isOk()).andReturn();
        loginSession=(org.springframework.mock.web.MockHttpSession)response.getRequest().getSession(false);
        var token=json.readTree(response.getResponse().getContentAsString()).path("data");
        csrfHeader=token.path("headerName").asText();csrfToken=token.path("token").asText();
    }

    @BeforeEach void ownSources()throws Exception {
        login();
        var context=json.readTree(mvc.perform(get("/api/period-context").session(loginSession)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString()).path("data");
        month=context.path("cashBaseMonth").asText();dbMonth=month.replace("-","");
        assertThat(sql.queryForObject("SELECT count(*) FROM tb_cl_close",Integer.class)).isZero();
        assertThat(sql.queryForObject("SELECT count(*) FROM tb_fi_corp_tax WHERE tax_yr=?",Integer.class,month.substring(0,4))).isZero();
        sql.update("INSERT INTO tb_fi_corp_tax(tax_yr,est_tax_amt,reg_user_id) VALUES (?,0,'admin')",month.substring(0,4));
        part="T"+UUID.randomUUID().toString().replace("-","").substring(0,12);
        var at=java.sql.Timestamp.valueOf(YearMonth.parse(month).atDay(1).atStartOfDay());
        sql.update("INSERT INTO tb_bs_part(part_id,part_nm,hq_yn,use_yn,reg_user_id,reg_dttm) VALUES (?,?,'N','Y','admin',?)",part,part,at);
        sql.update("INSERT INTO tb_bs_part_std(part_id,aply_bgn_ym,part_ldr_user_id,prft_dstrb_rt,sales_exps_amt,reg_user_id,reg_dttm) VALUES (?,?,'admin',0,0,'admin',?)",part,dbMonth,at);
    }
    @Test void allFiveHandlersPersistAndReplayWithoutRewritingSettlements()throws Exception {
        String initial=revision();Map<String,String> before=state();
        var preview=postCommand("preview",Map.of("expectedRevision",initial),200);
        assertThat(preview.path("checks").size()).isEqualTo(6);
        assertThat(preview.path("canClose").asBoolean()).isTrue();assertThat(state()).isEqualTo(before);
        var checked=postCommand("checks",Map.of("expectedRevision",initial),200);
        assertThat(checked.path("checks").size()).isEqualTo(6);
        assertThat(sql.queryForObject("SELECT count(*) FROM tb_cl_close_chk WHERE close_ym=?",Integer.class,dbMonth)).isEqualTo(6);
        assertThat(sql.queryForObject("SELECT count(*) FROM tb_cl_close_hist",Integer.class)).isZero();
        String ready=revision();
        var closePreview=postCommand("preview",Map.of("expectedRevision",ready),200);
        var close=Map.<String,Object>of("expectedRevision",closePreview.path("revision").asText(),"operationId",UUID.randomUUID().toString(),"acceptWarnings",true);
        var result=postCommand("close",close,200);
        assertThat(result.path("status").asText()).isEqualTo("CLOSE");
        assertThat(sql.queryForObject("SELECT fix_yn||':'||migr_yn FROM tb_co_mon_pl WHERE pl_ym=?",String.class,dbMonth)).isEqualTo("Y:N");
        assertThat(sql.queryForObject("SELECT setl_stat_cd FROM tb_co_part_setl WHERE part_id=? AND setl_ym=?",String.class,part,dbMonth)).isEqualTo("AUTO");
        Map<String,String> closed=state();
        assertThat(postCommand("close",close,200).path("replayed").asBoolean()).isTrue();assertThat(state()).isEqualTo(closed);
        String confirmed=sql.queryForObject("SELECT row_to_json(t)::text FROM tb_co_part_setl t WHERE part_id=? AND setl_ym=?",String.class,part,dbMonth);
        var reopenPreview=postCommand("reopen-preview",Map.of("expectedRevision",revision()),200);
        assertThat(reopenPreview.path("canReopen").asBoolean()).isTrue();assertThat(state()).isEqualTo(closed);
        var reopen=Map.<String,Object>of("expectedRevision",reopenPreview.path("revision").asText(),"operationId",UUID.randomUUID().toString(),"reason","시험 소유 자료 정정","acceptAdjustments",false);
        assertThat(postCommand("reopen",reopen,200).path("status").asText()).isEqualTo("WORK");
        assertThat(sql.queryForObject("SELECT fix_yn FROM tb_co_mon_pl WHERE pl_ym=?",String.class,dbMonth)).isEqualTo("N");
        assertThat(sql.queryForObject("SELECT close_user_id IS NULL AND close_dttm IS NULL FROM tb_cl_close WHERE close_ym=?",Boolean.class,dbMonth)).isTrue();
        assertThat(sql.queryForObject("SELECT row_to_json(t)::text FROM tb_co_part_setl t WHERE part_id=? AND setl_ym=?",String.class,part,dbMonth)).isEqualTo(confirmed);
        Map<String,String> opened=state();
        assertThat(postCommand("reopen",reopen,200).path("replayed").asBoolean()).isTrue();assertThat(state()).isEqualTo(opened);
        postCommand("close",close,409);assertThat(state()).isEqualTo(opened);
        assertThat(sql.queryForObject("SELECT count(*) FROM tb_cl_close_hist WHERE close_ym=?",Integer.class,dbMonth)).isEqualTo(2);
        assertThat(sql.queryForObject("SELECT count(*) FROM tb_sy_accs_log WHERE scrn_id='UI-14'",Integer.class)).isEqualTo(2);
    }
    @Test void futureStandardPartIsExcludedFromCountsPreviewAndAutoConfirmation()throws Exception {
        String future="F"+UUID.randomUUID().toString().replace("-","").substring(0,12);
        sql.update("INSERT INTO tb_bs_part(part_id,part_nm,hq_yn,use_yn,reg_user_id) VALUES (?,?,'N','Y','admin')",future,"기준 적용 전 파트");
        sql.update("INSERT INTO tb_bs_part_std(part_id,aply_bgn_ym,part_ldr_user_id,prft_dstrb_rt,sales_exps_amt,reg_user_id) VALUES (?,?,'admin',40,10,'admin')",future,YearMonth.parse(month).plusMonths(1).toString().replace("-",""));
        var preview=postCommand("preview",Map.of("expectedRevision",revision()),200);
        assertThat(preview.path("canClose").asBoolean()).isTrue();
        assertThat(preview.path("eligiblePartCount").asInt()).isEqualTo(1);
        assertThat(preview.path("autoConfirmCount").asInt()).isEqualTo(1);
        assertThat(preview.path("checks").get(4).path("description").asText()).isEqualTo("1개 파트 중 1개 미확정");
        assertThat(preview.path("parts").toString()).doesNotContain(future);
        postCommand("close",Map.of("expectedRevision",preview.path("revision").asText(),"operationId",UUID.randomUUID().toString(),"acceptWarnings",true),200);
        assertThat(sql.queryForObject("SELECT count(*) FROM tb_co_part_setl WHERE part_id=? AND setl_ym=?",Integer.class,future,dbMonth)).isZero();
        assertThat(sql.queryForObject("SELECT setl_stat_cd FROM tb_co_part_setl WHERE part_id=? AND setl_ym=?",String.class,part,dbMonth)).isEqualTo("AUTO");
        assertThat(sql.queryForObject("SELECT cnfm_user_id=close_user_id FROM tb_co_part_setl s JOIN tb_cl_close c ON s.setl_ym=c.close_ym WHERE s.part_id=?",Boolean.class,part)).isTrue();
    }
    @Test void overlappingStandardsBlockPreviewAndCloseWithoutWrites()throws Exception {
        sql.update("UPDATE tb_bs_part SET part_nm='기준 중복 파트' WHERE part_id=?",part);
        sql.update("INSERT INTO tb_bs_part_std(part_id,aply_bgn_ym,part_ldr_user_id,prft_dstrb_rt,sales_exps_amt,reg_user_id) VALUES (?,?,'admin',40,10,'admin')",part,YearMonth.parse(month).minusMonths(1).toString().replace("-",""));
        String revision=revision();Map<String,String> before=state();
        var preview=postCommand("preview",Map.of("expectedRevision",revision),200);
        assertThat(preview.path("canClose").asBoolean()).isFalse();
        assertThat(preview.path("blockingIssues").get(0).path("message").asText())
            .contains("기준 중복 파트의 "+month,"기준이 두 줄 이상 겹칩니다","거래처·영업 파트").doesNotContain("TB_","PART-");
        postCommand("close",Map.of("expectedRevision",revision,"operationId",UUID.randomUUID().toString(),"acceptWarnings",true),409);
        assertThat(state()).isEqualTo(before);
    }
    @Test void calculatedCostWithReviewFlagsIsFrozenAtItsCalculatedAmount()throws Exception {
        String dev="D"+UUID.randomUUID().toString().replace("-","").substring(0,12);
        sql.update("INSERT INTO tb_hr_dev(dev_id,mng_no,dev_nm,emp_type_cd,job_cd,drct_cls_cd,part_id,work_stat_cd,reg_user_id) VALUES (?,?,?,'FT','BE','DRCT',?,'WORK','admin')",dev,dev,"금액 계산 인력",part);
        sql.update("INSERT INTO tb_hr_mon_pay(pay_ym,dev_id,pay_amt,alwnc_amt,insr_cmpny_amt,retire_rsv_amt,emp_type_cd,drct_cls_cd,reg_user_id) VALUES (?,?,1237,0,0,0,'FT','DRCT','admin')",dbMonth,dev);
        // Keep the real engine's amounts. Only the review flags reproduce the reported condition.
        org.mockito.Mockito.doAnswer(call->{
            var all=(com.sicost.profitability.MonthlyCostDtos.MonthlyCostsData)call.callRealMethod();
            var people=all.items().stream().map(p->!p.personId().equals(dev)?p:
                new com.sicost.profitability.MonthlyCostDtos.MonthlyPersonCost(p.personId(),p.month(),p.rows(),p.laborSource(),
                    new com.sicost.profitability.MonthlyCostDtos.MonthlyCostCompleteness(false,false,p.completeness().estimated(),
                        p.completeness().allocationComplete(),p.completeness().issues()),p.knownLaborAllocated(),p.knownPersonalRevenue(),
                    p.assignmentMm(),p.idleRowGenerated(),p.indirectRowGenerated())).toList();
            return new com.sicost.profitability.MonthlyCostDtos.MonthlyCostsData(all.period(),people);
        }).when(costs).calculate(any());
        var preview=postCommand("preview",Map.of("expectedRevision",revision()),200);
        assertThat(preview.path("canClose").asBoolean()).isTrue();
        postCommand("close",Map.of("expectedRevision",preview.path("revision").asText(),"operationId",UUID.randomUUID().toString(),"acceptWarnings",true),200);
        assertThat(sql.queryForObject("SELECT labor_alloc_amt FROM tb_co_mon_cost WHERE dev_id=? AND cost_ym=?",Integer.class,dev,dbMonth)).isEqualTo(1237);
        assertThat(sql.queryForObject("SELECT fix_yn FROM tb_co_mon_cost WHERE dev_id=? AND cost_ym=?",String.class,dev,dbMonth)).isEqualTo("Y");
        assertThat(sql.queryForObject("SELECT idle_cost_amt FROM tb_co_mon_pl WHERE pl_ym=?",Integer.class,dbMonth)).isEqualTo(1237);
        var read=json.readTree(mvc.perform(get("/api/month-closes").session(loginSession).param("month",month)).andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray()).path("data");
        assertThat(read.path("closedByName").asText()).isEqualTo("월마감 시험");
        assertThat(read.path("history").path("items").get(0).path("actorName").asText()).isEqualTo("월마감 시험");
    }
    @Test void closePersistsAssignmentWorkingDaysAndUnroundedRevenue() throws Exception {
        String project="P-BILLING-TEST", dev="D-BILLING-TEST", assignment="A-BILLING-TEST";
        var selected=YearMonth.parse(month);
        var start=selected.atDay(16);
        var end=selected.atEndOfMonth();
        sql.update("INSERT INTO tb_pj_proj(proj_id,proj_nm,ctrt_type_cd,proj_stat_cd,ctrt_bgn_dt,ctrt_end_dt,ctrt_amt,team_exps_amt,proj_exps_amt,bill_calc_cd,reg_user_id) VALUES (?,?,'MO','ING',?,?,8000000,0,0,'DAY','admin')",
            project,project,selected.atDay(1),end);
        sql.update("INSERT INTO tb_hr_dev(dev_id,mng_no,dev_nm,emp_type_cd,job_cd,drct_cls_cd,part_id,work_stat_cd,reg_user_id) VALUES (?,?,?,'FT','BE','DRCT',?,'WORK','admin')",
            dev,dev,dev,part);
        sql.update("INSERT INTO tb_hr_mon_pay(pay_ym,dev_id,pay_amt,alwnc_amt,insr_cmpny_amt,retire_rsv_amt,emp_type_cd,drct_cls_cd,reg_user_id) VALUES (?,?,4000000,0,0,0,'FT','DRCT','admin')",dbMonth,dev);
        sql.update("INSERT INTO tb_pj_asgn(asgn_id,proj_id,dev_id,job_cd,input_bgn_dt,input_end_dt,ctrt_mm,bill_uprc,input_type_cd,ext_cnt,asgn_stat_cd,reg_user_id) VALUES (?,?,?,'BE',?,?,1,8000000,'NEW',0,'ACT','admin')",
            assignment,project,dev,start,end);
        var preview=postCommand("preview",Map.of("expectedRevision",revision()),200);
        assertThat(preview.path("blockingIssues").toString()).isEqualTo("[]");
        postCommand("close",Map.of("expectedRevision",preview.path("revision").asText(),"operationId",UUID.randomUUID().toString(),"acceptWarnings",true),200);

        long days=start.datesUntil(end.plusDays(1)).filter(day->day.getDayOfWeek().getValue()<=5).count();
        long basis=selected.atDay(1).datesUntil(end.plusDays(1)).filter(day->day.getDayOfWeek().getValue()<=5).count();
        assertThat(sql.queryForMap("SELECT bill_calc_cd, input_day_cnt::int AS days, bill_basis_day_cnt::int AS basis, sales_amt::int AS sales, fix_yn FROM tb_pj_asgn_mon WHERE asgn_id=? AND input_ym=?",assignment,dbMonth))
            .containsEntry("bill_calc_cd","DAY").containsEntry("days",(int)days).containsEntry("basis",(int)basis)
            .containsEntry("sales",(int)(8000000*days/basis)).containsEntry("fix_yn","Y");
    }
    @Test void missingCostAmountBlocksWithoutWritingZero()throws Exception {
        String dev="D"+UUID.randomUUID().toString().replace("-","").substring(0,12);
        sql.update("INSERT INTO tb_hr_dev(dev_id,mng_no,dev_nm,emp_type_cd,job_cd,drct_cls_cd,part_id,work_stat_cd,reg_user_id) VALUES (?,?,?,'FT','BE','DRCT',?,'WORK','admin')",dev,dev,"원가 확인 인력",part);
        String revision=revision();Map<String,String> before=state();
        var preview=postCommand("preview",Map.of("expectedRevision",revision),200);
        assertThat(preview.path("canClose").asBoolean()).isFalse();
        assertThat(preview.path("blockingIssues").toString()).contains("원가 확인 인력의 "+month+" 원가 금액이 없어 마감할 수 없습니다. 개인 원가·수익표에서 확인해 주세요.");
        postCommand("close",Map.of("expectedRevision",revision,"operationId",UUID.randomUUID().toString(),"acceptWarnings",true),409);
        assertThat(state()).isEqualTo(before);
        assertThat(sql.queryForObject("SELECT count(*) FROM tb_co_mon_cost WHERE dev_id=?",Integer.class,dev)).isZero();
    }
    @Test void requiredAccessFailureRollsBackCopiesAutoChecksAndHistory()throws Exception {
        String revision=revision();Map<String,String> before=state();
        AccessLogWriter target=org.springframework.test.util.AopTestUtils.getUltimateTargetObject(access);
        doThrow(new IllegalStateException("private SQL must not leak")).when(target).appendMonthClose(any(),anyString(),any(),any());
        var response=mvc.perform(post("/api/month-closes/"+month+"/close").session(loginSession).header(csrfHeader,csrfToken).contentType("application/json").content(json.writeValueAsString(Map.of("expectedRevision",revision,"operationId",UUID.randomUUID().toString(),"acceptWarnings",true))))
            .andExpect(status().isInternalServerError()).andExpect(jsonPath("$.code").value("INTERNAL_ERROR")).andReturn().getResponse();
        assertThat(response.getContentAsString()).doesNotContain("private SQL");assertThat(state()).isEqualTo(before);
    }
    @Test void thirdCheckFailureRollsBackTheNewParentAndEarlierCheckRows()throws Exception {
        String revision=revision();Map<String,String> before=state();
        doThrow(new IllegalStateException("check save failed")).when(repository).save(eq("TB_CL_CLOSE_CHK"),argThat(row->"BILL".equals(row.get("chk_item_cd"))),any(),anyBoolean());
        mvc.perform(post("/api/month-closes/"+month+"/checks").session(loginSession).header(csrfHeader,csrfToken).contentType("application/json").content(json.writeValueAsString(Map.of("expectedRevision",revision))))
            .andExpect(status().isInternalServerError()).andExpect(jsonPath("$.code").value("INTERNAL_ERROR"));
        assertThat(state()).isEqualTo(before);
    }
    private String revision()throws Exception {
        return json.readTree(mvc.perform(get("/api/month-closes").session(loginSession).param("month",month)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString()).path("data").path("revision").asText();
    }
    private JsonNode postCommand(String action,Map<String,Object> body,int expected)throws Exception {
        var response=mvc.perform(post("/api/month-closes/"+month+"/"+action).session(loginSession).header(csrfHeader,csrfToken).contentType("application/json").content(json.writeValueAsString(body)))
            .andExpect(status().is(expected)).andReturn().getResponse();
        return json.readTree(response.getContentAsByteArray()).path("data");
    }
    private Map<String,String> state() {
        Map<String,String> result=new TreeMap<>();
        for(String table:List.of("tb_cl_close","tb_cl_close_chk","tb_cl_close_hist","tb_pj_asgn_mon","tb_co_mon_cost","tb_co_mon_pl","tb_co_part_setl","tb_co_part_setl_dtl","tb_hr_mon_pay","tb_bl_bill","tb_bl_rcpt","tb_fi_item","tb_fi_corp_tax","tb_fi_tax_pay","tb_sy_chg_hist","tb_sy_accs_log"))
            result.put(table,sql.queryForObject("SELECT COALESCE(jsonb_agg(row_to_json(t) ORDER BY row_to_json(t)::text),'[]'::jsonb)::text FROM "+table+" t",String.class));
        return result;
    }
}
