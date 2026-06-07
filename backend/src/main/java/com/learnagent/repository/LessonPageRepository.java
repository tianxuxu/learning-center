package com.learnagent.repository;

import com.learnagent.domain.LessonPage;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface LessonPageRepository extends JpaRepository<LessonPage, String> {

    Optional<LessonPage> findBySessionIdAndOutlineNodeId(String sessionId, String outlineNodeId);

    List<LessonPage> findBySessionIdOrderByOrderIndexAsc(String sessionId);
}
