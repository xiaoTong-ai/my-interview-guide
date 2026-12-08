package interview.guide.common.security;

import interview.guide.common.config.CorsProperties;
import interview.guide.common.result.Result;
import interview.guide.modules.auth.service.LoginSessionService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Arrays;
import lombok.RequiredArgsConstructor;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.databind.ObjectMapper;

@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 20)
@RequiredArgsConstructor
public class AuthenticationFilter extends OncePerRequestFilter {
  private final LoginSessionService sessions;
  private final ObjectMapper mapper;
  private final CorsProperties cors;

  @Override
  protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
      FilterChain chain) throws ServletException, IOException {
    String path = request.getServletPath();
    boolean protectedPath = path.startsWith("/api/") || path.startsWith("/ws/");
    if (!protectedPath || "OPTIONS".equals(request.getMethod())) {
      chain.doFilter(request, response);
      return;
    }
    boolean safe = "GET".equals(request.getMethod()) || "HEAD".equals(request.getMethod());
    if (!safe && !allowedOrigin(request)) {
      reject(response, 403, "请求来源不受信任");
      return;
    }
    if (path.equals("/api/auth/login") || path.equals("/api/auth/register")
        || path.equals("/api/resumes/health")) {
      chain.doFilter(request, response);
      return;
    }
    String token = null;
    if (request.getCookies() != null) {
      for (Cookie cookie : request.getCookies()) {
        if (LoginSessionService.COOKIE.equals(cookie.getName())) {
          token = cookie.getValue();
        }
      }
    }
    CurrentUser.Identity identity = sessions.resolve(token);
    if (identity == null) {
      reject(response, 401, "请先登录或重新登录");
      return;
    }
    if (!safe && !equal(identity.csrfToken(), request.getHeader("X-CSRF-Token"))) {
      reject(response, 403, "请求校验已失效，请刷新页面后重试");
      return;
    }
    request.setAttribute(CurrentUser.ATTRIBUTE, identity);
    // 限流兼容属性仅由认证后的服务端设置。
    request.setAttribute("userId", identity.id());
    chain.doFilter(request, response);
  }

  private boolean allowedOrigin(HttpServletRequest request) {
    String origin = request.getHeader("Origin");
    if (origin == null) {
      return true;
    }
    String sameOrigin = request.getScheme() + "://" + request.getHeader("Host");
    return origin.equals(sameOrigin) || Arrays.stream(cors.getAllowedOrigins().split(","))
        .map(String::trim).anyMatch(origin::equals);
  }

  private boolean equal(String expected, String actual) {
    return actual != null && MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8),
        actual.getBytes(StandardCharsets.UTF_8));
  }

  private void reject(HttpServletResponse response, int code, String message) throws IOException {
    response.setStatus(200);
    response.setContentType("application/json");
    response.setCharacterEncoding("UTF-8");
    response.getWriter().write(mapper.writeValueAsString(Result.error(code, message)));
  }
}

