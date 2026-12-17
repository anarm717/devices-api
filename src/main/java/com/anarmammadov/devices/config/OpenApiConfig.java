package com.anarmammadov.devices.config;

import com.anarmammadov.devices.api.RequestIdFilter;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.headers.Header;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.IntegerSchema;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.ObjectSchema;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.responses.ApiResponses;
import io.swagger.v3.oas.models.servers.Server;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;
import java.util.TreeMap;

@Configuration(proxyBeanMethods = false)
public class OpenApiConfig {

    @Bean
    OpenAPI devicesOpenApi() {
        return new OpenAPI()
                // Relative, so the spec works on whatever host serves it.
                .servers(List.of(new Server().url("/")))
                .info(new Info()
                        .title("Devices API")
                        .version("v1")
                        .description("""
                                Manage devices and their lifecycle state.

                                Rules: the creation time is set by the server and never changes; \
                                name and brand cannot change while a device is IN_USE; \
                                an IN_USE device cannot be deleted. Violations return 409 with an \
                                RFC 9457 problem detail."""));
    }

    /**
     * Documents what every endpoint shares: errors as RFC 9457 problem details, 400 and 500
     * on each operation, and the X-Request-Id response header.
     */
    @Bean
    OpenApiCustomizer sharedResponses() {
        return openApi -> {
            openApi.getComponents().addSchemas("Problem", problemSchema());
            Content problem = new Content().addMediaType("application/problem+json",
                    new MediaType().schema(new Schema<>().$ref("#/components/schemas/Problem")));
            Header requestId = new Header()
                    .description("Request id, the caller's or a generated one; also in the logs")
                    .schema(new StringSchema());
            openApi.getPaths().values().forEach(path -> path.readOperations().forEach(operation -> {
                ApiResponses responses = operation.getResponses();
                responses.putIfAbsent("400", new ApiResponse().description("Invalid request"));
                responses.putIfAbsent("500", new ApiResponse().description("Unexpected error"));
                TreeMap<String, ApiResponse> byCode = new TreeMap<>(responses);
                responses.clear();
                responses.putAll(byCode);
                responses.forEach((code, response) -> {
                    if (code.startsWith("4") || code.startsWith("5")) {
                        response.setContent(problem);
                    }
                    response.addHeaderObject(RequestIdFilter.HEADER, requestId);
                });
            }));
        };
    }

    private static Schema<?> problemSchema() {
        return new ObjectSchema()
                .description("RFC 9457 problem detail")
                .addProperty("type", new StringSchema()
                        .description("Stable error code; about:blank for generic HTTP errors such as 405")
                        .example("urn:problem-type:devices:device-in-use"))
                .addProperty("title", new StringSchema().example("Device in use"))
                .addProperty("status", new IntegerSchema().example(409))
                .addProperty("detail", new StringSchema())
                .addProperty("instance", new StringSchema())
                .addProperty("errors", new ObjectSchema()
                        .description("Invalid fields and their messages (validation errors only)")
                        .additionalProperties(new StringSchema()));
    }
}
