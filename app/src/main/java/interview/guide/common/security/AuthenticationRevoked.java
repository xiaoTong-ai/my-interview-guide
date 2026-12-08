package interview.guide.common.security;

public record AuthenticationRevoked(String token, String userId) {}
