package com.gorway.interreview.ai;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AiCallLogRepository extends JpaRepository<AiCallLog, UUID> {
}
