package com.learnagent.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Lob;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;

@Entity
@Table(name = "learning_session")
@Getter
@Setter
public class LearningSession {

    @Id
    private String id;

    @Column(nullable = false, length = 500)
    private String topic;

    @Column(nullable = false, length = 30)
    private String level;

    @Column(nullable = false, length = 60)
    private String period;

    @Column(name = "daily_minutes", nullable = false)
    private int dailyMinutes;

    @Lob
    @Column(name = "profile_json", columnDefinition = "CLOB")
    private String profileJson;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private SessionStatus status = SessionStatus.INTAKE;

    @Column(name = "clarify_round", nullable = false)
    private int clarifyRound = 0;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();
}
