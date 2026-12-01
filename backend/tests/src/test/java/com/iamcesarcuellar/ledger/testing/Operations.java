package com.iamcesarcuellar.ledger.testing;

import com.iamcesarcuellar.ledger.identity.Permission;
import com.iamcesarcuellar.ledger.identity.PersonOnly;
import com.iamcesarcuellar.ledger.identity.RequiresPermission;
import java.lang.reflect.Parameter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

/**
 * Every operation of the API, read from the tests' application itself: its method, its path, the permission
 * it declares or whether only a person does it, and its path variables with their types. A new operation is in this list
 * the moment it is written, so the tests built on it cover it without anyone adding it by hand.
 */
public final class Operations {

    /** One operation of the API. */
    public record Operation(
            String method,
            String path,
            Permission permission,
            boolean personOnly,
            Map<String, Class<?>> variables,
            HandlerMethod handler) {

        public boolean writes() {
            return !method.equals("GET");
        }

        @Override
        public String toString() {
            return method + " " + path;
        }
    }

    private Operations() {}

    /** The operations under /api/v1 that declare a permission or are only a person's, sorted by path and method. */
    public static List<Operation> all() {
        RequestMappingHandlerMapping mapping =
                TestApplication.context().getBean("requestMappingHandlerMapping", RequestMappingHandlerMapping.class);
        List<Operation> operations = new ArrayList<>();
        for (Map.Entry<RequestMappingInfo, HandlerMethod> handler :
                mapping.getHandlerMethods().entrySet()) {
            RequestMappingInfo info = handler.getKey();
            HandlerMethod method = handler.getValue();
            RequiresPermission required = method.getMethodAnnotation(RequiresPermission.class);
            boolean personOnly = method.hasMethodAnnotation(PersonOnly.class);
            if (required == null && !personOnly) {
                continue;
            }
            Map<String, Class<?>> variables = new LinkedHashMap<>();
            for (Parameter parameter : method.getMethod().getParameters()) {
                PathVariable variable = parameter.getAnnotation(PathVariable.class);
                if (variable != null) {
                    String name = !variable.value().isEmpty()
                            ? variable.value()
                            : !variable.name().isEmpty() ? variable.name() : parameter.getName();
                    variables.put(name, parameter.getType());
                }
            }
            for (String path : info.getPathPatternsCondition().getPatternValues()) {
                if (!path.startsWith("/api/v1/")) {
                    continue;
                }
                for (var verb : info.getMethodsCondition().getMethods()) {
                    operations.add(new Operation(
                            verb.name(),
                            path,
                            required == null ? null : required.value(),
                            personOnly,
                            variables,
                            method));
                }
            }
        }
        operations.sort(Comparator.comparing(Operation::path).thenComparing(Operation::method));
        return operations;
    }

    /** The path with each variable replaced by the value given for it. */
    public static String fill(Operation operation, Map<String, String> values) {
        String path = operation.path();
        for (String name : operation.variables().keySet()) {
            String value = values.get(name);
            if (value == null) {
                throw new IllegalArgumentException("No value for {" + name + "} of " + operation);
            }
            path = path.replace("{" + name + "}", value);
        }
        return path;
    }
}
