const API_URL = 'http://localhost:8080/api';
const PASSWORD = 'motdepasse123';
const SESSION_KEY = 'datashare_session';

declare global {
  namespace Cypress {
    interface Chainable {
      loginByApi(email: string): Chainable<void>;
      uploadThroughUi(fileName: string, content: string, password?: string): Chainable<string>;
    }
  }
}

// Crée le compte et se connecte par l'API, puis dépose la session comme le fait AuthService
Cypress.Commands.add('loginByApi', (email: string) => {
  cy.request('POST', `${API_URL}/auth/register`, { email, password: PASSWORD });
  cy.request('POST', `${API_URL}/auth/login`, { email, password: PASSWORD }).then(response => {
    window.localStorage.setItem(SESSION_KEY, JSON.stringify({
      token: response.body.token,
      email,
      expiresAt: Date.now() + response.body.expiresIn
    }));
  });
});

// Uploade un fichier par l'écran d'accueil et renvoie le lien de téléchargement affiché
Cypress.Commands.add('uploadThroughUi', (fileName: string, content: string, password?: string) => {
  cy.visit('/');
  cy.get('input[type="file"]').selectFile(
    { contents: Cypress.Buffer.from(content), fileName, mimeType: 'text/plain' },
    { force: true }
  );
  cy.contains('.file-name', fileName).should('be.visible');
  if (password) {
    cy.get('#file-password').type(password);
  }
  cy.contains('button', 'Téléverser').click();
  cy.contains('Félicitations').should('be.visible');
  return cy.get('.link-box a').invoke('attr', 'href').then(href => String(href));
});

export {};