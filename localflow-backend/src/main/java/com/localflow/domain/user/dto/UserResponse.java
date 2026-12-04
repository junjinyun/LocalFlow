package com.localflow.domain.user.dto;

import com.localflow.domain.user.entity.UserAccount;
import java.time.Instant;

public record UserResponse(String id, String email, String displayName, Instant createdAt) {
    public static UserResponse from(UserAccount user) {
        return new UserResponse(user.getId(), user.getEmail(), user.getDisplayName(), user.getCreatedAt());
    }
}
