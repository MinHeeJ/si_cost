package com.sicost.common.assignments;

import com.sicost.projectsops.ProjectStatusDtos.ValueHistory;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import static com.sicost.common.assignments.AssignmentMonthlyService.*;

@Mapper
public interface AssignmentMonthlyMapper {
    Source source(String id);
    List<ValueHistory> histories(String id);
    List<StoredMonth> months(String id);
    String billingMethod(String projectId);
    List<String> holidays(@Param("from") String from,@Param("to") String to);
    List<String> activeAssignments(String projectId);
    List<BillingProject> workingDayProjects();
    boolean contractOverrun(@Param("projectId") String projectId,@Param("month") String month);
    String cashBase();
    String closeStatus(String month);
    void lockClose();
    @org.apache.ibatis.annotations.Select("SELECT pg_advisory_xact_lock(hashtextextended('billing-calendar', 0))::text")
    String lockBillingCalendar();
    int deleteMonth(@Param("id") String id,@Param("month") String month);
    int saveMonth(MonthWrite write);
    int project(Projection write);
}
