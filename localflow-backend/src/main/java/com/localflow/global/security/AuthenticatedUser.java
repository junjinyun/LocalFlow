package com.localflow.global.security;

public record AuthenticatedUser(String id, String email, String displayName) {
}
