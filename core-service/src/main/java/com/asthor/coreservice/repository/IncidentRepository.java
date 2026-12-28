package com.asthor.coreservice.repository;

import com.asthor.coreservice.domain.entity.Incident;
import com.asthor.coreservice.domain.enums.IncidentStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;

@Repository
public interface IncidentRepository extends JpaRepository<Incident, Long>, JpaSpecificationExecutor<Incident> {

    List<Incident> findByAssetId(Long assetId);

    boolean existsByAssetIdAndStatusIn(Long assetId, Collection<IncidentStatus> statuses);
}
