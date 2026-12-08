package interview.guide.common.security;

import interview.guide.common.security.ResourceAccessService.Resource;
import interview.guide.modules.interview.model.CreateInterviewRequest;
import interview.guide.modules.knowledgebase.model.CreateKnowledgeBaseInterviewRequest;
import interview.guide.modules.knowledgebase.model.QueryRequest;
import interview.guide.modules.knowledgebase.model.RagChatDTO;
import interview.guide.modules.voiceinterview.dto.CreateSessionRequest;
import java.lang.reflect.Type;
import lombok.RequiredArgsConstructor;
import org.springframework.core.MethodParameter;
import org.springframework.http.HttpInputMessage;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.RequestBodyAdviceAdapter;

@RestControllerAdvice
@RequiredArgsConstructor
public class ResourceRequestAdvice extends RequestBodyAdviceAdapter {
  private final ResourceAccessService access;

  @Override
  public boolean supports(MethodParameter parameter, Type targetType,
      Class<? extends HttpMessageConverter<?>> converterType) {
    return true;
  }

  @Override
  public Object afterBodyRead(Object body, HttpInputMessage message, MethodParameter parameter,
      Type targetType, Class<? extends HttpMessageConverter<?>> converterType) {
    switch (body) {
      case CreateInterviewRequest request -> access.require(Resource.RESUME, request.resumeId());
      case CreateSessionRequest request ->
          access.require(Resource.RESUME, request.getResumeId());
      case CreateKnowledgeBaseInterviewRequest request ->
          access.require(Resource.KNOWLEDGE_BASE, request.knowledgeBaseId());
      case QueryRequest request ->
          access.requireAll(Resource.KNOWLEDGE_BASE, request.knowledgeBaseIds());
      case RagChatDTO.CreateSessionRequest request ->
          access.requireAll(Resource.KNOWLEDGE_BASE, request.knowledgeBaseIds());
      case RagChatDTO.UpdateKnowledgeBasesRequest request ->
          access.requireAll(Resource.KNOWLEDGE_BASE, request.knowledgeBaseIds());
      default -> { }
    }
    return body;
  }
}

