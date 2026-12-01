package com.sicost.b12;

import com.sicost.b7.B7Dtos.Issue;
import com.sicost.b9.B9Dtos.IssueWrite;
import com.sicost.b9.B9Dtos.Receipt;
import com.sicost.b9.B9Dtos.Upload;
import com.sicost.b9.B9Dtos.UploadDraft;
import com.sicost.b9.B9Dtos.UploadWrite;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import static com.sicost.b12.B12Dtos.*;

@Mapper
public interface B12Mapper {
    List<ProjectRef> projects();
    List<ClientRef> clients();
    BillRef bill(@Param("id") String id);
    List<ExistingBill> activeBills();
    int insertUpload(UploadDraft draft);
    int replaceSummary(UploadWrite write);
    int deleteIssues(@Param("uploadId") long uploadId);
    int insertIssue(IssueWrite write);
    List<Issue> issues(@Param("uploadId") long uploadId);
    Upload upload(@Param("uploadId") long uploadId);
    Upload lockUpload(@Param("uploadId") long uploadId);
    String context(@Param("uploadId") long uploadId);
    List<Receipt> results(@Param("uploadId") String uploadId, @Param("reasonPrefix") String reasonPrefix);
    int markApplied(@Param("uploadId") long uploadId, @Param("actor") String actor, @Param("now") LocalDateTime now);
}
