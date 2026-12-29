package com.openclassrooms.datashare.exception;

import org.springframework.http.HttpStatus;

public class SharedFileNotFoundException extends ApiException {

    public SharedFileNotFoundException() {
        super(HttpStatus.NOT_FOUND, "Ce fichier est introuvable");
    }
}