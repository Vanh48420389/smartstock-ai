package com.smartstock.module.ai.client;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.util.Iterator;
import java.util.Locale;
import java.util.Map;

/**
 * Converts standard JSON Schema (Draft 2020-12 style used by OpenRouter strict mode)
 * into Gemini OpenAPI 3.0 {@code responseSchema} format without mutating the source node.
 */
public final class GeminiSchemaAdapter {

    private static final JsonNodeFactory NODE_FACTORY = JsonNodeFactory.instance;

    private GeminiSchemaAdapter() {
    }

    public static ObjectNode toGeminiSchema(JsonNode jsonSchema) {
        if (jsonSchema == null || !jsonSchema.isObject()) {
            throw new IllegalArgumentException("JSON Schema root must be a JSON object");
        }
        return convertNode(jsonSchema);
    }

    private static ObjectNode convertNode(JsonNode source) {
        ObjectNode target = NODE_FACTORY.objectNode();
        Iterator<Map.Entry<String, JsonNode>> fields = source.fields();

        while (fields.hasNext()) {
            Map.Entry<String, JsonNode> entry = fields.next();
            String key = entry.getKey();
            JsonNode value = entry.getValue();

            switch (key) {
                case "additionalProperties" -> {
                    // Gemini responseSchema rejects additionalProperties.
                }
                case "type" -> applyType(target, value);
                case "properties" -> {
                    ObjectNode convertedProps = NODE_FACTORY.objectNode();
                    Iterator<Map.Entry<String, JsonNode>> propFields = value.fields();
                    while (propFields.hasNext()) {
                        Map.Entry<String, JsonNode> prop = propFields.next();
                        convertedProps.set(prop.getKey(), convertNode(prop.getValue()));
                    }
                    target.set("properties", convertedProps);
                }
                case "items" -> {
                    if (value.isObject()) {
                        target.set("items", convertNode(value));
                    } else {
                        target.set("items", value.deepCopy());
                    }
                }
                default -> target.set(key, value.deepCopy());
            }
        }

        return target;
    }

    private static void applyType(ObjectNode target, JsonNode typeNode) {
        if (typeNode.isTextual()) {
            target.put("type", typeNode.asText().toUpperCase(Locale.ROOT));
            return;
        }
        if (typeNode.isArray()) {
            boolean nullable = false;
            String primaryType = null;
            for (JsonNode element : typeNode) {
                String candidate = element.asText();
                if ("null".equalsIgnoreCase(candidate)) {
                    nullable = true;
                } else if (primaryType == null) {
                    primaryType = candidate.toUpperCase(Locale.ROOT);
                }
            }
            if (primaryType != null) {
                target.put("type", primaryType);
            }
            if (nullable) {
                target.put("nullable", true);
            }
            return;
        }
        ArrayNode fallback = NODE_FACTORY.arrayNode();
        fallback.add(typeNode.deepCopy());
        target.set("type", fallback);
    }
}
