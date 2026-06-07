package com.learnagent.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Lob;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;

@Entity
@Table(name = "lesson_page")
@Getter
@Setter
public class LessonPage {

    @Id
    private String id;

    @Column(name = "session_id", nullable = false)
    private String sessionId;

    @Column(name = "outline_node_id", nullable = false)
    private String outlineNodeId;

    @Column(length = 500)
    private String title;

    @Lob
    @Column(name = "content_md", columnDefinition = "CLOB")
    private String contentMd;

    @Column(name = "order_index")
    private int orderIndex;

    @Column(nullable = false, length = 30)
    private String status = "NOT_STARTED";

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();
}
