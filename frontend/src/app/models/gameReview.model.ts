export interface GameComment {
  comment : String;
  createdAt: Date;
  updatedAt: Date;
}

export interface GameReviewComment{
  comments : GameComment[];
  score : number;
  createdAt: Date;
}
