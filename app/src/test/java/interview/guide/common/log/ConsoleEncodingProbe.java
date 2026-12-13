package interview.guide.common.log;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import org.slf4j.LoggerFactory;

/** Isolated check of the Gradle -> application -> terminal output path. */
public final class ConsoleEncodingProbe {
  private ConsoleEncodingProbe() {}
  public static void main(String[] args) {
    if (!Charset.defaultCharset().equals(StandardCharsets.UTF_8)
        || !System.out.charset().equals(StandardCharsets.UTF_8)
        || !System.err.charset().equals(StandardCharsets.UTF_8))
      throw new AssertionError("Expected UTF-8 for default charset, stdout and stderr");
    System.out.println("stdout UTF-8：中文日志检查，简历改写");
    System.err.println("stderr UTF-8：中文日志检查，简历改写");
    LoggerFactory.getLogger(ConsoleEncodingProbe.class).info("Logback UTF-8：中文日志检查，简历改写");
  }
}
