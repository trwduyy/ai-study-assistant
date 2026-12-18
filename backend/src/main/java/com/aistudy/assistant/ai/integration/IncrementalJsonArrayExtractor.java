package com.aistudy.assistant.ai.integration;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;

import java.util.Objects;
import java.util.function.Consumer;

/**
 * Lightweight streaming JSON parser that extracts completed objects from a target array property
 * (such as {@code "questions"}, {@code "cards"}, or {@code "items"}) across arbitrary text deltas.
 */
@Slf4j
public class IncrementalJsonArrayExtractor implements Consumer<String> {

    private final ObjectMapper objectMapper;
    private final String targetArrayKey;
    private final Consumer<JsonNode> onItemCompleted;

    private boolean inString = false;
    private boolean escaping = false;
    private int braceDepth = 0;
    private int bracketDepth = 0;

    private boolean inTargetArray = false;
    private int targetArrayBraceDepth = 1;
    private boolean targetArrayCompleted = false;

    private boolean capturingRootKey = false;
    private boolean rootExpectingKey = false;
    private boolean rootExpectingColon = false;
    private boolean rootReadingValue = false;
    private String pendingRootKey = null;
    private final StringBuilder keyBuffer = new StringBuilder();

    private StringBuilder currentItemBuffer = null;
    private int extractedCount = 0;

    public IncrementalJsonArrayExtractor(
            ObjectMapper objectMapper,
            String targetArrayKey,
            Consumer<JsonNode> onItemCompleted) {
        this.objectMapper = Objects.requireNonNull(objectMapper, "objectMapper must not be null");
        this.targetArrayKey = targetArrayKey;
        this.onItemCompleted = Objects.requireNonNull(onItemCompleted, "onItemCompleted must not be null");
    }

    @Override
    public void accept(String delta) {
        feed(delta);
    }

    public void feed(String delta) {
        if (delta == null || delta.isEmpty() || targetArrayCompleted) {
            return;
        }

        for (int i = 0; i < delta.length(); i++) {
            if (targetArrayCompleted) {
                return;
            }
            char ch = delta.charAt(i);

            if (currentItemBuffer != null) {
                processInsideItem(ch);
                continue;
            }

            if (inTargetArray) {
                processInsideTargetArray(ch);
                continue;
            }

            processBeforeTargetArray(ch);
        }
    }

    public int getExtractedCount() {
        return extractedCount;
    }

    private void processInsideItem(char ch) {
        currentItemBuffer.append(ch);

        if (inString) {
            if (escaping) {
                escaping = false;
            } else if (ch == '\\') {
                escaping = true;
            } else if (ch == '"') {
                inString = false;
            }
            return;
        }

        switch (ch) {
            case '"' -> inString = true;
            case '{' -> braceDepth++;
            case '}' -> {
                braceDepth--;
                if (braceDepth == targetArrayBraceDepth) {
                    String itemJson = currentItemBuffer.toString();
                    currentItemBuffer = null;
                    parseAndEmit(itemJson);
                }
            }
            case '[' -> bracketDepth++;
            case ']' -> {
                if (bracketDepth > 0) {
                    bracketDepth--;
                }
            }
            default -> {
            }
        }
    }

    private void processInsideTargetArray(char ch) {
        if (inString) {
            if (escaping) {
                escaping = false;
            } else if (ch == '\\') {
                escaping = true;
            } else if (ch == '"') {
                inString = false;
            }
            return;
        }

        switch (ch) {
            case '"' -> inString = true;
            case '{' -> {
                braceDepth++;
                currentItemBuffer = new StringBuilder(256);
                currentItemBuffer.append(ch);
            }
            case '[' -> bracketDepth++;
            case ']' -> {
                if (bracketDepth > 0) {
                    bracketDepth--;
                }
                if (bracketDepth == 0) {
                    inTargetArray = false;
                    targetArrayCompleted = true;
                }
            }
            default -> {
            }
        }
    }

    private void processBeforeTargetArray(char ch) {
        if (inString) {
            if (capturingRootKey) {
                if (escaping) {
                    keyBuffer.append(ch);
                    escaping = false;
                } else if (ch == '\\') {
                    keyBuffer.append(ch);
                    escaping = true;
                } else if (ch == '"') {
                    inString = false;
                    capturingRootKey = false;
                    pendingRootKey = decodeJsonKey(keyBuffer.toString());
                    keyBuffer.setLength(0);
                    rootExpectingKey = false;
                    rootExpectingColon = true;
                } else {
                    keyBuffer.append(ch);
                }
            } else {
                if (escaping) {
                    escaping = false;
                } else if (ch == '\\') {
                    escaping = true;
                } else if (ch == '"') {
                    inString = false;
                }
            }
            return;
        }

        if (Character.isWhitespace(ch)) {
            return;
        }

        switch (ch) {
            case '"' -> {
                inString = true;
                if (braceDepth == 1 && bracketDepth == 0 && rootExpectingKey) {
                    capturingRootKey = true;
                    keyBuffer.setLength(0);
                }
            }
            case '{' -> {
                braceDepth++;
                if (braceDepth == 1 && bracketDepth == 0) {
                    rootExpectingKey = true;
                    rootExpectingColon = false;
                    rootReadingValue = false;
                    pendingRootKey = null;
                }
            }
            case '}' -> {
                if (braceDepth > 0) {
                    braceDepth--;
                }
                if (braceDepth == 1 && bracketDepth == 0) {
                    rootReadingValue = false;
                }
            }
            case '[' -> {
                if (braceDepth == 0 && bracketDepth == 0) {
                    bracketDepth++;
                    targetArrayBraceDepth = 0;
                    inTargetArray = true;
                } else if (braceDepth == 1
                        && bracketDepth == 0
                        && rootReadingValue
                        && targetArrayKey != null
                        && targetArrayKey.equals(pendingRootKey)) {
                    bracketDepth++;
                    targetArrayBraceDepth = 1;
                    inTargetArray = true;
                } else {
                    bracketDepth++;
                }
            }
            case ']' -> {
                if (bracketDepth > 0) {
                    bracketDepth--;
                }
            }
            case ':' -> {
                if (braceDepth == 1 && bracketDepth == 0 && rootExpectingColon) {
                    rootExpectingColon = false;
                    rootReadingValue = true;
                }
            }
            case ',' -> {
                if (braceDepth == 1 && bracketDepth == 0) {
                    rootExpectingKey = true;
                    rootExpectingColon = false;
                    rootReadingValue = false;
                    pendingRootKey = null;
                }
            }
            default -> {
            }
        }
    }

    private String decodeJsonKey(String rawKey) {
        if (rawKey.indexOf('\\') < 0) {
            return rawKey;
        }
        try {
            return objectMapper.readValue("\"" + rawKey + "\"", String.class);
        } catch (Exception ex) {
            return rawKey;
        }
    }

    private void parseAndEmit(String itemJson) {
        try {
            JsonNode itemNode = objectMapper.readTree(itemJson);
            if (itemNode != null && itemNode.isObject()) {
                extractedCount++;
                onItemCompleted.accept(itemNode);
            }
        } catch (Exception ex) {
            log.warn("Failed to parse streamed JSON item for key '{}': {}", targetArrayKey, ex.getMessage());
        }
    }
}
