import {HttpClient} from "@angular/common/http";
import {LoginRequest, RegisterRequest, User} from "../models/user.model";
import {Inject, Injectable, PLATFORM_ID, signal} from "@angular/core";
import {finalize, tap} from "rxjs";
import {isPlatformBrowser} from "@angular/common";

@Injectable({ providedIn: 'root' })
export class AuthService{

  constructor(private http: HttpClient
              ,@Inject(PLATFORM_ID) private platformId: Object) {
    if(isPlatformBrowser(this.platformId)) {
      // SEC-06 : ménage des anciens tokens, qui ne sont plus acceptés par le back.
      localStorage.removeItem('token');

      // Le token est dans un cookie HttpOnly : le front ne peut pas savoir s'il en a un.
      // On demande donc toujours au back « qui suis-je ? », et on ne crée un invité que s'il ne nous connaît pas.
      // Ce GET récupère aussi le cookie XSRF-TOKEN, nécessaire au POST /guest qui suit.
      this.getMe().subscribe({
        error : () => {
          this.clearSession();
          this.guest().subscribe({error : () => this.clearSession()})
        }
      })
    }
  }

  private base = '/api/auth';

  public connectedUser = signal<User|null>(null);

  register(registerRequest:RegisterRequest){
    return this.http.post<User>(`${this.base}/register`, registerRequest).pipe(
      tap(user=>this.connectUser(user))
    );
  }

  login(loginRequest:LoginRequest){
    return this.http.post<User>(`${this.base}/login`, loginRequest).pipe(
      tap(user=>this.connectUser(user))
    );
  }

  private getMe(){
    return this.http.get<User>(`${this.base}/me`).pipe(
      tap(user=>{this.connectUser(user)})
    );
  }

  public guest(){
    return this.http.post<User>(`${this.base}/guest`,'').pipe(
      tap(user=>{
        if (this.connectedUser()===null){
          this.connectUser(user)
        }
      })
    );
  }

  connectUser(user:User){
    this.connectedUser.set(user);
  }

  /**
   * Oublie l'utilisateur côté front, sans appel réseau.
   * Le cookie du token est HttpOnly : seul le back peut l'effacer (au logout).
   */
  clearSession(){
    this.connectedUser.set(null);
  }

  logout(){
    return this.http.post<void>(`${this.base}/logout`,'').pipe(
      finalize(()=>this.clearSession())
    )
  }
}
