package com.learnagent.dto;

import com.fasterxml.jackson.databind.JsonNode;

import java.util.List;

/**
 * 请求体 DTO 集合。
 */
public final class Requests {

    private Requests() {
    }

    public record CreateSession(String topic, String level, String period, Integer dailyMinutes) {
    }

    public record Clarify(String answer) {
    }

    public record OutlinePatch(Boolean confirmed, JsonNode structure) {
    }

    public record PageStatus(String status) {
    }

    public record Chat(String message) {
    }

    public record AnswerItem(String questionId, String value) {
    }

    public record SubmitAssessment(List<AnswerItem> answers) {
    }
}
