package com.stars.bigbang.dto.response;

import com.stars.bigbang.entity.GameComment;
import com.stars.bigbang.entity.GameReview;

import java.io.Serializable;
import java.time.LocalDateTime;

public record GameCommentDto(String comment, LocalDateTime createdAt, LocalDateTime updatedAt) implements Serializable {

    public static GameCommentDto from(GameComment gameComment){
        return new GameCommentDto(
                gameComment.getComment(),
                gameComment.getCreatedAt(),
                gameComment.getUpdatedAt()
        );
    }
}
