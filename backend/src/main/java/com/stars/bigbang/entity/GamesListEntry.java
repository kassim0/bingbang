package com.stars.bigbang.entity;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.Setter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

@Entity
@Table(name = "games_list_entry")
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
public class GamesListEntry {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "game_id")
    private Game game;

    @Column(nullable = false)
    private int position;

    @CreationTimestamp
    @Column(updatable = false)
    private LocalDateTime createdAt;

    public GamesListEntry(Game game, int position) {
        this.game = game;
        this.position = position;
    }
}
