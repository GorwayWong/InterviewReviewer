package com.gorway.interreview.practice;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * 学习日仓库。
 */
public interface StudyPlanDayRepository extends JpaRepository<StudyPlanDay, UUID> {

    Optional<StudyPlanDay> findByPlanIdAndDayNumber(UUID planId, int dayNumber);
}
