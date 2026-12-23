package com.example.agent.a13;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MultimodalComputerUseTest {

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void buildsOpenAiCompatibleContentPartsAndValidatesImages() {
        MultimodalContent.ImagePart image = MultimodalContent.ImagePart.of("image/png", "iVBORw0KGgo=");
        ObjectNode message = MultimodalContent.userMessage(mapper, "请看截图并点击按钮",
                List.of(image));
        assertEquals("user", message.path("role").asText());
        JsonNode content = message.path("content");
        assertEquals(2, content.size());
        assertEquals("text", content.get(0).path("type").asText());
        assertEquals("请看截图并点击按钮", content.get(0).path("text").asText());
        assertEquals("image_url", content.get(1).path("type").asText());
        assertEquals("data:image/png;base64,iVBORw0KGgo=",
                content.get(1).path("image_url").path("url").asText());
        assertEquals("auto", content.get(1).path("image_url").path("detail").asText());

        MultimodalContent.ImagePart high = new MultimodalContent.ImagePart(
                "image/jpeg", "iVBORw0KGgo=", MultimodalContent.Detail.HIGH);
        assertEquals("high", high.detail().wire());
        assertThrows(IllegalArgumentException.class,
                () -> MultimodalContent.ImagePart.of("image/svg+xml", "iVBORw0KGgo="));
        assertThrows(IllegalArgumentException.class,
                () -> MultimodalContent.ImagePart.of("image/png", "not-base64!"));
        assertThrows(IllegalArgumentException.class,
                () -> MultimodalContent.userMessage(mapper, " ", List.of(image)));
    }

    @Test
    void mapsGridCoordinatesAndRejectsUnsafeComputerUseActions() {
        ComputerUseGuard guard = new ComputerUseGuard(1920, 1080, 1000, 1000, 120,
                Set.of("ENTER", "TAB", "ESC", "CTRL+L", "CTRL+A"));

        assertEquals(new ComputerUseGuard.PixelPoint(0, 0), guard.mapClick(0, 0));
        assertEquals(new ComputerUseGuard.PixelPoint(960, 540), guard.mapClick(500, 500));
        assertEquals(new ComputerUseGuard.PixelPoint(1918, 1079), guard.mapClick(999, 999));
        assertThrows(IllegalArgumentException.class, () -> guard.mapClick(-1, 0));
        assertThrows(IllegalArgumentException.class, () -> guard.mapClick(1000, 0));
        assertThrows(IllegalArgumentException.class, () -> guard.mapClick(0, 1000));

        assertEquals("hello\nworld", guard.validateType("hello\nworld"));
        assertThrows(IllegalArgumentException.class, () -> guard.validateType(""));
        assertThrows(IllegalArgumentException.class, () -> guard.validateType("x".repeat(121)));
        assertThrows(IllegalArgumentException.class, () -> guard.validateType("bad\u0000text"));
        assertThrows(IllegalArgumentException.class, () -> guard.validateType("bell\u0007"));

        assertEquals("CTRL+L", guard.validateKey("ctrl+l"));
        assertThrows(IllegalArgumentException.class, () -> guard.validateKey("CMD+Q"));
        assertThrows(IllegalArgumentException.class, () -> guard.validateKey(""));
        assertEquals(0, guard.validateWaitMillis(0));
        assertEquals(60_000, guard.validateWaitMillis(60_000));
        assertThrows(IllegalArgumentException.class, () -> guard.validateWaitMillis(-1));
        assertThrows(IllegalArgumentException.class, () -> guard.validateWaitMillis(60_001));

        assertThrows(IllegalArgumentException.class,
                () -> new ComputerUseGuard(0, 1080, 1000, 1000, 10, Set.of("ENTER")));
        assertThrows(IllegalArgumentException.class,
                () -> new ComputerUseGuard(1920, 1080, 1000, 1000, 10, Set.of()));
        assertThrows(IllegalArgumentException.class,
                () -> new ComputerUseGuard(1920, 1080, 1000, 1000, 10, Set.of(" ")));
        assertTrue(guard.validateKey("tab").equals("TAB"));
    }
}
