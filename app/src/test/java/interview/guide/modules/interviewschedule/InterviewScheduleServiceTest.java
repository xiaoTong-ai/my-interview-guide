package interview.guide.modules.interviewschedule;

import interview.guide.modules.interviewschedule.model.CreateInterviewRequest;
import interview.guide.modules.interviewschedule.model.InterviewScheduleEntity;
import interview.guide.modules.interviewschedule.model.InterviewStatus;
import interview.guide.modules.interviewschedule.repository.InterviewScheduleRepository;
import interview.guide.modules.interviewschedule.service.InterviewScheduleService;
import java.time.LocalDateTime;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class InterviewScheduleServiceTest {
  @Test
  @DisplayName("调整日程保存时长且不覆盖已有完成状态")
  void updateDurationPreservesStatus() {
    InterviewScheduleRepository repository = mock(InterviewScheduleRepository.class);
    InterviewScheduleEntity entity = new InterviewScheduleEntity();
    entity.setId(1L);
    entity.setStatus(InterviewStatus.COMPLETED);
    when(repository.findById(1L)).thenReturn(Optional.of(entity));
    when(repository.save(any(InterviewScheduleEntity.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));
    CreateInterviewRequest request = new CreateInterviewRequest();
    request.setCompanyName("测试公司");
    request.setPosition("后端开发");
    request.setInterviewTime(LocalDateTime.of(2027, 1, 1, 14, 0));
    request.setDurationMinutes(90);
    var result = new InterviewScheduleService(repository).update(1L, request);
    assertThat(result.getDurationMinutes()).isEqualTo(90);
    assertThat(result.getStatus()).isEqualTo(InterviewStatus.COMPLETED);
    assertThat(new CreateInterviewRequest().getDurationMinutes()).isEqualTo(30);
  }
}
