package interview.guide.modules.algorithm.service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

@Component
@RequiredArgsConstructor
public class AlgorithmOutputChecker {
  private final AlgorithmCatalog catalog;
  private final ObjectMapper mapper;

  public boolean matches(String id, String input, String actual, String expected) {
    var e = catalog.find(id);
    if (e == null) return AlgorithmWorker.normalize(actual).equals(AlgorithmWorker.normalize(expected));
    try {
      Object a = mapper.readValue(actual, Object.class);
      Object b = mapper.readValue(expected, Object.class);
      var args = (List<?>) mapper.readValue(input, Object.class);
      return switch (e.checker()) {
        case "UNORDERED" -> sorted(a, false).equals(sorted(b, false));
        case "GROUPS" -> sorted(a, true).equals(sorted(b, true));
        case "PALINDROME" -> a instanceof String s && s.length() == ((String)b).length()
            && ((String)args.getFirst()).contains(s)
            && s.contentEquals(new StringBuilder(s).reverse());
        case "MIN_WINDOW" -> a instanceof String s && s.length() == ((String)b).length()
            && ((String)args.getFirst()).contains(s)
            && (s.isEmpty() || covers(s, (String)args.get(1)));
        case "BALANCED_BST" -> balanced(a, (List<?>)args.getFirst());
        default -> canonical(a).equals(canonical(b));
      };
    } catch (Exception invalidOutput) {
      return false;
    }
  }

  private boolean covers(String s, String target) {
    int[] counts = new int[65536];
    for (char c : s.toCharArray()) counts[c]++;
    for (char c : target.toCharArray()) if (--counts[c] < 0) return false;
    return true;
  }

  private String canonical(Object value) {
    if (value == null) return "null";
    if (value instanceof Number n) return new BigDecimal(n.toString()).stripTrailingZeros().toPlainString();
    if (value instanceof List<?> list) return list.stream().map(this::canonical)
        .collect(Collectors.joining(",", "[", "]"));
    return mapper.writeValueAsString(value);
  }

  private List<String> sorted(Object value, boolean inner) {
    var list = (List<?>)value;
    var result = new ArrayList<String>();
    for (Object item : list) result.add(inner ? sorted(item, false).toString() : canonical(item));
    Collections.sort(result);
    return result;
  }

  private boolean balanced(Object value, List<?> expected) {
    var level = (List<?>)value;
    if (level.isEmpty()) return expected.isEmpty();
    if (!(level.getFirst() instanceof Number)) return false;
    var nodes = new ArrayList<BstNode>();
    var root = new BstNode(((Number)level.getFirst()).longValue());
    nodes.add(root);
    int i = 1;
    for (int p = 0; p < nodes.size() && i < level.size(); p++) {
      var node = nodes.get(p);
      if (level.get(i) != null) { node.left = new BstNode(((Number)level.get(i)).longValue()); nodes.add(node.left); }
      i++;
      if (i < level.size() && level.get(i) != null) { node.right = new BstNode(((Number)level.get(i)).longValue()); nodes.add(node.right); }
      if (i < level.size()) i++;
    }
    if (i != level.size()) return false;
    var inorder = new ArrayList<Long>();
    return height(root, inorder) >= 0 && Objects.equals(inorder,
        expected.stream().map(n -> ((Number)n).longValue()).toList());
  }

  private int height(BstNode node, List<Long> values) {
    if (node == null) return 0;
    int left = height(node.left, values);
    values.add(node.value);
    int right = height(node.right, values);
    return left < 0 || right < 0 || Math.abs(left - right) > 1 ? -1 : 1 + Math.max(left, right);
  }

  private static class BstNode {
    final long value;
    BstNode left;
    BstNode right;
    BstNode(long value) { this.value = value; }
  }
}
