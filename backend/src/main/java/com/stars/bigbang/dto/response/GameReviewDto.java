package com.stars.bigbang.dto.response;

import com.stars.bigbang.entity.GameComment;
import com.stars.bigbang.entity.GameReview;
import com.stars.bigbang.entity.GamesListEntry;

import java.time.LocalDateTime;
import java.util.List;

public record GameReviewDto(List<GameComment> comments, LocalDateTime createdAt, Float score) {

    public static GameReviewDto from(GameReview gameReview) {
        LocalDateTime createdAt = gameReview.getGamesList().getGames().stream()
                .filter(gameEntry->gameEntry.getGame().getId().equals(gameReview.getGame().getId()))
                .findFirst()
                .map(GamesListEntry::getCreatedAt)
                .orElse(null);

        return new GameReviewDto(
                gameReview.getComments(),
                createdAt,
                gameReview.getScore()
        );
    }
}
