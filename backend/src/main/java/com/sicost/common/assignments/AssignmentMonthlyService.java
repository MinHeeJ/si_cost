package com.sicost.common.assignments;

import com.sicost.common.api.ApiException;
import com.sicost.common.context.CurrentUserProvider;
import com.sicost.common.history.ChangeHistoryWriter;
import com.sicost.common.persistence.DatabaseMonthCodec;
import com.sicost.common.validation.ProjectInputPolicy;
import com.sicost.projectsops.ProjectAssignmentMonths;
import com.sicost.projectsops.ProjectStatusDtos.ValueHistory;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.*;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

@Service
public class AssignmentMonthlyService {
    public record Source(String id,String projectId,String developerId,String jobCode,LocalDate startDate,LocalDate endDate,
        BigDecimal contractMm,BigDecimal price,String inputType,String contractDeveloperId,String extensionPossibility,
        int extensionCount,String earlyWithdrawal,String status) {
        public Source changed(LocalDate end,BigDecimal mm,BigDecimal unit,String kind,String possibility,int count,String early,String state) {
            return new Source(id,projectId,developerId,jobCode,startDate,end,mm,unit,kind,contractDeveloperId,possibility,count,early,state);
        }
    }
    public record Month(String month,String projectId,String developerId,int inputDays,String contractMm,String monthlyMm,
        String appliedUnitPrice,String salesAmount,String fixed,String billingMethod,int billingBasisDays,String dailyUnitPrice,boolean dailyUnitPriceOverridden) {
        public Month(String month,String projectId,String developerId,int inputDays,String contractMm,String monthlyMm,
            String appliedUnitPrice,String salesAmount,String fixed) {
            this(month,projectId,developerId,inputDays,contractMm,monthlyMm,appliedUnitPrice,salesAmount,fixed,"MM",YearMonth.parse(month).lengthOfMonth(),null,false);
        }
    }
    public record BillingProject(String id,String type,String status,LocalDate endDate) {}
    public static final String CONTRACT_OVERRUN = "투입 매출 누계가 프로젝트 계약금액을 초과했습니다.";
    /** 감사 전후값: 레코드 toString 대신 사람이 읽는 한 줄. */
    private static String summary(Month m) {
        return "일수 "+m.inputDays()+"/"+m.billingBasisDays()+" ("+m.billingMethod()+") · 계약MM "+m.contractMm()+" · 월MM "+m.monthlyMm()+" · 단가 "+(m.appliedUnitPrice()==null?"–":m.appliedUnitPrice())+" · 매출 "+m.salesAmount()+" · 고정 "+m.fixed();
    }
    private static String summary(StoredMonth m) {
        return "일수 "+m.days()+"/"+(m.billingBasisDays()==null?YearMonth.parse(api(m.month())).lengthOfMonth():m.billingBasisDays())+" ("+m.billingMethod()+") · 월MM "+(m.mm()==null?"–":m.mm().toPlainString())+" · 단가 "+(m.price()==null?"–":m.price().toPlainString())+" · 매출 "+(m.sales()==null?"–":m.sales().toPlainString())+" · 고정 "+m.fixed();
    }
    public record StoredMonth(String month,int days,BigDecimal mm,BigDecimal price,BigDecimal sales,String fixed,
        String billingMethod,Integer billingBasisDays) {
        @org.apache.ibatis.annotations.AutomapConstructor
        public StoredMonth {}
        public StoredMonth(String month,int days,BigDecimal mm,BigDecimal price,BigDecimal sales,String fixed) {
            this(month,days,mm,price,sales,fixed,"MM",null);
        }
    }
    public record MonthWrite(Source source,String month,Month value,String actor,LocalDateTime now) {}
    public record Projection(String id,BigDecimal mm,BigDecimal price,String actor,LocalDateTime now) {}
    private final AssignmentMonthlyMapper mapper;
    private final CurrentUserProvider users;
    private final ChangeHistoryWriter audit;
    private final Clock clock;
    @org.springframework.beans.factory.annotation.Autowired(required=false)
    private com.sicost.common.concurrent.SettlementSourceLocks sourceLocks;
    @org.springframework.beans.factory.annotation.Autowired(required=false)
    private com.sicost.common.concurrent.MonthCloseBoundary closeBoundary;
    public AssignmentMonthlyService(AssignmentMonthlyMapper mapper,CurrentUserProvider users,ChangeHistoryWriter audit,Clock clock) {
        this.mapper=mapper;this.users=users;this.audit=audit;this.clock=clock;
    }
    public AssignmentMonthlyMapper mapper() {return mapper;}
    public Source required(String id) {
        Source row=mapper.source(id);if(row==null)throw new ApiException(404,"NOT_FOUND","투입 배정을 찾을 수 없습니다.");return row;
    }
    public YearMonth cashBase() {
        String value=mapper.cashBase();if(value==null)throw new IllegalStateException("운영 시작월이 없습니다.");return YearMonth.parse(DatabaseMonthCodec.toApi(value));
    }
    public boolean protectedMonth(String month,String fixed) {
        return "Y".equals(fixed)||YearMonth.parse(month).isBefore(cashBase())||"CLOSE".equals(mapper.closeStatus(db(month)));
    }
    public List<String> protectedMonths(Source source) {
        Map<String,StoredMonth> stored=new TreeMap<>();mapper.months(source.id()).forEach(m->stored.put(api(m.month()),m));
        Set<String> months=new TreeSet<>(stored.keySet());months.addAll(range(source.startDate(),source.endDate()));
        return months.stream().filter(m->protectedMonth(m,stored.containsKey(m)?stored.get(m).fixed():null)).toList();
    }
    public List<Month> calculate(Source source,List<ValueHistory> histories,String projectStatus,String contractType) {
        List<Month> result=new ArrayList<>();
        if("CNCL".equals(source.status()))return result;
        boolean workdays=Set.of("MO","DP").contains(contractType)&&"DAY".equals(mapper.billingMethod(source.projectId()));
        Set<LocalDate> holidays=new HashSet<>();
        if(workdays) {
            var format=java.time.format.DateTimeFormatter.BASIC_ISO_DATE;
            mapper.holidays(YearMonth.from(source.startDate()).atDay(1).format(format),
                YearMonth.from(source.endDate()).atEndOfMonth().format(format))
                .forEach(day->holidays.add(LocalDate.parse(day,format)));
        }
        for(String key:range(source.startDate(),source.endDate())) {
            YearMonth month=YearMonth.parse(key);
            int days=workdays?ProjectAssignmentMonths.workingDays(month,source.startDate(),source.endDate(),holidays):
                ProjectAssignmentMonths.days(month,source.startDate(),source.endDate());
            int basis=workdays?ProjectAssignmentMonths.workingDays(month,month.atDay(1),month.atEndOfMonth(),holidays):month.lengthOfMonth();
            BigDecimal mm=ProjectAssignmentMonths.value(histories,month,true,source.contractMm());
            BigDecimal price=ProjectAssignmentMonths.value(histories,month,false,source.price());
            if("TK".equals(contractType)||"IN".equals(contractType))price=null;
            if("FREE".equals(source.inputType()))price=BigDecimal.ZERO;
            BigDecimal actual=workdays?ProjectAssignmentMonths.billingMm(mm,days,basis):ProjectAssignmentMonths.mm(mm,days,month);
            boolean paid=Set.of("ING","END").contains(projectStatus)&&Set.of("MO","DP").contains(contractType)&&!"FREE".equals(source.inputType());
            BigDecimal override=workdays&&price!=null&&price.signum()>0?ProjectAssignmentMonths.dailyOverride(histories,month):null;
            BigDecimal calculated=price!=null&&(paid||override!=null)?charge(price,mm,actual,days,basis,workdays,override):BigDecimal.ZERO;
            BigDecimal sales=paid?calculated:BigDecimal.ZERO;
            result.add(new Month(key,source.projectId(),source.developerId(),days,mm.setScale(2).toPlainString(),
                actual.toPlainString(),amount(price),amount(sales),"N",workdays?"DAY":"MM",basis,
                dailyPrice(price,basis,workdays,override),override!=null));
        }
        return result;
    }
    private static String dailyPrice(BigDecimal price,int basis,boolean workdays,BigDecimal override) {
        if (!workdays||price==null||basis==0) return null;
        return override!=null?override.toPlainString():price.divide(BigDecimal.valueOf(basis),2,RoundingMode.HALF_UP).toPlainString();
    }
    private static BigDecimal charge(BigDecimal price,BigDecimal mm,BigDecimal actual,int days,int basis,boolean workdays,BigDecimal override) {
        if(workdays&&override!=null) {
            BigDecimal charge=override.multiply(mm).multiply(BigDecimal.valueOf(days)).setScale(0,RoundingMode.DOWN);
            if(charge.precision()>15)throw new ApiException(400,"INVALID_INPUT","일 단가 적용 후 월 매출이 15자리 원 금액을 초과합니다.","dailyUnitPrice",null);
            return charge;
        }
        return workdays?ProjectAssignmentMonths.workingDayRevenue(price,mm,days,basis):
            price.multiply(actual).setScale(0,RoundingMode.DOWN);
    }

    /** 청구 예상액은 수주예정의 배정도 계산하되 고정 일수 계산은 저장 금액을 사용한다. */
    public static BigDecimal billingSupply(Month row,boolean protectedSource) {
        boolean workdays="DAY".equals(row.billingMethod());
        if (workdays&&protectedSource) return new BigDecimal(row.salesAmount());
        return charge(new BigDecimal(row.appliedUnitPrice()),new BigDecimal(row.contractMm()),new BigDecimal(row.monthlyMm()),
            row.inputDays(),row.billingBasisDays(),workdays,row.dailyUnitPriceOverridden()?new BigDecimal(row.dailyUnitPrice()):null);
    }

    public boolean contractOverrun(String projectId,String month) {
        return mapper.contractOverrun(projectId,db(month));
    }

    public void refreshProject(String projectId,String status,String type) {
        for(String id:mapper.activeAssignments(projectId)) synchronize(required(id),status,type);
    }

    @Transactional(propagation=Propagation.MANDATORY)
    public void lockBillingCalendar() {
        if (closeBoundary!=null) closeBoundary.shared();
        mapper.lockBillingCalendar();
    }

    @Transactional(propagation=Propagation.MANDATORY)
    public void refreshWorkingDayProjects() {
        var keys=mapper.workingDayProjects().stream().map(project->"PROJECT:"+project.id()).toList();
        if(keys.isEmpty())return;
        sourceLocks.lock(keys);
        mapper.lockClose();
        LocalDate today=ProjectInputPolicy.today(clock);
        for(var project:mapper.workingDayProjects()) {
            String status=!project.status().equals("LOSE")&&project.endDate().isBefore(today)?"END":project.status();
            refreshProject(project.id(),status,project.type());
        }
    }

    public List<Month> preview(Source source,List<ValueHistory> histories,String status,String type) {
        Map<String,Month> result=new TreeMap<>();calculate(source,histories,status,type).forEach(m->result.put(m.month(),m));
        for(StoredMonth stored:mapper.months(source.id())) {
            String key=api(stored.month());
            if(protectedMonth(key,stored.fixed()))result.put(key,view(source,stored,histories));
        }
        result.entrySet().removeIf(e->protectedMonth(e.getKey(),null)&&mapper.months(source.id()).stream().noneMatch(m->api(m.month()).equals(e.getKey())));
        return List.copyOf(result.values());
    }
    public Month view(Source source,StoredMonth row,List<ValueHistory> histories) {
        String key=api(row.month());BigDecimal mm=ProjectAssignmentMonths.value(histories,YearMonth.parse(key),true,source.contractMm());
        boolean workdays="DAY".equals(row.billingMethod());
        int basis=row.billingBasisDays()==null?YearMonth.parse(key).lengthOfMonth():row.billingBasisDays();
        BigDecimal override=workdays&&row.price()!=null&&row.price().signum()>0?ProjectAssignmentMonths.dailyOverride(histories,YearMonth.parse(key)):null;
        return new Month(key,source.projectId(),source.developerId(),row.days(),mm.setScale(2).toPlainString(),row.mm().setScale(2).toPlainString(),amount(row.price()),amount(row.sales()),row.fixed(),row.billingMethod(),basis,
            dailyPrice(row.price(),basis,workdays,override),override!=null);
    }
    @Transactional(propagation=Propagation.MANDATORY)
    public void synchronize(Source source,String status,String type) {
        List<ValueHistory> histories=mapper.histories(source.id());String actor=users.userId();LocalDateTime now=LocalDateTime.now(clock);
        Map<String,StoredMonth> stored=new TreeMap<>();mapper.months(source.id()).forEach(m->stored.put(api(m.month()),m));
        Map<String,Month> desired=new TreeMap<>();calculate(source,histories,status,type).forEach(m->desired.put(m.month(),m));
        Set<String> keys=new TreeSet<>(stored.keySet());keys.addAll(desired.keySet());
        for(String key:keys) {
            StoredMonth old=stored.get(key);if(protectedMonth(key,old==null?null:old.fixed()))continue;
            Month next=desired.get(key);if(next==null) {
                if(old!=null){mapper.deleteMonth(source.id(),db(key));audit.append(new ChangeHistoryWriter.Change("TB_PJ_ASGN",source.id(),"UPD","월자료:"+key,summary(old),null,null));}
            } else if(old==null||!view(source,old,histories).equals(next)) {
                mapper.saveMonth(new MonthWrite(source,db(key),next,actor,now));
                audit.append(new ChangeHistoryWriter.Change("TB_PJ_ASGN",source.id(),"UPD","월자료:"+key,old==null?null:summary(old),summary(next),null));
            }
        }
        YearMonth display=YearMonth.from(ProjectInputPolicy.today(clock));if(display.isBefore(YearMonth.from(source.startDate())))display=YearMonth.from(source.startDate());
        BigDecimal mm=ProjectAssignmentMonths.value(histories,display,true,source.contractMm());BigDecimal price=ProjectAssignmentMonths.value(histories,display,false,source.price());
        if(!equal(mm,source.contractMm())||!equal(price,source.price()))mapper.project(new Projection(source.id(),mm,price,actor,now));
    }
    public static boolean equal(BigDecimal a,BigDecimal b) {return a==null?b==null:b!=null&&a.compareTo(b)==0;}
    public static String amount(BigDecimal value) {return value==null?null:value.setScale(0).toPlainString();}
    public static String db(String month) {return DatabaseMonthCodec.toDatabase(month);}
    public static String api(String month) {return DatabaseMonthCodec.toApi(month);}
    public static List<String> range(LocalDate start,LocalDate end) {
        List<String> values=new ArrayList<>();for(YearMonth m=YearMonth.from(start);!m.isAfter(YearMonth.from(end));m=m.plusMonths(1))values.add(m.toString());return values;
    }
}
