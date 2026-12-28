package com.openclassrooms.datashare.exception;

import org.springframework.http.HttpStatus;

public class InvalidExpirationException extends ApiException {

    public InvalidExpirationException() {
        super(HttpStatus.BAD_REQUEST, "La durée d'expiration doit être comprise entre 1 et 7 jours");
    }
}