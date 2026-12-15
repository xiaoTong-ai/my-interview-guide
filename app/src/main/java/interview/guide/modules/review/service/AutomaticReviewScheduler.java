package interview.guide.modules.review.service;

import interview.guide.modules.practice.repository.AutomaticReviewRepository;
import interview.guide.common.exception.BusinessException;
import interview.guide.common.exception.ErrorCode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
@Slf4j
public class AutomaticReviewScheduler {
  private final AutomaticReviewRepository candidates;
  private final AutomaticReviewStore store;

  @Scheduled(fixedDelayString = "${app.review.scan-ms:3000}")
  public void scan() {
    candidates.textCandidates(PageRequest.of(0, 10))
        .forEach(s -> prepare("TEXT", s.getSessionId(), s.getOwnerId()));
    candidates.voiceCandidates(PageRequest.of(0, 10))
        .forEach(s -> prepare("VOICE", s.getId().toString(), s.getOwnerId()));
  }

  private void prepare(String kind, String id, String owner) {
    try { store.prepare(kind, id, owner); }
    catch (BusinessException e) {
      if (e.getCode() != ErrorCode.NOT_FOUND.getCode()) log.error("准备自动复盘失败: {} {}", kind, id, e);
    } catch (RuntimeException e) { log.error("准备自动复盘失败: {} {}", kind, id, e); }
  }
}
