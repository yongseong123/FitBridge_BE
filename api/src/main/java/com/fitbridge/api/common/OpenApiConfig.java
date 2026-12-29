package com.fitbridge.api.common;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import io.swagger.v3.oas.models.media.Schema;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
class OpenApiConfig {

    /** 화면의 타입을 이 문서에서 만들므로, 실제로 주고받는 형식과 같게 맞춘다. */
    @Bean
    OpenApiCustomizer describeNullsExactly() {
        return api -> api.getComponents().getSchemas().values().forEach(OpenApiConfig::describe);
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static void describe(Schema schema) {
        Map<String, Schema> properties = schema.getProperties();
        if (properties == null) {
            return;
        }
        // 값이 없는 필드도 빼지 않고 null로 주고받는다.
        schema.setRequired(new ArrayList<>(properties.keySet()));
        // 비어 있을 수 있는 객체는 "null이면서 객체"로 만들어져서 "객체 또는 null"로 바꾼다.
        properties.replaceAll((name, property) -> {
            boolean nullable = property.getTypes() != null && property.getTypes().contains("null");
            if (property.get$ref() == null || !nullable) {
                return property;
            }
            return new Schema<>().anyOf(List.of(
                    new Schema<>().$ref(property.get$ref()), new Schema<>().types(Set.of("null"))));
        });
    }
}
