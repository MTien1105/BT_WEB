package vn.edu.btweb.supportchat.controller;

import jakarta.servlet.http.HttpSession;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import vn.edu.btweb.supportchat.service.AgentAccountService;

@Controller
public class PageController {

    private final AgentAccountService agentAccountService;

    public PageController(AgentAccountService agentAccountService) {
        this.agentAccountService = agentAccountService;
    }

    /** Trang chính dành riêng cho Khách hàng (không hiển thị lối vào cổng nhân viên). */
    @GetMapping("/")
    public String home() {
        return "customer";
    }

    @GetMapping("/customer")
    public String customerChat() {
        return "customer";
    }

    /** Trang đăng nhập riêng cho nhân viên CSKH. */
    @GetMapping("/agent/login")
    public String agentLoginPage(HttpSession session) {
        if (session.getAttribute(AgentAccountService.SESSION_AGENT_USER) != null) {
            return "redirect:/agent";
        }
        return "agent-login";
    }

    @PostMapping("/agent/login")
    public String handleAgentLogin(@RequestParam String username,
                                   @RequestParam String password,
                                   HttpSession session,
                                   Model model) {
        String displayName = agentAccountService.authenticate(username, password);
        if (displayName == null) {
            model.addAttribute("error", "Tên đăng nhập hoặc mật khẩu không chính xác.");
            model.addAttribute("username", username);
            return "agent-login";
        }
        session.setAttribute(AgentAccountService.SESSION_AGENT_USER, username.trim().toLowerCase());
        session.setAttribute(AgentAccountService.SESSION_AGENT_NAME, displayName);
        return "redirect:/agent";
    }

    @PostMapping("/agent/logout")
    public String handleAgentLogout(HttpSession session) {
        session.invalidate();
        return "redirect:/agent/login";
    }

    /** Trang dashboard nội bộ: bắt buộc đăng nhập. */
    @GetMapping("/agent")
    public String agentDashboard(HttpSession session, Model model) {
        Object user = session.getAttribute(AgentAccountService.SESSION_AGENT_USER);
        if (user == null) {
            return "redirect:/agent/login";
        }
        model.addAttribute("agentName", session.getAttribute(AgentAccountService.SESSION_AGENT_NAME));
        return "agent";
    }
}
