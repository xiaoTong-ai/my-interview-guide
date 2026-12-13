package interview.guide.modules.resume.model;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;

public record ResumeDraftRequest(
    @Min(1) int baseRevision,
    @NotNull @Valid ResumeContentDTO content,
    @NotNull @Pattern(regexp = "blue|classic") String template,
    @NotNull @Size(max = 100) List<@Size(max = 100) String> accepted) {}
