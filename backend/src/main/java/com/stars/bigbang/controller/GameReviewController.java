package com.stars.bigbang.controller;

import com.stars.bigbang.dto.response.GameReviewDto;
import com.stars.bigbang.service.GameReviewService;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
@Validated
public class GameReviewController {

    GameReviewService gameReviewService;

    @GetMapping(value = "/getGameReview/{gamesListId}/{gameId}")
    public GameReviewDto getGameReview(@PathVariable long gamesListId, @PathVariable long gameId){
       return gameReviewService.getGameReview(gamesListId, gameId);
    }
}
