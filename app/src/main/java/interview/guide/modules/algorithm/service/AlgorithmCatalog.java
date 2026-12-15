package interview.guide.modules.algorithm.service;

import interview.guide.modules.algorithm.model.AlgorithmDTO.CaseDTO;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

/** Versioned, reviewed data; user requests never supply executable harness code. */
@Component
public class AlgorithmCatalog {
  public static final int DATA_VERSION = 2;
  public record Entry(
      String id, int number, int order, String title, String difficulty, String tags,
      String category, String description, String starter, String referenceCode,
      String explanation, List<CaseDTO> samples, List<CaseDTO> tests, String source,
      String license, String driver, String checker) {}

  private final Map<String, Entry> entries;
  private final String harness;
  private static final String IMPORTS = """
      import java.util.ArrayList;
      import java.util.ArrayDeque;
      import java.util.Arrays;
      import java.util.Collections;
      import java.util.Comparator;
      import java.util.Deque;
      import java.util.HashMap;
      import java.util.HashSet;
      import java.util.LinkedHashMap;
      import java.util.List;
      import java.util.Map;
      import java.util.PriorityQueue;
      import java.util.Queue;
      import java.util.Set;
      """;

  public AlgorithmCatalog(ObjectMapper mapper) throws IOException {
    var resource = new ClassPathResource("algorithms/hot100-v1.json");
    List<Entry> data = mapper.readValue(resource.getContentAsByteArray(), new TypeReference<>() {});
    entries = data.stream().collect(Collectors.toUnmodifiableMap(Entry::id, Function.identity()));
    if (entries.size() != 100) throw new IllegalStateException("Hot100 数据不完整");
    harness = new ClassPathResource("algorithms/Harness.java.txt")
        .getContentAsString(StandardCharsets.UTF_8);
  }

  public List<Entry> all() { return List.copyOf(entries.values()); }
  public Entry find(String id) { return entries.get(id); }

  public String executable(String id, String code) {
    var entry = find(id);
    return entry == null ? code : IMPORTS + code + "\n"
        + harness.replace("/* DRIVER */", entry.driver());
  }
}
