package interview.guide.modules.avatar.service;

import com.fasterxml.jackson.annotation.JsonProperty;
import interview.guide.common.exception.BusinessException;
import interview.guide.common.exception.ErrorCode;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.client.RestClient;

/** Independently implemented against the official OpenTalking session API. */
@Service
@RequiredArgsConstructor
public class OpenTalkingClient {
  private final AvatarRendererProperties properties;
  public record RemoteSession(@JsonProperty("session_id") String id, String status) {}
  public record Answer(String sdp, String type) {}

  private RestClient client() {
    return client(properties.getTimeoutSeconds());
  }
  private RestClient client(int timeoutSeconds) {
    URI base = URI.create(properties.getBaseUrl());
    if (!Set.of("http", "https").contains(base.getScheme()) || base.getHost() == null
        || base.getUserInfo() != null || base.getQuery() != null || base.getFragment() != null) {
      throw new BusinessException(ErrorCode.BAD_REQUEST, "OpenTalking 服务地址配置无效");
    }
    // Uvicorn 的 h2c 升级处理可能丢失流式请求体，导致 FastAPI 返回 body missing。
    // 仅限制数字人服务的传输协议，不改变平台其他 HTTP 客户端。
    var http = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1)
        .connectTimeout(Duration.ofSeconds(5)).build();
    var factory = new JdkClientHttpRequestFactory(http);
    factory.setReadTimeout(Duration.ofSeconds(timeoutSeconds));
    return RestClient.builder().baseUrl(properties.getBaseUrl().replaceAll("/+$", ""))
        .requestFactory(factory).build();
  }
  public String create(String avatar) {
    // The unified server waits up to 90 seconds for a cold local model to initialize.
    var response = client(Math.max(100, properties.getTimeoutSeconds())).post().uri("/sessions")
        .contentType(MediaType.APPLICATION_JSON).body(Map.of("avatar_id", avatar,
        "model", properties.getModel(), "agent_enabled", false, "memory_enabled", false,
        "knowledge_enabled", false, "tts_provider", "edge", "stt_provider", "sensevoice"))
        .retrieve().body(RemoteSession.class);
    if (response == null || response.id() == null || !response.id().matches("[A-Za-z0-9_-]{1,36}")) {
      throw new IllegalStateException("Invalid upstream session id");
    }
    return response.id();
  }
  public Answer offer(String remote, String sdp) {
    return client().post().uri("/sessions/{id}/webrtc/offer", remote)
        .contentType(MediaType.APPLICATION_JSON).body(Map.of("type", "offer", "sdp", sdp)).retrieve().body(Answer.class);
  }
  public Map<?, ?> ice() { return client().get().uri("/sessions/webrtc/ice-config").retrieve().body(Map.class); }
  public void start(String remote) { client(Math.max(100, properties.getTimeoutSeconds())).post().uri("/sessions/{id}/start", remote).contentType(MediaType.APPLICATION_JSON).body(Map.of()).retrieve().toBodilessEntity(); }
  public void interrupt(String remote) { client().post().uri("/sessions/{id}/interrupt", remote).body(Map.of()).retrieve().toBodilessEntity(); }
  public void close(String remote) {
    client().delete().uri("/sessions/{id}", remote).retrieve()
        .onStatus(status -> status.value() == 404, (request, response) -> {}).toBodilessEntity();
  }
  public void audio(String remote, byte[] wav) {
    var body = new LinkedMultiValueMap<String, Object>();
    body.add("file", new ByteArrayResource(wav) { @Override public String getFilename() { return "question.wav"; } });
    client().post().uri("/sessions/{id}/speak_flashtalk_audio", remote)
        .contentType(MediaType.MULTIPART_FORM_DATA).body(body).retrieve().toBodilessEntity();
  }
  public InputStream events(String remote) throws Exception {
    var http = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).connectTimeout(Duration.ofSeconds(5)).build();
    var request = HttpRequest.newBuilder(URI.create(properties.getBaseUrl().replaceAll("/+$", "")
        + "/sessions/" + remote + "/events")).timeout(Duration.ofMinutes(2)).GET().build();
    var response = http.send(request, HttpResponse.BodyHandlers.ofInputStream());
    if (response.statusCode() != 200) { response.body().close(); throw new IllegalStateException("Event stream unavailable"); }
    return response.body();
  }
}
