package com.stars.bigbang.entity;

import jakarta.persistence.*;

@Entity
public class UserComment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String comment;

    @ManyToOne
    private GamesList gamesList;

    @ManyToOne
    private Game game;

    private float score;
}
