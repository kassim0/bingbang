import {Component, Inject, OnInit} from '@angular/core';
import {MAT_DIALOG_DATA, MatDialogRef} from "@angular/material/dialog";
import {GameApiService} from "../../services/game-api.service";

@Component({
  selector: 'app-game-comment-popup',
  standalone: true,
  imports: [],
  templateUrl: './game-comment-popup.component.html',
  styleUrl: './game-comment-popup.component.scss'
})
export class GameCommentPopupComponent implements OnInit {

  gameId: number | undefined;
  gamesListId: number | undefined;
  backgroundImageGame: string | undefined;

  constructor(public dialogRef: MatDialogRef<GameCommentPopupComponent>,
              private gameApiService: GameApiService,
              @Inject(MAT_DIALOG_DATA) public data: { gameId?: number, gameslistId?: number }) {
    this.gameId = data?.gameId;
    this.gamesListId = data?.gameslistId;
  }

  ngOnInit(): void {
    this.gameApiService.getInfoGame(this.gameId); //background, plateforme, titre
    this.gameApiService.getUserCommentGame(this.gameId, this.gamesListId); //liste des commentaires, note, date d'ajout dans la liste
    }

}
