package com.aistudy.assistant.ai.integration;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class IncrementalJsonArrayExtractorTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    @DisplayName("Extracts quiz items across arbitrary UTF-8 and mid-word chunk splits")
    void feed_ArbitraryChunkBoundariesAndVietnameseUtf8_ExtractsEachObjectImmediately() {
        List<JsonNode> extracted = new ArrayList<>();
        IncrementalJsonArrayExtractor extractor = new IncrementalJsonArrayExtractor(
                objectMapper, "questions", extracted::add
        );

        String payload = """
                {
                  "questions": [
                    {
                      "content": "Giao thức TCP sử dụng cơ chế nào để kiểm soát luồng?",
                      "explanation": "Sliding Window giúp điều tiết tốc độ gửi.",
                      "options": [
                        {"label": "A", "content": "Cửa sổ trượt (Sliding Window)", "isCorrect": true},
                        {"label": "B", "content": "Bắt tay hai bước", "isCorrect": false}
                      ]
                    },
                    {
                      "content": "Ý nghĩa của cờ SYN trong TCP là gì?",
                      "explanation": "SYN dùng để đồng bộ số thứ tự khi thiết lập kết nối.",
                      "options": [
                        {"label": "A", "content": "Khởi tạo kết nối", "isCorrect": true},
                        {"label": "B", "content": "Đóng kết nối", "isCorrect": false}
                      ]
                    }
                  ]
                }
                """;

        // Split every 5 characters (cuts across UTF-8 Vietnamese words, keys, and nested braces)
        int step = 5;
        for (int i = 0; i < payload.length(); i += step) {
            extractor.feed(payload.substring(i, Math.min(i + step, payload.length())));
        }

        assertEquals(2, extracted.size());
        assertEquals(2, extractor.getExtractedCount());
        assertEquals("Giao thức TCP sử dụng cơ chế nào để kiểm soát luồng?", extracted.get(0).get("content").asText());
        assertEquals("Cửa sổ trượt (Sliding Window)", extracted.get(0).get("options").get(0).get("content").asText());
        assertEquals("Ý nghĩa của cờ SYN trong TCP là gì?", extracted.get(1).get("content").asText());
    }

    @Test
    @DisplayName("Handles braces, brackets, escaped quotes, and backslashes inside strings without premature object closure")
    void feed_BracesAndEscapesInsideStrings_DoesNotBreakDepthTracking() {
        List<JsonNode> extracted = new ArrayList<>();
        IncrementalJsonArrayExtractor extractor = new IncrementalJsonArrayExtractor(
                objectMapper, "cards", extracted::add
        );

        String[] chunks = {
                "```json\n{\"cards\":[{\"front\":\"Cho tập A = {1, 2, 3} và \\\"B\\\" = [x, y] ",
                "cùng đường dẫn C:\\\\\",",
                "\"back\":\"Ký hiệu { } và \\\"nháy kép\\\" không làm hỏng cấu trúc\"},",
                "{\"front\":\"Thẻ 2 \\",
                "\"đặc biệt\\\"\",\"back\":\"Giá trị {nested: true}\"}]}\n```"
        };

        for (int i = 0; i < chunks.length; i++) {
            extractor.feed(chunks[i]);
            if (i < 2) {
                assertEquals(0, extracted.size(), "First card must not emit until closing brace");
            } else if (i == 2) {
                assertEquals(1, extracted.size(), "First card should emit immediately when its closing brace arrives");
            }
        }

        assertEquals(2, extracted.size());
        assertEquals("Cho tập A = {1, 2, 3} và \"B\" = [x, y] cùng đường dẫn C:\\",
                extracted.get(0).get("front").asText());
        assertEquals("Ký hiệu { } và \"nháy kép\" không làm hỏng cấu trúc",
                extracted.get(0).get("back").asText());
        assertEquals("Thẻ 2 \"đặc biệt\"", extracted.get(1).get("front").asText());
    }

    @Test
    @DisplayName("Ignores fake array or key strings inside earlier fields and nested objects")
    void feed_TargetKeyMentionedInPriorStringOrNestedObject_ExtractsOnlyTargetRootArray() {
        List<JsonNode> extracted = new ArrayList<>();
        IncrementalJsonArrayExtractor extractor = new IncrementalJsonArrayExtractor(
                objectMapper, "items", extracted::add
        );

        String json = """
                {
                  "rationale": "Ưu tiên \\"items\\": [{\\"title\\":\\"giả\\"}] vì lịch bận {08:00}.",
                  "metadata": {
                    "items": [
                      {"title": "nested fake"}
                    ]
                  },
                  "tags": ["a", "b"],
                  "items": [
                    {
                      "title": "Ôn tập Chương 1",
                      "plannedStart": "2026-12-15T08:00:00Z",
                      "plannedEnd": "2026-12-15T09:30:00Z"
                    },
                    {
                      "title": "Làm quiz TCP",
                      "plannedStart": "2026-12-16T14:00:00Z",
                      "plannedEnd": "2026-12-16T15:00:00Z"
                    }
                  ]
                }
                """;

        // Feed in 7-char chunks
        for (int i = 0; i < json.length(); i += 7) {
            extractor.feed(json.substring(i, Math.min(i + 7, json.length())));
        }

        assertEquals(2, extracted.size());
        assertEquals("Ôn tập Chương 1", extracted.get(0).get("title").asText());
        assertEquals("Làm quiz TCP", extracted.get(1).get("title").asText());
    }
}
