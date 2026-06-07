package com.learnagent.repository;

import com.learnagent.domain.ChatMessage;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ChatMessageRepository extends JpaRepository<ChatMessage, String> {

    List<ChatMessage> findBySessionIdAndPageIdOrderByCreatedAtAsc(String sessionId, String pageId);

    List<ChatMessage> findBySessionIdAndPageIdIsNullOrderByCreatedAtAsc(String sessionId);
}
