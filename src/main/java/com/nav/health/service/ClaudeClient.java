package com.nav.health.service;

import com.nav.health.Json;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.*;
import java.util.function.Function;

/**
 * Small client for the Anthropic Messages API, used for translation, summaries and the care guide.
 * Reads the key from the ANTHROPIC_API_KEY environment variable; the model can be changed with NAV_MODEL.
 */
public final class ClaudeClient {
    private final String apiKey;
    private final String model;
    private final String url = Optional.ofNullable(System.getenv("ANTHROPIC_BASE_URL"))
            .filter(s -> !s.isBlank()).orElse("https://api.anthropic.com").replaceAll("/+$", "") + "/v1/messages";
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(15)).build();

    public ClaudeClient(String apiKey, String model) {
        this.apiKey = apiKey;
        this.model = model;
    }

    public static ClaudeClient fromEnv() {
        String key = System.getenv("ANTHROPIC_API_KEY");
        String model = Optional.ofNullable(System.getenv("NAV_MODEL")).filter(s -> !s.isBlank()).orElse("claude-sonnet-5-5");
        return new ClaudeClient(key, model);
    }

    public boolean enabled() { return apiKey != null && !apiKey.isBlank(); }

    public String model() { return model; }

    /** A tool the model may call. handler receives the tool input and returns a JSON-friendly result. */
    public record Tool(String name, String description, Map<String, Object> inputSchema,
                       Function<Map<String, Object>, Object> handler) {}

    /** One-shot request: a system prompt and a single user message. */
    public String complete(String system, String user, int maxTokens) {
        List<Map<String, Object>> msgs = new ArrayList<>();
        msgs.add(msg("user", user));
        return chat(system, msgs, List.of(), maxTokens);
    }

    /**
     * Multi-turn request with optional tools. Runs the tool loop: whenever the model asks for a tool,
     * the handler runs here and its result is sent back, up to 5 rounds.
     */
    @SuppressWarnings("unchecked")
    public String chat(String system, List<Map<String, Object>> messages, List<Tool> tools, int maxTokens) {
        if (!enabled()) throw new IllegalStateException("AI features are off: set the ANTHROPIC_API_KEY environment variable.");
        List<Map<String, Object>> convo = new ArrayList<>(messages);
        for (int round = 0; round < 5; round++) {
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("model", model);
            body.put("max_tokens", maxTokens);
            body.put("system", system);
            body.put("messages", convo);
            if (!tools.isEmpty()) {
                List<Object> defs = new ArrayList<>();
                for (Tool t : tools) {
                    Map<String, Object> d = new LinkedHashMap<>();
                    d.put("name", t.name());
                    d.put("description", t.description());
                    d.put("input_schema", t.inputSchema());
                    defs.add(d);
                }
                body.put("tools", defs);
            }
            Map<String, Object> resp = post(body);
            List<Object> content = resp.get("content") instanceof List<?> l ? (List<Object>) l : List.of();

            StringBuilder text = new StringBuilder();
            List<Map<String, Object>> toolResults = new ArrayList<>();
            for (Object o : content) {
                Map<String, Object> block = (Map<String, Object>) o;
                String type = Json.str(block, "type", "");
                if (type.equals("text")) text.append(Json.str(block, "text", ""));
                else if (type.equals("tool_use")) {
                    String name = Json.str(block, "name", "");
                    Map<String, Object> input = block.get("input") instanceof Map<?, ?> in ? (Map<String, Object>) in : Map.of();
                    Object result;
                    boolean isError = false;
                    try {
                        Tool tool = tools.stream().filter(t -> t.name().equals(name)).findFirst()
                                .orElseThrow(() -> new IllegalArgumentException("Unknown tool " + name));
                        result = tool.handler().apply(input);
                    } catch (Exception e) {
                        result = Map.of("error", String.valueOf(e.getMessage()));
                        isError = true;
                    }
                    Map<String, Object> tr = new LinkedHashMap<>();
                    tr.put("type", "tool_result");
                    tr.put("tool_use_id", Json.str(block, "id", ""));
                    tr.put("content", Json.write(result));
                    if (isError) tr.put("is_error", true);
                    toolResults.add(tr);
                }
            }
            if (!"tool_use".equals(Json.str(resp, "stop_reason", "")) || toolResults.isEmpty()) {
                return text.toString().trim();
            }
            Map<String, Object> assistant = new LinkedHashMap<>();
            assistant.put("role", "assistant");
            assistant.put("content", content);
            convo.add(assistant);
            Map<String, Object> user = new LinkedHashMap<>();
            user.put("role", "user");
            user.put("content", toolResults);
            convo.add(user);
        }
        return "Sorry — I couldn't finish that answer. Please try asking again more simply.";
    }

    private Map<String, Object> post(Map<String, Object> body) {
        HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(90))
                .header("x-api-key", apiKey)
                .header("anthropic-version", "2023-06-01")
                .header("content-type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(Json.write(body)))
                .build();
        try {
            HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString());
            if (res.statusCode() == 429) throw new AiException(429, "Too many requests — wait a moment and try again.");
            if (res.statusCode() >= 400) {
                String msg = res.body();
                try {
                    Object err = Json.parseObject(res.body()).get("error");
                    if (err instanceof Map<?, ?> em && em.get("message") != null) msg = String.valueOf(em.get("message"));
                } catch (Exception ignored) {}
                throw new AiException(502, "The AI service returned an error: " + msg);
            }
            return Json.parseObject(res.body());
        } catch (AiException e) {
            throw e;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AiException(503, "Request interrupted.");
        } catch (Exception e) {
            throw new AiException(503, "Couldn't reach the AI service: " + e.getMessage());
        }
    }

    public static Map<String, Object> msg(String role, String content) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("role", role);
        m.put("content", content);
        return m;
    }

    /** An error with an HTTP status to send back to the browser. */
    public static final class AiException extends RuntimeException {
        public final int status;
        public AiException(int status, String message) { super(message); this.status = status; }
    }
}
