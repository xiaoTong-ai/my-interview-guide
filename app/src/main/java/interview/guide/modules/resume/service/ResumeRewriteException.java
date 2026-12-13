package interview.guide.modules.resume.service;

import interview.guide.common.exception.BusinessException;
import interview.guide.common.exception.ErrorCode;

/** Fixed diagnostic categories are safe to log; model explanations and resume text are not. */
public final class ResumeRewriteException extends BusinessException {
  public enum Reason {
    NEEDS_INPUT, INVALID_OUTPUT, INVALID_FRAGMENT_ID, FRAGMENT_NOT_FOUND,
    FRAGMENT_AMBIGUOUS, FRAGMENT_MISMATCH, NO_CHANGE
  }

  private final Reason reason;

  public ResumeRewriteException(Reason reason, String message) {
    super(ErrorCode.RESUME_ANALYSIS_FAILED, message);
    this.reason = reason;
  }

  public Reason reason() { return reason; }
}
