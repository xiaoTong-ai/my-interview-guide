package interview.guide.modules.resume.service;

import tools.jackson.databind.json.JsonMapper;
import interview.guide.modules.resume.model.ResumeContentDTO;
import interview.guide.infrastructure.export.OriginalResumeLayoutExporter;
import com.itextpdf.kernel.pdf.PdfDocument;
import com.itextpdf.kernel.pdf.PdfReader;
import com.itextpdf.kernel.pdf.canvas.parser.PdfTextExtractor;
import java.io.ByteArrayInputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import interview.guide.infrastructure.file.DocumentParseService;
import interview.guide.infrastructure.file.TextCleaningService;
import interview.guide.infrastructure.export.OriginalPdfTextEditor;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("用户提供原稿的本机保真验证（可选）")
class ResumeOriginalPdfVerificationTest {
  @Test void verifyOriginal() throws Exception {
    String file = System.getenv("RESUME_VERIFY_PDF");
    assumeTrue(file != null && Files.isRegularFile(Path.of(file)));
    byte[] bytes = Files.readAllBytes(Path.of(file));
    String parsed = new DocumentParseService(new TextCleaningService()).parseContent(bytes, "resume.pdf");
    String recovered = new ResumePdfTextRecovery().recover(bytes, "resume.pdf", parsed);
    System.out.println("bad before=" + parsed.chars().filter(c -> c == 65533).count() + " after=" + recovered.chars().filter(c -> c == 65533).count());
    System.out.println("CET4=" + recovered.contains("CET-4") + " CET6=" + recovered.contains("CET-6"));
    Files.createDirectories(Path.of("build/reports/resume-verification"));
    Files.writeString(Path.of("build/reports/resume-verification/extracted.txt"), recovered);
    assertThat(recovered.chars().filter(c -> c == 65533).count()).isZero();
    for (String expected : Set.of("CET-4", "CET-6", "stm32f4", "CCTV-1")) assertThat(recovered.contains(expected)).as(expected).isTrue();
    String target = recovered.replaceFirst("2023", "2021");
    byte[] edited = new OriginalPdfTextEditor().edit(bytes, recovered, target);
    Files.write(Path.of("build/reports/resume-verification/edited.pdf"), edited);
    String extracted = new DocumentParseService(new TextCleaningService()).parseContent(edited, "edited.pdf");
    String verified = new ResumePdfTextRecovery().recover(edited, "edited.pdf", extracted);
    assertThat(verified.replaceAll("(?U)\\s+", "").equals(target.replaceAll("(?U)\\s+", "")))
        .as("改字位置与目标正文完全一致，不能改到另一处相同数字").isTrue();
  }  @Test void verifyReflowWithEditorModel() throws Exception {
    String file = System.getenv("RESUME_VERIFY_PDF");
    assumeTrue(file != null && Files.isRegularFile(Path.of(file)));
    var input = Path.of("build/reports/resume-verification/editor-content.json");
    assumeTrue(Files.isRegularFile(input));
    var content = JsonMapper.builder().build().readValue(Files.readString(input),
        ResumeContentDTO.class);
    var result = new OriginalResumeLayoutExporter().export(Files.readAllBytes(Path.of(file)), content);
    Files.write(Path.of("build/reports/resume-verification/reflow.pdf"), result);
    try (var pdf = new PdfDocument(new PdfReader(new ByteArrayInputStream(result)))) {
      var text = new StringBuilder();
      for (int p = 1; p <= pdf.getNumberOfPages(); p++) text.append(PdfTextExtractor.getTextFromPage(pdf.getPage(p)));
      for (String expected : Set.of("CET-4", "CET-6", "OpenAI", "Fortunate", "实习", "stm32f4")) assertThat(text.toString().contains(expected)).as(expected).isTrue();
      System.out.println("Original-style reflow pages=" + pdf.getNumberOfPages());
    }
  }

}
