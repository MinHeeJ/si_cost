package com.sicost.automationrunsops;

import com.sicost.cashflowops.CashFlowService;
import com.sicost.common.api.ApiException;
import com.sicost.common.notifications.*;
import com.sicost.shared.SharedQueriesMapper;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
import java.util.function.Supplier;
import org.junit.jupiter.api.*;
import org.mockito.ArgumentCaptor;
import static com.sicost.automationrunsops.DailyAutomationDtos.*;
import static com.sicost.common.notifications.NotificationPublicationMapper.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

/** 2026-11-27 회의 2번: 재무(FIN) 대상 세금계산서 미발행 / 입금 미확인 시스템 알림. */
class BillFinanceNoticeTest {
    final LocalDate today=LocalDate.of(2026,12,6);
    DailyAutomationMapper mapper;DailyAutomationRepository repository;NotificationPublisher publisher;NotificationPublicationMapper recipients;
    DailyAutomationNotifications notifications;
    List<NotificationRecipients.Role> roles=List.of(new NotificationRecipients.Role("fin","재무","fin@example.test","FIN"),
        new NotificationRecipients.Role("pm","피엠","pm@example.test","PM"),new NotificationRecipients.Role("exec","임원",null,"EXEC"));
    @SuppressWarnings("unchecked")
    @BeforeEach void setup() {
        mapper=mock(DailyAutomationMapper.class);repository=mock(DailyAutomationRepository.class);publisher=mock(NotificationPublisher.class);recipients=mock(NotificationPublicationMapper.class);
        when(repository.item(anyCollection(),any())).thenAnswer(call->((Supplier<Object>)call.getArgument(1)).get());
        when(recipients.eligibleRoles()).thenReturn(roles);
        notifications=new DailyAutomationNotifications(mapper,repository,publisher,recipients,mock(CashFlowService.class),mock(SharedQueriesMapper.class));
    }
    @SuppressWarnings("unchecked")
    List<NotificationRecipients.Recipient> published(ArgumentCaptor<Event> event) {
        ArgumentCaptor<List<NotificationRecipients.Recipient>> people=ArgumentCaptor.forClass(List.class);
        verify(publisher).publish(event.capture(),people.capture());return people.getValue();
    }
    @Test void invoiceMissingNotifiesFinanceOnlyUnderTheBillLockWithStableKeyAndLink() {
        when(mapper.invoiceMissing("B-202612-001",today)).thenReturn(new BillNotice("B-202612-001","차세대 시스템 구축",LocalDate.of(2026,12,5),LocalDate.of(2027,1,25),new BigDecimal("12500000")));
        notifications.invoiceMissing("B-202612-001",today);
        verify(repository).item(eq(List.of("BILL:B-202612-001")),any());
        var event=ArgumentCaptor.forClass(Event.class);var people=published(event);
        assertThat(people).extracting(NotificationRecipients.Recipient::userId).containsExactly("fin");
        assertThat(event.getValue().key()).isEqualTo("INVC:B-202612-001:2026-12-05");
        assertThat(event.getValue().type()).isEqualTo("INVC_MISS");
        assertThat(event.getValue().content()).isEqualTo("세금계산서 미발행: 차세대 시스템 구축 · B-202612-001 · 청구일 2026-12-05 · 공급가 12,500,000원");
        assertThat(event.getValue().link()).isEqualTo(new Link("UI-13","B-202612-001"));assertThat(event.getValue().dunning()).isNull();
    }
    @Test void receiptMissingShowsUnpaidAmountAndDueDate() {
        when(mapper.receiptMissing("B-202611-003",today)).thenReturn(new BillNotice("B-202611-003","운영 유지보수",LocalDate.of(2026,11,30),LocalDate.of(2026,12,5),new BigDecimal("3300000")));
        notifications.receiptMissing("B-202611-003",today);
        var event=ArgumentCaptor.forClass(Event.class);published(event);
        assertThat(event.getValue().key()).isEqualTo("RCPT:B-202611-003:2026-12-05");assertThat(event.getValue().type()).isEqualTo("RCPT_MISS");
        assertThat(event.getValue().content()).isEqualTo("입금 미확인: 운영 유지보수 · B-202611-003 · 입금 예정일 2026-12-05 · 미수 3,300,000원");
    }
    @Test void billChangedBeforeTheLockSendsNothing() {
        notifications.invoiceMissing("B-202612-001",today);notifications.receiptMissing("B-202612-001",today);
        verifyNoInteractions(publisher);
    }
    @Test void missingFinanceUserIsAnExplicitRecipientFailure() {
        when(recipients.eligibleRoles()).thenReturn(List.of(new NotificationRecipients.Role("pm","피엠",null,"PM")));
        when(mapper.invoiceMissing("B-202612-001",today)).thenReturn(new BillNotice("B-202612-001","P",LocalDate.of(2026,12,5),LocalDate.of(2027,1,25),BigDecimal.ONE));
        assertThatThrownBy(()->notifications.invoiceMissing("B-202612-001",today)).isInstanceOfSatisfying(ApiException.class,e->assertThat(e.code()).isEqualTo("RECIPIENT_UNASSIGNED"));
        verifyNoInteractions(publisher);
    }
    @Test void longProjectNamesAreShortenedToFitTheNotificationText() {
        when(mapper.invoiceMissing("B-1",today)).thenReturn(new BillNotice("B-1","가".repeat(200),LocalDate.of(2026,12,5),LocalDate.of(2027,1,25),BigDecimal.ONE));
        notifications.invoiceMissing("B-1",today);
        var event=ArgumentCaptor.forClass(Event.class);published(event);
        assertThat(event.getValue().content()).contains("가".repeat(59)+"…").doesNotContain("가".repeat(60));
        assertThat(event.getValue().content().length()).isLessThanOrEqualTo(300);
    }
    @Test void keysComeFromTheMapper() {
        when(mapper.invoiceMissingIds(today)).thenReturn(List.of("B-1"));when(mapper.receiptMissingIds(today)).thenReturn(List.of("B-2"));
        assertThat(notifications.invoiceMissingKeys(today)).containsExactly("B-1");assertThat(notifications.receiptMissingKeys(today)).containsExactly("B-2");
    }
}
