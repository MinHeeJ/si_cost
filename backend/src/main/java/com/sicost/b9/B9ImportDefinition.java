package com.sicost.b9;

import com.sicost.b7.B7Dtos.Code;
import com.sicost.b7.B7Dtos.Issue;
import com.sicost.b7.B7Dtos.Parsed;
import com.sicost.b7.B7Dtos.SourceRow;
import com.sicost.common.api.ApiException;
import com.sicost.common.excel.ImportDefinition;
import com.sicost.common.projects.ProjectRegistrationService.Project;
import com.sicost.common.validation.ProjectInputPolicy;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.*;
import org.springframework.stereotype.Component;
import static com.sicost.b9.B9Dtos.*;

@Component
public class B9ImportDefinition {
    public static final List<String> HEADERS = List.of("프로젝트ID","프로젝트명","고객사","계약유형","시작일","종료일","영업 파트","근무지","상태","견적 금액","계약금액","예산","팀비","프로젝트경비","특징");
    public static final ImportDefinition FORMAT = new ImportDefinition(HEADERS, Set.copyOf(HEADERS), Set.of("프로젝트ID","고객사"), Set.of("시작일","종료일"), Map.of());
    public static final List<String> GUIDE = List.of(
        "신규 등록용 양식입니다. 기존 프로젝트 수정은 화면에서 해 주세요. 10MB 이하의 .xlsx 파일에 1~5,000행을 입력하고 첫 행 제목은 유지해 주세요.",
        "프로젝트 번호는 영문·숫자·하이픈 1~20자입니다. 빈칸이면 반영할 때 자동 발급하며, 등록된 번호나 같은 파일 내 중복 번호는 사용할 수 없습니다.",
        "프로젝트명은 100자 이내로 입력해 주세요. 사용 중인 고객사의 상호나 10자리 사업자등록번호를 입력해 주세요. 고객사 상호가 중복되면 사업자등록번호를 입력해 주세요. 목록이 있으면 이름을 선택할 수 있습니다.",
        "계약유형과 상태는 각 칸의 목록에서 선택해 주세요. 상태를 비우면 진행으로 처리합니다.",
        "날짜는 2026-12-02처럼 입력해 주세요. 종료일은 시작일 이후여야 하며 종료일이 지난 프로젝트는 종료로 등록됩니다.",
        "내부 프로젝트 외에는 영업 파트가 필수입니다. 사용 중인 파트명 또는 본사를 입력해 주세요. 근무지는 200자, 특징은 500자 이내입니다.",
        "견적 금액은 선택이고 계약금액은 내부 프로젝트 외에는 필수입니다. 금액은 원 단위 정수로 입력해 주세요. 계약금액에 0도 입력할 수 있습니다.",
        "예산을 비우면 현재 목표 이익률로 자동 계산합니다. 필요한 기준이 없으면 직접 입력해 주세요. 팀비와 프로젝트경비를 비우면 등록된 기본금액이 적용됩니다.",
        "내부 프로젝트는 고객사, 영업 파트, 근무지, 예산 입력을 사용하지 않습니다. 번호는 앞자리 0이 유지되도록 텍스트로 입력해 주세요.",
        "수식을 쓴 칸은 계산값을 복사해 값으로 붙여넣어 주세요. 검사에 오류가 없으면 같은 파일로 반영해 주세요. 한 행이라도 반영에 실패하면 전체 반영이 취소됩니다.");
    private final B9Mapper mapper;
    private final Clock clock;
    public B9ImportDefinition(B9Mapper mapper, Clock clock) { this.mapper = mapper; this.clock = clock; }

    List<String> templateCustomerNames() {
        return mapper.customers().stream().map(Candidate::name).filter(Objects::nonNull).map(String::strip)
            .filter(name -> name.codePointCount(0,name.length()) <= 50).toList();
    }

    List<String> templatePartNames() {
        return mapper.parts().stream().map(part -> part.headquarters() ? "본사" : part.name())
            .filter(Objects::nonNull).map(String::strip)
            .filter(name -> name.codePointCount(0,name.length()) <= 30).toList();
    }

    public Defaults requireYear(int year) {
        Defaults defaults = mapper.defaults(YearMonth.from(ProjectInputPolicy.today(clock)).format(DateTimeFormatter.ofPattern("uuuuMM")));
        if (defaults == null || defaults.cashBaseMonth() == null || !defaults.cashBaseMonth().matches("[0-9]{6}")) throw ProjectInputPolicy.invalid("year");
        String month = defaults.cashBaseMonth();
        ProjectInputPolicy.requireWritableYear(year, ProjectInputPolicy.month(month.substring(0,4)+"-"+month.substring(4),"year"), clock);
        return defaults;
    }
    public Checked validate(Parsed file, int year) {
        Defaults defaults = requireYear(year);
        var codes = mapper.codes(); var existing = new HashSet<>(mapper.existingIds());
        var customers = mapper.customers(); var parts = mapper.parts();
        Map<String,Integer> occurrences = new HashMap<>();
        file.rows().forEach(r -> { String id = r.cells().get("프로젝트ID").text(); if (!id.isBlank()) occurrences.merge(id,1,Integer::sum); });
        List<Problem> issues = new ArrayList<>();
        file.fileIssues().forEach(i -> issues.add(problem(i, List.of())));
        List<ProjectRow> projects = new ArrayList<>(); int success=0, warnings=0, errors=0;
        for (SourceRow row : file.rows()) {
            List<Problem> problems = new ArrayList<>();
            String id = text(row,"프로젝트ID",20,false,problems), name = text(row,"프로젝트명",100,true,problems);
            if (id != null) {
                if (!id.matches("[A-Za-z0-9-]{1,20}")) issue(row,"프로젝트ID","ERR","영문·숫자·하이픈 1~20자로 입력해 주세요.",problems);
                if (existing.contains(id)) issue(row,"프로젝트ID","ERR","이미 등록된 프로젝트ID입니다. 종료·실주 상태도 포함합니다.",problems);
                if (occurrences.getOrDefault(id,0)>1) issue(row,"프로젝트ID","ERR","파일 안에서 프로젝트ID가 중복됩니다. 관련 행을 모두 수정해 주세요.",problems);
            }
            String type = resolve(row,"계약유형","CTRT_TYPE",codes,problems);
            if (type != null && !Set.of("TK","MO","DP","IN").contains(type)) issue(row,"계약유형","ERR","등록 가능한 계약유형이 아닙니다.",problems);
            String state;
            if (row.cells().get("상태").text().isBlank() && row.cells().get("상태").error()==null) {
                state="ING";
                if (codes.stream().noneMatch(c->c.groupId().equals("PROJ_STAT")&&c.code().equals("ING")&&c.active())) issue(row,"상태","ERR","기본 진행 상태가 사용 중인지 확인해 주세요.",problems);
            } else state=resolve(row,"상태","PROJ_STAT",codes,problems);
            if (state!=null&&!Set.of("ING","PRE").contains(state)) issue(row,"상태","ERR","신규 상태는 진행 또는 수주예정만 가능합니다.",problems);
            LocalDate start=date(row,"시작일",problems), end=date(row,"종료일",problems);
            if(start!=null&&end!=null&&start.isAfter(end)) issue(row,"종료일","ERR","종료일은 시작일 이후여야 합니다.",problems);
            if(end!=null&&end.isBefore(ProjectInputPolicy.today(clock))) state="END";
            boolean internal="IN".equals(type);
            String customer=null, part=null, workplace=null;
            BigDecimal budget=null; String manual="N";
            if (internal) {
                for(String title:List.of("고객사","영업 파트","근무지","예산")) if(!row.cells().get(title).text().isBlank()||row.cells().get(title).error()!=null)
                    issue(row,title,"WARN","내부 프로젝트의 숨김값은 폐기합니다.",problems);
            } else {
                customer=customer(row,customers,problems); part=part(row,parts,problems);
                workplace=text(row,"근무지",200,false,problems);
                budget=amount(row,"예산",false,problems);
                if(!row.cells().get("예산").text().isBlank()) manual="Y";
            }
            BigDecimal estimate=amount(row,"견적 금액",false,problems), contract=amount(row,"계약금액",!internal,problems);
            if(internal&&contract==null&&row.cells().get("계약금액").text().isBlank()) contract=BigDecimal.ZERO;
            if(!internal&&manual.equals("N")) {
                BigDecimal rate=rate(defaults.marginRate());
                if(rate==null) issue(row,"예산","ERR","자동 예산 기준이 없습니다. 예산을 원 정수로 직접 입력해 주세요.",problems);
                else if(contract!=null) budget=ProjectInputPolicy.calculatedAmount(contract.multiply(BigDecimal.ONE.subtract(rate.movePointLeft(2))));
            }
            BigDecimal team=defaultAmount(row,"팀비",defaults.teamExpense(),problems), expense=defaultAmount(row,"프로젝트경비",defaults.projectExpense(),problems);
            String feature=text(row,"특징",500,false,problems);
            projects.add(new ProjectRow(row.number(),id,new Project(name,customer,type,state,start,end,part,workplace,estimate,contract,budget,manual,team,expense,feature)));
            if(problems.stream().anyMatch(i->i.severity().equals("ERR"))) errors++;
            else if(problems.stream().anyMatch(i->i.severity().equals("WARN"))) warnings++; else success++;
            issues.addAll(problems);
        }
        issues.sort(Comparator.comparingInt((Problem p)->p.severity().equals("ERR")?0:1).thenComparingInt(Problem::rowNumber)
            .thenComparingInt(p->HEADERS.indexOf(p.columnName())));
        List<Problem> numbered=new ArrayList<>();
        for(Problem p:issues) numbered.add(new Problem(numbered.size()+1,p.severity(),p.rowNumber(),p.columnName(),p.inputValue(),p.reason(),p.candidates()));
        return new Checked(projects,new Summary(file.rows().size(),success,warnings,errors,file.fileIssues().size(),0),numbered);
    }
    private String resolve(SourceRow row,String title,String group,List<Code> codes,List<Problem> issues) {
        String value=text(row,title,100,true,issues); if(value==null)return null;
        var named=codes.stream().filter(c->c.groupId().equals(group)&&c.active()&&c.name().equals(value)).map(Code::code).distinct().toList();
        if(named.size()==1)return named.get(0);
        if(named.isEmpty()) {
            var mapped=codes.stream().filter(c->c.groupId().equals(group)&&value.equals(c.source())).toList();
            var ids=mapped.stream().map(Code::code).distinct().toList();
            if(ids.size()==1&&mapped.stream().allMatch(Code::active)) {issue(row,title,"WARN",com.sicost.common.validation.InputValidator.codeConversionMessage(value,mapped.get(0).name()),issues);return ids.get(0);}
        }
        issue(row,title,"ERR","’"+value+"’는 등록되지 않은 "+title+"입니다.",issues);return null;
    }
    private String customer(SourceRow row,List<Candidate> customers,List<Problem> issues) {
        String value=text(row,"고객사",50,true,issues);if(value==null)return null;
        boolean business=value.matches("[0-9]{10}|[0-9]{3}-[0-9]{2}-[0-9]{5}");
        String number=value.replace("-","");
        var found=customers.stream().filter(c->business?Objects.equals(c.businessNo(),number):c.name().strip().equals(value)).toList();
        if(found.size()==1)return found.get(0).id();
        String reason=found.size()>1?"활성 고객 "+found.size()+"건이 일치합니다. 후보 상세의 사업자번호를 입력해 주세요.":"활성 고객사 상호 또는 10자리 사업자번호를 입력해 주세요.";
        issue(row,"고객사","ERR",reason,found,issues);return null;
    }
    private String part(SourceRow row,List<Part> parts,List<Problem> issues) {
        String value=text(row,"영업 파트",30,true,issues);if(value==null)return null;
        boolean hq=Set.of("본사","본사(직접 영업)","HQ").contains(value);
        var found=parts.stream().filter(p->hq?p.headquarters():p.name().strip().equals(value)).toList();
        if(found.size()==1)return found.get(0).id();
        issue(row,"영업 파트","ERR",found.size()>1?"영업 파트명이 중복됩니다. 후보 ID/이름을 확인해 주세요.":"활성 영업 파트명 또는 본사(직접 영업)를 입력해 주세요.",
            found.stream().map(p->new Candidate(p.id(),p.name(),null)).toList(),issues);return null;
    }
    private BigDecimal defaultAmount(SourceRow row,String title,String fallback,List<Problem> issues) {
        if(!row.cells().get(title).text().isBlank()||row.cells().get(title).error()!=null)return amount(row,title,false,issues);
        try {if(fallback!=null)return ProjectInputPolicy.amount(fallback,title);}catch(ApiException ignored) { }
        issue(row,title,"ERR","유효한 기본값이 없습니다. 원 정수를 직접 입력해 주세요.",issues);return null;
    }
    private BigDecimal rate(String value) {
        if(value==null)return null;
        try {BigDecimal rate=new BigDecimal(value);return rate.signum()>=0&&rate.compareTo(new BigDecimal("100"))<=0?rate:null;}
        catch(NumberFormatException e){return null;}
    }
    private BigDecimal amount(SourceRow row,String title,boolean required,List<Problem> issues) {
        String value=text(row,title,100,required,issues);if(value==null)return null;
        try{return ProjectInputPolicy.amount(value,title);}catch(ApiException e){issue(row,title,"ERR","금액은 0~999999999999999원 정수로 입력해 주세요.",issues);return null;}
    }
    private LocalDate date(SourceRow row,String title,List<Problem> issues) {
        String value=text(row,title,10,true,issues);if(value==null)return null;
        try{return ProjectInputPolicy.date(value,title);}catch(ApiException e){issue(row,title,"ERR",com.sicost.common.validation.InputValidator.DATE_MESSAGE,issues);return null;}
    }
    private String text(SourceRow row,String title,int max,boolean required,List<Problem> issues) {
        var cell=row.cells().get(title);String value=cell.text().replaceAll("^[\\s\\p{Z}]+|[\\s\\p{Z}]+$","");
        if(cell.error()!=null)issue(row,title,"ERR",cell.error(),issues);
        if(value.isBlank()){if(required)issue(row,title,"ERR","필수 항목을 입력해 주세요.",issues);return null;}
        if(value.codePointCount(0,value.length())>max)issue(row,title,"ERR",max+"자 이하로 입력해 주세요.",issues);
        return value;
    }
    private void issue(SourceRow row,String title,String severity,String reason,List<Problem> issues) {issue(row,title,severity,reason,List.of(),issues);}
    private void issue(SourceRow row,String title,String severity,String reason,List<Candidate> candidates,List<Problem> issues) {
        issues.add(new Problem(0,severity,row.number(),title,excerpt(row.cells().get(title).text(),200),excerpt(reason,300),candidates));
    }
    static Problem problem(Issue issue,List<Candidate> candidates) {return new Problem(issue.sequence(),issue.severity(),issue.rowNumber(),issue.columnName(),issue.inputValue(),issue.reason(),candidates);}
    static String excerpt(String text,int max){return text.codePointCount(0,text.length())<=max?text:text.substring(0,text.offsetByCodePoints(0,max-3))+"...";}
}
