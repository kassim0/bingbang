import {Injectable} from '@angular/core';
import {HttpClient} from '@angular/common/http';
import {GameSearchResult, NewGameList} from '../models/game-search.models';
import {Game, GamesList, UpdateGamesList} from "../models/games.model";
import {GameReviewComment} from "../models/gameReview.model";

@Injectable({providedIn: 'root'})
export class GameApiService {

  private base = '/api';

  constructor(private http: HttpClient) {}

  searchGames(name: string) {
    return this.http.get<GameSearchResult[]>(`${this.base}/games/search`, {params: {name}});
  }

  saveGamesList(newGameList:NewGameList) {
    return this.http.put<GamesList>(`${this.base}/game/newGamesList`, newGameList);
  }

  getGamesList() {
    return this.http.get<GamesList[]>(`${this.base}/game/getGamesLists`);
  }

  updateGamesList(updateGamesList : UpdateGamesList){
    return this.http.post(`${this.base}/game/updateGamesList`,updateGamesList, {responseType: 'text'});
  }

  deleteGamesList(id: number) {
    return this.http.delete(`${this.base}/game/deleteGamesList/${id}`, {responseType: 'text'});
  }

  getInfoGame(gameId: number | undefined) {
    return this.http.get<Game>(`${this.base}/game/getGame`);
  }

  getGameReview(gamesListId: number | undefined, gameId: number | undefined) {
    return this.http.get<GameReviewComment>(`${this.base}/getGameReview/${gamesListId}/${gameId}`,{responseType: 'json'});
  }
}
