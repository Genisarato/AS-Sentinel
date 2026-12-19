package com.assentinel.core.infrastructure.adapter.in.rest.dto;

public record LoginResponse(String accessToken, String tokenType, long expiresIn) {
}
