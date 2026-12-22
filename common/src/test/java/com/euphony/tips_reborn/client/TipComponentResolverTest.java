package com.euphony.tips_reborn.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class TipComponentResolverTest {

    @Test
    void normalizesModernClickEventVariantsWithoutMutatingInput() {
        String rawJson = """
                {
                  "text": "Visit Wiki",
                  "click_event": {
                    "action": "open_url",
                    "url": "https://example.com/wiki"
                  },
                  "extra": [
                    {
                      "text": "Run",
                      "click_event": { "action": "run_command", "command": "/help" }
                    },
                    {
                      "text": "File",
                      "click_event": { "action": "open_file", "path": "/tmp/file.txt" }
                    },
                    {
                      "text": "Page",
                      "click_event": { "action": "change_page", "page": 3 }
                    }
                  ]
                }
                """;
        JsonElement original = JsonParser.parseString(rawJson);
        String originalSnapshot = original.toString();

        JsonElement normalizedEl = TipComponentResolver.normalizeComponentJson(original);
        assertEquals(originalSnapshot, original.toString(), "Input JsonElement must not be mutated");

        JsonObject normalized = normalizedEl.getAsJsonObject();
        assertFalse(normalized.has("click_event"));
        JsonObject rootClick = normalized.getAsJsonObject("clickEvent");
        assertNotNull(rootClick);
        assertEquals("open_url", rootClick.get("action").getAsString());
        assertEquals("https://example.com/wiki", rootClick.get("value").getAsString());
        assertFalse(rootClick.has("url"));

        JsonArray extra = normalized.getAsJsonArray("extra");
        assertEquals(3, extra.size());

        JsonObject runClick = extra.get(0).getAsJsonObject().getAsJsonObject("clickEvent");
        assertEquals("run_command", runClick.get("action").getAsString());
        assertEquals("/help", runClick.get("value").getAsString());

        JsonObject fileClick = extra.get(1).getAsJsonObject().getAsJsonObject("clickEvent");
        assertEquals("open_file", fileClick.get("action").getAsString());
        assertEquals("/tmp/file.txt", fileClick.get("value").getAsString());

        JsonObject pageClick = extra.get(2).getAsJsonObject().getAsJsonObject("clickEvent");
        assertEquals("change_page", pageClick.get("action").getAsString());
        assertTrue(pageClick.get("value").getAsJsonPrimitive().isString());
        assertEquals("3", pageClick.get("value").getAsString());
    }

    @Test
    void normalizesHoverEventAndNestedComponentsInArrays() {
        String rawJson = """
                [
                  "Prefix ",
                  {
                    "text": "Hover me",
                    "hover_event": {
                      "action": "show_text",
                      "contents": {
                        "text": "Nested",
                        "click_event": { "action": "open_url", "url": "https://example.org" }
                      }
                    }
                  }
                ]
                """;
        JsonElement original = JsonParser.parseString(rawJson);
        JsonArray normalized = TipComponentResolver.normalizeComponentJson(original).getAsJsonArray();

        assertEquals("Prefix ", normalized.get(0).getAsString());
        JsonObject second = normalized.get(1).getAsJsonObject();
        assertFalse(second.has("hover_event"));
        JsonObject hover = second.getAsJsonObject("hoverEvent");
        assertNotNull(hover);
        assertEquals("show_text", hover.get("action").getAsString());
        JsonObject nestedClick = hover.getAsJsonObject("contents").getAsJsonObject("clickEvent");
        assertEquals("https://example.org", nestedClick.get("value").getAsString());
    }

    @Test
    void preservesNative1211ClickEventDirectly() {
        String rawJson = """
                {
                  "text": "Legacy Click",
                  "clickEvent": {
                    "action": "copy_to_clipboard",
                    "value": "copied-text"
                  }
                }
                """;
        JsonElement original = JsonParser.parseString(rawJson);
        JsonObject normalized = TipComponentResolver.normalizeComponentJson(original).getAsJsonObject();

        JsonObject clickEvent = normalized.getAsJsonObject("clickEvent");
        assertNotNull(clickEvent);
        assertEquals("copy_to_clipboard", clickEvent.get("action").getAsString());
        assertEquals("copied-text", clickEvent.get("value").getAsString());
    }
}
