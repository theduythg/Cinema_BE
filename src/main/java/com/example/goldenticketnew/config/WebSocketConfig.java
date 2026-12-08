package com.example.goldenticketnew.config;

import com.example.goldenticketnew.security.CustomUserDetailsService;
import com.example.goldenticketnew.security.JwtTokenProvider;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Configuration;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.config.ChannelRegistration;
import org.springframework.messaging.simp.config.MessageBrokerRegistry;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageHeaderAccessor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.util.StringUtils;
import org.springframework.web.socket.config.annotation.EnableWebSocketMessageBroker;
import org.springframework.web.socket.config.annotation.StompEndpointRegistry;
import org.springframework.web.socket.config.annotation.WebSocketMessageBrokerConfigurer;

@Configuration
@EnableWebSocketMessageBroker
@RequiredArgsConstructor
@Slf4j
public class WebSocketConfig implements WebSocketMessageBrokerConfigurer {

    private final JwtTokenProvider tokenProvider;
    private final CustomUserDetailsService customUserDetailsService;

    @Override
    public void configureMessageBroker(MessageBrokerRegistry config) {
        // Topic broadcast cho clients
        config.enableSimpleBroker("/topic");
        // Prefix cho các message gửi từ client lên server
        config.setApplicationDestinationPrefixes("/app");
    }

    @Override
    public void registerStompEndpoints(StompEndpointRegistry registry) {
        // Endpoint kết nối WebSocket từ client với hỗ trợ SockJS fallback
        registry.addEndpoint("/ws-cinema")
                .setAllowedOriginPatterns("*")
                .withSockJS();
    }

    /**
     * Trình duyệt không gửi được header Authorization khi mở kết nối SockJS, nên JWT được gửi trong
     * header của frame STOMP CONNECT. Token hợp lệ -> gắn user vào phiên WebSocket; các lệnh giữ/nhả ghế
     * lấy userId từ đây thay vì tin userId do client tự gửi. Không có token (khách chưa đăng nhập) thì
     * vẫn kết nối được để xem trạng thái ghế realtime, nhưng không giữ được ghế.
     */
    @Override
    public void configureClientInboundChannel(ChannelRegistration registration) {
        registration.interceptors(new ChannelInterceptor() {
            @Override
            public Message<?> preSend(Message<?> message, MessageChannel channel) {
                StompHeaderAccessor accessor = MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
                if (accessor != null && StompCommand.CONNECT.equals(accessor.getCommand())) {
                    String bearer = accessor.getFirstNativeHeader("Authorization");
                    if (StringUtils.hasText(bearer) && bearer.startsWith("Bearer ")) {
                        String jwt = bearer.substring(7);
                        try {
                            if (tokenProvider.validateToken(jwt)) {
                                UserDetails user = customUserDetailsService.loadUserById(tokenProvider.getUserIdFromJWT(jwt));
                                accessor.setUser(new UsernamePasswordAuthenticationToken(user, null, user.getAuthorities()));
                            }
                        } catch (Exception ex) {
                            log.warn("WebSocket CONNECT với JWT không hợp lệ: {}", ex.getMessage());
                        }
                    }
                }
                return message;
            }
        });
    }
}
