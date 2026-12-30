import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { provideRouter } from '@angular/router';
import { App } from './app';

describe('App', () => {
  beforeEach(async () => {
    localStorage.clear();
    await TestBed.configureTestingModule({
      imports: [App],
      providers: [provideRouter([]), provideHttpClient()]
    })
      .compileComponents();
  });

  it('should create the app', () => {
    // Le composant racine se crée avec le routeur et le client HTTP
    const fixture = TestBed.createComponent(App);
    const app = fixture.componentInstance;
    expect(app).toBeTruthy();
  });

  it('should render the header with the login link for a visitor', async () => {
    // Un visiteur non connecté voit le logo DataShare et le lien « Se connecter »
    const fixture = TestBed.createComponent(App);
    await fixture.whenStable();
    const compiled = fixture.nativeElement as HTMLElement;
    expect(compiled.querySelector('.logo')?.textContent).toContain('DataShare');
    expect(compiled.querySelector('.header .btn-dark')?.textContent).toContain('Se connecter');
  });
});