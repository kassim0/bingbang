package com.stars.bigbang.dto.response;

import com.stars.bigbang.entity.GameReview;
import com.stars.bigbang.entity.GamesListEntry;

import java.io.Serializable;
import java.time.LocalDateTime;
import java.util.List;

public record GameReviewCommentDto(List<GameCommentDto> comments, LocalDateTime createdAt, Float score) implements Serializable {

    public static GameReviewCommentDto from(GameReview gameReview) {
        LocalDateTime createdAt = gameReview.getGamesList().getGames().stream()
                .filter(gameEntry->gameEntry.getGame().getId().equals(gameReview.getGame().getId()))
                .findFirst()
                .map(GamesListEntry::getCreatedAt)
                .orElse(null);

        List<GameCommentDto> comments = gameReview.getComments().stream()
                .map(GameCommentDto::from)
                .toList();

        return new GameReviewCommentDto(
                comments,
                createdAt,
                gameReview.getScore()
        );
    }
}
