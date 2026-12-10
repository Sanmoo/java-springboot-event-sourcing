package com.sanmoo.eventsourcing.creditaccount.core.projection;

import com.sanmoo.eventsourcing.creditaccount.core.port.model.CreditAccountSummary;
import com.sanmoo.eventsourcing.creditaccount.core.port.model.OutboxEvent;
import com.sanmoo.eventsourcing.creditaccount.domain.event.*;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
public class CreditAccountSummaryProjector {

  public CreditAccountSummary apply(OutboxEvent event, CreditAccountSummary base) {
    return apply(base, event.event(), event.eventId());
  }

  public CreditAccountSummary emptySummary(OutboxEvent event) {
    UUID id = UUID.fromString(event.aggregateId());
    return new CreditAccountSummary(
        id, false, "ACTIVE", null, "0.00", "0.00", "0.00", List.of(), 0L, null, event.occurredAt());
  }

  private CreditAccountSummary applyCaptured(
      CreditAccountSummary s,
      com.sanmoo.eventsourcing.creditaccount.domain.model.AuthorizationId authorizationId,
      BigDecimal capturedAmount,
      java.time.Instant occurredAt,
      UUID lastEventId) {
    List<CreditAccountSummary.AuthorizationSummary> updated =
        s.authorizations().stream()
            .map(a ->
                a.authorizationId().equals(authorizationId.value())
                    ? new CreditAccountSummary.AuthorizationSummary(
                        a.authorizationId(), a.amount(), "CAPTURED", a.merchantName())
                    : a)
            .toList();
    BigDecimal authorizedAmount = new BigDecimal(s.authorizedAmount());
    BigDecimal authorizationAmount =
        s.authorizations().stream()
            .filter(a -> a.authorizationId().equals(authorizationId.value()))
            .map(a -> new BigDecimal(a.amount()))
            .findFirst()
            .orElse(capturedAmount);
    BigDecimal releasedAmount = authorizationAmount.subtract(capturedAmount);
    BigDecimal outstanding = new BigDecimal(s.outstandingBalance()).add(capturedAmount);
    BigDecimal newAuthorized = authorizedAmount.subtract(authorizationAmount);
    BigDecimal available = new BigDecimal(s.availableLimit()).add(releasedAmount);
    return new CreditAccountSummary(
        s.creditAccountId(),
        s.opened(),
        s.status(),
        s.creditLimit(),
        outstanding.toPlainString(),
        newAuthorized.toPlainString(),
        available.toPlainString(),
        updated,
        s.projectedVersion() + 1,
        lastEventId,
        occurredAt);
  }

  private CreditAccountSummary apply(
      CreditAccountSummary s, CreditAccountEvent event, UUID lastEventId) {
    if (event instanceof CreditAccountOpened opened) {
      return new CreditAccountSummary(
          s.creditAccountId(),
          true,
          "ACTIVE",
          null,
          "0.00",
          "0.00",
          "0.00",
          List.of(),
          s.projectedVersion() + 1,
          lastEventId,
          opened.occurredAt());
    }
    if (event instanceof CreditAccountBlocked blocked) {
      return new CreditAccountSummary(
          s.creditAccountId(),
          s.opened(),
          "BLOCKED",
          s.creditLimit(),
          s.outstandingBalance(),
          s.authorizedAmount(),
          s.availableLimit(),
          s.authorizations(),
          s.projectedVersion() + 1,
          lastEventId,
          blocked.occurredAt());
    }
    if (event instanceof CreditAccountUnblocked unblocked) {
      return new CreditAccountSummary(
          s.creditAccountId(),
          s.opened(),
          "ACTIVE",
          s.creditLimit(),
          s.outstandingBalance(),
          s.authorizedAmount(),
          s.availableLimit(),
          s.authorizations(),
          s.projectedVersion() + 1,
          lastEventId,
          unblocked.occurredAt());
    }
    if (event instanceof CreditLimitAssigned assigned) {
      BigDecimal limit = assigned.limit().amount();
      BigDecimal outstanding = new BigDecimal(s.outstandingBalance());
      BigDecimal authorized = new BigDecimal(s.authorizedAmount());
      return new CreditAccountSummary(
          s.creditAccountId(),
          s.opened(),
          s.status(),
          assigned.limit().amount().toPlainString(),
          s.outstandingBalance(),
          s.authorizedAmount(),
          limit.subtract(outstanding).subtract(authorized).toPlainString(),
          s.authorizations(),
          s.projectedVersion() + 1,
          lastEventId,
          assigned.occurredAt());
    }
    if (event instanceof CreditLimitChanged changed) {
      BigDecimal newLimit = changed.newLimit().amount();
      BigDecimal outstanding = new BigDecimal(s.outstandingBalance());
      BigDecimal authorized = new BigDecimal(s.authorizedAmount());
      String newAvailable = newLimit.subtract(outstanding).subtract(authorized).toPlainString();
      return new CreditAccountSummary(
          s.creditAccountId(),
          s.opened(),
          s.status(),
          changed.newLimit().amount().toPlainString(),
          s.outstandingBalance(),
          s.authorizedAmount(),
          newAvailable,
          s.authorizations(),
          s.projectedVersion() + 1,
          lastEventId,
          changed.occurredAt());
    }
    if (event instanceof PurchaseAuthorized auth) {
      return applyAuthorized(s, auth, lastEventId);
    }
    if (event instanceof PurchaseCapturedV1 captured) {
      BigDecimal amount =
          new BigDecimal(
              s.authorizations().stream()
                  .filter(a -> a.authorizationId().equals(captured.authorizationId().value()))
                  .findFirst()
                  .orElseThrow()
                  .amount());
      return applyCaptured(
          s, captured.authorizationId(), amount, captured.occurredAt(), lastEventId);
    }
    if (event instanceof PurchaseCapturedV2 captured) {
      return applyCaptured(
          s,
          captured.authorizationId(),
          captured.amount().amount(),
          captured.occurredAt(),
          lastEventId);
    }
    if (event instanceof PurchaseAuthorizationReleased released) {
      return applyReleased(s, released, lastEventId);
    }
    if (event instanceof PaymentReceived payment) {
      return applyPayment(s, payment, lastEventId);
    }
    return s;
  }

  private CreditAccountSummary applyAuthorized(
      CreditAccountSummary s, PurchaseAuthorized auth, UUID lastEventId) {
    BigDecimal amount = auth.amount().amount();
    BigDecimal newAuthorized = new BigDecimal(s.authorizedAmount()).add(amount);
    BigDecimal newAvailable = new BigDecimal(s.availableLimit()).subtract(amount);
    List<CreditAccountSummary.AuthorizationSummary> auths = new ArrayList<>(s.authorizations());
    auths.add(
        new CreditAccountSummary.AuthorizationSummary(
            auth.authorizationId().value(),
            auth.amount().amount().toPlainString(),
            "OPEN",
            auth.merchantName()));
    return new CreditAccountSummary(
        s.creditAccountId(),
        s.opened(),
        s.status(),
        s.creditLimit(),
        s.outstandingBalance(),
        newAuthorized.toPlainString(),
        newAvailable.toPlainString(),
        auths,
        s.projectedVersion() + 1,
        lastEventId,
        auth.occurredAt());
  }

  private CreditAccountSummary applyReleased(
      CreditAccountSummary s, PurchaseAuthorizationReleased released, UUID lastEventId) {
    List<CreditAccountSummary.AuthorizationSummary> updated =
        s.authorizations().stream()
            .map(a ->
                a.authorizationId().equals(released.authorizationId().value())
                    ? new CreditAccountSummary.AuthorizationSummary(
                        a.authorizationId(), a.amount(), "RELEASED", a.merchantName())
                    : a)
            .toList();
    BigDecimal releasedAmount = released.amount().amount();
    BigDecimal newAuthorized = new BigDecimal(s.authorizedAmount()).subtract(releasedAmount);
    BigDecimal newAvailable = new BigDecimal(s.availableLimit()).add(releasedAmount);
    return new CreditAccountSummary(
        s.creditAccountId(),
        s.opened(),
        s.status(),
        s.creditLimit(),
        s.outstandingBalance(),
        newAuthorized.toPlainString(),
        newAvailable.toPlainString(),
        updated,
        s.projectedVersion() + 1,
        lastEventId,
        released.occurredAt());
  }

  private CreditAccountSummary applyPayment(
      CreditAccountSummary s, PaymentReceived payment, UUID lastEventId) {
    BigDecimal newOutstanding =
        new BigDecimal(s.outstandingBalance()).subtract(payment.amount().amount());
    BigDecimal limit = s.creditLimit() != null ? new BigDecimal(s.creditLimit()) : BigDecimal.ZERO;
    BigDecimal newAvailable =
        limit.subtract(newOutstanding).subtract(new BigDecimal(s.authorizedAmount()));
    return new CreditAccountSummary(
        s.creditAccountId(),
        s.opened(),
        s.status(),
        s.creditLimit(),
        newOutstanding.toPlainString(),
        s.authorizedAmount(),
        newAvailable.toPlainString(),
        s.authorizations(),
        s.projectedVersion() + 1,
        lastEventId,
        payment.occurredAt());
  }
}
