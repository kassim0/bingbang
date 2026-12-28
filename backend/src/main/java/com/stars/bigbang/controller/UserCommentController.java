package com.stars.bigbang.controller;

import com.stars.bigbang.security.UserPrincipal;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
@Validated
public class UserCommentController {

    @GetMapping(value = "/getUserCommentGame/{gameId}")
    public void getUserCommentGame(@AuthenticationPrincipal UserPrincipal user, @PathVariable long gameId){

    }
}
