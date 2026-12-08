package interview.guide.common.security;

import interview.guide.common.exception.BusinessException;
import interview.guide.common.security.ResourceAccessService.Resource;
import interview.guide.modules.auth.service.LoginSessionService;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.http.server.ServletServerHttpRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.server.HandshakeInterceptor;

@Component
@RequiredArgsConstructor
public class VoiceAuthenticationInterceptor implements HandshakeInterceptor {
  public static final String TOKEN = "voiceAuthenticationToken";
  private final ResourceAccessService access;
  @Override
  public boolean beforeHandshake(ServerHttpRequest request, ServerHttpResponse response,
      WebSocketHandler handler, Map<String, Object> attributes) {
    if (!(request instanceof ServletServerHttpRequest servlet)) {
      response.setStatusCode(HttpStatus.UNAUTHORIZED);
      return false;
    }
    var http = servlet.getServletRequest();
    var user = (CurrentUser.Identity) http.getAttribute(CurrentUser.ATTRIBUTE);
    if (user == null) {
      response.setStatusCode(HttpStatus.UNAUTHORIZED);
      return false;
    }
    try {
      String path = request.getURI().getPath();
      Long id = Long.valueOf(path.substring(path.lastIndexOf('/') + 1));
      access.requireAll(Resource.VOICE, List.of(id), user.id());
      attributes.put(CurrentUser.ATTRIBUTE, user);
      if (http.getCookies() != null) {
        for (var cookie : http.getCookies()) {
          if (LoginSessionService.COOKIE.equals(cookie.getName())) {
            attributes.put(TOKEN, cookie.getValue());
          }
        }
      }
      return attributes.containsKey(TOKEN);
    } catch (BusinessException | NumberFormatException e) {
      response.setStatusCode(HttpStatus.NOT_FOUND);
      return false;
    }
  }
  @Override
  public void afterHandshake(ServerHttpRequest request, ServerHttpResponse response,
      WebSocketHandler handler, Exception exception) {}
}

