package com.zjgsu.lby.part.service;

import com.zjgsu.lby.part.dto.PartCreateRequest;
import com.zjgsu.lby.part.dto.ReleaseReservationRequest;
import com.zjgsu.lby.part.dto.ReservationRequest;
import com.zjgsu.lby.part.exception.BusinessRuleException;
import com.zjgsu.lby.part.exception.ResourceNotFoundException;
import com.zjgsu.lby.part.model.Part;
import com.zjgsu.lby.part.model.PartReservation;
import com.zjgsu.lby.part.repository.PartRepository;
import com.zjgsu.lby.part.repository.PartReservationRepository;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PartService {
    private final PartRepository parts;
    private final PartReservationRepository reservations;

    public PartService(PartRepository parts, PartReservationRepository reservations) {
        this.parts = parts;
        this.reservations = reservations;
    }

    @Transactional
    public Part create(PartCreateRequest request) {
        String code = request.code().trim().toUpperCase(Locale.ROOT);
        if (parts.existsByCode(code)) {
            throw new BusinessRuleException("配件编码已存在: " + code);
        }
        return parts.save(new Part(UUID.randomUUID().toString(), code,
            request.name().trim(), request.stockQuantity()));
    }

    @Transactional(readOnly = true)
    public List<Part> findAll() {
        return parts.findAllByActiveTrueOrderByCreatedAtDesc();
    }

    @Transactional(readOnly = true)
    public Part findById(String id) {
        return parts.findByIdAndActiveTrue(id)
            .orElseThrow(() -> new ResourceNotFoundException("配件不存在: " + id));
    }

    @Transactional
    public Part reserve(String partId, ReservationRequest request) {
        String workOrderId = request.workOrderId().trim();
        var existing = reservations.findById(workOrderId);
        if (existing.isPresent()) {
            PartReservation reservation = existing.get();
            if (reservation.getPartId().equals(partId)
                    && reservation.getQuantity() == request.quantity()
                    && reservation.getStatus() == PartReservation.Status.ACTIVE) {
                return findById(partId);
            }
            throw new BusinessRuleException("该工单的配件预留记录已存在且参数不一致");
        }

        Part part = findByIdForUpdate(partId);
        try {
            part.reserve(request.quantity());
        } catch (IllegalStateException exception) {
            throw new BusinessRuleException(exception.getMessage());
        }
        Part saved = parts.save(part);
        reservations.save(new PartReservation(workOrderId, partId, request.quantity()));
        return saved;
    }

    @Transactional
    public void release(String workOrderId) {
        PartReservation reservation = reservations.findById(workOrderId)
            .orElseThrow(() -> new ResourceNotFoundException("配件预留记录不存在: " + workOrderId));
        release(reservation);
    }

    @Transactional
    public void release(String workOrderId, ReleaseReservationRequest request) {
        var existing = reservations.findById(workOrderId);
        if (existing.isPresent()) {
            PartReservation reservation = existing.get();
            if (!reservation.getPartId().equals(request.partId())
                    || reservation.getQuantity() != request.quantity()) {
                throw new BusinessRuleException("释放参数与预留记录不一致");
            }
            release(reservation);
            return;
        }

        Part part = findByIdForUpdate(request.partId());
        try {
            part.release(request.quantity());
        } catch (IllegalStateException exception) {
            throw new BusinessRuleException(exception.getMessage());
        }
        parts.save(part);
        PartReservation legacy = new PartReservation(
            workOrderId, request.partId(), request.quantity());
        legacy.release();
        reservations.save(legacy);
    }

    private Part findByIdForUpdate(String id) {
        return parts.findByIdForUpdate(id)
            .filter(Part::isActive)
            .orElseThrow(() -> new ResourceNotFoundException("配件不存在: " + id));
    }

    private void release(PartReservation reservation) {
        if (reservation.getStatus() == PartReservation.Status.RELEASED) {
            return;
        }
        Part part = findByIdForUpdate(reservation.getPartId());
        try {
            part.release(reservation.getQuantity());
        } catch (IllegalStateException exception) {
            throw new BusinessRuleException(exception.getMessage());
        }
        parts.save(part);
        reservation.release();
        reservations.save(reservation);
    }

    @Transactional
    public void archive(String id) {
        Part part = findByIdForUpdate(id);
        if (part.getReservedQuantity() > 0) {
            throw new BusinessRuleException("配件仍有库存预留，不能删除");
        }
        part.archive();
        parts.save(part);
    }
}
