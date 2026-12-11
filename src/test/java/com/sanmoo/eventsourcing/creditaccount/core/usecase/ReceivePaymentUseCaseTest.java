package com.sanmoo.eventsourcing.creditaccount.core.usecase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.sanmoo.eventsourcing.creditaccount.core.port.AppendResult;
import com.sanmoo.eventsourcing.creditaccount.core.port.EventEnvelope;
import com.sanmoo.eventsourcing.creditaccount.core.port.EventStore;
import com.sanmoo.eventsourcing.creditaccount.core.port.IdempotencyRepository;
import com.sanmoo.eventsourcing.creditaccount.core.usecase.dto.ReceivePaymentInput;
import com.sanmoo.eventsourcing.creditaccount.domain.event.CreditAccountOpened;
import com.sanmoo.eventsourcing.creditaccount.domain.event.CreditLimitAssigned;
import com.sanmoo.eventsourcing.creditaccount.domain.event.PurchaseAuthorized;
import com.sanmoo.eventsourcing.creditaccount.domain.event.PurchaseCapturedV2;
import com.sanmoo.eventsourcing.creditaccount.domain.model.AuthorizationId;
import com.sanmoo.eventsourcing.creditaccount.domain.model.CreditAccountId;
import com.sanmoo.eventsourcing.creditaccount.domain.model.Money;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

class ReceivePaymentUseCaseTest {

  private EventStore eventStore;
  private IdempotencyRepository idempotencyRepository;
  private ObjectMapper objectMapper;
  private CreditAccountUseCaseSupport support;
  private ReceivePaymentUseCase useCase;

  @BeforeEach
  void setUp() {
    eventStore = mock(EventStore.class);
    idempotencyRepository = mock(IdempotencyRepository.class);
    objectMapper = new ObjectMapper();
    support = new CreditAccountUseCaseSupport(eventStore, idempotencyRepository, objectMapper);
    useCase = new ReceivePaymentUseCase(support);
  }

  @Test
  void executeReceivesPayment() {
    UUID accountId = UUID.randomUUID();
    UUID authId = UUID.randomUUID();
    CreditAccountId creditAccountId = CreditAccountId.of(accountId);
    AuthorizationId authorizationId = AuthorizationId.of(authId);
    Instant now = Instant.now();

    doNothing().when(idempotencyRepository).lockKey(anyString());
    when(idempotencyRepository.findByKey(anyString())).thenReturn(java.util.Optional.empty());
    when(eventStore.loadEvents(any(), any()))
        .thenReturn(
            List.of(
                new EventEnvelope(
                    UUID.randomUUID(),
                    "CreditAccount",
                    accountId.toString(),
                    1,
                    new CreditAccountOpened(creditAccountId, now),
                    now,
                    Map.of()),
                new EventEnvelope(
                    UUID.randomUUID(),
                    "CreditAccount",
                    accountId.toString(),
                    2,
                    new CreditLimitAssigned(creditAccountId, Money.of("500.00"), now),
                    now,
                    Map.of()),
                new EventEnvelope(
                    UUID.randomUUID(),
                    "CreditAccount",
                    accountId.toString(),
                    3,
                    new PurchaseAuthorized(
                        creditAccountId, authorizationId, Money.of("100.00"), "Store", now),
                    now,
                    Map.of()),
                new EventEnvelope(
                    UUID.randomUUID(),
                    "CreditAccount",
                    accountId.toString(),
                    4,
                    new PurchaseCapturedV2(
                        creditAccountId, authorizationId, Money.of("100.00"), now),
                    now,
                    Map.of())));
    when(eventStore.appendEvents(any(), any(), anyLong(), anyList(), anyMap()))
        .thenReturn(new AppendResult(5L));

    var input = new ReceivePaymentInput("key-1", creditAccountId, Money.of("50.00"));
    var output = useCase.execute(input);

    assertThat(output.account().outstandingBalance()).isEqualTo("50.00");
    assertThat(output.replayed()).isFalse();
  }
}
