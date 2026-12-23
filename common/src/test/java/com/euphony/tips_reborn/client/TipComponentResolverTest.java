package com.euphony.tips_reborn.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class TipComponentResolverTest {

    @Test
    void preservesModern2612ClickEventVariantsWithoutMutatingInput() {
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
        assertFalse(normalized.has("clickEvent"));
        JsonObject rootClick = normalized.getAsJsonObject("click_event");
        assertNotNull(rootClick);
        assertEquals("open_url", rootClick.get("action").getAsString());
        assertEquals("https://example.com/wiki", rootClick.get("url").getAsString());

        JsonArray extra = normalized.getAsJsonArray("extra");
        assertEquals(3, extra.size());

        JsonObject runClick = extra.get(0).getAsJsonObject().getAsJsonObject("click_event");
        assertEquals("run_command", runClick.get("action").getAsString());
        assertEquals("/help", runClick.get("command").getAsString());

        JsonObject fileClick = extra.get(1).getAsJsonObject().getAsJsonObject("click_event");
        assertEquals("open_file", fileClick.get("action").getAsString());
        assertEquals("/tmp/file.txt", fileClick.get("path").getAsString());

        JsonObject pageClick = extra.get(2).getAsJsonObject().getAsJsonObject("click_event");
        assertEquals("change_page", pageClick.get("action").getAsString());
        assertEquals(3, pageClick.get("page").getAsInt());
    }

    @Test
    void normalizesLegacyCamelCaseClickEventAndHoverEventIntoModern2612Schema() {
        String rawJson = """
                [
                  "Prefix ",
                  {
                    "text": "Hover me",
                    "hoverEvent": {
                      "action": "show_text",
                      "contents": {
                        "text": "Nested",
                        "clickEvent": { "action": "open_url", "value": "https://example.org" }
                      }
                    }
                  },
                  {
                    "text": "Page",
                    "clickEvent": { "action": "change_page", "value": "5" }
                  }
                ]
                """;
        JsonElement original = JsonParser.parseString(rawJson);
        JsonArray normalized = TipComponentResolver.normalizeComponentJson(original).getAsJsonArray();

        assertEquals("Prefix ", normalized.get(0).getAsString());
        JsonObject second = normalized.get(1).getAsJsonObject();
        assertFalse(second.has("hoverEvent"));
        JsonObject hover = second.getAsJsonObject("hover_event");
        assertNotNull(hover);
        assertEquals("show_text", hover.get("action").getAsString());
        assertFalse(hover.has("contents"));
        JsonObject nestedClick = hover.getAsJsonObject("value").getAsJsonObject("click_event");
        assertEquals("https://example.org", nestedClick.get("url").getAsString());

        JsonObject pageClick = normalized.get(2).getAsJsonObject().getAsJsonObject("click_event");
        assertEquals("change_page", pageClick.get("action").getAsString());
        assertEquals(5, pageClick.get("page").getAsInt());
    }

    @Test
    void normalizesLegacyCopyToClipboardClickEvent() {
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

        JsonObject clickEvent = normalized.getAsJsonObject("click_event");
        assertNotNull(clickEvent);
        assertEquals("copy_to_clipboard", clickEvent.get("action").getAsString());
        assertEquals("copied-text", clickEvent.get("value").getAsString());
    }
}
