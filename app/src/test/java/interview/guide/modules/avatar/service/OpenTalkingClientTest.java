package interview.guide.modules.avatar.service;

import static org.assertj.core.api.Assertions.assertThat;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class OpenTalkingClientTest {
  @Test @DisplayName("使用官方音频直驱协议，禁用独立 Agent，不调用第二套文本生成或 TTS")
  void officialMediaOnlyProtocol() throws Exception {
    var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    var paths = new ArrayList<String>(); var bodies = new ArrayList<String>();
    String remote = "sess_e78762847d05";
    server.createContext("/", exchange -> {
      paths.add(exchange.getRequestMethod() + " " + exchange.getRequestURI().getPath());
      bodies.add(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
      String response = exchange.getRequestURI().getPath().equals("/sessions")
          ? "{\"session_id\":\"" + remote + "\",\"status\":\"created\"}" : "{}";
      exchange.getResponseHeaders().set("Content-Type", "application/json");
      byte[] bytes = response.getBytes(StandardCharsets.UTF_8); exchange.sendResponseHeaders(200, bytes.length);
      exchange.getResponseBody().write(bytes); exchange.close();
    }); server.start();
    try {
      var properties = new AvatarRendererProperties();
      properties.setBaseUrl("http://127.0.0.1:" + server.getAddress().getPort());
      var client = new OpenTalkingClient(properties);
      assertThat(client.create("anchor")).isEqualTo(remote);
      client.audio(remote, new byte[] {1, 2, 3}); client.interrupt(remote); client.close(remote);
      assertThat(bodies.getFirst()).contains("\"agent_enabled\":false", "\"memory_enabled\":false", "\"knowledge_enabled\":false");
      assertThat(paths).containsExactlyElementsOf(List.of("POST /sessions", "POST /sessions/" + remote + "/speak_flashtalk_audio",
          "POST /sessions/" + remote + "/interrupt", "DELETE /sessions/" + remote));
      assertThat(bodies.get(1)).contains("filename=\"question.wav\"");
    } finally { server.stop(0); }
  }
}
