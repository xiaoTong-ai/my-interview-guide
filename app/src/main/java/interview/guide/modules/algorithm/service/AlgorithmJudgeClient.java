package interview.guide.modules.algorithm.service;

import java.time.Duration;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.http.client.ClientHttpRequestFactoryBuilder;
import org.springframework.boot.http.client.HttpClientSettings;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.ObjectMapper;

@Component
@RequiredArgsConstructor
public class AlgorithmJudgeClient {
  private final AlgorithmProperties properties;
  private final ObjectMapper mapper;

  public record JudgeResponse(String id, String status, String output, String diagnostic) {}

  public String readiness() {
    var response = RestClient.builder().baseUrl(properties.getJudgeUrl())
        .defaultHeader("X-Judge-Token", properties.getJudgeToken())
        .requestFactory(ClientHttpRequestFactoryBuilder.jdk().build(HttpClientSettings.defaults()
            .withConnectTimeout(Duration.ofSeconds(2)).withReadTimeout(Duration.ofSeconds(4))))
        .build().get().uri("/ready").retrieve().body(JudgeResponse.class);
    return response == null ? "offline" : response.status();
  }

  private JudgeResponse call(String path, Object body) {
    if (!properties.isEnabled() || properties.getJudgeToken().length() < 32)
      throw new IllegalStateException("Judge unavailable");
    byte[] payload = mapper.writeValueAsBytes(body);
    return RestClient.builder()
        .baseUrl(properties.getJudgeUrl())
        .defaultHeader("X-Judge-Token", properties.getJudgeToken())
        .requestFactory(
            ClientHttpRequestFactoryBuilder.jdk()
                .build(
                    HttpClientSettings.defaults()
                        .withConnectTimeout(Duration.ofSeconds(3))
                        .withReadTimeout(Duration.ofSeconds(25))))
        .build()
        .post()
        .uri(path)
        .contentType(MediaType.APPLICATION_JSON)
        .contentLength(payload.length)
        .body(payload)
        .retrieve()
        .body(JudgeResponse.class);
  }

  public JudgeResponse compile(String code) {
    return call("/compile", Map.of("code", code));
  }

  public JudgeResponse run(String id, String input) {
    return call("/run", Map.of("id", id, "input", input));
  }

  public void close(String id) {
    call("/close", Map.of("id", id));
  }
}
