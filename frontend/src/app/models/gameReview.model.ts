import {Game, GamesList} from "./games.model";

export interface GameReview {
  id: number;
  comments: GameComment[];
  gameList:GamesList;
  game:Game;
  score: number;
}

export interface GameComment {
  id: number;
  comment : String;
  createdAt: Date;
  updatedAt: Date;
}
