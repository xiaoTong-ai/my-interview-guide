package interview.guide.modules.resume.service;

import lombok.Getter;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Max;
import org.springframework.validation.annotation.Validated;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Getter
@Setter
@Component
@Validated
@ConfigurationProperties("app.resume.rewrite")
public class ResumeRewriteProperties {
  @Min(10) @Max(180)
  private int timeoutSeconds = 90;
}
