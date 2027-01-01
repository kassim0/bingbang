import {Component, Inject, OnInit} from '@angular/core';
import {MAT_DIALOG_DATA, MatDialogRef} from "@angular/material/dialog";
import {GameApiService} from "../../services/game-api.service";
import {Game, GamesSearchPopupResult} from "../../models/games.model";
import {GameReviewComment} from "../../models/gameReview.model";
import {log} from "node:util";
import {FormsModule} from "@angular/forms";

@Component({
  selector: 'app-game-comment-popup',
  standalone: true,
  imports: [FormsModule],
  templateUrl: './game-comment-popup.component.html',
  styleUrl: './game-comment-popup.component.scss'
})
export class GameCommentPopupComponent implements OnInit {

  game: Game | undefined;
  gamesListId: number | undefined;
  backgroundImageGame: string | undefined;
  gameReviewComment: GameReviewComment | undefined;
  textareaCommentInput='';

  constructor(public dialogRef: MatDialogRef<GameCommentPopupComponent>,
              private gameApiService: GameApiService,
              @Inject(MAT_DIALOG_DATA) public data: { game?: Game, gameslistId?: number }) {
    this.game = data?.game;
    this.gamesListId = data?.gameslistId;
    this.backgroundImageGame=data.game?.backgroundImage;
  }

  ngOnInit(): void {
    /*On récupère
    * La note
    * La date d'ajout à la liste
    * Les autres gamesList si présent dans d'autres
    * La liste des commentaires avec leurs dates de créations/modifications
    * */
    this.gameApiService.getGameReview(this.gamesListId,this.game?.id).subscribe(
      gameReviewComment=>{this.gameReviewComment = gameReviewComment;}
    );}

  publishComment() {
    console.log(this.textareaCommentInput);
    this.gameApiService.publishComment(this.textareaCommentInput,this.gamesListId,this.game?.id).subscribe()
  }
}

