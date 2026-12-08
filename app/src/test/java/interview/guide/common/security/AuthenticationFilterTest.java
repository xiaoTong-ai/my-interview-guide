package interview.guide.common.security;

import interview.guide.common.config.CorsProperties;
import interview.guide.modules.auth.service.LoginSessionService;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import tools.jackson.databind.ObjectMapper;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AuthenticationFilterTest {
  private final LoginSessionService sessions = mock(LoginSessionService.class);
  private final AuthenticationFilter filter = new AuthenticationFilter(sessions, new ObjectMapper(), new CorsProperties());

  @Test
  @DisplayName("伪造用户请求头不能替代登录")
  void rejectSpoofedIdentity() throws Exception {
    var request = request("GET", "/api/resumes");
    request.addHeader("X-User-Id", "victim");
    var response = new MockHttpServletResponse();
    var chain = new MockFilterChain();
    filter.doFilter(request, response, chain);
    assertThat(response.getStatus()).isEqualTo(200);
    assertThat(response.getContentAsString()).contains("\"code\":401");
    assertThat(chain.getRequest()).isNull();
  }

  @Test
  @DisplayName("修改请求必须同时具备有效会话和CSRF令牌")
  void requireCsrf() throws Exception {
    var request = request("DELETE", "/api/resumes/1");
    request.setCookies(new Cookie(LoginSessionService.COOKIE, "token"));
    when(sessions.resolve("token")).thenReturn(new CurrentUser.Identity("u1", "alice", "USER", 0, "csrf"));
    var rejected = new MockHttpServletResponse();
    filter.doFilter(request, rejected, new MockFilterChain());
    assertThat(rejected.getContentAsString()).contains("\"code\":403");
    request.addHeader("X-CSRF-Token", "csrf");
    var chain = new MockFilterChain();
    filter.doFilter(request, new MockHttpServletResponse(), chain);
    assertThat(chain.getRequest()).isSameAs(request);
    assertThat(request.getAttribute("userId")).isEqualTo("u1");
  }

  @Test
  @DisplayName("跨站登录请求在访问会话服务之前被拒绝")
  void rejectCrossSiteLogin() throws Exception {
    var request = request("POST", "/api/auth/login");
    request.addHeader("Origin", "https://evil.example");
    var response = new MockHttpServletResponse();
    filter.doFilter(request, response, new MockFilterChain());
    assertThat(response.getContentAsString()).contains("\"code\":403");
    verify(sessions, never()).resolve(any());
  }

  @Test
  @DisplayName("预检请求和注册入口无需登录会话")
  void publicEndpoints() throws Exception {
    for (var request : new MockHttpServletRequest[] {
        request("OPTIONS", "/api/resumes"), request("POST", "/api/auth/register") }) {
      var chain = new MockFilterChain();
      filter.doFilter(request, new MockHttpServletResponse(), chain);
      assertThat(chain.getRequest()).isSameAs(request);
    }
  }

  private MockHttpServletRequest request(String method, String path) {
    var request = new MockHttpServletRequest(method, path);
    request.setServletPath(path);
    return request;
  }
}

