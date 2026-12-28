package com.openclassrooms.datashare.exception;

import org.springframework.http.HttpStatus;

public class LinkNotFoundException extends ApiException {

    public LinkNotFoundException() {
        super(HttpStatus.NOT_FOUND, "Ce lien de téléchargement n'existe pas");
    }
}
