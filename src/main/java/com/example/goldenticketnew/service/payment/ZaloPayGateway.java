package com.example.goldenticketnew.service.payment;

import com.example.goldenticketnew.exception.BadRequestException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.time.Duration;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

@Component
public class ZaloPayGateway {
    private static final String API = "https://sb-openapi.zalopay.vn/v2/";
    private static final Set<String> CHECKOUT_HOSTS = Set.of("qcgateway.zalopay.vn", "sbgateway.zalopay.vn");
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private final ObjectMapper json;
    private final int appId;
    private final String key;
    private final String returnUrl;

    public ZaloPayGateway(ObjectMapper json, @Value("${zalopay.sandbox.app-id:0}") int appId,
                          @Value("${zalopay.sandbox.key:}") String key,
                          @Value("${zalopay.sandbox.return-url:http://localhost:3000/payment-result}") String returnUrl) {
        this.json = json;
        this.appId = appId;
        this.key = key;
        this.returnUrl = returnUrl;
    }

    public String create(String reference, long amount, int validitySeconds, String origin) {
        requireConfigured();
        try {
            String user = "world-cinema";
            long timestamp = System.currentTimeMillis();
            String item = "[]";
            String embed = json.writeValueAsString(Map.of("redirecturl", returnUrlFor(origin, reference)));
            String payload = String.join("|", String.valueOf(appId), reference, user, String.valueOf(amount),
                    String.valueOf(timestamp), embed, item);
            Map<String, Object> order = new LinkedHashMap<>();
            order.put("app_id", appId);
            order.put("app_trans_id", reference);
            order.put("app_user", user);
            order.put("amount", amount);
            order.put("app_time", timestamp);
            order.put("embed_data", embed);
            order.put("item", item);
            order.put("description", "World Cinema - Thanh toan ve (sandbox)");
            order.put("expire_duration_seconds", validitySeconds);
            order.put("bank_code", "");
            order.put("mac", sign(payload));

            JsonNode result = send("create", order);
            if (result.path("return_code").asInt() != 1) {
                throw unavailable("ZaloPay Sandbox chưa tạo được đơn thanh toán.");
            }

            String url = result.path("order_url").asText();
            URI uri = URI.create(url);
            if (!"https".equals(uri.getScheme()) || uri.getHost() == null || !CHECKOUT_HOSTS.contains(uri.getHost())
                    || uri.getUserInfo() != null || (uri.getPort() != -1 && uri.getPort() != 443)) {
                throw unavailable("ZaloPay trả về địa chỉ thanh toán không hợp lệ.");
            }
            return url;
        } catch (IOException | IllegalArgumentException e) {
            throw unavailable("Không đọc được phản hồi từ ZaloPay Sandbox.");
        }
    }

    private String returnUrlFor(String origin, String reference) {
        String destination = returnUrl + "?order=" + reference;
        // Cổng sandbox trả về localhost. Giữ dấu hiệu để trang này khôi phục phiên 127.0.0.1 cùng cổng.
        URI configured = URI.create(returnUrl);
        if (origin != null && "http".equals(configured.getScheme()) && configured.getPort() > 0
                && "localhost".equals(configured.getHost())
                && origin.equals("http://127.0.0.1:" + configured.getPort())) {
            return destination + "&localSession=ipv4";
        }
        return destination;
    }

    public PaymentStatus query(String reference) {
        requireConfigured();
        JsonNode result = send("query", Map.of("app_id", appId, "app_trans_id", reference,
                "mac", sign(appId + "|" + reference + "|" + key)));
        return new PaymentStatus(result.path("return_code").asInt(), result.path("sub_return_code").asInt(),
                result.path("amount").asLong(-1), result.path("zp_trans_id").asText());
    }

    private JsonNode send(String operation, Map<String, Object> data) {
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(API + operation))
                    .timeout(Duration.ofSeconds(12)).header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(data))).build();
            HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) {
                throw unavailable("ZaloPay Sandbox chưa sẵn sàng. Vui lòng thử lại.");
            }
            return json.readTree(response.body());
        } catch (IOException e) {
            throw unavailable("Không kết nối được ZaloPay Sandbox. Vui lòng thử lại.");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw unavailable("Kết nối ZaloPay Sandbox bị gián đoạn.");
        }
    }

    private void requireConfigured() {
        if (appId <= 0 || key.isBlank()) {
            throw new BadRequestException("ZaloPay Sandbox chưa được cấu hình.");
        }
    }

    private String sign(String payload) {
        try {
            Mac signer = Mac.getInstance("HmacSHA256");
            signer.init(new SecretKeySpec(key.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(signer.doFinal(payload.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Không thể ký yêu cầu ZaloPay.", e);
        }
    }

    private ResponseStatusException unavailable(String message) {
        return new ResponseStatusException(HttpStatus.BAD_GATEWAY, message);
    }

    public record PaymentStatus(int code, int subCode, long amount, String transactionId) {
        public boolean paid() {
            return code == 1;
        }

        public boolean expired() {
            return code == 2 && subCode == -54;
        }
    }
}
