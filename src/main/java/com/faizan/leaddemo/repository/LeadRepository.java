package com.faizan.leaddemo.repository;

import com.faizan.leaddemo.model.Lead;
import com.faizan.leaddemo.model.LeadStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

public interface LeadRepository extends JpaRepository<Lead, Long> {

    List<Lead> findByStatusOrderByCreatedAtDesc(LeadStatus status);

    List<Lead> findAllByOrderByCreatedAtDesc();

    long countByStatus(LeadStatus status);

    long countByCreatedAtBetween(LocalDateTime from, LocalDateTime to);

    List<Lead> findByFollowUpAtLessThanEqualAndStatusNotInOrderByFollowUpAtAsc(
            LocalDateTime now, Collection<LeadStatus> excludedStatuses);
}
