package com.stars.bigbang.service;

import com.stars.bigbang.dto.response.GameReviewDto;
import com.stars.bigbang.entity.GameReview;
import com.stars.bigbang.repository.GameReviewRepository;
import org.springframework.stereotype.Service;

@Service
public class GameReviewService {

    private GameReviewRepository gameReviewRepository;

    public GameReviewDto getGameReview(long gameListId, long gameId){
        GameReview gameReview = gameReviewRepository.findByGameReviewByGameAndGamesListId(gameListId,gameId);
        return GameReviewDto.from(gameReview);
    }
}
