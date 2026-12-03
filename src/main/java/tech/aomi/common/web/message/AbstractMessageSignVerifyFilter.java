package tech.aomi.common.web.message;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.NonNull;
import org.springframework.http.MediaType;
import org.springframework.util.StreamUtils;
import org.springframework.web.filter.OncePerRequestFilter;

import tech.aomi.common.message.MessageEncodeDecodeService;
import tech.aomi.common.message.MessageService;
import tech.aomi.common.message.entity.MessageContent;
import tech.aomi.common.message.entity.RequestMessage;
import tech.aomi.common.web.controller.ExceptionResultHandler;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * 报文验签、请求解密过滤器
 */
@Slf4j
@Getter
@RequiredArgsConstructor
public abstract class AbstractMessageSignVerifyFilter extends OncePerRequestFilter {

    protected final MessageEncodeDecodeService messageEncodeDecodeService;

    @Override
    protected void doFilterInternal(
            @NonNull HttpServletRequest request,
            @NonNull HttpServletResponse response,
            @NonNull FilterChain filterChain
    ) throws ServletException, IOException {

        RequestMessage message = null;
        try {
            MessageContent content;
            MessageService messageService;
            if ("get".equalsIgnoreCase(request.getMethod())) {
                Map<String, String> data = new HashMap<>();
                Enumeration<String> parameterNames = request.getParameterNames();
                while (parameterNames.hasMoreElements()) {
                    String name = parameterNames.nextElement();
                    String value = request.getParameter(name);
                    data.put(name, value);
                }
                message = new RequestMessage(data);
                messageService = this.getMessageService(request, message);

                content = messageService.parse(message);
            } else {
                byte[] requestBody = StreamUtils.copyToByteArray(request.getInputStream());
                message = this.messageEncodeDecodeService.byte2Message(requestBody, RequestMessage.class);
                messageService = this.getMessageService(request, message);
                content = messageService.parse(message);
            }
            request.setAttribute(MessageContent.MESSAGE_CONTEXT, content);
            byte[] newBody = content.getRequestPayload();

            Map<String, String[]> modifiableParameters = null;
            if ("get".equalsIgnoreCase(request.getMethod())) {
                var urlArgs = messageEncodeDecodeService.byte2Message(newBody, HashMap.class);
                modifiableParameters = new HashMap<>();
                for (Object key : urlArgs.keySet()) {
                    modifiableParameters.put(key.toString(), new String[]{urlArgs.get(key).toString()});
                }
            }

            filterChain.doFilter(new MessageSignVerifyRequestWrapper(request, modifiableParameters, newBody), response);

        } catch (Exception ex) {
            var result = ExceptionResultHandler.getResult(ex);
            var body = result.getBody();
            LOGGER.warn("报文验签失败: method={} uri={} clientId={} remoteAddr={} xff={} code={} describe={} error={}",
                    request.getMethod(),
                    request.getRequestURI(),
                    message == null ? null : message.getClientId(),
                    request.getRemoteAddr(),
                    request.getHeader("X-Forwarded-For"),
                    body == null ? null : body.getStatus(),
                    body == null ? null : body.getDescribe(),
                    ex.getMessage(),
                    ex);
            if (!response.isCommitted()) {
                response.setContentType(MediaType.APPLICATION_JSON_VALUE);
                response.getOutputStream().write(messageEncodeDecodeService.message2Byte(result.getBody()));
            }
        }
    }

    protected abstract MessageService getMessageService(HttpServletRequest request, RequestMessage message);

    public static class MessageSignVerifyRequestWrapper extends HttpServletRequestWrapper {

        private final ByteArrayInputStream inputStream;
        private final Map<String, String[]> modifiableParameters;
        private Map<String, String[]> allParameters = null;

        /**
         * Constructs a request object wrapping the given request.
         *
         * @param request The request to wrap
         * @throws IllegalArgumentException if the request is null
         */
        public MessageSignVerifyRequestWrapper(HttpServletRequest request, Map<String, String[]> modifiableParameters,
                                               byte[] body) {
            super(request);
            this.modifiableParameters = Optional.ofNullable(modifiableParameters).orElse(new HashMap<>());
            this.inputStream = new ByteArrayInputStream(body);
        }

        @Override
        public ServletInputStream getInputStream() throws IOException {

            return new ServletInputStream() {
                @Override
                public boolean isFinished() {
                    return false;
                }

                @Override
                public boolean isReady() {
                    return true;
                }

                @Override
                public void setReadListener(ReadListener listener) {
                }

                @Override
                public int read() throws IOException {
                    return inputStream.read();
                }
            };
        }

        @Override
        public String getParameter(String name) {
            String[] params = getParameterValues(name);
            if (params != null && params.length > 0) {
                return params[0];
            }
            return super.getParameter(name);
        }

        @Override
        public Map<String, String[]> getParameterMap() {
            if (allParameters == null) {
                allParameters = new HashMap<>();
                allParameters.putAll(super.getParameterMap());
                allParameters.putAll(modifiableParameters);
            }
            return Collections.unmodifiableMap(allParameters);
        }

        @Override
        public Enumeration<String> getParameterNames() {
            return Collections.enumeration(getParameterMap().keySet());
        }

        @Override
        public String[] getParameterValues(String name) {
            if (modifiableParameters.containsKey(name)) {
                return modifiableParameters.get(name);
            }
            return super.getParameterValues(name);
        }

        @Override
        public String getQueryString() {
            StringBuilder queryString = new StringBuilder();
            for (Map.Entry<String, String[]> entry : getParameterMap().entrySet()) {
                for (String value : entry.getValue()) {
                    if (queryString.length() > 0) {
                        queryString.append('&');
                    }
                    queryString.append(URLEncoder.encode(entry.getKey(), StandardCharsets.UTF_8))
                            .append('=')
                            .append(URLEncoder.encode(value, StandardCharsets.UTF_8));
                }
            }
            return queryString.toString();
        }
    }

}
