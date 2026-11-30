package com.sicost.apiops;

import java.util.List;
import org.apache.ibatis.cursor.Cursor;
import org.springframework.stereotype.Repository;
import static com.sicost.apiops.PayrollDtos.*;

@Repository
public class PayrollRepository {
    private final PayrollMapper mapper;
    public PayrollRepository(PayrollMapper mapper) { this.mapper = mapper; }
    public List<Row> rows(Query query) { return mapper.rows(query); }
    public Cursor<Row> exportRows(Query query) { return mapper.exportRows(query); }
    public long count(Query query) { return mapper.count(query); }
    public String snapshot(String databaseMonth) { return mapper.snapshot(databaseMonth); }
}
