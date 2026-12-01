package com.sicost.b13;

import com.sicost.b7.B7Dtos.Issue;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import static com.sicost.b13.B13Dtos.*;

@Mapper
public interface B13Mapper {
    List<Card> cards();
    Upload upload(long uploadId);
    Upload lockUpload(long uploadId);
    int insertUpload(Draft draft);
    int replaceSummary(UploadWrite write);
    int deleteIssues(long uploadId);
    int insertIssue(IssueWrite write);
    List<Issue> issues(long uploadId);
    List<Metadata> metadata(long uploadId);
    int markApplied(UploadWrite write);
}
