package com.zjgsu.lby.workorder.compensation;

import com.zjgsu.lby.workorder.client.PartClient;
import com.zjgsu.lby.workorder.config.WorkOrderSettings;
import com.zjgsu.lby.workorder.dto.ReleaseReservationRequest;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ReservationCompensationService {
    private static final Logger log = LoggerFactory.getLogger(ReservationCompensationService.class);
    private final ReservationCompensationTaskRepository tasks;
    private final PartClient partClient;
    private final WorkOrderSettings settings;
    private final Clock clock = Clock.systemUTC();

    public ReservationCompensationService(ReservationCompensationTaskRepository tasks,
                                          PartClient partClient, WorkOrderSettings settings) {
        this.tasks = tasks;
        this.partClient = partClient;
        this.settings = settings;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordFailure(String workOrderId, String partId, int quantity, Throwable failure) {
        Instant now = clock.instant();
        tasks.save(new ReservationCompensationTask(
            workOrderId, partId, quantity, now, errorMessage(failure)));
        log.error("RESERVATION_COMPENSATION_RECORDED workOrderId={} partId={} quantity={}",
            workOrderId, partId, quantity, failure);
    }

    @Scheduled(fixedDelayString = "${maintenance.work-order.compensation-retry-interval-ms:30000}")
    @Transactional
    public void retryPending() {
        if (!settings.compensationEnabled() || !settings.compensationRetryEnabled()) {
            return;
        }
        Instant now = clock.instant();
        List<ReservationCompensationTask> pending =
            tasks.findTop20ByStatusAndNextAttemptAtBeforeOrderByCreatedAtAsc(
                CompensationTaskStatus.PENDING, now);
        for (ReservationCompensationTask task : pending) {
            try {
                partClient.release(task.getWorkOrderId(),
                    new ReleaseReservationRequest(task.getPartId(), task.getQuantity()));
                task.markSucceeded(now);
                log.info("RESERVATION_COMPENSATION_SUCCEEDED taskId={} workOrderId={} attempts={}",
                    task.getId(), task.getWorkOrderId(), task.getAttempts());
            } catch (RuntimeException exception) {
                Instant nextAttempt = now.plus(Duration.ofSeconds(
                    Math.min(300L, 30L * (task.getAttempts() + 1L))));
                task.markRetry(now, nextAttempt, errorMessage(exception),
                    settings.compensationMaxAttempts());
                log.warn("RESERVATION_COMPENSATION_RETRY_FAILED taskId={} workOrderId={} attempts={} status={}",
                    task.getId(), task.getWorkOrderId(), task.getAttempts(), task.getStatus(), exception);
            }
        }
        tasks.saveAll(pending);
    }

    private String errorMessage(Throwable failure) {
        String message = failure.getMessage();
        return message == null || message.isBlank()
            ? failure.getClass().getSimpleName()
            : message.substring(0, Math.min(message.length(), 2000));
    }
}
