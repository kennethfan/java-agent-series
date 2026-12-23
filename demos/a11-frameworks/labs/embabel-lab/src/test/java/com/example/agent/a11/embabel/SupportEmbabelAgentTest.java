package com.example.agent.a11.embabel;

import com.embabel.agent.api.annotation.AchievesGoal;
import com.embabel.agent.api.annotation.Action;
import com.embabel.agent.api.annotation.Agent;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SupportEmbabelAgentTest {

    @Test
    void annotationsDeclareAgentActionsAndGoal() {
        Agent agent = SupportEmbabelAgent.class.getAnnotation(Agent.class);
        assertNotNull(agent);
        assertEquals("support-agent", agent.name());

        Method[] methods = SupportEmbabelAgent.class.getDeclaredMethods();
        long actions = Arrays.stream(methods)
                .filter(method -> method.isAnnotationPresent(Action.class)).count();
        assertTrue(actions >= 2);
        assertTrue(Arrays.stream(methods)
                .anyMatch(method -> method.isAnnotationPresent(AchievesGoal.class)));
    }
}
