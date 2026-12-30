// Scénario critique 3 : un fichier protégé ne se télécharge qu'avec le bon mot de passe
describe('Fichier protégé par mot de passe', () => {
  it('exige le mot de passe, refuse un mauvais et accepte le bon', () => {
    const fileName = `confidentiel-e2e-${Date.now()}.txt`;
    const content = 'Document confidentiel';
    cy.loginByApi(`e2e-${Date.now()}@mail.com`);

    cy.uploadThroughUi(fileName, content, 'secret123').then(link => {
      cy.clearLocalStorage();
      cy.visit(link);

      // Le champ mot de passe est affiché et le bouton reste désactivé tant qu'il est vide
      cy.get('#download-password').should('be.visible');
      cy.contains('button', 'Télécharger').should('be.disabled');

      // Un mauvais mot de passe est refusé : message d'erreur, rien n'est téléchargé
      cy.get('#download-password').type('mauvais1');
      cy.contains('button', 'Télécharger').click();
      cy.get('#download-password-error').should('contain', 'Le mot de passe est incorrect.');
      cy.location('pathname').should('contain', '/download/');

      // Le bon mot de passe permet le téléchargement du fichier identique
      cy.get('#download-password').clear().type('secret123');
      cy.contains('button', 'Télécharger').click();
      cy.readFile(`cypress/downloads/${fileName}`).should('equal', content);
    });
  });
});