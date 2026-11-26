package com.iamcesarcuellar.ledger.identity;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import java.util.Arrays;

/** The role a user holds in one organization. What each role may do is defined in {@link RolePermissions}. */
public enum Role {
    OWNER("owner"),
    ADMIN("admin"),
    OPERATOR("operator"),
    VIEWER("viewer");

    private final String code;

    Role(String code) {
        this.code = code;
    }

    /** The stable value used in the API and in the database. */
    @JsonValue
    public String code() {
        return code;
    }

    @JsonCreator
    public static Role fromCode(String code) {
        return Arrays.stream(values())
                .filter(role -> role.code.equals(code))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Unknown role: " + code));
    }
}
