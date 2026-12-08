
package com.infinitio.aivoiceplatform.telephony.inbound.config;

import com.infinitio.aivoiceplatform.telephony.config.ExotelProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.server.HandshakeInterceptor;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.Map;

/**
 * Validates Basic Authentication for inbound Exotel WebSocket
 * connections without changing the outbound WebSocket endpoint.
 */
@Component
@RequiredArgsConstructor
public class InboundExotelWebSocketAuthInterceptor
        implements HandshakeInterceptor {

    private final ExotelProperties exotelProperties;

    @Override
    public boolean beforeHandshake(
            ServerHttpRequest request,
            ServerHttpResponse response,
            WebSocketHandler wsHandler,
            Map<String, Object> attributes) {

        String apiKey = exotelProperties.getApiKey();
        String apiToken = exotelProperties.getApiToken();

        if (apiKey == null || apiKey.isBlank()
                || apiToken == null || apiToken.isBlank()) {
            response.setStatusCode(HttpStatus.UNAUTHORIZED);
            return false;
        }

        String credentials = apiKey + ":" + apiToken;

        String expectedAuthorization = "Basic "
                + Base64.getEncoder().encodeToString(
                credentials.getBytes(StandardCharsets.UTF_8)
        );

        String actualAuthorization = request.getHeaders()
                .getFirst(HttpHeaders.AUTHORIZATION);

        boolean authenticated = actualAuthorization != null
                && MessageDigest.isEqual(
                expectedAuthorization.getBytes(StandardCharsets.UTF_8),
                actualAuthorization.getBytes(StandardCharsets.UTF_8)
        );

        if (!authenticated) {
            response.setStatusCode(HttpStatus.UNAUTHORIZED);
            return false;
        }

        return true;
    }

    @Override
    public void afterHandshake(
            ServerHttpRequest request,
            ServerHttpResponse response,
            WebSocketHandler wsHandler,
            Exception exception) {
        // No post-handshake action required.
    }
}
