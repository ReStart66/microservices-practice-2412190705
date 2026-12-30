package com.zjgsu.lby.part.repository;

import com.zjgsu.lby.part.model.Part;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PartRepository extends JpaRepository<Part, String> {
    Optional<Part> findByCode(String code);
    Optional<Part> findByIdAndActiveTrue(String id);
    List<Part> findAllByActiveTrueOrderByCreatedAtDesc();
    boolean existsByCode(String code);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from Part p where p.id = :id")
    Optional<Part> findByIdForUpdate(@Param("id") String id);
}
