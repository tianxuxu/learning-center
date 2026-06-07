package com.learnagent.repository;

import com.learnagent.domain.Outline;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface OutlineRepository extends JpaRepository<Outline, String> {

    Optional<Outline> findFirstBySessionIdOrderByVersionDesc(String sessionId);
}
