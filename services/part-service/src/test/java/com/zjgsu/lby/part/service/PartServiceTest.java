package com.zjgsu.lby.part.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.zjgsu.lby.part.dto.PartCreateRequest;
import com.zjgsu.lby.part.dto.ReleaseReservationRequest;
import com.zjgsu.lby.part.dto.ReservationRequest;
import com.zjgsu.lby.part.exception.BusinessRuleException;
import com.zjgsu.lby.part.model.Part;
import com.zjgsu.lby.part.repository.PartRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@Transactional
class PartServiceTest {
    @Autowired PartService parts;
    @Autowired PartRepository partRepository;

    @Test
    void reservesReleasesAndArchivesIdempotently() {
        Part part = parts.create(new PartCreateRequest("P-001", "Oil Filter", 5));
        ReservationRequest request = new ReservationRequest("w1", 2);

        assertEquals(2, parts.reserve(part.getId(), request).getReservedQuantity());
        assertEquals(2, parts.reserve(part.getId(), request).getReservedQuantity());
        assertThrows(BusinessRuleException.class, () -> parts.archive(part.getId()));
        assertThrows(BusinessRuleException.class,
            () -> parts.reserve(part.getId(), new ReservationRequest("w2", 4)));

        parts.release("w1");
        parts.release("w1");
        assertEquals(0, parts.findById(part.getId()).getReservedQuantity());

        parts.archive(part.getId());
        assertEquals(0, parts.findAll().size());
    }

    @Test
    void releasesLegacyReservationWithoutRecord() {
        Part created = parts.create(new PartCreateRequest("P-LEGACY", "Legacy Part", 5));
        Part part = partRepository.findById(created.getId()).orElseThrow();
        part.reserve(2);
        partRepository.save(part);

        ReleaseReservationRequest release = new ReleaseReservationRequest(created.getId(), 2);
        parts.release("legacy-work-order", release);
        parts.release("legacy-work-order", release);

        assertEquals(0, parts.findById(created.getId()).getReservedQuantity());
    }
}