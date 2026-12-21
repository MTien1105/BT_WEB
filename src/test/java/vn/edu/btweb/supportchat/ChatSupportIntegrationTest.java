package vn.edu.btweb.supportchat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.*;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketHttpHeaders;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.handler.TextWebSocketHandler;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ChatSupportIntegrationTest {

    @LocalServerPort
    private int port;

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void shouldSeparateCustomerAndAgentPages() {
        ResponseEntity<String> customerHome = restTemplate.getForEntity("/", String.class);
        assertThat(customerHome.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(customerHome.getBody()).doesNotContain("/agent");

        assertThat(restTemplate.getForEntity("/customer", String.class).getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(restTemplate.getForEntity("/agent/login", String.class).getStatusCode()).isEqualTo(HttpStatus.OK);

        // Không có phiên đăng nhập -> /agent phải bị chuyển hướng về /agent/login
        ResponseEntity<String> unauthAgent = restTemplate.getForEntity("/agent", String.class);
        assertThat(unauthAgent.getBody()).contains("Đăng nhập nhân viên");
    }

    @Test
    void shouldRejectUnauthenticatedAgentWebSocket() {
        StandardWebSocketClient client = new StandardWebSocketClient();
        assertThatThrownBy(() -> client.execute(new TextWebSocketHandler() {},
                "ws://localhost:" + port + "/ws/chat?role=agent").get(3, TimeUnit.SECONDS))
                .isNotNull();
    }

    @Test
    void shouldExchangeMessagesBetweenCustomerAndLoggedInAgent() throws Exception {
        // 1. Đăng nhập tài khoản nhân viên CSKH để lấy session cookie (không auto-follow redirect)
        HttpClient httpClient = HttpClient.newBuilder()
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
        HttpRequest loginRequest = HttpRequest.newBuilder()
                .uri(URI.create("http://localhost:" + port + "/agent/login"))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString("username=admin&password=123456"))
                .build();
        HttpResponse<String> loginRes = httpClient.send(loginRequest, HttpResponse.BodyHandlers.ofString());
        assertThat(loginRes.statusCode()).isEqualTo(302);
        List<String> setCookies = loginRes.headers().allValues("set-cookie");
        assertThat(setCookies).isNotEmpty();
        String sessionCookie = setCookies.get(0).split(";", 2)[0];

        StandardWebSocketClient client = new StandardWebSocketClient();
        BlockingQueue<JsonNode> customerInbox = new LinkedBlockingQueue<>();
        BlockingQueue<JsonNode> agentInbox = new LinkedBlockingQueue<>();

        WebSocketSession customerWs = client.execute(new TextWebSocketHandler() {
            @Override
            protected void handleTextMessage(WebSocketSession session, TextMessage message) throws Exception {
                customerInbox.add(objectMapper.readTree(message.getPayload()));
            }
        }, "ws://localhost:" + port + "/ws/chat?role=customer").get(5, TimeUnit.SECONDS);

        WebSocketHttpHeaders wsHeaders = new WebSocketHttpHeaders();
        wsHeaders.add(HttpHeaders.COOKIE, sessionCookie);

        WebSocketSession agentWs = client.execute(new TextWebSocketHandler() {
            @Override
            protected void handleTextMessage(WebSocketSession session, TextMessage message) throws Exception {
                agentInbox.add(objectMapper.readTree(message.getPayload()));
            }
        }, wsHeaders, URI.create("ws://localhost:" + port + "/ws/chat?role=agent")).get(5, TimeUnit.SECONDS);

        try {
            customerWs.sendMessage(new TextMessage(objectMapper.writeValueAsString(Map.of(
                    "action", "JOIN_ROOM",
                    "sessionCode", "CS-DEMO01"
            ))));
            assertThat(pollByType(customerInbox, "ROOM_JOINED")).isNotNull();

            agentWs.sendMessage(new TextMessage(objectMapper.writeValueAsString(Map.of(
                    "action", "JOIN_ROOM",
                    "sessionCode", "CS-DEMO01"
            ))));
            assertThat(pollByType(agentInbox, "ROOM_JOINED")).isNotNull();

            agentWs.sendMessage(new TextMessage(objectMapper.writeValueAsString(Map.of(
                    "action", "CHAT",
                    "sessionCode", "CS-DEMO01",
                    "content", "Đơn #DH2026 đang được giao hôm nay bạn nhé!"
            ))));

            JsonNode chatMsg = pollByType(customerInbox, "CHAT");
            assertThat(chatMsg).isNotNull();
            assertThat(chatMsg.path("message").path("senderName").asText()).isEqualTo("CSKH Minh Anh");
            assertThat(chatMsg.path("message").path("content").asText())
                    .isEqualTo("Đơn #DH2026 đang được giao hôm nay bạn nhé!");

            // Đọc bỏ tin nhắn CHAT cũ vừa được broadcast lại cho chính agent
            assertThat(pollByType(agentInbox, "CHAT")).isNotNull();

            // Kiểm tra khách hàng gửi ảnh minh chứng qua WebSocket
            String samplePng = "data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg==";
            customerWs.sendMessage(new TextMessage(objectMapper.writeValueAsString(Map.of(
                    "action", "CHAT",
                    "sessionCode", "CS-DEMO01",
                    "senderName", "Nguyễn Minh Tuấn",
                    "content", "Ảnh hóa đơn của mình ạ",
                    "attachmentName", "hoa-don.png",
                    "attachmentType", "image/png",
                    "attachmentData", samplePng
            ))));

            JsonNode mediaMsg = pollByType(agentInbox, "CHAT");
            assertThat(mediaMsg).isNotNull();
            assertThat(mediaMsg.path("message").path("attachmentName").asText()).isEqualTo("hoa-don.png");
            assertThat(mediaMsg.path("message").path("attachmentType").asText()).isEqualTo("image/png");
            assertThat(mediaMsg.path("message").path("attachmentData").asText()).isEqualTo(samplePng);
        } finally {
            customerWs.close();
            agentWs.close();
        }
    }

    private JsonNode pollByType(BlockingQueue<JsonNode> queue, String expectedType) throws InterruptedException {
        long deadline = System.currentTimeMillis() + 5000;
        while (System.currentTimeMillis() < deadline) {
            JsonNode msg = queue.poll(250, TimeUnit.MILLISECONDS);
            if (msg != null && expectedType.equals(msg.path("type").asText())) {
                return msg;
            }
        }
        return null;
    }
}
