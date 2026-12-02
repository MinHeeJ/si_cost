package com.sicost.developers;

import java.time.LocalDate;
import java.util.List;
import org.apache.ibatis.annotations.*;

@Mapper
public interface DeveloperExperienceMapper {
    record Actual(String projectId, String projectName, LocalDate startDate, LocalDate endDate) {}
    record External(String projectName, LocalDate startDate, LocalDate endDate, String role, String note) {}

    @Select("SELECT dev_id FROM tb_hr_dev WHERE dev_id=#{id} FOR UPDATE")
    String lockDeveloper(String id);

    @Select("""
        SELECT a.proj_id AS "projectId", p.proj_nm AS "projectName",
            MIN(a.input_bgn_dt) AS "startDate", MAX(a.input_end_dt) AS "endDate"
        FROM tb_pj_asgn a JOIN tb_pj_proj p ON p.proj_id=a.proj_id
        WHERE a.dev_id=#{id} AND a.asgn_stat_cd='ACT' AND a.input_bgn_dt <= (CURRENT_TIMESTAMP AT TIME ZONE 'Asia/Seoul')::date
        GROUP BY a.proj_id,p.proj_nm ORDER BY MIN(a.input_bgn_dt) DESC,a.proj_id
        """)
    List<Actual> actual(String id);

    @Select("""
        SELECT proj_nm AS "projectName", bgn_dt AS "startDate", end_dt AS "endDate", role_nm AS role, memo_cn AS note
        FROM tb_hr_dev_experience WHERE dev_id=#{id} ORDER BY sort_ord
        """)
    List<External> external(String id);

    @Delete("DELETE FROM tb_hr_dev_experience WHERE dev_id=#{id}")
    int deleteExternal(String id);

    @Insert("""
        INSERT INTO tb_hr_dev_experience(dev_id,sort_ord,proj_nm,bgn_dt,end_dt,role_nm,memo_cn)
        VALUES(#{id},#{order},#{row.projectName},#{row.startDate},#{row.endDate},#{row.role},#{row.note})
        """)
    int insertExternal(@Param("id") String id,@Param("order") int order,@Param("row") External row);
}
