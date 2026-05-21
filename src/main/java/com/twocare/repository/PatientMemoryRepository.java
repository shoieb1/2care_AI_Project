package com.twocare.repository;

import com.twocare.model.entity.PatientMemoryEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface PatientMemoryRepository extends JpaRepository<PatientMemoryEntity, String> {
}
