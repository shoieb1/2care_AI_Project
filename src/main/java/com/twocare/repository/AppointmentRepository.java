package com.twocare.repository;

import com.twocare.model.entity.AppointmentEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

@Repository
public interface AppointmentRepository extends JpaRepository<AppointmentEntity, String> {

    List<AppointmentEntity> findByPatientPhoneOrderByAppointmentDateAscAppointmentTimeAsc(String patientPhone);

    List<AppointmentEntity> findByPatientPhoneAndStatusOrderByAppointmentDateAscAppointmentTimeAsc(
            String patientPhone, String status);

    @Query("SELECT a FROM AppointmentEntity a WHERE a.doctorName = :doctorName " +
           "AND a.appointmentDate = :date AND a.appointmentTime = :time " +
           "AND a.status != 'cancelled'")
    List<AppointmentEntity> findConflicts(
            @Param("doctorName") String doctorName,
            @Param("date") LocalDate date,
            @Param("time") LocalTime time);

    @Query("SELECT a FROM AppointmentEntity a WHERE a.doctorName = :doctorName " +
           "AND a.appointmentDate = :date AND a.appointmentTime = :time " +
           "AND a.status != 'cancelled' AND a.id != :excludeId")
    List<AppointmentEntity> findConflictsExcluding(
            @Param("doctorName") String doctorName,
            @Param("date") LocalDate date,
            @Param("time") LocalTime time,
            @Param("excludeId") String excludeId);

    @Query("SELECT a FROM AppointmentEntity a WHERE " +
           "(a.appointmentDate > :today OR (a.appointmentDate = :today AND a.appointmentTime > :now)) " +
           "AND a.status NOT IN ('cancelled', 'completed') " +
           "ORDER BY a.appointmentDate ASC, a.appointmentTime ASC")
    List<AppointmentEntity> findUpcoming(
            @Param("today") LocalDate today,
            @Param("now") LocalTime now);

    @Query("SELECT a FROM AppointmentEntity a WHERE a.patientPhone = :phone " +
           "AND (a.appointmentDate > :today OR (a.appointmentDate = :today AND a.appointmentTime > :now)) " +
           "AND a.status NOT IN ('cancelled', 'completed') " +
           "ORDER BY a.appointmentDate ASC, a.appointmentTime ASC")
    List<AppointmentEntity> findUpcomingByPhone(
            @Param("phone") String phone,
            @Param("today") LocalDate today,
            @Param("now") LocalTime now);

    List<AppointmentEntity> findAllByOrderByCreatedAtDesc();

    /**
     * Finds the highest existing appointment ID that starts with the given prefix (YYYYMM).
     * Used to generate the next sequential ID in the format YYYYMM####.
     */
    @Query("SELECT MAX(a.id) FROM AppointmentEntity a WHERE a.id LIKE :prefix%")
    String findMaxIdByPrefix(@Param("prefix") String prefix);
}
