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
@Table(name = "outline")
@Getter
@Setter
public class Outline {

    @Id
    private String id;

    @Column(name = "session_id", nullable = false)
    private String sessionId;

    @Column(nullable = false)
    private int version;

    @Lob
    @Column(name = "structure_json", columnDefinition = "CLOB")
    private String structureJson;

    @Column(nullable = false)
    private boolean confirmed = false;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();
}
