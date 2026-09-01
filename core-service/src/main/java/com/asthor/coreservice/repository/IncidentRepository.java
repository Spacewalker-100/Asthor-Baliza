package com.asthor.coreservice.repository;

import com.asthor.coreservice.domain.entity.Incident;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface IncidentRepository extends JpaRepository<Incident, Long> {

    List<Incident> findByAssetId(Long assetId);
}
