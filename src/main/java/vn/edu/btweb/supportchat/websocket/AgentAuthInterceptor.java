package vn.edu.btweb.supportchat.websocket;

import jakarta.servlet.http.HttpSession;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.http.server.ServletServerHttpRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.server.HandshakeInterceptor;
import vn.edu.btweb.supportchat.service.AgentAccountService;

import java.net.URI;
import java.util.Map;

/**
 * Kiểm tra quyền truy cập ngay tại bước bắt tay WebSocket (/ws/chat).
 * - role=customer: cho phép kết nối trực tiếp.
 * - role=agent: bắt buộc phải có HttpSession đã đăng nhập tại /agent/login.
 */
@Component
public class AgentAuthInterceptor implements HandshakeInterceptor {

    @Override
    public boolean beforeHandshake(ServerHttpRequest request, ServerHttpResponse response,
                                   WebSocketHandler wsHandler, Map<String, Object> attributes) {
        String role = getQueryParam(request.getURI(), "role");
        if (role == null || role.isBlank()) {
            role = "customer";
        }
        role = role.toLowerCase();
        attributes.put("role", role);

        if ("agent".equals(role)) {
            if (request instanceof ServletServerHttpRequest servletRequest) {
                HttpSession session = servletRequest.getServletRequest().getSession(false);
                if (session != null && session.getAttribute(AgentAccountService.SESSION_AGENT_USER) != null) {
                    String displayName = (String) session.getAttribute(AgentAccountService.SESSION_AGENT_NAME);
                    attributes.put("agentName", displayName != null ? displayName : "Nhân viên CSKH");
                    return true;
                }
            }
            response.setStatusCode(HttpStatus.UNAUTHORIZED);
            return false;
        }

        return true;
    }

    @Override
    public void afterHandshake(ServerHttpRequest request, ServerHttpResponse response,
                               WebSocketHandler wsHandler, Exception exception) {
    }

    private String getQueryParam(URI uri, String key) {
        if (uri == null || uri.getQuery() == null) return null;
        for (String pair : uri.getQuery().split("&")) {
            String[] kv = pair.split("=", 2);
            if (kv.length == 2 && kv[0].equals(key)) {
                return kv[1];
            }
        }
        return null;
    }
}
