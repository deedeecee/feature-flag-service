package com.debankar.featureflags.domain;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

public class EvaluationContext {
    private final String userId;
    private final Map<String, Object> attributes;

    public EvaluationContext(String userId,
                             Map<String, Object> attributes) {
        this.userId     = userId;
        this.attributes = sanitize(attributes);
    }

    /**
     * Copies the attributes, dropping null keys and values. {@code Map.copyOf}
     * would throw a NullPointerException for them, turning a harmless client
     * payload such as {"country": null} into an HTTP 500.
     */
    private static Map<String, Object> sanitize(Map<String, Object> source) {
        if (source == null || source.isEmpty()) return Collections.emptyMap();
        Map<String, Object> copy = new HashMap<>();
        source.forEach((key, value) -> {
            if (key != null && value != null) copy.put(key, value);
        });
        return Collections.unmodifiableMap(copy);
    }

    public EvaluationContext(String userId) {
        this(userId, Collections.emptyMap());
    }

    public String getUserId() { return userId; }

    public Map<String, Object> getAttributes() { return attributes; }

    public Object getAttribute(String key) {
        return key == null ? null : attributes.get(key);
    }

    public boolean hasAttribute(String key) {
        return key != null && attributes.containsKey(key);
    }

    @Override
    public String toString() {
        return "EvaluationContext{" +
                "userId='" + userId + '\'' +
                ", attributes=" + attributes +
                '}';
    }
}
