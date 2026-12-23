package com.example.agent.a11;

import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FrameworkCatalogTest {

    @Test
    void pinsTheSixVerifiedStableVersions() {
        Map<String, String> expected = Map.of(
                "spring-ai", "2.1.1",
                "langchain4j", "1.25.0",
                "openai-java", "5.10.0",
                "adk-java", "2.0.1",
                "embabel", "1.5.5",
                "langgraph4j", "1.9.15");

        Map<String, String> actual = FrameworkCatalog.verified().stream()
                .collect(Collectors.toMap(FrameworkProfile::id, FrameworkProfile::version));

        assertEquals(expected, actual);
        for (FrameworkProfile profile : FrameworkCatalog.verified()) {
            assertFalse(profile.version().toLowerCase().contains("beta"));
            assertFalse(profile.version().toLowerCase().contains("rc"));
            assertFalse(profile.version().toUpperCase().contains("SNAPSHOT"));
            assertTrue(profile.coordinate().contains(profile.version()));
        }
        assertEquals("org.springframework.ai:spring-ai-openai:2.1.1",
                FrameworkCatalog.SPRING_AI.coordinate());
    }

    @Test
    void jdk17ExcludesEmbabelButJdk21IncludesAll() {
        Set<String> jdk17 = FrameworkCatalog.compatibleWith(17).stream()
                .map(FrameworkProfile::id).collect(Collectors.toSet());
        assertEquals(Set.of("spring-ai", "langchain4j", "openai-java", "adk-java", "langgraph4j"),
                jdk17);
        assertEquals(21, FrameworkCatalog.EMBABEL.minJava());
        assertEquals(6, FrameworkCatalog.compatibleWith(21).size());
        assertEquals(5, FrameworkCatalog.compatibleWith(17).size());
    }

    @Test
    void lookupAndKindsAreConsistent() {
        assertEquals("langchain4j", FrameworkCatalog.byId("langchain4j").orElseThrow().id());
        assertTrue(FrameworkCatalog.byId("missing").isEmpty());
        assertEquals(1, FrameworkCatalog.ofKind(FrameworkProfile.Kind.MODEL_SDK).size());
        assertEquals(1, FrameworkCatalog.ofKind(FrameworkProfile.Kind.GRAPH).size());
        assertEquals("openai-java",
                FrameworkCatalog.ofKind(FrameworkProfile.Kind.MODEL_SDK).get(0).id());
        assertEquals("langgraph4j",
                FrameworkCatalog.ofKind(FrameworkProfile.Kind.GRAPH).get(0).id());
    }
}
