// Scénario critique 1 : création de compte, déconnexion et reconnexion
describe('Compte utilisateur', () => {
  const password = 'motdepasse123';

  it("s'inscrit, arrive connecté, se déconnecte puis se reconnecte", () => {
    // L'inscription connecte directement l'utilisateur, qui accède ensuite à son espace (vide)
    const email = `e2e-${Date.now()}@mail.com`;
    cy.visit('/register');
    cy.get('#email').type(email);
    cy.get('#password').type(password);
    cy.get('#confirmPassword').type(password);
    cy.contains('button', 'Créer mon compte').click();

    cy.location('pathname').should('equal', '/');
    cy.contains('a', 'Mon espace').click();
    cy.location('pathname').should('equal', '/my-space');
    cy.get('.empty-state').should('be.visible');

    // La déconnexion supprime la session et renvoie vers un écran public
    cy.contains('button', 'Déconnexion').filter(':visible').click();
    cy.window().its('localStorage').invoke('getItem', 'datashare_session').should('be.null');

    // La reconnexion avec les mêmes identifiants redonne accès à l'espace
    cy.visit('/login');
    cy.get('#email').type(email);
    cy.get('#password').type(password);
    cy.contains('button', 'Connexion').click();
    cy.location('pathname').should('equal', '/');
    cy.contains('a', 'Mon espace').should('be.visible');
  });

  it('refuse un mauvais mot de passe avec un message clair', () => {
    // Le back répond 401 : le message s'affiche et l'utilisateur reste sur la connexion
    const email = `e2e-${Date.now()}@mail.com`;
    cy.loginByApi(email);
    cy.clearLocalStorage();

    cy.visit('/login');
    cy.get('#email').type(email);
    cy.get('#password').type('mauvais-mot-de-passe');
    cy.contains('button', 'Connexion').click();

    cy.get('[role="alert"]').should('contain', 'Email ou mot de passe incorrect');
    cy.location('pathname').should('equal', '/login');
  });
});