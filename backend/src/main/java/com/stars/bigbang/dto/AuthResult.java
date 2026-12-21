package com.stars.bigbang.dto;

import com.stars.bigbang.dto.response.UserDto;

public record AuthResult(String token, UserDto user) {}
