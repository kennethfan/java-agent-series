package com.example.agent.core.plan;

import java.util.List;

/**
 * 回答评审器：判断草稿是否完成目标、是否依据证据，并列出需要修正的问题。
 */
public interface Reflector {

    Reflection reflect(String goal, String draftAnswer, List<String> evidence);

    record Reflection(boolean passed, List<String> issues) {
        public Reflection {
            issues = issues == null ? List.of() : List.copyOf(issues);
        }
    }
}
