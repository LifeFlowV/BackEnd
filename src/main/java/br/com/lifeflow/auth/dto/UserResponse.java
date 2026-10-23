package br.com.lifeflow.auth.dto;

import br.com.lifeflow.user.User;
import java.util.UUID;

public record UserResponse(UUID id, String email, String name, String timezone) {
    public static UserResponse from(User user) {
        return new UserResponse(user.getId(), user.getEmail(), user.getName(), user.getTimezone());
    }
}
