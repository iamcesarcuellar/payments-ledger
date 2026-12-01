package com.iamcesarcuellar.ledger.common.text;

import com.iamcesarcuellar.ledger.common.problem.CommonProblems;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Map;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import tools.jackson.databind.JacksonModule;
import tools.jackson.databind.module.SimpleModule;

/**
 * Puts {@link StorableText} at the door of every service that serves HTTP: every JSON string goes through its
 * deserializer, and every query parameter, name and value, is checked before the handler binds anything.
 */
@Configuration(proxyBeanMethods = false)
public class StorableTextConfiguration implements WebMvcConfigurer {

    @Bean
    JacksonModule storableTextModule() {
        SimpleModule module = new SimpleModule("storable-text");
        module.addDeserializer(String.class, new StorableText.Deserializer());
        return module;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new HandlerInterceptor() {
            @Override
            public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
                for (Map.Entry<String, String[]> parameter :
                        request.getParameterMap().entrySet()) {
                    boolean storable = StorableText.storable(parameter.getKey());
                    for (String value : parameter.getValue()) {
                        storable &= StorableText.storable(value);
                    }
                    if (!storable) {
                        throw CommonProblems.invalidParameter(
                                parameter.getKey().replace("\u0000", "\\u0000"), StorableText.RULE);
                    }
                }
                return true;
            }
        });
    }
}
