package com.g4.msmdpclinique.service;

import java.util.Collection;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Ids of embedded entries (conventions.md §1): {@code {prefix}-{parent id without its hyphen}-{NN}}, numbered
 * after the highest one stored on that parent. {@link SequenceService} is for top-level ids only.
 */
final class SubResourceId {

    private SubResourceId() {
    }

    static String next(String prefix, String parentId, Collection<String> existingIds) {
        String stem = prefix + "-" + parentId.replace("-", "") + "-";
        Pattern numbered = Pattern.compile(Pattern.quote(stem) + "(\\d{1,18})");
        long highest = 0;
        for (String id : existingIds) {
            Matcher matcher = numbered.matcher(String.valueOf(id));
            if (matcher.matches()) {
                highest = Math.max(highest, Long.parseLong(matcher.group(1)));
            }
        }
        return stem + "%02d".formatted(highest + 1);
    }
}
