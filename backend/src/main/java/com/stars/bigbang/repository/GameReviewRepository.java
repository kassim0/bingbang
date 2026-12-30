package com.stars.bigbang.repository;

import com.stars.bigbang.entity.GameReview;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface GameReviewRepository extends JpaRepository<GameReview,Long> {

    @Query("""
        SELECT DISTINCT gr FROM GameReview gr
        WHERE gr.gamesList.id = :gamesListId
        AND gr.game.id = :gametId
        """)
    GameReview findByGameReviewByGameAndGamesListId(long gamesListId, long gameId);
}
