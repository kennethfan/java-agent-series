package com.example.agent.core.rag;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 校验回答中的 [n] 引用编号：分成有效引用与越界引用，方便在进入用户界面之前拦截。
 */
public final class CitationValidator {

    private static final Pattern PATTERN = Pattern.compile("\\[(\\d+)]");

    private CitationValidator() {
    }

    public static CitationReport validate(String answer, int sourceCount) {
        Set<Integer> cited = new LinkedHashSet<>();
        Set<Integer> invalid = new LinkedHashSet<>();
        if (answer != null) {
            Matcher matcher = PATTERN.matcher(answer);
            while (matcher.find()) {
                int number;
                try {
                    number = Integer.parseInt(matcher.group(1));
                } catch (NumberFormatException e) {
                    continue;
                }
                if (number >= 1 && number <= sourceCount) {
                    cited.add(number);
                } else {
                    invalid.add(number);
                }
            }
        }
        return new CitationReport(List.copyOf(cited), List.copyOf(invalid), sourceCount);
    }

    public record CitationReport(List<Integer> cited, List<Integer> invalid, int sourceCount) {
        public boolean hasInvalid() {
            return !invalid.isEmpty();
        }

        public boolean hasCitations() {
            return !cited.isEmpty();
        }
    }
}
