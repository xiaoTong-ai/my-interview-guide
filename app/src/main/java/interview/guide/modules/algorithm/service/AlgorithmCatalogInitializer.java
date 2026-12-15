package interview.guide.modules.algorithm.service;

import lombok.RequiredArgsConstructor;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class AlgorithmCatalogInitializer implements ApplicationRunner {
  private final AlgorithmCatalogStore store;

  @Override
  public void run(ApplicationArguments arguments) {
    store.importMissing();
  }
}
