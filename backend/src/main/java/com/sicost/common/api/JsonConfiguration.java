package com.sicost.common.api;

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.databind.SerializerProvider;
import com.fasterxml.jackson.databind.ser.std.StdSerializer;
import com.fasterxml.jackson.databind.cfg.CoercionAction;
import com.sicost.common.BusinessTimestamp;
import java.io.IOException;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import com.fasterxml.jackson.databind.cfg.CoercionInputShape;
import com.fasterxml.jackson.databind.type.LogicalType;
import org.springframework.boot.autoconfigure.jackson.Jackson2ObjectMapperBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class JsonConfiguration {
    @Bean
    public Jackson2ObjectMapperBuilderCustomizer utcTimestampSerialization() {
        return builder -> {
            builder.serializers(new StdSerializer<LocalDateTime>(LocalDateTime.class) {
                @Override
                public void serialize(LocalDateTime value, JsonGenerator output,
                                      SerializerProvider serializers) throws IOException {
                    output.writeString(BusinessTimestamp.utcText(value));
                }
            }, new StdSerializer<OffsetDateTime>(OffsetDateTime.class) {
                @Override
                public void serialize(OffsetDateTime value, JsonGenerator output,
                                      SerializerProvider serializers) throws IOException {
                    output.writeString(value.toInstant().toString());
                }
            });
        };
    }

    @Bean
    public Jackson2ObjectMapperBuilderCustomizer strictJsonTypes() {
        return builder -> builder.postConfigurer(mapper -> {
            mapper.coercionConfigFor(LogicalType.Textual)
                    .setCoercion(CoercionInputShape.Integer, CoercionAction.Fail)
                    .setCoercion(CoercionInputShape.Float, CoercionAction.Fail)
                    .setCoercion(CoercionInputShape.Boolean, CoercionAction.Fail);
            mapper.coercionConfigFor(LogicalType.Boolean)
                    .setCoercion(CoercionInputShape.String, CoercionAction.Fail)
                    .setCoercion(CoercionInputShape.Integer, CoercionAction.Fail);
            mapper.coercionConfigFor(LogicalType.Integer)
                    .setCoercion(CoercionInputShape.String, CoercionAction.Fail)
                    .setCoercion(CoercionInputShape.Float, CoercionAction.Fail);
        });
    }
}
