package com.zjgsu.lby.workorder.compensation;

import java.time.Instant;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ReservationCompensationTaskRepository
        extends JpaRepository<ReservationCompensationTask, String> {
    List<ReservationCompensationTask>
    findTop20ByStatusAndNextAttemptAtBeforeOrderByCreatedAtAsc(
        CompensationTaskStatus status, Instant now);
}
