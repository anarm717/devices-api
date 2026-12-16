package com.anarmammadov.devices.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
public class OpenApiConfig {

    @Bean
    OpenAPI devicesOpenApi() {
        return new OpenAPI().info(new Info()
                .title("Devices API")
                .version("v1")
                .description("""
                        Manage devices and their lifecycle state.

                        Rules: the creation time is set by the server and never changes; \
                        name and brand cannot change while a device is IN_USE; \
                        an IN_USE device cannot be deleted. Violations return 409 with an \
                        RFC 9457 problem detail."""));
    }
}
