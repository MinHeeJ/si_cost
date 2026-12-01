package com.sicost.b13;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.sicost.b7.B7Dtos.Issue;
import com.sicost.b7.B7Dtos.IssuesPage;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/** B13 법인카드 대금 엑셀 일괄 업로드(UI-10). 검사·결과 형식은 B2와 같고 요약 칸만 카드 기준이다. */
public final class B13Dtos {
    private B13Dtos() {}
    /** cardCount: 파일로 바뀔 카드 수, untouchedCount: 파일에 없어 그대로 두는 사용 중 카드 수. */
    public record Summary(int totalRows, int successRows, int warningRows, int errorRows, int cardCount, int untouchedCount) {}
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record Result(String uploadId, String formType, String screenId, String month, String status, Summary summary,
        boolean canApply, String expectedRevision, boolean changed, String appliedAt, IssuesPage issues) {}
    public record Request(String month, String uploadId, String expectedRevision) {}
    /** 카드 한 줄. null인 선택 칸(관리자·기준액·추가금액)은 지금 값을 그대로 둔다. */
    public record CardRow(int rowNumber, String cardId, String manager, BigDecimal baseAmount, BigDecimal addAmount, BigDecimal payAmount) {}
    public record Card(String cardId, String name, String last4, String useYn, String manager) {}
    public record Checked(List<CardRow> rows, Summary summary, List<Issue> issues) {}
    public record Upload(long uploadId, String formType, String screenId, String filename, long size, String month,
        String actor, String status, int totalRows, int successRows, int warningRows, int errorRows, LocalDateTime appliedAt) {}
    public record Metadata(String item, String value) {}
    public record UploadWrite(long uploadId, String filename, long size, String month, Summary summary, String actor, LocalDateTime now) {}
    public static final class Draft {
        private Long uploadId;
        private final UploadWrite write;
        public Draft(UploadWrite write) { this.write = write; }
        public Long getUploadId() { return uploadId; }
        public void setUploadId(Long value) { uploadId = value; }
        public UploadWrite getWrite() { return write; }
    }
    public record IssueWrite(long uploadId, Issue issue, String actor, LocalDateTime now) {}
}
