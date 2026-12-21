package vn.edu.btweb.supportchat.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;
import org.springframework.web.socket.server.standard.ServletServerContainerFactoryBean;
import vn.edu.btweb.supportchat.websocket.AgentAuthInterceptor;
import vn.edu.btweb.supportchat.websocket.ChatWebSocketHandler;

/**
 * Cấu hình WebSocket thuần trong Spring Boot.
 * Client kết nối trực tiếp tới: ws://localhost:8080/ws/chat
 */
@Configuration
@EnableWebSocket
public class WebSocketConfig implements WebSocketConfigurer {

    private static final int MAX_MESSAGE_BUFFER_BYTES = 20 * 1024 * 1024; // 20 MB cho ảnh/video minh chứng

    private final ChatWebSocketHandler chatWebSocketHandler;
    private final AgentAuthInterceptor agentAuthInterceptor;

    public WebSocketConfig(ChatWebSocketHandler chatWebSocketHandler,
                           AgentAuthInterceptor agentAuthInterceptor) {
        this.chatWebSocketHandler = chatWebSocketHandler;
        this.agentAuthInterceptor = agentAuthInterceptor;
    }

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        registry.addHandler(chatWebSocketHandler, "/ws/chat")
                .addInterceptors(agentAuthInterceptor)
                .setAllowedOriginPatterns("*");
    }

    @Bean
    public ServletServerContainerFactoryBean createWebSocketContainer() {
        ServletServerContainerFactoryBean container = new ServletServerContainerFactoryBean();
        container.setMaxTextMessageBufferSize(MAX_MESSAGE_BUFFER_BYTES);
        container.setMaxBinaryMessageBufferSize(MAX_MESSAGE_BUFFER_BYTES);
        return container;
    }
}
