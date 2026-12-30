// Scénario critique 2 : un utilisateur partage un fichier, un destinataire non connecté le télécharge
describe('Partage de fichier', () => {
  it("uploade un fichier, le retrouve dans Mon espace, puis le destinataire le télécharge à l'identique", () => {
    const fileName = `rapport-e2e-${Date.now()}.txt`;
    const content = 'Contenu du rapport partagé par DataShare';
    cy.loginByApi(`e2e-${Date.now()}@mail.com`);

    cy.uploadThroughUi(fileName, content).then(link => {
      // Le lien affiché pointe vers la page de téléchargement
      expect(link).to.match(/\/download\/[A-Za-z0-9_-]{43}$/);

      // Le fichier apparaît dans l'historique de l'utilisateur
      cy.visit('/my-space');
      cy.contains(fileName).should('be.visible');

      // Le destinataire n'est pas connecté : il ouvre le lien et télécharge le fichier
      cy.clearLocalStorage();
      cy.visit(link);
      cy.contains('.file-name', fileName).should('be.visible');
      cy.get('#download-password').should('not.exist');
      cy.contains('button', 'Télécharger').click();

      // Le fichier téléchargé est identique à l'original
      cy.readFile(`cypress/downloads/${fileName}`).should('equal', content);
    });
  });
});