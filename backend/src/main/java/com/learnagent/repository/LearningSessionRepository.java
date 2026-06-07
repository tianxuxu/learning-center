package com.learnagent.repository;

import com.learnagent.domain.LearningSession;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LearningSessionRepository extends JpaRepository<LearningSession, String> {
}
