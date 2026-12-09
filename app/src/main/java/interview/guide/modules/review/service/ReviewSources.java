package interview.guide.modules.review.service;

import interview.guide.common.exception.BusinessException;
import interview.guide.common.exception.ErrorCode;
import interview.guide.modules.dynamicinterview.repository.DynamicQuestionRepository;
import interview.guide.modules.dynamicinterview.repository.DynamicSessionRepository;
import interview.guide.modules.interview.model.InterviewAnswerEntity;
import interview.guide.modules.interview.model.InterviewQuestionDTO;
import interview.guide.modules.interview.repository.InterviewAnswerRepository;
import interview.guide.modules.interview.repository.InterviewSessionRepository;
import interview.guide.modules.review.model.ReviewDTO.Question;
import interview.guide.modules.voiceinterview.model.VoiceTurnEntity;
import interview.guide.modules.voiceinterview.repository.VoiceInterviewSessionRepository;
import interview.guide.modules.voiceinterview.repository.VoiceTurnRepository;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

@Service
@RequiredArgsConstructor
public class ReviewSources {
  private final InterviewSessionRepository texts;
  private final InterviewAnswerRepository answers;
  private final VoiceInterviewSessionRepository voices;
  private final VoiceTurnRepository turns;
  private final DynamicSessionRepository dynamics;
  private final DynamicQuestionRepository dynamicQuestions;
  private final ObjectMapper mapper;

  @Transactional(readOnly = true)
  public List<Question> questions(String kind, String id, String owner) {
    requireParent(kind, id, owner, false);
    if ("TEXT".equals(kind)) {
      var session = texts.findBySessionId(id).orElseThrow(ReviewSources::notFound);
      Map<Integer, InterviewAnswerEntity> submitted = answers.findBySessionIdOrderByQuestionIndex(session.getId())
          .stream().collect(Collectors.toMap(InterviewAnswerEntity::getQuestionIndex, Function.identity()));
      List<InterviewQuestionDTO> plan = mapper.readValue(session.getQuestionsJson(), new TypeReference<>() {});
      return plan.stream().map(q -> new Question(String.valueOf(q.questionIndex()), q.questionIndex(),
          q.parentQuestionIndex() == null ? null : q.parentQuestionIndex().toString(), q.question(),
          submitted.containsKey(q.questionIndex()) ? submitted.get(q.questionIndex()).getUserAnswer() : null,
          null, q.category(), null, String.join("；", q.keyPoints() == null ? List.of() : q.keyPoints()),
          session.getLlmProvider(), session.getDifficulty())).toList();
    }
    var session = voices.findById(voiceId(id)).orElseThrow(ReviewSources::notFound);
    var raw = turns.findBySessionIdOrderBySequenceNumAsc(session.getId());
    var byId = raw.stream().collect(Collectors.toMap(VoiceTurnEntity::getId, Function.identity()));
    var dynamic = dynamics.findByVoiceSessionId(session.getId());
    if (dynamic.isPresent()) {
      return dynamicQuestions.findBySessionIdOrderBySequenceNumAsc(dynamic.get().getId()).stream().map(q -> {
        // 只有题目及正式回答都唯一匹配时才关联录音；重复文字不能猜测关联。
        var matching = raw.stream().filter(t -> "USER".equals(t.getSpeaker()) && "SUBMITTED".equals(t.getStatus()))
            .filter(t -> q.getAnswer() != null && q.getAnswer().equals(t.getSubmittedText()))
            .filter(t -> byId.containsKey(t.getParentTurnId()) && Objects.equals(q.getQuestion(),
                byId.get(t.getParentTurnId()).getSubmittedText())).toList();
        var turn = matching.size() == 1 ? matching.getFirst() : null;
        return new Question(q.getId(), q.getSequenceNum(), q.getRootQuestionId(), q.getQuestion(),
            q.getAnswer(), turn == null ? null : turn.getOriginalText(), q.getCategory(),
            turn == null ? null : turn.getId(), "", session.getLlmProvider(), session.getDifficulty());
      }).toList();
    }
    return raw.stream().filter(t -> "USER".equals(t.getSpeaker()) && "SUBMITTED".equals(t.getStatus()))
        .map(t -> {
          var parent = byId.get(t.getParentTurnId());
          return new Question(t.getId().toString(), t.getSequenceNum(), null,
              parent == null ? "" : Objects.toString(parent.getSubmittedText(), parent.getOriginalText()),
              t.getSubmittedText(), t.getOriginalText(), t.getPhase(), t.getId(), "",
              session.getLlmProvider(), session.getDifficulty());
        }).toList();
  }

  public void requireParent(String kind, String id, String owner, boolean lock) {
    String actual;
    if ("TEXT".equals(kind)) {
      actual = (lock ? texts.findBySessionIdForUpdate(id) : texts.findBySessionId(id))
          .orElseThrow(ReviewSources::notFound).getOwnerId();
    } else if ("VOICE".equals(kind)) {
      actual = (lock ? voices.findByIdForUpdate(voiceId(id)) : voices.findById(voiceId(id)))
          .orElseThrow(ReviewSources::notFound).getOwnerId();
    } else throw notFound();
    if (owner == null || !owner.equals(actual)) throw notFound();
  }

  public static long voiceId(String id) {
    try {
      long value = Long.parseLong(id);
      if (value > 0) return value;
    } catch (NumberFormatException ignored) {
      // 对外统一隐藏资源是否存在。
    }
    throw notFound();
  }

  public static BusinessException notFound() {
    return new BusinessException(ErrorCode.NOT_FOUND, "资源不存在或不可访问");
  }
}
