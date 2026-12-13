package interview.guide.modules.resume.service;

import java.util.List;
import java.util.regex.Pattern;

final class ResumeTerminology {
  private record Term(String pattern, String name) {}
  private static final List<Term> TERMS = List.of(
      new Term("mybatis[\\s-]*plus", "MyBatis-Plus"),
      new Term("spring[\\s-]*boot", "Spring Boot"),
      new Term("spring[\\s-]*mvc", "Spring MVC"),
      new Term("mybatis", "MyBatis"),
      new Term("mysql", "MySQL"),
      new Term("nacos", "Nacos"),
      new Term("elastic[\\s-]*search", "Elasticsearch"),
      new Term("github", "GitHub"),
      new Term("xxl?[\\s-]*job", "XXL-JOB"),
      new Term("openmv", "OpenMV"),
      new Term("stm32f4", "STM32F4"),
      new Term("rabbitmq", "RabbitMQ"),
      new Term("zookeeper", "Zookeeper"),
      new Term("redis", "Redis"),
      new Term("kafka", "Kafka"),
      new Term("docker", "Docker"),
      new Term("nginx", "Nginx"),
      new Term("minio", "MinIO"),
      new Term("java", "Java"),
      new Term("mooc", "MOOC"),
      new Term("sdk", "SDK"),
      new Term("api", "API"),
      new Term("jar", "JAR"),
      new Term("markdown", "Markdown"), new Term("spring", "Spring"),
      new Term("ddd", "DDD"), new Term("ioc", "IoC"), new Term("aop", "AOP"));
  private ResumeTerminology() {}
  static boolean applies(String text) {
    return Pattern.compile("(统一|规范|纠正|修正).*(命名|名称|术语|大小写|拼写)|(术语|大小写|拼写).*(统一|规范|错误|不一致)", Pattern.DOTALL).matcher(text).find();
  }
  static String normalize(String source) {
    String result = source;
    for (var term : TERMS) result = Pattern.compile("(?<![A-Za-z0-9_])" + term.pattern() + "(?![A-Za-z0-9_])",
        Pattern.CASE_INSENSITIVE).matcher(result).replaceAll(term.name());
    return result;
  }
}
