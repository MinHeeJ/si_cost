package com.sicost.apiops;

import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.cursor.Cursor;
import static com.sicost.apiops.PayrollDtos.*;

@Mapper
public interface PayrollMapper {
    List<Row> rows(Query query);
    Cursor<Row> exportRows(Query query);
    long count(Query query);
    String snapshot(String month);
}
