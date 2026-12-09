package interview.guide.modules.review.service;

import interview.guide.modules.review.model.ReviewDTO.Question;
import interview.guide.modules.review.model.ReviewDTO.Speech;
import interview.guide.modules.review.model.ReviewDTO.TextEvidence;
import interview.guide.modules.voiceinterview.repository.VoiceClipRepository;
import interview.guide.modules.voiceinterview.repository.VoiceTurnRepository;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class ReviewSpeech {
  private static final Pattern FILLER = Pattern.compile("[嗯呃额]+|那个那个|就是就是");
  private static final Pattern SENTENCE = Pattern.compile("[^。！？!?；;\\n]{6,}[。！？!?；;]?");
  private final VoiceTurnRepository turns;
  private final VoiceClipRepository clips;

  public Speech analyze(Question question, Long voiceSessionId) {
    String original = question.rawTranscript() != null ? question.rawTranscript() : question.answer();
    if (voiceSessionId == null || question.voiceTurnId() == null) {
      return new Speech("UNAVAILABLE", "缺少可靠的逐题录音关联，语速、停顿与口头禅不可评估。重复表达仅核对已保存文字。",
          null, null, null, null, null, null, List.of(), repetitions(original));
    }
    var turn = turns.findById(question.voiceTurnId()).orElse(null);
    if (turn == null || !voiceSessionId.equals(turn.getSessionId()) || !"SUBMITTED".equals(turn.getStatus())) {
      return unavailable(original, "本题录音关联已失效，表达指标不可评估");
    }
    Long wall = turn.getStartedAt() != null && turn.getEndedAt() != null
        ? Math.max(0, Duration.between(turn.getStartedAt(), turn.getEndedAt()).toMillis()) : null;
    var audio = clips.findBySessionIdOrderByCreatedAtAsc(voiceSessionId).stream()
        .filter(c -> question.voiceTurnId().equals(c.getTurnId())).sorted((a, b) -> Integer.compare(a.getSegmentIndex(), b.getSegmentIndex()))
        .toList();
    boolean complete = !turn.isMediaDeleted() && turn.getCaptureError() == null && !audio.isEmpty();
    for (int i = 0; i < audio.size(); i++) {
      complete &= "SAVED".equals(audio.get(i).getStatus()) && audio.get(i).getSegmentIndex() == i;
    }
    Long duration = complete ? audio.stream().mapToLong(c -> c.getDurationMs()).sum() : null;
    return calculate(original, wall, duration);
  }

  static Speech calculate(String text, Long wall, Long audioDuration) {
    long chars = text == null ? 0 : text.codePoints().filter(Character::isLetterOrDigit).count();
    Double rate = audioDuration != null && audioDuration > 0 && chars > 0
        ? Math.round(chars * 60_000.0 / audioDuration * 10) / 10.0 : null;
    return new Speech("PARTIAL", "语速＝原始转写中的文字及数字数÷已归档录音分钟数，包含录音内静音，不等同于有效发声语速。"
        + "回答时长取录制开始至提交，可能包含等待。当前未保存词级时间戳及保留填充词的可靠标记，"
        + "有效发声时长、停顿和口头禅总数不可评估；下方仅列原始转写实际出现的候选词，不计入内容得分。"
        + (audioDuration == null ? "录音缺失、删除或尚未完整归档，语速暂不可评估。" : ""),
        wall, audioDuration, rate, null, null, null, fillers(text), repetitions(text));
  }

  private static Speech unavailable(String text, String note) {
    return new Speech("UNAVAILABLE", note, null, null, null, null, null, null, List.of(), repetitions(text));
  }

  static List<TextEvidence> fillers(String text) {
    if (text == null) return List.of();
    var result = new ArrayList<TextEvidence>();
    var matcher = FILLER.matcher(text);
    while (matcher.find() && result.size() < 30) {
      result.add(new TextEvidence(matcher.group(), matcher.start(), matcher.end(), 1));
    }
    return result;
  }

  static List<TextEvidence> repetitions(String text) {
    if (text == null) return List.of();
    var result = new ArrayList<TextEvidence>();
    var matcher = SENTENCE.matcher(text);
    while (matcher.find() && result.size() < 20) {
      String sentence = matcher.group().trim();
      int second = text.indexOf(sentence, matcher.end());
      if (second >= 0 && result.stream().noneMatch(item -> item.text().equals(sentence))) {
        int count = 1;
        for (int i = second; i >= 0; i = text.indexOf(sentence, i + sentence.length())) count++;
        result.add(new TextEvidence(sentence, matcher.start(), matcher.end(), count));
      }
    }
    return result;
  }
}
