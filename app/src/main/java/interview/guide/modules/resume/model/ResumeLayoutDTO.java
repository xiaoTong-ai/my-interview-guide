package interview.guide.modules.resume.model;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.ArrayList;
import java.util.List;

/** 字段化简历；原稿保留，编辑后由这份数据统一生成正文与导出。 */
public record ResumeLayoutDTO(@NotNull @Valid BasicsDTO basics,
    @NotNull @Size(max = 40) List<@Valid SectionDTO> sections) {
  public record BasicsDTO(
      @NotNull @Size(max = 100) String name, @NotNull @Size(max = 200) String role,
      @NotNull @Size(max = 100) String phone, @NotNull @Size(max = 200) String email,
      @NotNull @Size(max = 30) String gender, @NotNull @Size(max = 30) String age,
      @NotNull @Size(max = 100) String location, @NotNull @Size(max = 1000) String website,
      @NotNull @Size(max = 20000) String notes) {}
  public record SectionDTO(@NotNull @Size(max = 100) String id,
      @NotNull @Size(max = 40) String kind, @NotNull @Size(max = 100) String title,
      @NotNull @Size(max = 100) List<@Valid EntryDTO> entries) {}
  public record EntryDTO(@NotNull @Size(max = 100) String id,
      @NotNull @Size(max = 300) String title, @NotNull @Size(max = 500) String subtitle,
      @NotNull @Size(max = 50) String startDate, @NotNull @Size(max = 50) String endDate,
      @NotNull @Size(max = 30000) String details) {}
  public String text() {
    var blocks = new ArrayList<String>();
    if (!basics.name().isBlank()) blocks.add(basics.name());
    var contacts = List.of(basics.phone(), basics.email()).stream().filter(s -> !s.isBlank()).toList();
    if (!contacts.isEmpty()) blocks.add(String.join(" | ", contacts));
    if (!basics.role().isBlank()) blocks.add("求职意向：" + basics.role());
    var extras = new ArrayList<String>();
    if (!basics.gender().isBlank()) extras.add("性别：" + basics.gender());
    if (!basics.age().isBlank()) extras.add("年龄：" + basics.age());
    if (!basics.location().isBlank()) extras.add("所在地：" + basics.location());
    if (!basics.website().isBlank()) extras.add(basics.website());
    if (!extras.isEmpty()) blocks.add(String.join(" | ", extras));
    if (!basics.notes().isBlank()) blocks.add(basics.notes());
    for (var section : sections) {
      if (section.entries().isEmpty()) continue;
      var entries = new ArrayList<String>();
      for (var entry : section.entries()) {
        var lines = new ArrayList<String>();
        var dates = List.of(entry.startDate(), entry.endDate()).stream().filter(s -> !s.isBlank()).toList();
        String heading = String.join("  ", List.of(entry.title(), String.join(" — ", dates))
            .stream().filter(s -> !s.isBlank()).toList());
        if (!heading.isBlank()) lines.add(heading);
        if (!entry.subtitle().isBlank()) lines.add(entry.subtitle());
        if (!entry.details().isBlank()) lines.add(entry.details());
        if (!lines.isEmpty()) entries.add(String.join("\n", lines));
      }
      if (!entries.isEmpty()) blocks.add(section.title() + "\n" + String.join("\n\n", entries));
    }
    return String.join("\n\n", blocks);
  }
}
