package interview.guide.modules.algorithm;

import static org.assertj.core.api.Assertions.assertThat;

import com.sun.net.httpserver.HttpServer;
import interview.guide.modules.algorithm.service.AlgorithmJudgeClient;
import interview.guide.modules.algorithm.service.AlgorithmProperties;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

class AlgorithmJudgeClientTest {
  @Test
  @DisplayName("判题 RPC 使用明确长度的 UTF8 JSON，兼容独立服务并避免分块请求解析失败")
  void protocol() throws Exception {
    var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    var length = new AtomicInteger();
    server.createContext(
        "/compile",
        exchange -> {
          var bytes = exchange.getRequestBody().readAllBytes();
          length.set(Integer.parseInt(exchange.getRequestHeaders().getFirst("Content-Length")));
          assertThat(length.get()).isEqualTo(bytes.length);
          assertThat(new String(bytes, StandardCharsets.UTF_8)).contains("中文");
          byte[] result = "{\"id\":\"job\",\"status\":\"READY\"}".getBytes(StandardCharsets.UTF_8);
          exchange.getResponseHeaders().set("Content-Type", "application/json");
          exchange.sendResponseHeaders(200, result.length);
          exchange.getResponseBody().write(result);
          exchange.close();
        });
    server.start();
    try {
      var p = new AlgorithmProperties();
      p.setEnabled(true);
      p.setJudgeToken("a".repeat(32));
      p.setJudgeUrl("http://127.0.0.1:" + server.getAddress().getPort());
      assertThat(new AlgorithmJudgeClient(p, new ObjectMapper()).compile("中文").status())
          .isEqualTo("READY");
      assertThat(length.get()).isPositive();
    } finally {
      server.stop(0);
    }
  }
}
