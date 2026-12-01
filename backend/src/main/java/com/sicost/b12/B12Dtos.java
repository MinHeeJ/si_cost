package com.sicost.b12;

import com.sicost.b9.B9Dtos.Problem;
import com.sicost.b9.B9Dtos.Summary;
import com.sicost.bills.BillDtos.Editable;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

/** B12 청구·입금 엑셀 일괄 등록. 업로드 기록·문제·결과 형식은 B9(TB_SY_UPLD/TB_SY_UPLD_ERR) 것을 그대로 쓴다. */
public final class B12Dtos {
    private B12Dtos() {}
    public record ProjectRef(String id, String name, String customerId, String customerName,
                             String contractType, String status, LocalDate endDate) {}
    public record ClientRef(String id, String name, String businessNo, String type, boolean active) {}
    /** 입금만 추가하는 행이 가리키는 기존 청구. received = 취소되지 않은 입금 합계. */
    public record BillRef(String id, String projectId, String month, LocalDate billingDate,
                          BigDecimal total, boolean cancelled, BigDecimal received) {}
    /** 취소되지 않은 기존 청구의 프로젝트·청구월(YYYYMM). */
    public record ExistingBill(String projectId, String month) {}
    /** 새 청구 한 건(+같은 행의 입금). month는 YYYY-MM. */
    public record BillRow(int rowNumber, String projectId, String projectName, String month, Editable fields,
                          BigDecimal vat, BigDecimal total, LocalDate receiptDate, BigDecimal receiptAmount) {}
    /** 기존 청구에 입금만 추가. */
    public record ReceiptRow(int rowNumber, String billId, LocalDate date, BigDecimal amount) {}
    /** keys: 반영 때 잠글 집합(프로젝트·청구월·청구·운영시작월). */
    public record Checked(List<BillRow> bills, List<ReceiptRow> receipts, Summary summary, List<Problem> issues, Set<String> keys) {}
}
