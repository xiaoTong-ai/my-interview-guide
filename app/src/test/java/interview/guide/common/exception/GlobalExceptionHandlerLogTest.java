package interview.guide.common.exception;

import static org.assertj.core.api.Assertions.assertThat;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.servlet.HandlerMapping;

@DisplayName("业务异常请求定位与隐私保护")
class GlobalExceptionHandlerLogTest {
  @Test @DisplayName("只记录方法、路由模板及抛出位置，不记录异常自由文本、URL 参数或简历内容")
  void logsSafeRequestContext() {
    Logger logger = (Logger) LoggerFactory.getLogger(GlobalExceptionHandler.class);
    var appender = new ListAppender<ILoggingEvent>(); appender.start(); logger.addAppender(appender);
    try {
      var request = new MockHttpServletRequest("POST", "/api/resumes/private-name/workbench/preview");
      request.setQueryString("resume=private-body");
      request.setAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE, "/api/resumes/{id}/workbench/preview");
      var response = new GlobalExceptionHandler().handleBusinessException(
          new BusinessException(ErrorCode.BAD_REQUEST, "private-body"), request);
      assertThat(response).isNotNull();
      String rendered = appender.list.getFirst().getFormattedMessage();
      assertThat(rendered).contains("code=400", "method=POST", "route=/api/resumes/{id}/workbench/preview", "origin=")
          .doesNotContain("private-body", "private-name");
    } finally { logger.detachAppender(appender); appender.stop(); }
  }
}
