package com.fitbridge.api.account;

import java.util.List;

import com.fitbridge.api.common.LoginUser;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;
import org.springframework.stereotype.Component;

/** 서명이 맞는 토큰의 사용자를 확인한다. 계정을 지운 사용자의 토큰은 만료 전이어도 거절한다. */
@Component
class LoginUserConverter implements Converter<Jwt, AbstractAuthenticationToken> {

    private final Users users;

    LoginUserConverter(Users users) {
        this.users = users;
    }

    @Override
    public AbstractAuthenticationToken convert(Jwt jwt) {
        long userId;
        try {
            userId = Long.parseLong(jwt.getSubject());
        } catch (NumberFormatException e) {
            throw new InvalidBearerTokenException("사용자 번호가 올바르지 않습니다.");
        }
        if (!users.exists(userId)) {
            throw new InvalidBearerTokenException("없는 사용자입니다.");
        }
        return UsernamePasswordAuthenticationToken.authenticated(new LoginUser(userId), null, List.of());
    }
}
