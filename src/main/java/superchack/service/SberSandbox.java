package superchack.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.*;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.JsonNode;

import java.net.URI;
import java.util.*;

@Service
public class SberSandbox {
    private final RestClient http;
    private final String username;
    private final String password;
    private final String origin;

    public SberSandbox(@Value("${dormhub.sber-user:}") String username,
                       @Value("${dormhub.sber-password:}") String password,
                       @Value("${dormhub.public-url:http://localhost:8080}") String origin,
                       @Value("${dormhub.sber-endpoint:https://ecomtest.sberbank.ru/ecomm/gw/partner/api/v1}") URI endpoint) {
        if (!("https".equals(endpoint.getScheme()) && "ecomtest.sberbank.ru".equals(endpoint.getHost()))
                && !("http".equals(endpoint.getScheme()) && "127.0.0.1".equals(endpoint.getHost())))
            throw new IllegalArgumentException("Ожидался адрес тестового шлюза");
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(3000);
        factory.setReadTimeout(5000);
        http = RestClient.builder().baseUrl(endpoint.toString()).requestFactory(factory).build();
        this.username = username;
        this.password = password;
        this.origin = origin;
    }

    public record Order(UUID id, String url) {}

    public void requireConfigured() {
        if (username.isBlank() || password.isBlank()) throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE);
    }

    public Order register(UUID bill, long amount) {
        JsonNode response = call("register.do", Map.of("orderNumber", bill.toString(), "amount", amount,
                "currency", "643", "returnUrl", origin + "/?bill=" + bill, "failUrl", origin + "/?bill=" + bill));
        try {
            URI form = URI.create(response.path("formUrl").asString(""));
            if (!"https".equals(form.getScheme()) || !"ecomtest.sberbank.ru".equals(form.getHost()))
                throw invalid();
            return new Order(UUID.fromString(response.path("orderId").asString("")), form.toString());
        } catch (IllegalArgumentException ex) {
            throw invalid();
        }
    }

    public String status(UUID bill, long amount, UUID bankId) {
        Map<String,Object> reference = bankId == null ? Map.of("orderNumber", bill.toString()) : Map.of("orderId", bankId.toString());
        JsonNode response = call("getOrderStatusExtended.do", reference);
        if (!bill.toString().equals(response.path("orderNumber").asString(""))
                || amount != response.path("amount").asLong(-1)
                || !"643".equals(response.path("currency").asString(""))) throw invalid();
        return switch (response.path("orderStatus").asInt(-1)) {
            case 2 -> "PAID";
            case 3, 4, 6 -> "CLOSED";
            case 0, 1, 5 -> "PENDING";
            default -> throw invalid();
        };
    }

    private JsonNode call(String method, Map<String,Object> fields) {
        requireConfigured();
        var body = new HashMap<>(fields);
        body.put("userName", username);
        body.put("password", password);
        try {
            JsonNode result = http.post().uri("/" + method).contentType(MediaType.APPLICATION_JSON)
                    .body(body).retrieve().body(JsonNode.class);
            if (result == null || !"0".equals(result.path("errorCode").asString("0"))) throw invalid();
            return result;
        } catch (RestClientException ex) {
            throw invalid();
        }
    }

    private ResponseStatusException invalid() {
        return new ResponseStatusException(HttpStatus.BAD_GATEWAY);
    }
}
