package vn.edu.btweb.supportchat.service;

import org.springframework.stereotype.Service;

import java.util.Map;

/**
 * Quản lý tài khoản nhân viên CSKH đăng nhập vào cổng nội bộ /agent.
 */
@Service
public class AgentAccountService {

    public static final String SESSION_AGENT_USER = "AGENT_USERNAME";
    public static final String SESSION_AGENT_NAME = "AGENT_DISPLAY_NAME";

    private record AgentAccount(String password, String displayName) {}

    private static final Map<String, AgentAccount> ACCOUNTS = Map.of(
            "admin", new AgentAccount("123456", "CSKH Minh Anh"),
            "lananh", new AgentAccount("123456", "CSKH Lan Anh"),
            "quocbao", new AgentAccount("123456", "CSKH Quốc Bảo")
    );

    public String authenticate(String username, String password) {
        if (username == null || password == null) {
            return null;
        }
        AgentAccount account = ACCOUNTS.get(username.trim().toLowerCase());
        if (account != null && account.password().equals(password)) {
            return account.displayName();
        }
        return null;
    }
}
