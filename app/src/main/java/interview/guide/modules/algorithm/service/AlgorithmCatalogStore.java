package interview.guide.modules.algorithm.service;

import interview.guide.modules.algorithm.model.AlgorithmProblemEntity;
import interview.guide.modules.algorithm.repository.AlgorithmProblemRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

@Service
@RequiredArgsConstructor
public class AlgorithmCatalogStore {
  private final AlgorithmCatalog catalog;
  private final AlgorithmProblemRepository problems;
  private final ObjectMapper mapper;

  @Transactional
  public void importMissing() {
    var entries = catalog.all();
    var existing = problems.findAllById(entries.stream().map(AlgorithmCatalog.Entry::id).toList())
        .stream().collect(Collectors.toMap(AlgorithmProblemEntity::getId, Function.identity()));
    var additions = new ArrayList<AlgorithmProblemEntity>();
    for (var e : entries) {
      var p = existing.get(e.id());
      if (p != null && (p.getVersion() >= AlgorithmCatalog.DATA_VERSION
          || p.getOwnerId() != null || !p.isPublished())) continue;
      if (p == null) p = new AlgorithmProblemEntity();
      p.setId(e.id());
      p.setVersion(AlgorithmCatalog.DATA_VERSION);
      p.setPublished(true);
      p.setTitle(e.number() + ". " + e.title());
      p.setDifficulty(e.difficulty());
      p.setTags(e.tags());
      p.setDescription(e.description());
      p.setStarter(e.starter());
      p.setSamplesJson(mapper.writeValueAsString(e.samples()));
      p.setTestsJson(mapper.writeValueAsString(e.tests()));
      p.setReferenceCode(e.referenceCode());
      p.setExplanation(e.explanation());
      p.setSource(e.source());
      p.setLicense(e.license());
      p.setCreatedAt(Instant.parse("2026-12-14T00:00:00Z").minusSeconds(e.order()));
      additions.add(p);
    }
    problems.saveAll(additions);
  }
}
