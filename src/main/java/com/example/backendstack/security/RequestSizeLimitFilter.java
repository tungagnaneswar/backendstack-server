package com.example.backendstack.security;

import com.example.backendstack.config.AppProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.example.backendstack.dto.ApiResponse;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * Enforces the 128 KB maximum request body size across API endpoints.
 */
@Component
public class RequestSizeLimitFilter extends OncePerRequestFilter {

    private static final int MAX_AUDIO_UPLOAD_BYTES = 4 * 1024 * 1024;

    private final int maxBytes;
    private final ObjectMapper objectMapper;

    public RequestSizeLimitFilter(AppProperties properties, ObjectMapper objectMapper) {
        this.maxBytes = properties.security().maxJsonBytes();
        this.objectMapper = objectMapper;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {
        String contentType = request.getContentType();
        boolean audioTranscribe = "/api/interview/voice/transcribe".equals(request.getRequestURI())
                && contentType != null && contentType.toLowerCase().startsWith("multipart/form-data");
        int effectiveLimit = audioTranscribe ? MAX_AUDIO_UPLOAD_BYTES : maxBytes;

        long contentLength = request.getContentLengthLong();
        if (contentLength > effectiveLimit) {
            writePayloadTooLarge(response);
            return;
        }
        try {
            filterChain.doFilter(new BoundedRequestWrapper(request, effectiveLimit), response);
        } catch (BodyLimitExceededException ex) {
            if (!response.isCommitted()) {
                writePayloadTooLarge(response);
            }
        }
    }

    private void writePayloadTooLarge(HttpServletResponse response) throws IOException {
        response.setStatus(413);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        objectMapper.writeValue(response.getOutputStream(), ApiResponse.error("Request entity too large."));
    }

    private static final class BodyLimitExceededException extends RuntimeException {
        private static final long serialVersionUID = 1L;
    }

    private static final class BoundedRequestWrapper extends HttpServletRequestWrapper {
        private final int limit;

        BoundedRequestWrapper(HttpServletRequest request, int limit) {
            super(request);
            this.limit = limit;
        }

        @Override
        public ServletInputStream getInputStream() throws IOException {
            ServletInputStream delegate = super.getInputStream();
            return new ServletInputStream() {
                private int totalRead = 0;

                @Override
                public int read() throws IOException {
                    int b = delegate.read();
                    if (b != -1 && ++totalRead > limit) {
                        throw new BodyLimitExceededException();
                    }
                    return b;
                }

                @Override
                public int read(byte[] b, int off, int len) throws IOException {
                    int count = delegate.read(b, off, len);
                    if (count > 0) {
                        totalRead += count;
                        if (totalRead > limit) {
                            throw new BodyLimitExceededException();
                        }
                    }
                    return count;
                }

                @Override
                public boolean isFinished() {
                    return delegate.isFinished();
                }

                @Override
                public boolean isReady() {
                    return delegate.isReady();
                }

                @Override
                public void setReadListener(ReadListener listener) {
                    delegate.setReadListener(listener);
                }
            };
        }
    }
}
