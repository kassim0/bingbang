package com.stars.bigbang.service;

import com.stars.bigbang.dto.response.GameReviewCommentDto;
import com.stars.bigbang.entity.GameReview;
import com.stars.bigbang.repository.GameReviewRepository;
import lombok.AllArgsConstructor;
import org.springframework.stereotype.Service;

@AllArgsConstructor
@Service
public class GameReviewService {

    private GameReviewRepository gameReviewRepository;

    public GameReviewCommentDto getGameReview(long gameListId, long gameId){
        GameReview gameReview = gameReviewRepository.findByGameReviewByGameAndGamesListId(gameListId,gameId);
        return GameReviewCommentDto.from(gameReview);
    }
}
