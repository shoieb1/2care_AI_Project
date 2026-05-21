package com.twocare.repository;

import com.twocare.model.entity.PatientEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface PatientRepository extends JpaRepository<PatientEntity, String> {

    Optional<PatientEntity> findByPhone(String phone);

    boolean existsByPhone(String phone);
}
