import { ComponentFixture, TestBed } from '@angular/core/testing';

import { GameCommentPopupComponent } from './game-comment-popup.component';

describe('GameCommentPopupComponent', () => {
  let component: GameCommentPopupComponent;
  let fixture: ComponentFixture<GameCommentPopupComponent>;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [GameCommentPopupComponent]
    })
    .compileComponents();
    
    fixture = TestBed.createComponent(GameCommentPopupComponent);
    component = fixture.componentInstance;
    fixture.detectChanges();
  });

  it('should create', () => {
    expect(component).toBeTruthy();
  });
});
