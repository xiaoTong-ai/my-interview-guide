package interview.guide.modules.practice.service;

import interview.guide.common.exception.BusinessException;
import interview.guide.common.exception.ErrorCode;
import interview.guide.common.security.CurrentUser;
import interview.guide.infrastructure.file.RecordingStorage;
import interview.guide.modules.practice.model.PracticeDTO.AttemptResponse;
import interview.guide.modules.practice.model.PracticeDTO.CreateAttemptRequest;
import interview.guide.modules.practice.model.PracticeDTO.SubmitRequest;
import interview.guide.modules.review.model.ReviewDTO.Analysis;
import interview.guide.modules.review.model.ReviewDTO.Source;
import interview.guide.modules.review.service.ReviewMaterials;
import interview.guide.modules.review.service.ReviewSources;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import java.io.IOException;
import tools.jackson.databind.ObjectMapper;

@Service
@RequiredArgsConstructor
public class PracticeService {
  private final PracticeStore store;
  private final PracticeWorkService worker;
  private final PracticeViews views;
  private final PracticeAudioFiles files;
  private final RecordingStorage storage;
  private final ReviewMaterials materials;
  private final ObjectMapper mapper;
  private final PracticeProperties properties;

  public int maxAudioSeconds() { return Math.clamp(properties.getMaxAudioSeconds(), 30, 600); }
  public AttemptResponse upload(String id, MultipartFile file) {
    store.require(id, CurrentUser.require().id(), false);
    if (file.isEmpty() || file.getSize() > maxAudioSeconds() * 32000L + 44) throw new BusinessException(ErrorCode.BAD_REQUEST, "录音为空或超过时长上限");
    try { return upload(id, file.getBytes()); }
    catch (IOException e) { throw new BusinessException(ErrorCode.STORAGE_UPLOAD_FAILED, "录音读取失败，请重试", e); }
  }

  public AttemptResponse get(String id) { return views.attempts(List.of(store.require(id, CurrentUser.require().id(), false))).getFirst(); }
  public AttemptResponse create(String entryId, CreateAttemptRequest request) { return get(store.create(entryId, CurrentUser.require().id(), request)); }
  public AttemptResponse submit(String id, SubmitRequest request) {
    store.require(id, CurrentUser.require().id(), false);
    materials.requireOwned(request.knowledgeBaseIds(), CurrentUser.require().id());
    store.submit(id, CurrentUser.require().id(), request); worker.dispatch(id); return get(id);
  }
  public void retry(String id) { store.retry(id, CurrentUser.require().id()); worker.dispatch(id); }
  public void discard(String id) { store.discard(id, CurrentUser.require().id()); }

  public AttemptResponse upload(String id, byte[] audio) {
    String owner = CurrentUser.require().id(); store.require(id, owner, false);
    var info = files.validate(audio);
    String audioId = UUID.randomUUID().toString(); files.write(audioId, audio);
    boolean attached = false;
    try { attached = store.attachAudio(id, owner, audioId, info.hash(), audio.length, info.durationMs()); }
    finally { if (!attached) files.delete(audioId); }
    worker.dispatch(id); return get(id);
  }

  public byte[] audio(String id) {
    var row = store.require(id, CurrentUser.require().id(), false);
    if (!"SAVED".equals(row.getAudioStatus()) || row.getAudioId() == null) throw new BusinessException(ErrorCode.BAD_REQUEST, "录音尚不可播放");
    byte[] result = storage.download(PracticeWorkService.objectKey(row));
    store.require(id, CurrentUser.require().id(), false);
    return result;
  }

  public Source source(String id, int index) {
    var row = store.require(id, CurrentUser.require().id(), false);
    if (row.getAnalysisJson() == null) throw ReviewSources.notFound();
    var analysis = mapper.readValue(row.getAnalysisJson(), Analysis.class);
    if (index < 0 || index >= analysis.sources().size()) throw ReviewSources.notFound();
    var source = analysis.sources().get(index);
    return materials.refresh(source, materials.current(List.of(source.knowledgeBaseId()), row.getOwnerId()));
  }
}
