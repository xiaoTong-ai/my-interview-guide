package interview.guide.common.security;

import interview.guide.common.exception.BusinessException;
import interview.guide.common.exception.ErrorCode;
import interview.guide.common.security.ResourceAccessService.Resource;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.HandlerMapping;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
@RequiredArgsConstructor
public class ResourceAccessConfiguration implements WebMvcConfigurer {
  private final ResourceAccessService access;

  @Override
  public void addInterceptors(InterceptorRegistry registry) {
    registry.addInterceptor(new HandlerInterceptor() {
      @Override
      public boolean preHandle(HttpServletRequest request, HttpServletResponse response,
          Object handler) {
        check(request);
        return true;
      }
    }).addPathPatterns("/api/**");
  }

  @SuppressWarnings("unchecked")
  private void check(HttpServletRequest request) {
    Object matched = request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
    String path = matched == null ? request.getServletPath() : matched.toString();
    if (path.startsWith("/api/auth/") || path.equals("/api/resumes/health")) {
      return;
    }
    CurrentUser.Identity user = CurrentUser.require();
    boolean providerSelection = "GET".equals(request.getMethod())
        && (path.equals("/api/llm-provider/list")
            || path.equals("/api/llm-provider/default-provider")
            || path.equals("/api/llm-provider/catalog/presets"));
    if ((path.equals("/api/llm-provider") || path.startsWith("/api/llm-provider/"))
        && !providerSelection && !"ADMIN".equals(user.role())) {
      throw new BusinessException(ErrorCode.FORBIDDEN, "仅管理员可以访问平台模型配置");
    }
    Map<String, String> vars = (Map<String, String>) request.getAttribute(
        HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE);
    if (vars == null) {
      return;
    }
    if (path.startsWith("/api/interview/sessions/unfinished/")) {
      numeric(Resource.RESUME, vars.get("resumeId"));
    } else if (path.startsWith("/api/resumes/")) {
      numeric(Resource.RESUME, vars.get("id"));
    } else if (path.startsWith("/api/interview/sessions/")) {
      access.require(Resource.INTERVIEW, vars.get("sessionId"));
    } else if (path.startsWith("/api/voice-interview/sessions/")) {
      numeric(Resource.VOICE, vars.get("sessionId"));
    } else if (path.startsWith("/api/rag-chat/sessions/")) {
      numeric(Resource.CHAT, vars.get("sessionId"));
    } else if (path.startsWith("/api/interview-schedule/")) {
      numeric(Resource.SCHEDULE, vars.get("id"));
    } else if (path.startsWith("/api/knowledgebase/questions/")) {
      numeric(Resource.QUESTION, vars.get("questionId"));
    } else if (path.startsWith("/api/knowledgebase/")) {
      numeric(Resource.KNOWLEDGE_BASE, vars.get("id"));
    }
  }

  private void numeric(Resource type, String value) {
    if (value != null) {
      try {
        access.require(type, Long.valueOf(value));
      } catch (NumberFormatException e) {
        throw new BusinessException(ErrorCode.NOT_FOUND, "资源不存在或不可访问");
      }
    }
  }
}

