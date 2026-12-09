package interview.guide.modules.dynamicinterview.service;

public record DynamicChanged(String sessionId, Long voiceSessionId, String questionId,
    String state) {}
