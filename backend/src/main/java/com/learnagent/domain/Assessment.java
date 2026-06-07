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
@Table(name = "assessment")
@Getter
@Setter
public class Assessment {

    @Id
    private String id;

    @Column(name = "session_id", nullable = false)
    private String sessionId;

    @Lob
    @Column(name = "questions_json", columnDefinition = "CLOB")
    private String questionsJson;

    @Lob
    @Column(name = "answers_json", columnDefinition = "CLOB")
    private String answersJson;

    private Integer score;

    @Lob
    @Column(name = "weakness_json", columnDefinition = "CLOB")
    private String weaknessJson;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();
}
